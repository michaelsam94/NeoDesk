package com.neodesk.feature.governance.domain

import com.neodesk.core.domain.gateway.PiiDetector
import com.neodesk.core.domain.model.PiiKind
import com.neodesk.core.domain.model.PiiPolicy
import com.neodesk.core.domain.model.PiiSpan
import kotlin.math.ln

internal fun spans(text: String, regex: Regex, kind: PiiKind, confidence: Double, accept: (String) -> Boolean = { true }): List<PiiSpan> {
    return regex.findAll(text).mapNotNull { match ->
        val value = match.value
        if (!accept(value)) return@mapNotNull null
        PiiSpan(match.range.first, match.range.last + 1, kind, value, confidence)
    }.toList()
}

class EmailDetector : PiiDetector {
    override val name: String = "email"
    private val regex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

    override fun detect(text: String, policy: PiiPolicy): List<PiiSpan> =
        spans(text, regex, PiiKind.EMAIL, 0.98)
}

class PhoneDetector : PiiDetector {
    override val name: String = "phone"
    private val regex = Regex("(?<!\\d)(?:\\+\\d{1,3}[\\s-]?)?(?:\\(?\\d{2,4}\\)?[\\s-]?)?\\d{3,4}[\\s-]?\\d{3,4}(?!\\d)")

    override fun detect(text: String, policy: PiiPolicy): List<PiiSpan> =
        spans(text, regex, PiiKind.PHONE, 0.72) { raw ->
            val digits = raw.count { it.isDigit() }
            digits in 8..15 && digits < 13 || raw.any { !it.isDigit() }
        }
}

class CardDetector : PiiDetector {
    override val name: String = "card"
    private val regex = Regex("(?<!\\d)(?:\\d[ -]?){13,19}(?!\\d)")

    override fun detect(text: String, policy: PiiPolicy): List<PiiSpan> =
        spans(text, regex, PiiKind.CARD, 0.97) { raw ->
            val digits = raw.filter { it.isDigit() }
            digits.length in 13..19 && luhn(digits)
        }
}

class IbanDetector : PiiDetector {
    override val name: String = "iban"
    private val regex = Regex("\\b[A-Z]{2}\\d{2}(?:\\s?[A-Z0-9]){11,30}\\b")

    override fun detect(text: String, policy: PiiPolicy): List<PiiSpan> =
        spans(text, regex, PiiKind.IBAN, 0.96) { ibanMod97(it) }
}

class NationalIdDetector : PiiDetector {
    override val name: String = "national-id"

    override fun detect(text: String, policy: PiiPolicy): List<PiiSpan> {
        val enabled = policy.nationalIdFormats.ifEmpty {
            setOf("EGYPT", "KSA", "UAE", "ES_DNI")
        }
        val found = mutableListOf<PiiSpan>()
        if ("EGYPT" in enabled) {
            found += spans(text, Regex("(?<!\\d)[23]\\d{13}(?!\\d)"), PiiKind.NATID, 0.9)
        }
        if ("KSA" in enabled) {
            found += spans(text, Regex("(?<!\\d)[12]\\d{9}(?!\\d)"), PiiKind.NATID, 0.74)
        }
        if ("UAE" in enabled) {
            found += spans(text, Regex("\\b784[-\\s]?\\d{4}[-\\s]?\\d{7}[-\\s]?\\d\\b"), PiiKind.NATID, 0.93)
        }
        if ("ES_DNI" in enabled) {
            found += spans(text, Regex("\\b\\d{8}[A-Z]\\b"), PiiKind.NATID, 0.92) { spanishDni(it) }
        }
        return found
    }
}

class SecretDetector : PiiDetector {
    override val name: String = "secret"
    private val prefixed = Regex("(?i)\\b(?:sk-|AKIA|ghp_|xox[bap]-|AIza)[A-Za-z0-9_\\-]{8,}\\b")
    private val jwt = Regex("\\beyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\b")
    private val opaque = Regex("(?<![A-Za-z0-9])[A-Za-z0-9+/=_\\-]{20,}(?![A-Za-z0-9])")

    override fun detect(text: String, policy: PiiPolicy): List<PiiSpan> {
        val prefixedSpans = spans(text, prefixed, PiiKind.SECRET, 0.99)
        val jwtSpans = spans(text, jwt, PiiKind.SECRET, 0.99)
        val entropySpans = spans(text, opaque, PiiKind.SECRET, 0.8) { token ->
            shannonEntropy(token) >= 4.0 && token.any { it.isDigit() } && token.any { it.isLetter() }
        }
        return prefixedSpans + jwtSpans + entropySpans
    }
}

class PrivateKeyDetector : PiiDetector {
    override val name: String = "private-key"
    private val regex = Regex("-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----")

    override fun detect(text: String, policy: PiiPolicy): List<PiiSpan> =
        spans(text, regex, PiiKind.SECRET, 1.0)
}

class InternalHostDetector : PiiDetector {
    override val name: String = "host"
    private val ipv4 = Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")

    override fun detect(text: String, policy: PiiPolicy): List<PiiSpan> {
        if (!policy.maskInternalHosts && policy.internalDomains.isEmpty()) return emptyList()
        val hosts = mutableListOf<PiiSpan>()
        if (policy.maskInternalHosts) {
            hosts += spans(text, ipv4, PiiKind.HOST, 0.85) { rfc1918(it) }
        }
        policy.internalDomains.forEach { domain ->
            val escaped = Regex.escape(domain.trim().removePrefix("."))
            if (escaped.isNotEmpty()) {
                hosts += spans(text, Regex("(?i)\\b[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.$escaped\\b"), PiiKind.HOST, 0.88)
            }
        }
        return hosts
    }
}

fun luhn(digits: String): Boolean {
    if (digits.isEmpty() || digits.any { !it.isDigit() }) return false
    var sum = 0
    var alternate = false
    for (index in digits.indices.reversed()) {
        var n = digits[index] - '0'
        if (alternate) {
            n *= 2
            if (n > 9) n -= 9
        }
        sum += n
        alternate = !alternate
    }
    return sum % 10 == 0
}

fun ibanMod97(raw: String): Boolean {
    val compact = raw.replace(" ", "").uppercase()
    if (compact.length !in 15..34) return false
    if (!compact[0].isLetter() || !compact[1].isLetter() || !compact[2].isDigit() || !compact[3].isDigit()) {
        return false
    }
    val rearranged = compact.drop(4) + compact.take(4)
    var remainder = 0
    for (ch in rearranged) {
        val piece = when {
            ch.isDigit() -> ch.toString()
            ch.isLetter() -> (ch.code - 'A'.code + 10).toString()
            else -> return false
        }
        piece.forEach { digit ->
            remainder = (remainder * 10 + (digit - '0')) % 97
        }
    }
    return remainder == 1
}

fun spanishDni(value: String): Boolean {
    if (value.length != 9) return false
    val letters = "TRWAGMYFPDXBNJZSQVHLCKE"
    val number = value.take(8).toIntOrNull() ?: return false
    return value[8] == letters[number % 23]
}

fun shannonEntropy(value: String): Double {
    if (value.isEmpty()) return 0.0
    val freq = HashMap<Char, Int>()
    value.forEach { freq[it] = (freq[it] ?: 0) + 1 }
    val n = value.length.toDouble()
    var entropy = 0.0
    freq.values.forEach { count ->
        val p = count / n
        entropy -= p * (ln(p) / LN2)
    }
    return entropy
}

fun rfc1918(raw: String): Boolean {
    val parts = raw.split('.').mapNotNull { it.toIntOrNull() }
    if (parts.size != 4 || parts.any { it !in 0..255 }) return false
    val a = parts[0]
    val b = parts[1]
    return a == 10 ||
        (a == 192 && b == 168) ||
        (a == 172 && b in 16..31) ||
        a == 127
}

fun resolveOverlaps(spans: List<PiiSpan>): List<PiiSpan> {
    val ordered = spans.sortedWith(
        compareByDescending<PiiSpan> { it.confidence }
            .thenByDescending { it.end - it.start }
            .thenBy { it.start },
    )
    val kept = mutableListOf<PiiSpan>()
    ordered.forEach { span ->
        if (kept.none { it.overlaps(span) }) kept += span
    }
    return kept.sortedBy { it.start }
}

private const val LN2 = 0.6931471805599453
