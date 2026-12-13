package com.neodesk.feature.chat.data

import com.neodesk.core.domain.gateway.AuditLog
import com.neodesk.core.domain.gateway.ChatGenerationController
import com.neodesk.core.domain.gateway.ChatRepository
import com.neodesk.core.domain.gateway.ConnectivityMonitor
import com.neodesk.core.domain.gateway.IdGenerator
import com.neodesk.core.domain.gateway.KnowledgeSearch
import com.neodesk.core.domain.gateway.ManagedConfigSource
import com.neodesk.core.domain.gateway.ModelRouter
import com.neodesk.core.domain.gateway.OnDeviceLlm
import com.neodesk.core.domain.gateway.PromptGuardrail
import com.neodesk.core.domain.gateway.SessionRepository
import com.neodesk.core.domain.gateway.TimeSource
import com.neodesk.feature.chat.domain.DeleteConversationUseCase
import com.neodesk.feature.chat.domain.SearchConversationsUseCase
import com.neodesk.feature.chat.domain.SendMessageUseCase
import com.neodesk.feature.chat.domain.StopGenerationUseCase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ChatBindModule {
    @Binds abstract fun generation(impl: ChatGenerationControllerImpl): ChatGenerationController
}

@Module
@InstallIn(SingletonComponent::class)
object ChatUseCaseModule {
    @Provides
    fun send(
        guardrail: PromptGuardrail,
        router: ModelRouter,
        search: KnowledgeSearch,
        chat: ChatRepository,
        generation: ChatGenerationController,
        config: ManagedConfigSource,
        connectivity: ConnectivityMonitor,
        onDevice: OnDeviceLlm,
        session: SessionRepository,
        audit: AuditLog,
        ids: IdGenerator,
        clock: TimeSource,
    ) = SendMessageUseCase(guardrail, router, search, chat, generation, config, connectivity, onDevice, session, audit, ids, clock)

    @Provides fun stop(generation: ChatGenerationController) = StopGenerationUseCase(generation)

    @Provides fun delete(chat: ChatRepository) = DeleteConversationUseCase(chat)

    @Provides fun search(chat: ChatRepository) = SearchConversationsUseCase(chat)
}
