package com.pgdevhouse.silentsignal

/** Waveform timing alternates motor off / on in milliseconds. */
data class SignalPattern(val name: String, val description: String, val timings: List<Long>)

object VibrationPatterns {
    const val MIN_PULSE_PERCENT = 25
    const val MAX_PULSE_PERCENT = 300
    const val DEFAULT_PULSE_PERCENT = 100
    const val MIN_ALERT_SECONDS = 1
    const val MAX_ALERT_SECONDS = 300
    const val DEFAULT_ALERT_SECONDS = 300

    val all = listOf(
        SignalPattern("Pulse", "Two medium vibrations, then a pause", listOf(0L, 500L, 250L, 500L, 850L)),
        SignalPattern("Short bursts", "Three short vibrations", listOf(0L, 180L, 140L, 180L, 140L, 180L, 750L)),
        SignalPattern("Long buzz", "One long vibration with a pause", listOf(0L, 1300L, 350L)),
        SignalPattern("Double tap", "Two quick taps", listOf(0L, 100L, 100L, 100L, 800L)),
        SignalPattern("Triple tap", "Three crisp taps", listOf(0L, 100L, 110L, 100L, 110L, 100L, 750L)),
        SignalPattern("Heartbeat", "A short beat followed by a longer beat", listOf(0L, 130L, 100L, 260L, 690L)),
        SignalPattern("Rapid pulses", "Five fast pulses", listOf(0L, 85L, 75L, 85L, 75L, 85L, 75L, 85L, 75L, 85L, 500L)),
        SignalPattern("Wave", "Buzzes that grow longer, then shorten", listOf(0L, 120L, 120L, 300L, 120L, 650L, 120L, 300L, 120L, 120L, 650L)),
        SignalPattern("SOS", "Three short, three long, three short", listOf(0L, 150L, 150L, 150L, 150L, 150L, 450L, 450L, 150L, 450L, 150L, 450L, 450L, 150L, 150L, 150L, 150L, 150L, 1000L)),
        SignalPattern("Continuous", "Steady vibration for the alert duration", listOf(0L, 1800L))
    )

    fun timingsFor(name: String): LongArray =
        (all.firstOrNull { it.name == name } ?: all.first()).timings.toLongArray()

    /** Adjust only motor-on durations; keep silence between taps unchanged. */
    fun scaledTimings(name: String, pulsePercent: Int): LongArray {
        val percent = pulsePercent.coerceIn(MIN_PULSE_PERCENT, MAX_PULSE_PERCENT)
        val base = timingsFor(name)
        // Continuous mode is one uninterrupted buzz; it has no individual pulse to scale.
        if (name == "Continuous") return base
        return LongArray(base.size) { i ->
            if (i % 2 == 1 && base[i] > 0L)
                ((base[i] * percent + 50L) / 100L).coerceAtLeast(1L)
            else base[i]
        }
    }

    /**
     * Produce a finite alternating off/on waveform, repeating the pattern only
     * until the configured wall duration is exhausted. Consecutive segments
     * of the same state are merged (including a continuous buzz).
     */
    fun boundedTimings(name: String, pulsePercent: Int, durationMs: Long): LongArray {
        val cycle = scaledTimings(name, pulsePercent)
        var left = durationMs.coerceIn(1L, MAX_ALERT_SECONDS * 1000L)
        val result = mutableListOf(0L)
        var motorOn = false
        while (left > 0) {
            for ((index, step) in cycle.withIndex()) {
                if (step <= 0L) continue
                val amount = minOf(step, left)
                val on = index % 2 == 1
                if (on == motorOn) {
                    result[result.lastIndex] = result.last() + amount
                } else {
                    result.add(amount)
                    motorOn = on
                }
                left -= amount
                if (left == 0L) break
            }
        }
        return result.toLongArray()
    }

    fun validName(name: String): String =
        all.firstOrNull { it.name == name }?.name ?: all.first().name
}
