package com.neodesk.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ConversationEntity)

    @Query("UPDATE conversations SET updatedAt = :updatedAt, title = COALESCE(:title, title) WHERE id = :id")
    suspend fun touch(id: String, updatedAt: Long, title: String?)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: String)

    @Query(
        """
        SELECT conversations.* FROM messages_fts
        JOIN messages ON messages.rowid = messages_fts.rowid
        JOIN conversations ON conversations.id = messages.conversationId
        WHERE messages_fts MATCH :query
        GROUP BY conversations.id
        ORDER BY conversations.updatedAt DESC
        """,
    )
    suspend fun search(query: String): List<ConversationEntity>
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    fun observe(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    suspend fun list(conversationId: String): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun get(id: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MessageEntity)

    @Query(
        """
        UPDATE messages SET contentMasked = contentMasked || :masked, contentLocal = contentLocal || :local
        WHERE id = :id
        """,
    )
    suspend fun append(id: String, masked: String, local: String)

    @Query(
        """
        UPDATE messages SET status = :status, modelId = COALESCE(:modelId, modelId),
        mode = COALESCE(:mode, mode), routeReason = COALESCE(:routeReason, routeReason),
        tokenCount = COALESCE(:tokenCount, tokenCount) WHERE id = :id
        """,
    )
    suspend fun update(id: String, status: String, modelId: String?, mode: String?, routeReason: String?, tokenCount: Int?)

    @Query("UPDATE messages SET contentMasked = :masked, contentLocal = :local WHERE id = :id")
    suspend fun replace(id: String, masked: String, local: String)

    @Query("UPDATE messages SET status = 'INTERRUPTED' WHERE status = 'STREAMING'")
    suspend fun markInterrupted()

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteForConversation(conversationId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCitations(items: List<CitationEntity>)

    @Query("SELECT * FROM message_citations WHERE messageId = :messageId ORDER BY rank")
    suspend fun citations(messageId: String): List<CitationEntity>

    @Query("SELECT * FROM message_citations WHERE messageId IN (:ids)")
    suspend fun citationsFor(ids: List<String>): List<CitationEntity>
}

@Dao
interface KnowledgeDao {
    @Query("SELECT * FROM documents ORDER BY createdAt DESC")
    fun observeDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM collections ORDER BY name")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM documents WHERE id = :id")
    suspend fun document(id: String): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(entity: DocumentEntity)

    @Query("UPDATE documents SET status = :status, embeddingModelId = COALESCE(:modelId, embeddingModelId) WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, modelId: String?)

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollection(entity: CollectionEntity)

    @Query("SELECT * FROM collections WHERE id = :id")
    suspend fun collection(id: String): CollectionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChunks(chunks: List<ChunkEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmbedding(entity: EmbeddingEntity)

    @Query("SELECT * FROM chunk_embeddings")
    suspend fun allEmbeddings(): List<EmbeddingEntity>

    @Query("DELETE FROM chunks WHERE documentId = :documentId")
    suspend fun deleteChunks(documentId: String)

    @Query("DELETE FROM chunk_embeddings WHERE chunkId IN (SELECT id FROM chunks WHERE documentId = :documentId)")
    suspend fun deleteEmbeddings(documentId: String)

    @Query(
        """
        SELECT chunks.id, chunks.documentId, chunks.ordinal, chunks.page, chunks.text, chunks.tokenCount,
               documents.title AS title, documents.sensitivity AS sensitivity, 0.0 AS score
        FROM chunks_fts
        JOIN chunks ON chunks.rowid = chunks_fts.rowid
        JOIN documents ON documents.id = chunks.documentId
        WHERE chunks_fts MATCH :query
          AND (:unfiltered = 1 OR documents.collectionId IN (:collections))
        LIMIT :limit
        """,
    )
    suspend fun lexical(query: String, limit: Int, unfiltered: Int, collections: List<String>): List<ChunkWithDoc>

    @Query(
        """
        SELECT chunks.id, chunks.documentId, chunks.ordinal, chunks.page, chunks.text, chunks.tokenCount,
               documents.title AS title, documents.sensitivity AS sensitivity, 0.0 AS score
        FROM chunks JOIN documents ON documents.id = chunks.documentId
        WHERE chunks.id IN (:ids)
        """,
    )
    suspend fun chunksByIds(ids: List<String>): List<ChunkWithDoc>
}

@Dao
interface ToolDao {
    @Query("SELECT * FROM tool_calls WHERE messageId = :messageId")
    fun observeForMessage(messageId: String): Flow<List<ToolCallEntity>>

    @Query("SELECT * FROM tool_calls WHERE status = 'QUEUED' OR status = 'AWAITING_CONFIRMATION'")
    fun observeOutbox(): Flow<List<ToolCallEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ToolCallEntity)

    @Query("SELECT * FROM tool_calls WHERE id = :id")
    suspend fun get(id: String): ToolCallEntity?

    @Query(
        """
        UPDATE tool_calls SET status = :status, resultJson = COALESCE(:resultJson, resultJson),
        confirmedAt = COALESCE(:confirmedAt, confirmedAt), executedAt = COALESCE(:executedAt, executedAt)
        WHERE id = :id
        """,
    )
    suspend fun update(id: String, status: String, resultJson: String?, confirmedAt: Long?, executedAt: Long?)

    @Query("SELECT * FROM tool_calls WHERE confirmedAt IS NOT NULL AND status = 'QUEUED'")
    suspend fun confirmedPending(): List<ToolCallEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOutbox(entity: OutboxEntity)

    @Query("DELETE FROM outbox WHERE toolCallId = :toolCallId")
    suspend fun deleteOutbox(toolCallId: String)
}

@Dao
interface AuditDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: AuditEntity)

    @Query("SELECT * FROM audit_log ORDER BY ts DESC")
    fun observe(): Flow<List<AuditEntity>>

    @Query("SELECT * FROM audit_log WHERE id = :id")
    suspend fun get(id: String): AuditEntity?

    @Query("SELECT * FROM audit_log ORDER BY ts DESC LIMIT 1")
    suspend fun latest(): AuditEntity?

    @Query("SELECT * FROM audit_log WHERE uploaded = 0 ORDER BY ts ASC LIMIT :limit")
    suspend fun pending(limit: Int): List<AuditEntity>

    @Query("UPDATE audit_log SET uploaded = 1 WHERE id IN (:ids)")
    suspend fun markUploaded(ids: List<String>)

    @Query("SELECT * FROM audit_log ORDER BY ts ASC")
    suspend fun all(): List<AuditEntity>
}

@Dao
interface JobDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIngestion(entity: IngestionJobEntity)

    @Query("SELECT * FROM ingestion_jobs WHERE batchId = :batchId")
    fun observeIngestion(batchId: String): Flow<IngestionJobEntity?>

    @Query("SELECT * FROM ingestion_jobs WHERE batchId = :batchId")
    suspend fun ingestion(batchId: String): IngestionJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(entity: ModelDownloadEntity)

    @Query("SELECT * FROM model_downloads WHERE modelId = :modelId")
    suspend fun download(modelId: String): ModelDownloadEntity?

    @Query("SELECT * FROM model_downloads LIMIT 1")
    suspend fun latestDownload(): ModelDownloadEntity?

    @Query("DELETE FROM model_downloads WHERE modelId = :modelId")
    suspend fun deleteDownload(modelId: String)
}
