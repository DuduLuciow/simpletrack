package com.simpletrack

import android.location.Location
import org.osmdroid.util.GeoPoint

enum class Mode(val label: String) { WALK("Caminhada"), BIKE("Bicicleta") }
enum class Status { IDLE, RUNNING, PAUSED }

data class StopPoint(val lat: Double, val lon: Double, val seconds: Int)

/** Estado compartilhado entre o serviço (que grava) e a tela (que mostra). */
object TrackerState {
    var status = Status.IDLE
    var autoPaused = false
    var mode = Mode.WALK
    var distanceM = 0.0
    var elapsedMs = 0L
    var startedAt = 0L
    var speedKmh = 0.0
    var maxSpeedKmh = 0.0
    var ascentM = 0.0
    var descentM = 0.0
    val points = ArrayList<GeoPoint>()
    val stops = ArrayList<StopPoint>()
    /** Trajeto e paradas da última atividade finalizada (ficam no mapa até começar outra). */
    var lastRoute: List<GeoPoint> = emptyList()
    var lastStops: List<StopPoint> = emptyList()
    var lastFix: Location? = null
    var listener: (() -> Unit)? = null

    fun notifyChange() { listener?.invoke() }

    fun reset() {
        status = Status.IDLE
        autoPaused = false
        distanceM = 0.0
        elapsedMs = 0L
        speedKmh = 0.0
        maxSpeedKmh = 0.0
        ascentM = 0.0
        descentM = 0.0
        points.clear()
        stops.clear()
        notifyChange()
    }

    fun timeText() = Fmt.time(elapsedMs)
    fun distanceText() = Fmt.km(distanceM)
    fun paceText() = Fmt.pace(elapsedMs, distanceM)
}
