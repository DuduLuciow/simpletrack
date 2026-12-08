package com.simpletrack

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryActivity : AppCompatActivity() {

    private lateinit var list: ListView
    private lateinit var empty: TextView
    private val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        list = findViewById(R.id.list)
        empty = findViewById(R.id.empty)
        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        val items = ActivityStore.list(this)
        val refs = mapOf(
            Mode.WALK to Scoring.reference(this, Mode.WALK),
            Mode.BIKE to Scoring.reference(this, Mode.BIKE)
        )
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        list.adapter = object : ArrayAdapter<Record>(this, android.R.layout.simple_list_item_2, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = convertView ?: layoutInflater.inflate(android.R.layout.simple_list_item_2, parent, false)
                val r = getItem(position)!!
                val t1 = v.findViewById<TextView>(android.R.id.text1)
                val t2 = v.findViewById<TextView>(android.R.id.text2)
                val ref = refs[r.mode]
                val nota = when {
                    ref == null -> ""
                    ref.id == r.id -> " • referência"
                    else -> Scoring.score(r, ref)?.let { " • nota ${Fmt.score(it)}" } ?: ""
                }
                t1.text = "${r.mode.label} • ${Fmt.km(r.distanceM)} km$nota"
                t1.textSize = 18f
                t2.text = "${dateFmt.format(Date(r.id))} • ${Fmt.time(r.durationMs)} • pace ${Fmt.pace(r.durationMs, r.distanceM)} • ${Fmt.avgSpeed(r.durationMs, r.distanceM)} km/h • ${Fmt.kcal(r.kcal)}"
                v.setPadding(48, 24, 48, 24)
                return v
            }
        }
        list.setOnItemClickListener { _, _, pos, _ ->
            startActivity(Intent(this, DetailActivity::class.java).putExtra("id", items[pos].id))
        }
    }
}
