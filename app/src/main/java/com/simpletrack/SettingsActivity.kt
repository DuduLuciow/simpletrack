package com.simpletrack

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButtonToggleGroup

class SettingsActivity : AppCompatActivity() {

    private lateinit var cdGroup: MaterialButtonToggleGroup
    private lateinit var pauseGroup: MaterialButtonToggleGroup
    private lateinit var sexGroup: MaterialButtonToggleGroup
    private lateinit var etAge: EditText
    private lateinit var etWeight: EditText
    private lateinit var etHeight: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        cdGroup = findViewById(R.id.cdGroup)
        pauseGroup = findViewById(R.id.pauseGroup)
        sexGroup = findViewById(R.id.sexGroup)
        etAge = findViewById(R.id.etAge)
        etWeight = findViewById(R.id.etWeight)
        etHeight = findViewById(R.id.etHeight)

        cdGroup.check(
            when (Settings.countdown(this)) {
                0 -> R.id.btnC0
                5 -> R.id.btnC5
                10 -> R.id.btnC10
                else -> R.id.btnC3
            }
        )
        pauseGroup.check(
            when (Settings.autoPause(this)) {
                0 -> R.id.btnP0
                5 -> R.id.btnP5
                10 -> R.id.btnP10
                else -> R.id.btnP3
            }
        )
        val p = Settings.profile(this)
        sexGroup.check(if (p.male) R.id.btnMale else R.id.btnFemale)
        etAge.setText(p.age.toString())
        etWeight.setText(if (p.weightKg % 1.0 == 0.0) p.weightKg.toInt().toString() else p.weightKg.toString())
        etHeight.setText(p.heightCm.toString())

        findViewById<Button>(R.id.btnBack).setOnClickListener { save(); finish() }
        findViewById<Button>(R.id.btnSave).setOnClickListener {
            save()
            Toast.makeText(this, "Configurações salvas", Toast.LENGTH_SHORT).show()
            finish()
        }
        findViewById<Button>(R.id.btnRefWalk).setOnClickListener { confirmReset(Mode.WALK) }
        findViewById<Button>(R.id.btnRefBike).setOnClickListener { confirmReset(Mode.BIKE) }
    }

    private fun confirmReset(mode: Mode) {
        AlertDialog.Builder(this)
            .setTitle("Refazer referência de ${mode.label.lowercase()}?")
            .setMessage("A próxima atividade com pelo menos 500 m passa a ser a nova referência.")
            .setPositiveButton("Refazer") { _, _ ->
                Settings.resetRef(this, mode)
                Toast.makeText(this, "Referência reiniciada", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun save() {
        val countdown = when (cdGroup.checkedButtonId) {
            R.id.btnC0 -> 0
            R.id.btnC5 -> 5
            R.id.btnC10 -> 10
            else -> 3
        }
        val autoPause = when (pauseGroup.checkedButtonId) {
            R.id.btnP0 -> 0
            R.id.btnP5 -> 5
            R.id.btnP10 -> 10
            else -> 3
        }
        val old = Settings.profile(this)
        val age = etAge.text.toString().toIntOrNull()?.coerceIn(10, 100) ?: old.age
        val weight = etWeight.text.toString().replace(',', '.').toDoubleOrNull()?.coerceIn(30.0, 250.0) ?: old.weightKg
        val height = etHeight.text.toString().toIntOrNull()?.coerceIn(100, 230) ?: old.heightCm
        val male = sexGroup.checkedButtonId != R.id.btnFemale
        Settings.save(this, countdown, autoPause, Profile(male, age, weight, height))
    }

    override fun onPause() {
        save()
        super.onPause()
    }
}
