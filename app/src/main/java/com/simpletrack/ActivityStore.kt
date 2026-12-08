package com.simpletrack

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.io.File

data class Record(
    val id: Long,
    val mode: Mode,
    val durationMs: Long,          // tempo em movimento
    val distanceM: Double,
    val points: List<GeoPoint>,
    val maxSpeedKmh: Double = 0.0,
    val ascentM: Double = 0.0,
    val descentM: Double = 0.0,
    val stops: List<StopPoint> = emptyList(),
    val kcal: Double = -1.0        // -1 = desconhecido (atividades antigas)
)

/** Salva cada atividade como um arquivo JSON dentro do app. */
object ActivityStore {
    private fun dir(ctx: Context) = File(ctx.filesDir, "activities").apply { mkdirs() }
    private fun file(ctx: Context, id: Long) = File(dir(ctx), "$id.json")

    fun save(ctx: Context, r: Record) {
        val pts = JSONArray()
        r.points.forEach { pts.put(JSONArray().put(it.latitude).put(it.longitude)) }
        val st = JSONArray()
        r.stops.forEach {
            st.put(JSONObject().put("lat", it.lat).put("lon", it.lon).put("sec", it.seconds))
        }
        val o = JSONObject()
            .put("id", r.id)
            .put("mode", r.mode.name)
            .put("durationMs", r.durationMs)
            .put("distanceM", r.distanceM)
            .put("maxSpeedKmh", r.maxSpeedKmh)
            .put("ascentM", r.ascentM)
            .put("descentM", r.descentM)
            .put("kcal", r.kcal)
            .put("stops", st)
            .put("points", pts)
        file(ctx, r.id).writeText(o.toString())
    }

    private fun parse(f: File): Record? = try {
        val o = JSONObject(f.readText())
        val arr = o.getJSONArray("points")
        val pts = (0 until arr.length()).map {
            val p = arr.getJSONArray(it)
            GeoPoint(p.getDouble(0), p.getDouble(1))
        }
        val stArr = o.optJSONArray("stops")
        val stops = if (stArr == null) emptyList() else (0 until stArr.length()).map {
            val s = stArr.getJSONObject(it)
            StopPoint(s.getDouble("lat"), s.getDouble("lon"), s.getInt("sec"))
        }
        Record(
            o.getLong("id"),
            if (o.getString("mode") == Mode.BIKE.name) Mode.BIKE else Mode.WALK,
            o.getLong("durationMs"),
            o.getDouble("distanceM"),
            pts,
            o.optDouble("maxSpeedKmh", 0.0),
            o.optDouble("ascentM", 0.0),
            o.optDouble("descentM", 0.0),
            stops,
            o.optDouble("kcal", -1.0)
        )
    } catch (_: Exception) { null }

    fun list(ctx: Context): List<Record> =
        (dir(ctx).listFiles() ?: emptyArray()).mapNotNull { parse(it) }.sortedByDescending { it.id }

    fun get(ctx: Context, id: Long): Record? =
        file(ctx, id).takeIf { it.exists() }?.let { parse(it) }

    fun delete(ctx: Context, id: Long) { file(ctx, id).delete() }
}
