package com.example.dsatracker.ui.navigation

/**
 * Pure-Kotlin UTF-8 hex codec for safely passing arbitrary phase, topic, and subtopic
 * strings (which may contain '/', ':', '&', spaces, or punctuation) in Navigation routes.
 */
object RouteArgCodec {

    private val hexChars = "0123456789abcdef".toCharArray()

    fun encode(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val unsigned = byte.toInt() and 0xFF
            out.append(hexChars[unsigned ushr 4])
            out.append(hexChars[unsigned and 0x0F])
        }
        return out.toString()
    }

    fun decode(encoded: String): String {
        if (encoded.isEmpty() || encoded.length % 2 != 0) return ""
        val bytes = ByteArray(encoded.length / 2)
        for (index in bytes.indices) {
            val high = Character.digit(encoded[index * 2], 16)
            val low = Character.digit(encoded[index * 2 + 1], 16)
            if (high == -1 || low == -1) return ""
            bytes[index] = ((high shl 4) or low).toByte()
        }
        return String(bytes, Charsets.UTF_8)
    }
}
