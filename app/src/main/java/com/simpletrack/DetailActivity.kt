package com.simpletrack

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Polyline
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DetailActivity : AppCompatActivity() {

    private lateinit var map: MapView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fmt.initMap(this)
        setContentView(R.layout.activity_detail)

        val id = intent.getLongExtra("id", -1L)
        val r = ActivityStore.get(this, id)
        if (r == null) { finish(); return }

        val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR"))
        findViewById<TextView>(R.id.tvTitle).text = "${r.mode.label} • ${fmt.format(Date(r.id))}"
        findViewById<TextView>(R.id.tvTime).text = Fmt.time(r.durationMs)
        findViewById<TextView>(R.id.tvDist).text = Fmt.km(r.distanceM)
        findViewById<TextView>(R.id.tvPace).text = Fmt.pace(r.durationMs, r.distanceM)
        findViewById<TextView>(R.id.tvAvg).text = Fmt.avgSpeed(r.durationMs, r.distanceM)

        val tvMax = findViewById<TextView>(R.id.tvMax)
        if (r.mode == Mode.BIKE) {
            tvMax.text = "Velocidade máxima: ${Fmt.speed(r.maxSpeedKmh)} km/h"
        } else {
            tvMax.visibility = View.GONE
        }
        findViewById<TextView>(R.id.tvUp).text = "▲ Subiu ${Fmt.climb(r.ascentM)}"
        findViewById<TextView>(R.id.tvDown).text = "▼ Desceu ${Fmt.climb(r.descentM)}"
        findViewById<TextView>(R.id.tvKcal).text = "Calorias: ${Fmt.kcal(r.kcal)}"

        val tvStops = findViewById<TextView>(R.id.tvStops)
        if (r.stops.isNotEmpty()) {
            val stopped = r.stops.sumOf { it.seconds }
            val total = Fmt.time(r.durationMs + stopped * 1000L)
            tvStops.text = "Parado: ${Fmt.dur(stopped)} em ${r.stops.size} parada(s) • Tempo total: $total"
        } else {
            tvStops.visibility = View.GONE
        }
        findViewById<TextView>(R.id.tvScore).text = Scoring.describe(this, r)

        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnShare).setOnClickListener { share(r) }

        map = findViewById(R.id.map)
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        if (r.points.isNotEmpty()) {
            val line = Polyline().apply {
                outlinePaint.color = Color.parseColor("#E8590C")
                outlinePaint.strokeWidth = 12f
                setPoints(ArrayList(r.points))
            }
            map.overlays.add(line)
            r.stops.forEach { map.overlays.add(MapUtil.stopMarker(this, map, it)) }
            map.post {
                if (r.points.size >= 2) {
                    map.zoomToBoundingBox(BoundingBox.fromGeoPoints(r.points), false, 120)
                } else {
                    map.controller.setZoom(17.0)
                    map.controller.setCenter(r.points[0])
                }
            }
        }

        findViewById<Button>(R.id.btnDelete).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Excluir atividade?")
                .setMessage("Isso não pode ser desfeito.")
                .setPositiveButton("Excluir") { _, _ ->
                    ActivityStore.delete(this, id)
                    finish()
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    /** Tira uma "foto" do mapa + números e abre o menu de compartilhar (WhatsApp etc.). */
    private fun share(r: Record) {
        try {
            val area = findViewById<View>(R.id.captureArea)
            val bmp = Bitmap.createBitmap(area.width, area.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            area.draw(canvas)

            val dir = File(cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "simpletrack_${r.id}.jpg")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }

            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Compartilhar atividade"))
        } catch (e: Exception) {
            Toast.makeText(this, "Não foi possível gerar a imagem", Toast.LENGTH_LONG).show()
        }
    }

    override fun onResume() { super.onResume(); map.onResume() }
    override fun onPause() { map.onPause(); super.onPause() }
}
