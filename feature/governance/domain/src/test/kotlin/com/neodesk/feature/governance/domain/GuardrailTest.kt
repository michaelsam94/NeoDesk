package com.neodesk.feature.governance.domain

import com.neodesk.core.domain.error.BlockReason
import com.neodesk.core.domain.model.GuardrailResult
import com.neodesk.core.domain.model.PiiKind
import com.neodesk.core.domain.model.PiiPolicy
import com.neodesk.core.domain.model.PiiSpan
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GuardrailTest {
    private val policy = PiiPolicy(
        level = "standard",
        nationalIdFormats = setOf("EGYPT", "KSA", "UAE", "ES_DNI"),
        internalDomains = listOf("corp.example"),
        maskInternalHosts = true,
        allowUnmask = true,
    )
    private val scan = ScanPromptUseCase()

    @Test
    fun luhnAcceptsKnownCardAndRejectsNearMiss() {
        assertTrue(luhn("4242424242424242"))
        assertFalse(luhn("4242424242424243"))
    }

    @Test
    fun ibanMod97AcceptsAndRejects() {
        assertTrue(ibanMod97("GB82 WEST 1234 5698 7654 32"))
        assertFalse(ibanMod97("GB82 WEST 1234 5698 7654 33"))
    }

    @Test
    fun masksEmailPhoneCardAndSecret() = runTest {
        val text = "Mail ada@corp.example about card 4242424242424242 and key sk-live-abcDEF123456 and phone +1 415 555 2671"
        val result = scan.scan(text, policy) as GuardrailResult.Masked
        assertTrue(result.maskedText.contains("‹EMAIL_1›"))
        assertTrue(result.maskedText.contains("‹CARD_1›"))
        assertTrue(result.maskedText.contains("‹SECRET_1›"))
        assertTrue(result.maskedText.contains("‹PHONE_1›"))
        assertFalse(result.maskedText.contains("ada@corp.example"))
        assertFalse(result.maskedText.contains("4242424242424242"))
        assertEquals(text, scan.unmask(result.maskedText, result.manifest))
        assertFalse(scan.manifestHash(result.manifest).contains("ada@"))
    }

    @Test
    fun blocksPrivateKeys() = runTest {
        val result = scan.scan("-----BEGIN RSA PRIVATE KEY-----\nabc", policy)
        assertTrue(result is GuardrailResult.Block)
        assertEquals(BlockReason.PRIVATE_KEY, (result as GuardrailResult.Block).reasons.single())
    }

    @Test
    fun nationalIdsAndHosts() = runTest {
        val text = "EG 29501011234567 KSA 1234567890 UAE 784-1990-1234567-1 ES 12345678Z host vpn.corp.example ip 10.1.2.3"
        val result = scan.scan(text, policy) as GuardrailResult.Masked
        assertTrue(result.manifest.entries.any { it.kind == PiiKind.NATID })
        assertTrue(result.manifest.entries.any { it.kind == PiiKind.HOST })
        assertFalse(result.maskedText.contains("10.1.2.3"))
        assertEquals(text, scan.unmask(result.maskedText, result.manifest))
    }

    @Test
    fun lowEntropyIsNotASecret() {
        val spans = SecretDetector().detect("abcdefghijklmnopqrstuvwxyz", policy)
        assertTrue(spans.isEmpty())
    }

    @Test
    fun overlapKeepsHigherConfidence() {
        val resolved = resolveOverlaps(
            listOf(
                PiiSpan(0, 5, PiiKind.PHONE, "12345", 0.4),
                PiiSpan(0, 5, PiiKind.CARD, "12345", 0.9),
            ),
        )
        assertEquals(PiiKind.CARD, resolved.single().kind)
    }

    @Test
    fun spanishDniChecksum() {
        assertTrue(spanishDni("12345678Z"))
        assertFalse(spanishDni("12345678A"))
    }
}
