package com.neodesk.core.domain.util

import java.security.MessageDigest

fun sha256Hex(bytes: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
    val out = CharArray(digest.size * 2)
    val alphabet = "0123456789abcdef"
    digest.forEachIndexed { index, byte ->
        val v = byte.toInt() and 0xff
        out[index * 2] = alphabet[v ushr 4]
        out[index * 2 + 1] = alphabet[v and 0x0f]
    }
    return String(out)
}

fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

fun canonicalJson(fields: Map<String, String>): String {
    val keys = fields.keys.sorted()
    return buildString {
        append('{')
        keys.forEachIndexed { index, key ->
            if (index > 0) append(',')
            append('"')
            append(escapeJson(key))
            append('"')
            append(':')
            append('"')
            append(escapeJson(fields.getValue(key)))
            append('"')
        }
        append('}')
    }
}

fun escapeJson(value: String): String = buildString(value.length) {
    value.forEach { ch ->
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(ch)
        }
    }
}

fun estimateTokens(text: String): Int {
    if (text.isEmpty()) return 0
    var tokens = 0
    var inWord = false
    text.forEach { ch ->
        val wordChar = ch.isLetterOrDigit()
        if (wordChar && !inWord) {
            tokens += 1
            inWord = true
        } else if (!wordChar) {
            inWord = false
            if (!ch.isWhitespace()) tokens += 1
        }
    }
    return tokens.coerceAtLeast(1)
}
