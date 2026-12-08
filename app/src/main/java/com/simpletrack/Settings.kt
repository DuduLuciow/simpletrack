package com.simpletrack

import android.content.Context

data class Profile(val male: Boolean, val age: Int, val weightKg: Double, val heightCm: Int)

object Settings {
    private fun p(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun countdown(c: Context): Int = p(c).getInt("countdown", 3)
    fun autoPause(c: Context): Int = p(c).getInt("autopause", 3)

    fun profile(c: Context): Profile {
        val s = p(c)
        return Profile(
            s.getBoolean("male", true),
            s.getInt("age", 30),
            s.getFloat("weight", 70f).toDouble(),
            s.getInt("height", 170)
        )
    }

    fun save(c: Context, countdown: Int, autoPause: Int, prof: Profile) {
        p(c).edit()
            .putInt("countdown", countdown)
            .putInt("autopause", autoPause)
            .putBoolean("male", prof.male)
            .putInt("age", prof.age)
            .putFloat("weight", prof.weightKg.toFloat())
            .putInt("height", prof.heightCm)
            .apply()
    }

    /** Atividades anteriores a esta data não entram como referência de nota. */
    fun refSince(c: Context, mode: Mode): Long = p(c).getLong("ref_${mode.name}", 0L)
    fun resetRef(c: Context, mode: Mode) {
        p(c).edit().putLong("ref_${mode.name}", System.currentTimeMillis()).apply()
    }
}
