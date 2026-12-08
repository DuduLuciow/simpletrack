package com.simpletrack

import android.content.Context
import kotlin.math.pow

/**
 * Nota de 0 a 10 comparando com a sua atividade de referência (a primeira de
 * cada tipo com pelo menos 500 m). Nota 5 = igual à referência.
 *
 * Para comparar justo, cada atividade vira um "tempo equivalente" num percurso
 * padrão (fórmula de Riegel): manter o mesmo pace por mais distância vale mais.
 * A subida entra somando distância extra (1 m de subida ≈ 8 m de chão plano).
 */
object Scoring {
    private const val MIN_DIST = 500.0
    private const val MIN_TIME_MS = 60_000L

    fun qualifies(r: Record) = r.distanceM >= MIN_DIST && r.durationMs >= MIN_TIME_MS

    fun reference(ctx: Context, mode: Mode): Record? {
        val since = Settings.refSince(ctx, mode)
        return ActivityStore.list(ctx)
            .filter { it.mode == mode && it.id >= since && qualifies(it) }
            .minByOrNull { it.id }
    }

    private fun equivalentTime(r: Record): Double {
        val std = if (r.mode == Mode.WALK) 5000.0 else 20000.0
        val eff = r.distanceM + 8.0 * r.ascentM
        return (r.durationMs / 1000.0) * (std / eff).pow(1.06)
    }

    fun score(r: Record, ref: Record?): Double? {
        if (ref == null || r.id <= ref.id) return null
        if (r.distanceM < 100 || r.durationMs <= 0) return null
        val ratio = equivalentTime(ref) / equivalentTime(r)
        return (5.0 * ratio.pow(2.5)).coerceIn(0.0, 10.0)
    }

    fun describe(ctx: Context, r: Record): String {
        val ref = reference(ctx, r.mode)
        if (ref == null) {
            return if (qualifies(r)) "Nota: esta será sua atividade de referência"
            else "Nota: faça pelo menos 500 m para definir sua referência"
        }
        if (ref.id == r.id) return "Atividade de referência"
        val sc = score(r, ref) ?: return "Nota: —"
        return "Nota: ${Fmt.score(sc)} / 10"
    }
}
