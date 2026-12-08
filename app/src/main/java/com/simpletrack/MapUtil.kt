package com.simpletrack

import android.content.Context
import androidx.core.content.ContextCompat
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

object MapUtil {
    /** Pontinho cinza no lugar onde você ficou parado. Toque nele para ver o tempo. */
    fun stopMarker(ctx: Context, map: MapView, s: StopPoint): Marker {
        val m = Marker(map)
        m.position = GeoPoint(s.lat, s.lon)
        m.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        val d = try { ContextCompat.getDrawable(ctx, R.drawable.stop_dot) } catch (_: Exception) { null }
        if (d != null) m.icon = d
        m.title = "Parou aqui: ${Fmt.dur(s.seconds)}"
        return m
    }
}
