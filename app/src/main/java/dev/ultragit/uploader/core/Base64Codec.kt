package dev.ultragit.uploader.core

/**
 * Plain base64 so the network and upload paths stay free of `android.util.Base64`, which is
 * unavailable to JVM tests and would hide bugs behind a stubbed return value.
 */
object Base64Codec {

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val REVERSE = IntArray(128) { -1 }.also { table ->
        ALPHABET.forEachIndexed { index, c -> table[c.code] = index }
    }

    fun encode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val out = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i + 2 < bytes.size) {
            val n = ((bytes[i].toInt() and 0xff) shl 16) or
                ((bytes[i + 1].toInt() and 0xff) shl 8) or
                (bytes[i + 2].toInt() and 0xff)
            out.append(ALPHABET[(n ushr 18) and 0x3f])
            out.append(ALPHABET[(n ushr 12) and 0x3f])
            out.append(ALPHABET[(n ushr 6) and 0x3f])
            out.append(ALPHABET[n and 0x3f])
            i += 3
        }
        when (bytes.size - i) {
            1 -> {
                val n = (bytes[i].toInt() and 0xff) shl 16
                out.append(ALPHABET[(n ushr 18) and 0x3f])
                out.append(ALPHABET[(n ushr 12) and 0x3f])
                out.append("==")
            }
            2 -> {
                val n = ((bytes[i].toInt() and 0xff) shl 16) or ((bytes[i + 1].toInt() and 0xff) shl 8)
                out.append(ALPHABET[(n ushr 18) and 0x3f])
                out.append(ALPHABET[(n ushr 12) and 0x3f])
                out.append(ALPHABET[(n ushr 6) and 0x3f])
                out.append('=')
            }
        }
        return out.toString()
    }

    fun decode(text: String): ByteArray {
        val clean = text.filter { it != '\n' && it != '\r' && it != ' ' && it != '\t' }
        if (clean.isEmpty()) return ByteArray(0)
        val out = ByteArray(clean.length / 4 * 3 + 2)
        var written = 0
        var buffer = 0
        var bits = 0
        for (c in clean) {
            if (c == '=') break
            val value = if (c.code < 128) REVERSE[c.code] else -1
            if (value < 0) continue
            buffer = (buffer shl 6) or value
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[written++] = ((buffer ushr bits) and 0xff).toByte()
            }
        }
        return out.copyOf(written)
    }
}
