package com.simpletrack

import android.content.Context
import org.osmdroid.config.Configuration
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

object Fmt {
    fun time(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.US, "%02d:%02d", m, sec)
    }

    fun km(meters: Double): String =
        String.format(Locale.forLanguageTag("pt-BR"), "%.2f", meters / 1000.0)

    fun pace(ms: Long, meters: Double): String {
        if (meters < 20) return "--:--"
        val secPerKm = ((ms / 1000.0) / (meters / 1000.0)).roundToInt()
        if (secPerKm >= 3600) return "--:--"
        return String.format(Locale.US, "%d:%02d", secPerKm / 60, secPerKm % 60)
    }

    fun speed(kmh: Double): String =
        String.format(Locale.forLanguageTag("pt-BR"), "%.1f", kmh)

    fun avgSpeed(ms: Long, meters: Double): String {
        if (ms <= 0) return speed(0.0)
        return speed((meters / 1000.0) / (ms / 3600000.0))
    }

    /** Ex.: "10 m ≈ 3,3 andares (56 degraus)". Andar = 3 m, degrau = 18 cm. */
    fun climb(meters: Double): String {
        if (meters < 1) return "0 m"
        val floors = meters / 3.0
        val steps = (meters / 0.18).roundToInt()
        val f = if (floors >= 10) floors.roundToInt().toString()
        else String.format(Locale.forLanguageTag("pt-BR"), "%.1f", floors)
        val word = if (f == "1,0") "andar" else "andares"
        return "${meters.roundToInt()} m ≈ $f $word ($steps degraus)"
    }

    fun dur(seconds: Int): String {
        if (seconds < 60) return "$seconds s"
        val m = seconds / 60
        val s = seconds % 60
        return if (s == 0) "$m min" else "$m min $s s"
    }

    fun kcal(k: Double): String = if (k < 0) "—" else "${k.roundToInt()} kcal"

    fun score(v: Double): String =
        String.format(Locale.forLanguageTag("pt-BR"), "%.1f", v)

    fun initMap(ctx: Context) {
        val cfg = Configuration.getInstance()
        cfg.load(ctx, ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        cfg.userAgentValue = ctx.packageName
        cfg.osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
        cfg.osmdroidTileCache = File(ctx.cacheDir, "osmdroid/tiles")
    }
}
