package com.simpletrack

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.button.MaterialButtonToggleGroup
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

class MainActivity : AppCompatActivity() {

    private lateinit var drawer: DrawerLayout
    private lateinit var map: MapView
    private lateinit var modeGroup: MaterialButtonToggleGroup
    private lateinit var btnWalk: Button
    private lateinit var btnBike: Button
    private lateinit var btnPlay: Button
    private lateinit var btnStop: Button
    private lateinit var tvTime: TextView
    private lateinit var tvDist: TextView
    private lateinit var tvSpeed: TextView
    private lateinit var tvStatus: TextView
    private lateinit var countdownOverlay: View
    private lateinit var tvCountdown: TextView
    private lateinit var polyline: Polyline
    private lateinit var marker: Marker

    private val stopMarkers = ArrayList<Marker>()
    private var shownStopCount = -1
    private var lastPointCount = -1
    private var centered = false
    private var pendingStart = false
    private var following = true
    private var prevStatus = Status.IDLE
    private var lastFollowed: Location? = null
    private var iconMode: Mode? = null

    // contagem regressiva
    private var counting = false
    private val cdHandler = Handler(Looper.getMainLooper())
    private var cdRunnable: Runnable? = null

    /** Mantém a bolinha atualizada mesmo antes de iniciar a atividade. */
    private val locListener = object : LocationListener {
        override fun onLocationChanged(loc: Location) {
            TrackerState.lastFix = loc
            render()
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            startLocationUpdates()
            if (pendingStart) beginCountdown()
        }
        pendingStart = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fmt.initMap(this)

        setContentView(R.layout.activity_main)
        drawer = findViewById(R.id.drawer)
        map = findViewById(R.id.map)
        modeGroup = findViewById(R.id.modeGroup)
        btnWalk = findViewById(R.id.btnWalk)
        btnBike = findViewById(R.id.btnBike)
        btnPlay = findViewById(R.id.btnPlay)
        btnStop = findViewById(R.id.btnStop)
        tvTime = findViewById(R.id.tvTime)
        tvDist = findViewById(R.id.tvDist)
        tvSpeed = findViewById(R.id.tvSpeed)
        tvStatus = findViewById(R.id.tvStatus)
        countdownOverlay = findViewById(R.id.countdownOverlay)
        tvCountdown = findViewById(R.id.tvCountdown)

        findViewById<View>(R.id.fabCenter).setOnClickListener { recenter() }
        findViewById<Button>(R.id.btnMenu).setOnClickListener { drawer.openDrawer(GravityCompat.START) }
        findViewById<Button>(R.id.menuHistory).setOnClickListener {
            drawer.closeDrawers()
            startActivity(Intent(this, HistoryActivity::class.java))
        }
        findViewById<Button>(R.id.menuProgress).setOnClickListener {
            drawer.closeDrawers()
            startActivity(Intent(this, ProgressActivity::class.java))
        }
        findViewById<Button>(R.id.menuSettings).setOnClickListener {
            drawer.closeDrawers()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        countdownOverlay.setOnClickListener { cancelCountdown() }

        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        // Se eu arrastar o mapa, ele para de me seguir até eu tocar no botão de centralizar
        map.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_MOVE) following = false
            false
        }
        map.controller.setZoom(17.0)
        map.controller.setCenter(GeoPoint(-23.55, -46.63))

        polyline = Polyline().apply {
            outlinePaint.color = Color.parseColor("#E8590C")
            outlinePaint.strokeWidth = 12f
        }
        marker = Marker(map).apply {
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            setInfoWindow(null)
            isEnabled = false
        }
        map.overlays.add(polyline)
        map.overlays.add(marker)
        updateMarkerIcon()

        modeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked && TrackerState.status == Status.IDLE) {
                TrackerState.mode = if (checkedId == R.id.btnBike) Mode.BIKE else Mode.WALK
                updateMarkerIcon()
                map.invalidate()
            }
        }

        btnPlay.setOnClickListener {
            when {
                counting -> cancelCountdown()
                TrackerState.status == Status.IDLE -> {
                    if (hasFineLocation()) beginCountdown()
                    else { pendingStart = true; permLauncher.launch(permissionList()) }
                }
                TrackerState.status == Status.RUNNING -> sendAction(TrackingService.ACTION_PAUSE)
                else -> sendAction(TrackingService.ACTION_RESUME)
            }
        }

        btnStop.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Finalizar atividade?")
                .setMessage(summaryText())
                .setPositiveButton("Finalizar") { _, _ -> sendAction(TrackingService.ACTION_STOP) }
                .setNegativeButton("Continuar", null)
                .show()
        }

        // Pede a permissão logo ao abrir, para a bolinha aparecer antes de iniciar
        if (!hasFineLocation()) permLauncher.launch(permissionList())
    }

    // ---------------- contagem regressiva ----------------

    private fun beginCountdown() {
        val secs = Settings.countdown(this)
        if (secs <= 0) { startTracking(); return }
        counting = true
        countdownOverlay.visibility = View.VISIBLE
        var left = secs
        val r = object : Runnable {
            override fun run() {
                if (!counting) return
                if (left <= 0) {
                    counting = false
                    countdownOverlay.visibility = View.GONE
                    startTracking()
                    render()
                    return
                }
                tvCountdown.text = left.toString()
                left--
                cdHandler.postDelayed(this, 1000)
            }
        }
        cdRunnable = r
        cdHandler.post(r)
        render()
    }

    private fun cancelCountdown() {
        counting = false
        cdRunnable?.let { cdHandler.removeCallbacks(it) }
        cdRunnable = null
        countdownOverlay.visibility = View.GONE
        render()
    }

    // ---------------- resumo ao finalizar ----------------

    private fun summaryText(): String {
        val s = TrackerState
        val stopped = s.stops.sumOf { it.seconds }
        val sb = StringBuilder()
        sb.append(s.mode.label).append("\n")
        sb.append("Tempo em movimento: ${Fmt.time(s.elapsedMs)}\n")
        if (stopped > 0) {
            sb.append("Tempo parado: ${Fmt.dur(stopped)}\n")
            sb.append("Tempo total: ${Fmt.time(s.elapsedMs + stopped * 1000L)}\n")
        }
        sb.append("Distância: ${s.distanceText()} km\n")
        sb.append("Pace: ${s.paceText()} min/km\n")
        sb.append("Vel. média: ${Fmt.avgSpeed(s.elapsedMs, s.distanceM)} km/h")
        if (s.mode == Mode.BIKE) sb.append("\nVel. máxima: ${Fmt.speed(s.maxSpeedKmh)} km/h")
        sb.append("\nSubiu: ${Fmt.climb(s.ascentM)}")
        sb.append("\nDesceu: ${Fmt.climb(s.descentM)}")
        val kcal = Calories.estimate(s.mode, s.elapsedMs, s.distanceM, s.ascentM, s.descentM, Settings.profile(this))
        sb.append("\nCalorias: ${Fmt.kcal(kcal)}")
        val rec = Record(s.startedAt, s.mode, s.elapsedMs, s.distanceM, emptyList(), s.maxSpeedKmh, s.ascentM, s.descentM)
        sb.append("\n").append(Scoring.describe(this, rec))
        return sb.toString()
    }

    // ---------------- permissões / localização ----------------

    private fun permissionList(): Array<String> {
        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        return perms.toTypedArray()
    }

    private fun hasFineLocation() = ContextCompat.checkSelfPermission(
        this, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    private fun startTracking() {
        val i = Intent(this, TrackingService::class.java)
            .setAction(TrackingService.ACTION_START)
            .putExtra(TrackingService.EXTRA_MODE, TrackerState.mode.name)
        ContextCompat.startForegroundService(this, i)
    }

    private fun sendAction(action: String) {
        startService(Intent(this, TrackingService::class.java).setAction(action))
    }

    private fun startLocationUpdates() {
        if (!hasFineLocation()) return
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            val last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (last != null && TrackerState.lastFix == null) TrackerState.lastFix = last
        } catch (_: SecurityException) {}
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                lm.requestLocationUpdates(p, 2000L, 0f, locListener, mainLooper)
            } catch (_: Exception) {}
        }
    }

    private fun stopLocationUpdates() {
        val lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try { lm.removeUpdates(locListener) } catch (_: Exception) {}
    }

    // ---------------- mapa ----------------

    /** Bolinha vira boneco (caminhada) ou bicicleta, conforme o modo escolhido. */
    private fun updateMarkerIcon() {
        val mode = TrackerState.mode
        if (iconMode == mode) return
        val res = if (mode == Mode.BIKE) R.drawable.marker_bike else R.drawable.marker_walk
        val d = try { ContextCompat.getDrawable(this, res) } catch (_: Exception) { null }
            ?: ContextCompat.getDrawable(this, R.drawable.location_dot) ?: return
        marker.icon = d
        iconMode = mode
    }

    private fun recenter() {
        following = true
        val fix = TrackerState.lastFix ?: return
        map.controller.animateTo(GeoPoint(fix.latitude, fix.longitude))
        if (map.zoomLevelDouble < 16.0) map.controller.setZoom(17.0)
    }

    private fun render() {
        val s = TrackerState
        updateMarkerIcon()
        tvTime.text = s.timeText()
        tvDist.text = s.distanceText()
        tvSpeed.text = Fmt.speed(if (s.status == Status.RUNNING && !s.autoPaused) s.speedKmh else 0.0)

        btnPlay.text = when {
            counting -> "Cancelar"
            s.status == Status.IDLE -> "Iniciar"
            s.status == Status.RUNNING -> "Pausar"
            else -> "Continuar"
        }
        btnStop.visibility = if (s.status == Status.IDLE) View.GONE else View.VISIBLE
        val idle = s.status == Status.IDLE
        btnWalk.isEnabled = idle && !counting
        btnBike.isEnabled = idle && !counting
        modeGroup.check(if (s.mode == Mode.WALK) R.id.btnWalk else R.id.btnBike)

        when {
            s.status == Status.PAUSED -> {
                tvStatus.text = "⏸ Pausado"
                tvStatus.visibility = View.VISIBLE
            }
            s.status == Status.RUNNING && s.autoPaused -> {
                tvStatus.text = "⏸ Parado — pausa automática"
                tvStatus.visibility = View.VISIBLE
            }
            else -> tvStatus.visibility = View.GONE
        }

        // Ao finalizar: mantém o trajeto no mapa e enquadra tudo na tela
        if (s.status != prevStatus) {
            lastPointCount = -1
            shownStopCount = -1
            if (s.status == Status.RUNNING && prevStatus == Status.IDLE) following = true
            if (idle && s.lastRoute.size >= 2) {
                val route = ArrayList(s.lastRoute)
                map.post { map.zoomToBoundingBox(BoundingBox.fromGeoPoints(route), true, 150) }
            }
            prevStatus = s.status
        }

        val route = if (idle) s.lastRoute else s.points
        if (route.size != lastPointCount) {
            polyline.setPoints(ArrayList(route))
            lastPointCount = route.size
        }

        // Pontinhos de "parou aqui"
        val stops = if (idle) s.lastStops else s.stops
        if (stops.size != shownStopCount) {
            stopMarkers.forEach { map.overlays.remove(it) }
            stopMarkers.clear()
            stops.forEach { st ->
                val m = MapUtil.stopMarker(this, map, st)
                map.overlays.add(1, m)
                stopMarkers.add(m)
            }
            shownStopCount = stops.size
        }

        // Bolinha / ícone na minha posição
        val fix = s.lastFix
        if (fix != null) {
            val here = GeoPoint(fix.latitude, fix.longitude)
            marker.position = here
            marker.isEnabled = true
            if (fix !== lastFollowed) {
                lastFollowed = fix
                if (!centered || (following && s.status == Status.RUNNING)) {
                    map.controller.animateTo(here)
                    centered = true
                }
            }
        }
        map.invalidate()
    }

    override fun onResume() {
        super.onResume()
        map.onResume()
        TrackerState.listener = { render() }
        startLocationUpdates()
        render()
    }

    override fun onPause() {
        if (counting) cancelCountdown()
        TrackerState.listener = null
        stopLocationUpdates()
        map.onPause()
        super.onPause()
    }
}
