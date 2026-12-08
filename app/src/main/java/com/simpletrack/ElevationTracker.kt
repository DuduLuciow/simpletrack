package com.simpletrack

/**
 * Soma subida e descida de forma estável: suaviza as leituras e só conta
 * quando a variação passa de um limite (evita contar o "tremido" do sensor).
 */
class ElevationTracker(private val alpha: Double, private val threshold: Double) {
    var gain = 0.0
        private set
    var loss = 0.0
        private set
    private var smooth: Double? = null
    private var ref: Double? = null

    fun add(altitude: Double) {
        val s = smooth
        val f = if (s == null) altitude else s + alpha * (altitude - s)
        smooth = f
        val r = ref
        if (r == null) { ref = f; return }
        val d = f - r
        if (d >= threshold) { gain += d; ref = f }
        else if (d <= -threshold) { loss += -d; ref = f }
    }
}
