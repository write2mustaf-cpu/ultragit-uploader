package dev.ultragit.uploader.core

import java.util.Locale

object Formatting {
    private val units = arrayOf("B", "KiB", "MiB", "GiB", "TiB", "PiB")

    fun bytes(value: Long, locale: Locale = Locale.US): String {
        if (value < 0) return "—"
        var v = value.toDouble()
        var i = 0
        while (v >= 1024.0 && i < units.lastIndex) {
            v /= 1024.0
            i++
        }
        return if (i == 0) {
            String.format(locale, "%.0f %s", v, units[i])
        } else {
            String.format(locale, "%.2f %s", v, units[i])
        }
    }

    /**
     * "1.05 / 10.00 GiB" — the unit is printed once when both sides share it, which is what keeps
     * the progress line inside a narrow card. Falls back to both units when they differ.
     */
    fun range(done: Long, total: Long, locale: Locale = Locale.US): String {
        val a = bytes(done, locale)
        val b = bytes(total, locale)
        val unitA = a.substringAfterLast(' ')
        val unitB = b.substringAfterLast(' ')
        return if (unitA == unitB) "${a.substringBeforeLast(' ')} / $b" else "$a / $b"
    }

    fun speed(bytesPerSecond: Double, locale: Locale = Locale.US): String =
        bytes(bytesPerSecond.toLong(), locale) + "/s"

    /**
     * Numbers with Latin units ("0 B/s", "4.2 GiB / 10 GiB") are reordered by the bidi algorithm
     * inside an Arabic sentence, turning "0 B/s" into "B/s 0". Isolating them keeps the reading
     * order intact without changing the text itself.
     */
    fun ltr(value: String): String = "\u2066$value\u2069"

    fun eta(remainingBytes: Long, bytesPerSecond: Double): String {
        if (bytesPerSecond <= 1.0) return "—"
        val seconds = (remainingBytes / bytesPerSecond).toLong().coerceAtLeast(0)
        return duration(seconds)
    }

    fun duration(totalSeconds: Long): String {
        val s = totalSeconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return when {
            h > 0 -> String.format(Locale.US, "%dh %02dm", h, m)
            m > 0 -> String.format(Locale.US, "%dm %02ds", m, sec)
            else -> String.format(Locale.US, "%ds", sec)
        }
    }

    fun percent(done: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((done.toDouble() / total.toDouble()) * 100.0).toInt().coerceIn(0, 100)
    }
}
