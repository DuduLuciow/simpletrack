package com.simpletrack

import kotlin.math.max

/**
 * Estimativa de calorias (kcal):
 *  - Gasto base: taxa metabólica (Mifflin-St Jeor: sexo, idade, peso, altura).
 *  - Caminhada: equação ACSM (velocidade + inclinação). Acima de 8 km/h usa a de corrida.
 *  - Bicicleta: MET pela velocidade média + trabalho extra de subida.
 *  - Subida conta inteira; descida conta só 10%.
 * É uma aproximação, não um valor exato.
 */
object Calories {
    fun bmrPerDay(p: Profile): Double =
        10.0 * p.weightKg + 6.25 * p.heightCm - 5.0 * p.age + (if (p.male) 5.0 else -161.0)

    private val bikePts = listOf(
        10.0 to 3.5, 16.0 to 5.5, 19.2 to 6.8, 22.5 to 8.0,
        25.7 to 10.0, 30.6 to 12.0, 37.0 to 15.8
    )

    private fun bikeMet(v: Double): Double {
        if (v <= bikePts.first().first) return bikePts.first().second
        if (v >= bikePts.last().first) return bikePts.last().second
        for (i in 1 until bikePts.size) {
            val (x1, y1) = bikePts[i]
            val (x0, y0) = bikePts[i - 1]
            if (v <= x1) return y0 + (y1 - y0) * (v - x0) / (x1 - x0)
        }
        return bikePts.last().second
    }

    fun estimate(
        mode: Mode, movingMs: Long, distanceM: Double,
        ascentM: Double, descentM: Double, p: Profile
    ): Double {
        if (movingMs <= 0) return 0.0
        val hours = movingMs / 3_600_000.0
        val eff = ascentM + 0.1 * descentM
        var extra = 0.0
        val met: Double
        if (mode == Mode.WALK) {
            val v = distanceM / (movingMs / 60_000.0) // metros por minuto
            val grade = if (distanceM > 0) (eff / distanceM).coerceAtMost(0.3) else 0.0
            val vo2 = if (v < 134.0) 0.1 * v + 1.8 * v * grade + 3.5
            else 0.2 * v + 0.9 * v * grade + 3.5
            met = vo2 / 3.5
        } else {
            val kmh = (distanceM / 1000.0) / hours
            met = bikeMet(kmh)
            extra = p.weightKg * eff * 0.00938
        }
        val bmrHour = bmrPerDay(p) / 24.0
        return max(0.0, (bmrHour + (met - 1.0) * p.weightKg) * hours + extra)
    }
}
