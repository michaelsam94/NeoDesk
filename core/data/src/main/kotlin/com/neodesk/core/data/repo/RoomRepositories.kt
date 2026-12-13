package com.neodesk.core.data.repo

import com.neodesk.core.data.db.AuditEntity
import com.neodesk.core.data.db.ChunkEntity
import com.neodesk.core.data.db.CollectionEntity
import com.neodesk.core.data.db.ConversationEntity
import com.neodesk.core.data.db.DocumentEntity
import com.neodesk.core.data.db.EmbeddingEntity
import com.neodesk.core.data.db.IngestionJobEntity
import com.neodesk.core.data.db.MessageEntity
import com.neodesk.core.data.db.NeoDeskDatabase
import com.neodesk.core.data.db.ToolCallEntity
import com.neodesk.core.data.db.toBlob
import com.neodesk.core.data.db.toDomain
import com.neodesk.core.data.db.toEntity
import com.neodesk.core.data.db.toFloats
import com.neodesk.core.data.db.toRetrieved
import com.neodesk.core.domain.di.IoDispatcher
import com.neodesk.core.domain.gateway.AuditLog
import com.neodesk.core.domain.gateway.ChatRepository
import com.neodesk.core.domain.gateway.ChunkStore
import com.neodesk.core.domain.gateway.DocumentRepository
import com.neodesk.core.domain.gateway.IdGenerator
import com.neodesk.core.domain.gateway.TimeSource
import com.neodesk.core.domain.gateway.ToolCallRepository
import com.neodesk.core.domain.model.AnswerMode
import com.neodesk.core.domain.model.AuditRecord
import com.neodesk.core.domain.model.ChunkRecord
import com.neodesk.core.domain.model.Citation
import com.neodesk.core.domain.model.Collection
import com.neodesk.core.domain.model.Conversation
import com.neodesk.core.domain.model.DocumentRecord
import com.neodesk.core.domain.model.DocumentStatus
import com.neodesk.core.domain.model.IngestionProgress
import com.neodesk.core.domain.model.LexicalHit
import com.neodesk.core.domain.model.Message
import com.neodesk.core.domain.model.MessageStatus
import com.neodesk.core.domain.model.NewAuditEvent
import com.neodesk.core.domain.model.RetrievedChunk
import com.neodesk.core.domain.model.ToolCallRecord
import com.neodesk.core.domain.model.ToolCallStatus
import com.neodesk.core.domain.util.canonicalJson
import com.neodesk.core.domain.util.sha256Hex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomChatRepository @Inject constructor(
    private val db: NeoDeskDatabase,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ChatRepository {
    override fun observeConversations(): Flow<List<Conversation>> =
        db.conversations().observeAll().map { rows -> rows.map { it.toDomain() } }.flowOn(io)

    override fun observeMessages(conversationId: String): Flow<List<Message>> =
        db.messages().observe(conversationId).map { rows ->
            val citations = if (rows.isEmpty()) emptyMap() else {
                db.messages().citationsFor(rows.map { it.id }).groupBy { it.messageId }
            }
            rows.map { it.toDomain(citations[it.id].orEmpty()) }
        }.flowOn(io)

    override suspend fun conversation(id: String): Conversation? = withContext(io) {
        db.conversations().get(id)?.toDomain()
    }

    override suspend fun createConversation(title: String): Conversation = withContext(io) {
        val now = System.currentTimeMillis()
        val entity = ConversationEntity(java.util.UUID.randomUUID().toString(), title, now, now, false)
        db.conversations().upsert(entity)
        entity.toDomain()
    }

    override suspend fun touch(conversationId: String, title: String?) = withContext(io) {
        db.conversations().touch(conversationId, System.currentTimeMillis(), title)
    }

    override suspend fun insertMessage(message: Message) = withContext(io) {
        db.messages().upsert(message.toEntity())
    }

    override suspend fun appendMaskedAndLocal(messageId: String, maskedDelta: String, localDelta: String) = withContext(io) {
        db.messages().append(messageId, maskedDelta, localDelta)
    }

    override suspend fun updateMessage(
        messageId: String,
        status: MessageStatus,
        modelId: String?,
        mode: AnswerMode?,
        routeReason: String?,
        tokenCount: Int?,
    ) = withContext(io) {
        db.messages().update(messageId, status.name, modelId, mode?.name, routeReason, tokenCount)
    }

    override suspend fun replaceMessageContent(messageId: String, masked: String, local: String) = withContext(io) {
        db.messages().replace(messageId, masked, local)
    }

    override suspend fun saveCitations(messageId: String, citations: List<Citation>) = withContext(io) {
        db.messages().upsertCitations(citations.map { it.toEntity(messageId) })
    }

    override suspend fun searchConversations(query: String): List<Conversation> = withContext(io) {
        val safe = query.replace("\"", "").trim()
        if (safe.isEmpty()) return@withContext emptyList()
        db.conversations().search("\"$safe\"*").map { it.toDomain() }
    }

    override suspend fun deleteConversation(id: String) = withContext(io) {
        db.messages().deleteForConversation(id)
        db.conversations().delete(id)
    }

    override suspend fun markInterruptedStreaming() = withContext(io) {
        db.messages().markInterrupted()
    }

    override suspend fun message(id: String): Message? = withContext(io) {
        val row = db.messages().get(id) ?: return@withContext null
        row.toDomain(db.messages().citations(id))
    }

    override suspend fun listMessages(conversationId: String): List<Message> = withContext(io) {
        val rows = db.messages().list(conversationId)
        val citations = if (rows.isEmpty()) emptyMap() else db.messages().citationsFor(rows.map { it.id }).groupBy { it.messageId }
        rows.map { it.toDomain(citations[it.id].orEmpty()) }
    }
}

private fun Message.toEntity() = MessageEntity(
    id, conversationId, role.name, contentMasked, contentLocal, status.name, modelId, mode?.name, createdAt, tokenCount, routeReason,
)

@Singleton
class RoomChunkStore @Inject constructor(
    private val db: NeoDeskDatabase,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ChunkStore {
    override suspend fun lexicalSearch(query: String, limit: Int, collectionIds: Set<String>?): List<LexicalHit> =
        withContext(io) {
            val safe = query.replace("\"", " ").trim()
            if (safe.isEmpty()) return@withContext emptyList()
            val rows = db.knowledge().lexical(
                query = safe.split(Regex("\\s+")).joinToString(" OR "),
                limit = limit,
                unfiltered = if (collectionIds.isNullOrEmpty()) 1 else 0,
                collections = collectionIds?.toList().orEmpty(),
            )
            rows.mapIndexed { index, row -> LexicalHit(row.id, index + 1, 1.0 / (index + 1)) }
        }

    override suspend fun chunksByIds(ids: List<String>): List<RetrievedChunk> = withContext(io) {
        if (ids.isEmpty()) emptyList() else db.knowledge().chunksByIds(ids).map { it.toRetrieved() }
    }

    override suspend fun insertChunks(chunks: List<ChunkRecord>) = withContext(io) {
        db.knowledge().upsertChunks(chunks.map { ChunkEntity(it.id, it.documentId, it.ordinal, it.page, it.text, it.tokenCount) })
    }

    override suspend fun saveEmbedding(chunkId: String, dim: Int, vector: FloatArray, quantized: ByteArray?) = withContext(io) {
        db.knowledge().upsertEmbedding(EmbeddingEntity(chunkId, dim, vector.toBlob(), quantized))
    }

    override suspend fun deleteByDocument(documentId: String) = withContext(io) {
        db.knowledge().deleteEmbeddings(documentId)
        db.knowledge().deleteChunks(documentId)
    }

    override suspend fun allVectors(): List<Pair<String, FloatArray>> = withContext(io) {
        db.knowledge().allEmbeddings().map { it.chunkId to it.vector.toFloats() }
    }
}

@Singleton
class RoomDocumentRepository @Inject constructor(
    private val db: NeoDeskDatabase,
    @IoDispatcher private val io: CoroutineDispatcher,
) : DocumentRepository {
    override fun observeDocuments(): Flow<List<DocumentRecord>> =
        db.knowledge().observeDocuments().map { rows -> rows.map { it.toDomain() } }.flowOn(io)

    override fun observeCollections(): Flow<List<Collection>> =
        db.knowledge().observeCollections().map { rows -> rows.map { Collection(it.id, it.name) } }.flowOn(io)

    override suspend fun document(id: String) = withContext(io) { db.knowledge().document(id)?.toDomain() }

    override suspend fun upsert(document: DocumentRecord) = withContext(io) {
        db.knowledge().upsertDocument(
            DocumentEntity(
                document.id, document.title, document.mimeType, document.sha256, document.pageCount,
                document.collectionId, document.status.name, document.embeddingModelId,
                document.sensitivity.name, document.createdAt, document.localPath,
            ),
        )
    }

    override suspend fun updateStatus(id: String, status: DocumentStatus, embeddingModelId: String?) = withContext(io) {
        db.knowledge().updateStatus(id, status.name, embeddingModelId)
    }

    override suspend fun delete(id: String) = withContext(io) {
        db.knowledge().deleteEmbeddings(id)
        db.knowledge().deleteChunks(id)
        db.knowledge().deleteDocument(id)
    }

    override suspend fun ensureDefaultCollection(): Collection = withContext(io) {
        val existing = db.knowledge().collection(DEFAULT)
        if (existing != null) return@withContext Collection(existing.id, existing.name)
        val created = CollectionEntity(DEFAULT, "General")
        db.knowledge().upsertCollection(created)
        Collection(created.id, created.name)
    }

    override fun observeIngestion(batchId: String): Flow<IngestionProgress?> =
        db.jobs().observeIngestion(batchId).map { row ->
            row?.let {
                IngestionProgress(it.batchId, it.chunksDone, it.chunksTotal, it.currentTitle, it.docIndex, it.docCount)
            }
        }.flowOn(io)

    suspend fun documentIdsForBatch(batchId: String): List<String> = withContext(io) {
        db.jobs().ingestion(batchId)?.documentIds.orEmpty().split(',').filter { it.isNotBlank() }
    }

    suspend fun saveProgress(progress: IngestionProgress, documentIds: String, lastDocumentId: String?, lastOrdinal: Int, status: String) =
        withContext(io) {
            db.jobs().upsertIngestion(
                IngestionJobEntity(
                    progress.batchId, documentIds, lastDocumentId, lastOrdinal, progress.chunksDone,
                    progress.chunksTotal, progress.docIndex, progress.docCount, progress.currentDocTitle, status,
                ),
            )
        }

    companion object {
        const val DEFAULT = "general"
    }
}

@Singleton
class RoomToolCallRepository @Inject constructor(
    private val db: NeoDeskDatabase,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ToolCallRepository {
    override fun observeForMessage(messageId: String): Flow<List<ToolCallRecord>> =
        db.tools().observeForMessage(messageId).map { rows -> rows.map { it.toDomain() } }.flowOn(io)

    override fun observeOutbox(): Flow<List<ToolCallRecord>> =
        db.tools().observeOutbox().map { rows -> rows.map { it.toDomain() } }.flowOn(io)

    override suspend fun upsert(call: ToolCallRecord) = withContext(io) {
        db.tools().upsert(call.toEntity())
    }

    override suspend fun get(id: String) = withContext(io) { db.tools().get(id)?.toDomain() }

    override suspend fun updateStatus(id: String, status: ToolCallStatus, resultJson: String?, confirmedAt: Long?, executedAt: Long?) =
        withContext(io) { db.tools().update(id, status.name, resultJson, confirmedAt, executedAt) }

    override suspend fun confirmedPending() = withContext(io) { db.tools().confirmedPending().map { it.toDomain() } }
}

private fun ToolCallRecord.toEntity() = ToolCallEntity(
    id, messageId, toolName, argsJson, risk.name, status.name, resultJson, confirmedAt, executedAt, idempotencyKey, summary,
)

@Singleton
class RoomAuditLog @Inject constructor(
    private val db: NeoDeskDatabase,
    private val ids: IdGenerator,
    private val clock: TimeSource,
    @IoDispatcher private val io: CoroutineDispatcher,
) : AuditLog {
    override suspend fun append(event: NewAuditEvent): AuditRecord = withContext(io) {
        val previous = db.audit().latest()?.hash ?: GENESIS
        val payload = canonicalJson(event.payload)
        val id = ids.newId()
        val ts = clock.nowEpochMs()
        val hash = sha256Hex(previous + canonicalJson(mapOf(
            "id" to id,
            "ts" to ts.toString(),
            "type" to event.type.name,
            "actor" to event.actor,
            "summary" to event.summary,
            "payload" to payload,
            "prev" to previous,
        )))
        val row = AuditEntity(id, ts, event.type.name, event.actor, event.summary, payload, previous, hash, false)
        db.audit().insert(row)
        row.toDomain()
    }

    override fun observe(): Flow<List<AuditRecord>> =
        db.audit().observe().map { rows -> rows.map { it.toDomain() } }.flowOn(io)

    override suspend fun get(id: String) = withContext(io) { db.audit().get(id)?.toDomain() }

    override suspend fun pendingUpload(limit: Int) = withContext(io) { db.audit().pending(limit).map { it.toDomain() } }

    override suspend fun markUploaded(ids: List<String>) = withContext(io) {
        if (ids.isNotEmpty()) db.audit().markUploaded(ids)
    }

    override suspend fun verifyChain(): Boolean = withContext(io) {
        val rows = db.audit().all()
        var prev = GENESIS
        rows.all { row ->
            val expected = sha256Hex(prev + canonicalJson(mapOf(
                "id" to row.id,
                "ts" to row.ts.toString(),
                "type" to row.type,
                "actor" to row.actor,
                "summary" to row.summary,
                "payload" to row.payloadJson,
                "prev" to row.prevHash,
            )))
            val ok = row.prevHash == prev && row.hash == expected
            prev = row.hash
            ok
        }
    }

    companion object {
        const val GENESIS = "0000000000000000000000000000000000000000000000000000000000000000"
    }
}
