package com.neodesk.feature.knowledge.domain

import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.gateway.ChunkStore
import com.neodesk.core.domain.gateway.EmbeddingEngine
import com.neodesk.core.domain.gateway.KnowledgeSearch
import com.neodesk.core.domain.gateway.VectorIndex
import com.neodesk.core.domain.model.ChunkRecord
import com.neodesk.core.domain.model.ExtractedDocument
import com.neodesk.core.domain.model.RetrievedChunk
import com.neodesk.core.domain.model.ScoredId
import com.neodesk.core.domain.util.estimateTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.PriorityQueue
import kotlin.math.sqrt

class ChunkDocumentUseCase(
    private val targetTokens: Int = 512,
    private val overlapTokens: Int = 64,
) {
    fun chunk(documentId: String, document: ExtractedDocument, ids: () -> String): List<ChunkRecord> {
        val sections = splitSections(document)
        val chunks = mutableListOf<ChunkRecord>()
        var ordinal = 0
        sections.forEach { section ->
            val windows = window(section.text, targetTokens, overlapTokens)
            windows.forEach { windowText ->
                chunks += ChunkRecord(
                    id = ids(),
                    documentId = documentId,
                    ordinal = ordinal++,
                    page = section.page,
                    text = windowText.trim(),
                    tokenCount = estimateTokens(windowText),
                )
            }
        }
        return chunks.filter { it.text.isNotBlank() }
    }

    private fun splitSections(document: ExtractedDocument): List<Section> {
        val sections = mutableListOf<Section>()
        document.pages.forEach { page ->
            val headingParts = page.text.split(Regex("(?m)(?=^#{1,3} )"))
            headingParts.forEach { part ->
                if (part.isNotBlank()) sections += Section(page.page, part.trim())
            }
        }
        return sections
    }

    private fun window(text: String, target: Int, overlap: Int): List<String> {
        val units = tokenize(text)
        if (units.isEmpty()) return emptyList()
        if (units.size <= target) return listOf(units.joinToString(""))
        val windows = mutableListOf<String>()
        var start = 0
        while (start < units.size) {
            val end = (start + target).coerceAtMost(units.size)
            windows += units.subList(start, end).joinToString("")
            if (end == units.size) break
            start = (end - overlap).coerceAtLeast(start + 1)
        }
        return windows
    }

    private fun tokenize(text: String): List<String> {
        val units = mutableListOf<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) {
                units += current.toString()
                current.clear()
            }
        }
        text.forEach { ch ->
            if (ch.isWhitespace()) {
                flush()
                units += ch.toString()
            } else {
                current.append(ch)
            }
        }
        flush()
        return units
    }

    private data class Section(val page: Int, val text: String)
}

class InMemoryVectorIndex : VectorIndex {
    private val lock = Any()
    private val ids = ArrayList<String>()
    private var matrix = FloatArray(0)
    private var dim = 0
    private var quantized = false

    override suspend fun upsert(id: String, vector: FloatArray) = withContext(Dispatchers.Default) {
        val normalized = l2(vector)
        synchronized(lock) {
            if (dim == 0) dim = normalized.size
            require(normalized.size == dim) { "Embedding dimension mismatch" }
            val index = ids.indexOf(id)
            if (index >= 0) {
                normalized.copyInto(matrix, index * dim)
            } else {
                ids += id
                matrix = matrix + normalized
            }
            quantized = ids.size > QUANTIZE_THRESHOLD
        }
    }

    override suspend fun remove(id: String) = withContext(Dispatchers.Default) {
        synchronized(lock) {
            val index = ids.indexOf(id)
            if (index < 0 || dim == 0) return@synchronized
            ids.removeAt(index)
            val next = FloatArray(ids.size * dim)
            if (index > 0) matrix.copyInto(next, 0, 0, index * dim)
            if (index < ids.size) {
                matrix.copyInto(next, index * dim, (index + 1) * dim, matrix.size)
            }
            matrix = next
            quantized = ids.size > QUANTIZE_THRESHOLD
        }
    }

    override suspend fun search(query: FloatArray, k: Int): List<ScoredId> = withContext(Dispatchers.Default) {
        if (k <= 0) return@withContext emptyList()
        val q = l2(query)
        val snapshotIds: List<String>
        val snapshot: FloatArray
        val dimension: Int
        val useQuantized: Boolean
        synchronized(lock) {
            snapshotIds = ids.toList()
            snapshot = matrix.copyOf()
            dimension = dim
            useQuantized = quantized
        }
        if (snapshotIds.isEmpty() || dimension == 0 || q.size != dimension) return@withContext emptyList()
        val heap = PriorityQueue<ScoredId>(compareBy { it.score })
        if (useQuantized) {
            val q8 = quantize(q)
            for (row in snapshotIds.indices) {
                val score = dotInt8(q8, quantizeRow(snapshot, row, dimension)) / SCALE
                offer(heap, ScoredId(snapshotIds[row], score), k)
            }
        } else {
            for (row in snapshotIds.indices) {
                var score = 0.0
                val offset = row * dimension
                for (col in 0 until dimension) score += q[col] * snapshot[offset + col]
                offer(heap, ScoredId(snapshotIds[row], score), k)
            }
        }
        heap.sortedByDescending { it.score }
    }

    override suspend fun size(): Int = synchronized(lock) { ids.size }

    override suspend fun vectorOf(id: String): FloatArray? = synchronized(lock) {
        val index = ids.indexOf(id)
        if (index < 0 || dim == 0) null else matrix.copyOfRange(index * dim, (index + 1) * dim)
    }

    override suspend fun clear() {
        synchronized(lock) {
            ids.clear()
            matrix = FloatArray(0)
            dim = 0
            quantized = false
        }
    }

    private fun offer(heap: PriorityQueue<ScoredId>, item: ScoredId, k: Int) {
        if (heap.size < k) {
            heap.add(item)
        } else if (item.score > heap.peek().score) {
            heap.poll()
            heap.add(item)
        }
    }

    companion object {
        const val QUANTIZE_THRESHOLD = 20_000
        private const val SCALE = 127.0

        fun l2(vector: FloatArray): FloatArray {
            var sum = 0.0
            vector.forEach { sum += it * it }
            val norm = sqrt(sum).toFloat()
            if (norm == 0f) return vector.copyOf()
            return FloatArray(vector.size) { vector[it] / norm }
        }

        private fun quantize(vector: FloatArray): ByteArray = ByteArray(vector.size) { index ->
            (vector[index] * 127f).toInt().coerceIn(-127, 127).toByte()
        }

        private fun quantizeRow(matrix: FloatArray, row: Int, dim: Int): ByteArray {
            val offset = row * dim
            return ByteArray(dim) { col ->
                (matrix[offset + col] * 127f).toInt().coerceIn(-127, 127).toByte()
            }
        }

        private fun dotInt8(a: ByteArray, b: ByteArray): Double {
            var sum = 0
            for (i in a.indices) sum += a[i].toInt() * b[i].toInt()
            return sum.toDouble()
        }
    }
}

class SearchKnowledgeUseCase(
    private val embedder: EmbeddingEngine,
    private val index: VectorIndex,
    private val chunks: ChunkStore,
) : KnowledgeSearch {
    override suspend fun search(query: String, collectionIds: Set<String>?): Outcome<List<RetrievedChunk>> =
        withContext(Dispatchers.Default) {
            val lexical = chunks.lexicalSearch(query, LEXICAL_K, collectionIds)
            val vectorHits = if (embedder.isReady()) {
                when (val embedded = embedder.embed(listOf(query))) {
                    is Outcome.Success -> index.search(embedded.value.first(), VECTOR_K)
                    is Outcome.Failure -> emptyList()
                }
            } else {
                emptyList()
            }
            val fused = reciprocalRankFusion(vectorHits, lexical)
            val diversified = mmr(fused, index)
            val top = diversified.take(FINAL_K)
            val byId = chunks.chunksByIds(top.map { it.id }).associateBy { it.chunk.id }
            Outcome.Success(top.mapNotNull { byId[it.id] })
        }

    companion object {
        const val VECTOR_K = 24
        const val LEXICAL_K = 24
        const val FINAL_K = 6
        const val RRF_K = 60.0
        const val MMR_LAMBDA = 0.7
    }
}

fun reciprocalRankFusion(vector: List<ScoredId>, lexical: List<com.neodesk.core.domain.model.LexicalHit>): List<ScoredId> {
    val scores = linkedMapOf<String, Double>()
    vector.forEachIndexed { rank, hit ->
        scores[hit.id] = (scores[hit.id] ?: 0.0) + 1.0 / (SearchKnowledgeUseCase.RRF_K + rank + 1)
    }
    lexical.forEach { hit ->
        val rank = hit.rank
        scores[hit.chunkId] = (scores[hit.chunkId] ?: 0.0) + 1.0 / (SearchKnowledgeUseCase.RRF_K + rank)
    }
    return scores.entries.sortedByDescending { it.value }.map { ScoredId(it.key, it.value) }
}

suspend fun mmr(candidates: List<ScoredId>, index: VectorIndex, lambda: Double = SearchKnowledgeUseCase.MMR_LAMBDA): List<ScoredId> {
    if (candidates.size <= 1) return candidates
    val vectors = candidates.associate { it.id to index.vectorOf(it.id) }
    val selected = mutableListOf<ScoredId>()
    val pool = candidates.toMutableList()
    while (pool.isNotEmpty() && selected.size < SearchKnowledgeUseCase.FINAL_K) {
        val next = pool.maxBy { candidate ->
            val relevance = candidate.score
            val redundancy = selected.maxOfOrNull { chosen ->
                cosine(vectors[candidate.id], vectors[chosen.id])
            } ?: 0.0
            lambda * relevance - (1 - lambda) * redundancy
        }
        selected += next
        pool.remove(next)
    }
    return selected
}

private fun cosine(a: FloatArray?, b: FloatArray?): Double {
    if (a == null || b == null || a.size != b.size) return 0.0
    var dot = 0.0
    for (i in a.indices) dot += a[i] * b[i]
    return dot
}
