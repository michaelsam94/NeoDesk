package com.neodesk.feature.knowledge.data

import com.neodesk.core.domain.gateway.DocumentTextExtractor
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class ExtractorModule {
    @Binds abstract fun extractor(impl: LocalTextExtractor): DocumentTextExtractor
}
