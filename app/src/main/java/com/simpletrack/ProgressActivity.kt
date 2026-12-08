package com.simpletrack

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButtonToggleGroup
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class ProgressActivity : AppCompatActivity() {

    private lateinit var content: LinearLayout
    private lateinit var group: MaterialButtonToggleGroup
    private var filter: Mode? = null
    private val pt = Locale.forLanguageTag("pt-BR")

    private class Agg {
        var km = 0.0
        var ms = 0L
        var up = 0.0
        var kcal = 0.0
        var n = 0
        val scores = ArrayList<Double>()
        fun avgScore(): Double? = if (scores.isEmpty()) null else scores.sum() / scores.size
    }

    private val green = Color.parseColor("#2E7D32")
    private val red = Color.parseColor("#C62828")
    private val gray = Color.parseColor("#777777")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_progress)
        content = findViewById(R.id.content)
        group = findViewById(R.id.filterGroup)
        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }
        group.check(R.id.btnAll)
        group.addOnButtonCheckedListener { _, id, checked ->
            if (checked) {
                filter = when (id) {
                    R.id.btnWalkF -> Mode.WALK
                    R.id.btnBikeF -> Mode.BIKE
                    else -> null
                }
                refresh()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun startOfDay(offsetDays: Int): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        c.add(Calendar.DAY_OF_YEAR, offsetDays)
        return c.timeInMillis
    }

    /** Semana de segunda a domingo. offsetWeeks = 0 (esta), -1 (passada)... */
    private fun startOfWeek(offsetWeeks: Int): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, 0)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        val dow = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // segunda = 0 ... domingo = 6
        c.add(Calendar.DAY_OF_YEAR, -dow + 7 * offsetWeeks)
        return c.timeInMillis
    }

    private fun refresh() {
        content.removeAllViews()
        val all = ActivityStore.list(this)
        val recs = all.filter { filter == null || it.mode == filter }
        val refs = mapOf(
            Mode.WALK to Scoring.reference(this, Mode.WALK),
            Mode.BIKE to Scoring.reference(this, Mode.BIKE)
        )

        fun agg(from: Long, to: Long): Agg {
            val a = Agg()
            for (r in recs) {
                if (r.id < from || r.id >= to) continue
                a.n++
                a.km += r.distanceM / 1000.0
                a.ms += r.durationMs
                a.up += r.ascentM
                if (r.kcal > 0) a.kcal += r.kcal
                Scoring.score(r, refs[r.mode])?.let { a.scores.add(it) }
            }
            return a
        }

        val today = agg(startOfDay(0), startOfDay(1))
        val yesterday = agg(startOfDay(-1), startOfDay(0))
        val thisWeek = agg(startOfWeek(0), startOfWeek(1))
        val lastWeek = agg(startOfWeek(-1), startOfWeek(0))

        section("Hoje vs ontem", today, yesterday, "Ontem")
        section("Esta semana vs semana passada", thisWeek, lastWeek, "Semana passada")

        // Gráfico dos últimos 7 dias
        val values = ArrayList<Double>()
        val labels = ArrayList<String>()
        val dayFmt = SimpleDateFormat("EEE", pt)
        for (i in 6 downTo 0) {
            values.add(agg(startOfDay(-i), startOfDay(-i + 1)).km)
            labels.add(dayFmt.format(Date(startOfDay(-i))).replace(".", "").take(3))
        }
        content.addView(title("Distância nos últimos 7 dias (km)", 28))
        val chart = BarChartView(this)
        chart.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180))
        chart.setData(values, labels)
        content.addView(chart)
    }

    private fun title(text: String, top: Int): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 18f
        t.setTextColor(Color.parseColor("#111111"))
        t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(top)
        lp.bottomMargin = dp(6)
        t.layoutParams = lp
        return t
    }

    private fun cell(text: String, weight: Float, bold: Boolean, color: Int, end: Boolean): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = 15f
        t.setTextColor(color)
        if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
        if (end) t.gravity = Gravity.END
        t.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        return t
    }

    private fun row(label: String, value: String, diff: String, diffColor: Int) {
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.setPadding(0, dp(6), 0, dp(6))
        r.addView(cell(label, 1.2f, false, Color.parseColor("#555555"), false))
        r.addView(cell(value, 1.2f, true, Color.parseColor("#111111"), false))
        r.addView(cell(diff, 1.6f, true, diffColor, true))
        content.addView(r)
    }

    private fun diff(now: Double, before: Double, fmt: (Double) -> String): Pair<String, Int> {
        if (now == 0.0 && before == 0.0) return "—" to gray
        val d = now - before
        if (abs(d) < 1e-9) return "= igual" to gray
        return if (d > 0) "▲ +${fmt(d)}" to green else "▼ −${fmt(-d)}" to red
    }

    private fun section(name: String, a: Agg, b: Agg, beforeLabel: String) {
        content.addView(title(name, 20))
        if (a.n == 0 && b.n == 0) {
            val t = TextView(this)
            t.text = "Sem atividades nesse período."
            t.setTextColor(gray)
            content.addView(t)
            return
        }
        val kmF = { v: Double -> String.format(pt, "%.2f km", v) }
        val timeF = { v: Double -> Fmt.time(v.toLong()) }
        val upF = { v: Double -> String.format(pt, "%.0f m", v) }
        val kcalF = { v: Double -> String.format(pt, "%.0f kcal", v) }

        val h = LinearLayout(this)
        h.orientation = LinearLayout.HORIZONTAL
        h.addView(cell("", 1.2f, false, gray, false))
        h.addView(cell("Agora", 1.2f, false, gray, false))
        h.addView(cell("vs $beforeLabel", 1.6f, false, gray, true))
        content.addView(h)

        var d = diff(a.km, b.km, kmF)
        row("Distância", kmF(a.km), d.first, d.second)
        d = diff(a.ms.toDouble(), b.ms.toDouble(), timeF)
        row("Tempo", Fmt.time(a.ms), d.first, d.second)
        d = diff(a.up, b.up, upF)
        row("Subida", upF(a.up), d.first, d.second)
        d = diff(a.kcal, b.kcal, kcalF)
        row("Calorias", kcalF(a.kcal), d.first, d.second)

        val sa = a.avgScore()
        val sb = b.avgScore()
        if (sa != null || sb != null) {
            val nowTxt = if (sa != null) Fmt.score(sa) else "—"
            val dd = if (sa != null && sb != null) diff(sa, sb) { Fmt.score(it) } else ("—" to gray)
            row("Nota média", nowTxt, dd.first, dd.second)
        }
    }
}
