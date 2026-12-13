package com.neodesk.feature.knowledge.data

import com.neodesk.core.domain.gateway.ChunkStore
import com.neodesk.core.domain.gateway.EmbeddingEngine
import com.neodesk.core.domain.gateway.KnowledgeSearch
import com.neodesk.core.domain.gateway.VectorIndex
import com.neodesk.feature.knowledge.domain.InMemoryVectorIndex
import com.neodesk.feature.knowledge.domain.SearchKnowledgeUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object KnowledgeModule {
    @Provides @Singleton
    fun index(): VectorIndex = InMemoryVectorIndex()

    @Provides
    fun search(embedder: EmbeddingEngine, index: VectorIndex, chunks: ChunkStore): KnowledgeSearch =
        SearchKnowledgeUseCase(embedder, index, chunks)
}
