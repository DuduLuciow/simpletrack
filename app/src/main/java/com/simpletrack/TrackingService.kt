package com.simpletrack

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import androidx.core.app.NotificationCompat
import org.osmdroid.util.GeoPoint

/** Serviço em primeiro plano: continua gravando com a tela apagada. */
class TrackingService : Service(), LocationListener {

    companion object {
        const val ACTION_START = "com.simpletrack.START"
        const val ACTION_PAUSE = "com.simpletrack.PAUSE"
        const val ACTION_RESUME = "com.simpletrack.RESUME"
        const val ACTION_STOP = "com.simpletrack.STOP"
        const val EXTRA_MODE = "mode"
        private const val CHANNEL_ID = "tracking"
        private const val NOTIF_ID = 1

        private const val STILL_SPEED = 0.8     // m/s: abaixo disso conta como parado
        private const val STILL_RADIUS = 8f     // m: dentro disso conta como parado
        private const val RESUME_SPEED = 1.0    // m/s para voltar a andar
        private const val RESUME_DIST = 8f      // m para voltar a andar
        private const val GLITCH_JUMP = 20f     // m: salto brusco = bug de GPS
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var lm: LocationManager
    private lateinit var sm: SensorManager
    private var wakeLock: PowerManager.WakeLock? = null

    private var segmentStart = 0L
    private var accumulated = 0L
    private var lastAccepted: Location? = null
    private var lastFixLoc: Location? = null
    private var ticks = 0
    private var lastSpeedAt = 0L

    // pausa automática
    private var autoPauseMs = 0L
    private var anchor: Location? = null
    private var stillSince = 0L
    private var pauseStartAt = 0L
    private var pauseAnchor: Location? = null
    private var resumeHits = 0

    // altimetria
    private var baro = ElevationTracker(0.3, 1.5)
    private var gpsElev = ElevationTracker(0.15, 4.0)
    private var baroSamples = 0

    private fun publishElevation() {
        val t = if (baroSamples >= 20) baro else gpsElev
        TrackerState.ascentM = t.gain
        TrackerState.descentM = t.loss
    }

    private val pressureListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (TrackerState.status != Status.RUNNING || TrackerState.autoPaused) return
            val alt = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, e.values[0])
            baro.add(alt.toDouble())
            baroSamples++
            publishElevation()
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val ticker = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            if (TrackerState.status == Status.RUNNING) {
                if (!TrackerState.autoPaused) {
                    TrackerState.elapsedMs = accumulated + (now - segmentStart)
                }
                if (now - lastSpeedAt > 5000) TrackerState.speedKmh = 0.0
                TrackerState.notifyChange()
                if (++ticks % 5 == 0) updateNotification()
            }
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val channel = NotificationChannel(CHANNEL_ID, "Gravação de atividade", NotificationManager.IMPORTANCE_LOW)
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> start(intent.getStringExtra(EXTRA_MODE))
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_STOP -> stop()
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun start(modeName: String?) {
        TrackerState.reset()
        TrackerState.mode = if (modeName == Mode.BIKE.name) Mode.BIKE else Mode.WALK
        TrackerState.status = Status.RUNNING
        TrackerState.startedAt = System.currentTimeMillis()
        TrackerState.lastRoute = emptyList()
        TrackerState.lastStops = emptyList()
        accumulated = 0L
        segmentStart = SystemClock.elapsedRealtime()
        lastAccepted = null
        lastFixLoc = null
        anchor = null
        stillSince = 0L
        pauseAnchor = null
        resumeHits = 0
        ticks = 0
        autoPauseMs = Settings.autoPause(this) * 1000L
        baro = ElevationTracker(0.3, 1.5)
        gpsElev = ElevationTracker(0.15, 4.0)
        baroSamples = 0
        sm.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let {
            sm.registerListener(pressureListener, it, SensorManager.SENSOR_DELAY_NORMAL)
        }

        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIF_ID, n)
        }

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "simpletrack:gps").apply { acquire() }

        try {
            if (!lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                Toast.makeText(this, "Ative o GPS do celular", Toast.LENGTH_LONG).show()
            }
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, this, Looper.getMainLooper())
        } catch (e: SecurityException) {
            stop(); return
        }

        handler.removeCallbacks(ticker)
        handler.post(ticker)
        TrackerState.notifyChange()
    }

    private fun pause() {
        if (TrackerState.status != Status.RUNNING) return
        if (TrackerState.autoPaused) {
            // já estava parado: o tempo já foi fechado quando a pausa automática começou
            TrackerState.autoPaused = false
        } else {
            accumulated += SystemClock.elapsedRealtime() - segmentStart
        }
        TrackerState.elapsedMs = accumulated
        TrackerState.status = Status.PAUSED
        TrackerState.speedKmh = 0.0
        TrackerState.notifyChange()
        updateNotification()
    }

    private fun resume() {
        if (TrackerState.status != Status.PAUSED) return
        segmentStart = SystemClock.elapsedRealtime()
        lastAccepted = null
        anchor = null
        stillSince = 0L
        TrackerState.status = Status.RUNNING
        TrackerState.notifyChange()
        updateNotification()
    }

    private fun saveActivity() {
        val s = TrackerState
        if (s.status == Status.IDLE) return
        if (s.elapsedMs < 10_000 && s.distanceM < 20) return
        try {
            val kcal = Calories.estimate(
                s.mode, s.elapsedMs, s.distanceM, s.ascentM, s.descentM, Settings.profile(this)
            )
            ActivityStore.save(
                this,
                Record(
                    s.startedAt, s.mode, s.elapsedMs, s.distanceM, ArrayList(s.points),
                    s.maxSpeedKmh, s.ascentM, s.descentM, ArrayList(s.stops), kcal
                )
            )
            Toast.makeText(this, "Atividade salva", Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, "Não foi possível salvar a atividade", Toast.LENGTH_LONG).show()
        }
    }

    private fun stop() {
        val now = SystemClock.elapsedRealtime()
        if (TrackerState.status == Status.RUNNING) {
            if (TrackerState.autoPaused) {
                val pa = pauseAnchor
                val secs = ((now - pauseStartAt) / 1000).toInt()
                if (pa != null && secs > 0) {
                    TrackerState.stops.add(StopPoint(pa.latitude, pa.longitude, secs))
                }
                TrackerState.autoPaused = false
            } else {
                accumulated += now - segmentStart
            }
            TrackerState.elapsedMs = accumulated
        }
        saveActivity()
        if (TrackerState.status != Status.IDLE) {
            TrackerState.lastRoute = ArrayList(TrackerState.points)
            TrackerState.lastStops = ArrayList(TrackerState.stops)
        }
        handler.removeCallbacks(ticker)
        try { lm.removeUpdates(this) } catch (_: SecurityException) {}
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        sm.unregisterListener(pressureListener)
        TrackerState.reset()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ---------------- localização ----------------

    override fun onLocationChanged(loc: Location) {
        val prevFix = lastFixLoc
        lastFixLoc = loc
        TrackerState.lastFix = loc
        if (TrackerState.status == Status.RUNNING) {
            handleRunning(loc, prevFix, SystemClock.elapsedRealtime())
        }
        TrackerState.notifyChange()
    }

    private fun handleRunning(loc: Location, prevFix: Location?, now: Long) {
        if (loc.hasAccuracy() && loc.accuracy > 25f) return

        val spd: Double = when {
            loc.hasSpeed() -> loc.speed.toDouble()
            prevFix != null && loc.time > prevFix.time ->
                prevFix.distanceTo(loc) / ((loc.time - prevFix.time) / 1000.0)
            else -> 0.0
        }

        if (TrackerState.autoPaused) {
            handleAutoPaused(loc, spd, now)
            return
        }

        val kmh = if (spd < 0.3) 0.0 else spd * 3.6
        TrackerState.speedKmh = kmh
        if (kmh < 100 && kmh > TrackerState.maxSpeedKmh) TrackerState.maxSpeedKmh = kmh
        lastSpeedAt = now

        val vertOk = !loc.hasVerticalAccuracy() || loc.verticalAccuracyMeters <= 20f
        if (loc.hasAltitude() && vertOk) {
            gpsElev.add(loc.altitude)
            publishElevation()
        }

        val a = anchor
        if (a == null) {
            anchor = loc
        } else {
            val dA = a.distanceTo(loc)
            val still = spd < STILL_SPEED && dA < STILL_RADIUS
            if (still) {
                if (stillSince == 0L) {
                    stillSince = now
                } else if (autoPauseMs > 0 && now - stillSince >= autoPauseMs) {
                    enterAutoPause()
                }
                return // parado: não soma distância (evita "tremido" do GPS)
            }
            stillSince = 0L
            anchor = loc
        }
        addDistance(loc)
    }

    private fun addDistance(loc: Location) {
        val prev = lastAccepted
        if (prev == null) {
            TrackerState.points.add(GeoPoint(loc.latitude, loc.longitude))
            lastAccepted = loc
        } else {
            val d = prev.distanceTo(loc)
            if (d >= 4f) {
                TrackerState.distanceM += d
                TrackerState.points.add(GeoPoint(loc.latitude, loc.longitude))
                lastAccepted = loc
            }
        }
    }

    private fun enterAutoPause() {
        // o tempo parado não conta: fecha o tempo em movimento no instante em que parou
        accumulated += (stillSince - segmentStart).coerceAtLeast(0L)
        TrackerState.elapsedMs = accumulated
        pauseStartAt = stillSince
        pauseAnchor = anchor
        resumeHits = 0
        TrackerState.autoPaused = true
        TrackerState.speedKmh = 0.0
        updateNotification()
    }

    private fun handleAutoPaused(loc: Location, spd: Double, now: Long) {
        val pa = pauseAnchor
        if (pa == null) { discardAutoPause(); return }
        val d = pa.distanceTo(loc)

        if (d >= GLITCH_JUMP) {
            // Salto grande de uma vez = bug de GPS: ignora essa pausa e segue como movimento normal
            discardAutoPause()
            addDistance(loc)
            anchor = loc
            stillSince = 0L
            return
        }

        if (spd >= RESUME_SPEED || d >= RESUME_DIST) resumeHits++ else resumeHits = 0
        if (resumeHits >= 2) {
            val secs = ((now - pauseStartAt) / 1000).toInt()
            TrackerState.stops.add(StopPoint(pa.latitude, pa.longitude, secs))
            TrackerState.autoPaused = false
            segmentStart = now
            lastAccepted = loc
            anchor = loc
            stillSince = 0L
            updateNotification()
        }
    }

    private fun discardAutoPause() {
        TrackerState.autoPaused = false
        segmentStart = pauseStartAt // o tempo parado volta a contar como movimento
        stillSince = 0L
        updateNotification()
    }

    // Necessários em Androids antigos (API < 30)
    @Deprecated("Deprecated in Java")
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val state = when {
            TrackerState.status == Status.PAUSED -> " (pausado)"
            TrackerState.autoPaused -> " (parado)"
            else -> ""
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("${TrackerState.mode.label}$state")
            .setContentText("${TrackerState.timeText()}  •  ${TrackerState.distanceText()} km")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification() {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIF_ID, buildNotification())
    }

    override fun onDestroy() {
        sm.unregisterListener(pressureListener)
        handler.removeCallbacks(ticker)
        try { lm.removeUpdates(this) } catch (_: SecurityException) {}
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
