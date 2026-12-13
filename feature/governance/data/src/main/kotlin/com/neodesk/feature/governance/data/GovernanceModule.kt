package com.neodesk.feature.governance.data

import com.neodesk.core.domain.gateway.PromptGuardrail
import com.neodesk.feature.governance.domain.ScanPromptUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object GovernanceModule {
    @Provides @Singleton
    fun guardrail(): PromptGuardrail = ScanPromptUseCase()
}
