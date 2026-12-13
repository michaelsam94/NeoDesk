package com.neodesk.feature.knowledge.domain

import com.neodesk.core.domain.model.ExtractedDocument
import com.neodesk.core.domain.model.ExtractedPage
import com.neodesk.core.domain.model.LexicalHit
import com.neodesk.core.domain.model.ScoredId
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sqrt

class IndexTest {
    @Test
    fun chunkerRespectsOverlapAndHeadings() {
        val page = buildString {
            append("# Travel\n")
            repeat(400) { append("policy ") }
            append("\n# Expenses\n")
            repeat(200) { append("receipt ") }
        }
        var next = 0
        val chunks = ChunkDocumentUseCase(targetTokens = 80, overlapTokens = 10).chunk(
            documentId = "d1",
            document = ExtractedDocument("Travel", listOf(ExtractedPage(1, page))),
        ) { "c${next++}" }
        assertTrue(chunks.size > 2)
        assertTrue(chunks.any { it.text.contains("Travel") })
        assertTrue(chunks.any { it.text.contains("Expenses") })
        assertTrue(chunks.all { it.tokenCount > 0 })
    }

    @Test
    fun topKMatchesNaiveSort() = runTest {
        val index = InMemoryVectorIndex()
        val query = floatArrayOf(1f, 0f, 0f)
        val vectors = listOf(
            "a" to floatArrayOf(1f, 0f, 0f),
            "b" to floatArrayOf(0f, 1f, 0f),
            "c" to floatArrayOf(0.8f, 0.2f, 0f),
            "d" to floatArrayOf(-1f, 0f, 0f),
        )
        vectors.forEach { (id, vector) -> index.upsert(id, vector) }
        val actual = index.search(query, 2).map { it.id }
        val naive = vectors.map { (id, vector) ->
            val nq = l2(query)
            val nv = l2(vector)
            id to (nq[0] * nv[0] + nq[1] * nv[1] + nq[2] * nv[2])
        }.sortedByDescending { it.second }.take(2).map { it.first }
        assertEquals(naive, actual)
    }

    @Test
    fun reciprocalRankFusionPromotesAgreement() {
        val fused = reciprocalRankFusion(
            vector = listOf(ScoredId("a", 0.9), ScoredId("b", 0.2)),
            lexical = listOf(LexicalHit("b", rank = 1, bm25 = 3.0), LexicalHit("c", rank = 2, bm25 = 1.0)),
        )
        assertEquals("b", fused.first().id)
    }

    private fun l2(vector: FloatArray): FloatArray {
        val norm = sqrt(vector.sumOf { (it * it).toDouble() }).toFloat()
        return FloatArray(vector.size) { vector[it] / norm }
    }
}
