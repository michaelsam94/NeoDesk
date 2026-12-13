package com.neodesk.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        CitationEntity::class,
        MessageFts::class,
        CollectionEntity::class,
        DocumentEntity::class,
        ChunkEntity::class,
        EmbeddingEntity::class,
        ChunkFts::class,
        ToolCallEntity::class,
        OutboxEntity::class,
        AuditEntity::class,
        IngestionJobEntity::class,
        ModelDownloadEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class NeoDeskDatabase : RoomDatabase() {
    abstract fun conversations(): ConversationDao
    abstract fun messages(): MessageDao
    abstract fun knowledge(): KnowledgeDao
    abstract fun tools(): ToolDao
    abstract fun audit(): AuditDao
    abstract fun jobs(): JobDao
}
