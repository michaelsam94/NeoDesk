package com.neodesk.feature.governance.domain

import com.neodesk.core.domain.error.BlockReason
import com.neodesk.core.domain.gateway.PiiDetector
import com.neodesk.core.domain.gateway.PromptGuardrail
import com.neodesk.core.domain.model.GuardrailResult
import com.neodesk.core.domain.model.MaskEntry
import com.neodesk.core.domain.model.MaskingManifest
import com.neodesk.core.domain.model.PiiKind
import com.neodesk.core.domain.model.PiiPolicy
import com.neodesk.core.domain.model.PiiSpan
import com.neodesk.core.domain.util.sha256Hex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

class ScanPromptUseCase(
    private val detectors: List<PiiDetector> = defaultDetectors(),
) : PromptGuardrail {

    override suspend fun scan(text: String, policy: PiiPolicy): GuardrailResult = withContext(Dispatchers.Default) {
        val privateKey = detectors.filterIsInstance<PrivateKeyDetector>()
        if (privateKey.any { it.detect(text, policy).isNotEmpty() }) {
            return@withContext GuardrailResult.Block(listOf(BlockReason.PRIVATE_KEY))
        }
        val spans = coroutineScope {
            detectors.filter { it !is PrivateKeyDetector }
                .map { detector -> async { detector.detect(text, policy) } }
                .awaitAll()
                .flatten()
        }
        val resolved = resolveOverlaps(spans)
        if (resolved.isEmpty()) {
            GuardrailResult.Allow
        } else {
            val (masked, manifest) = maskText(text, resolved)
            GuardrailResult.Masked(masked, manifest)
        }
    }

    override fun unmask(text: String, manifest: MaskingManifest): String {
        var output = text
        manifest.entries.sortedByDescending { it.token.length }.forEach { entry ->
            output = output.replace(entry.token, entry.original)
        }
        return output
    }

    override fun manifestHash(manifest: MaskingManifest): String {
        val canonical = manifest.entries.joinToString("|") { "${it.token}:${it.kind.name}" }
        return sha256Hex(canonical)
    }

    fun maskOnly(text: String, policy: PiiPolicy): GuardrailResult {
        val spans = resolveOverlaps(detectors.filter { it !is PrivateKeyDetector }.flatMap { it.detect(text, policy) })
        if (spans.isEmpty()) return GuardrailResult.Allow
        val (masked, manifest) = maskText(text, spans)
        return GuardrailResult.Masked(masked, manifest)
    }

    companion object {
        fun defaultDetectors(): List<PiiDetector> = listOf(
            EmailDetector(),
            PhoneDetector(),
            CardDetector(),
            IbanDetector(),
            NationalIdDetector(),
            SecretDetector(),
            PrivateKeyDetector(),
            InternalHostDetector(),
        )
    }
}

fun maskText(text: String, spans: List<PiiSpan>): Pair<String, MaskingManifest> {
    val counters = mutableMapOf<PiiKind, Int>()
    val builder = StringBuilder(text.length)
    val entries = mutableListOf<MaskEntry>()
    var cursor = 0
    spans.sortedBy { it.start }.forEach { span ->
        if (span.start < cursor) return@forEach
        builder.append(text, cursor, span.start)
        val n = (counters[span.kind] ?: 0) + 1
        counters[span.kind] = n
        val token = "‹${span.kind.token}_$n›"
        builder.append(token)
        entries += MaskEntry(token, span.original, span.kind)
        cursor = span.end
    }
    if (cursor < text.length) builder.append(text, cursor, text.length)
    return builder.toString() to MaskingManifest(entries)
}

class ScanRetrievedContextUseCase(
    private val guardrail: PromptGuardrail,
) {
    suspend fun scan(text: String, policy: PiiPolicy): GuardrailResult = guardrail.scan(text, policy)
}
