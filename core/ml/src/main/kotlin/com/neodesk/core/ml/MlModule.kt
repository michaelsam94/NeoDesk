package com.neodesk.core.ml

import com.neodesk.core.domain.gateway.EmbeddingEngine
import com.neodesk.core.domain.gateway.OnDeviceLlm
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class MlModule {
    @Binds abstract fun embedder(impl: MediaPipeEmbedder): EmbeddingEngine
    @Binds abstract fun llm(impl: MediaPipeOnDeviceLlm): OnDeviceLlm
}
