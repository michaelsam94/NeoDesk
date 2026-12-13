package com.neodesk.feature.auth.domain

import com.neodesk.core.domain.error.AppError
import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.gateway.AuditLog
import com.neodesk.core.domain.gateway.AuthGateway
import com.neodesk.core.domain.gateway.DataDeletionGateway
import com.neodesk.core.domain.gateway.IntegrityClient
import com.neodesk.core.domain.gateway.ManagedConfigSource
import com.neodesk.core.domain.gateway.SessionRepository
import com.neodesk.core.domain.model.AuditType
import com.neodesk.core.domain.model.ManagedConfig
import com.neodesk.core.domain.model.NewAuditEvent
import com.neodesk.core.domain.model.Session
import kotlinx.coroutines.flow.Flow

class LoadManagedConfigUseCase(private val source: ManagedConfigSource) {
    suspend operator fun invoke(): ManagedConfig = source.current()

    fun observe(): Flow<ManagedConfig> = source.observe()
}

class SignInWithSsoUseCase(
    private val config: ManagedConfigSource,
    private val auth: AuthGateway,
    private val sessions: SessionRepository,
    private val integrity: IntegrityClient,
    private val audit: AuditLog,
) {
    suspend fun start(): Outcome<String> {
        val managed = config.current()
        if (!managed.configured && !managed.debugPreview) {
            return Outcome.Failure(AppError.Unknown("managed_config_missing"))
        }
        return auth.authorizationRequest()
    }

    suspend fun complete(callbackUri: String): Outcome<Session> {
        val exchanged = auth.exchangeCode(callbackUri)
        if (exchanged is Outcome.Failure) return exchanged
        val session = (exchanged as Outcome.Success).value
        sessions.save(session)
        integrity.requestToken(session.subject)
        audit.append(
            NewAuditEvent(AuditType.SIGN_IN, session.subject, "Signed in", mapOf("tenant" to "configured")),
        )
        return exchanged
    }
}

class RefreshTokenUseCase(
    private val auth: AuthGateway,
    private val sessions: SessionRepository,
) {
    suspend operator fun invoke(): Outcome<Session> {
        val current = sessions.current() ?: return Outcome.Failure(AppError.Unauthorized)
        val refreshed = auth.refresh(current)
        if (refreshed is Outcome.Success) sessions.save(refreshed.value)
        return refreshed
    }
}

class ObserveSessionUseCase(private val sessions: SessionRepository) {
    fun observe(): Flow<Session?> = sessions.observe()
}

class SignOutAndWipeUseCase(
    private val auth: AuthGateway,
    private val sessions: SessionRepository,
    private val deletion: DataDeletionGateway,
    private val audit: AuditLog,
) {
    suspend operator fun invoke(wipe: Boolean) {
        val subject = sessions.current()?.subject ?: "unknown"
        audit.append(NewAuditEvent(AuditType.SIGN_OUT, subject, "Signed out", emptyMap()))
        auth.endSession()
        if (wipe) {
            deletion.wipeLocal()
        } else {
            sessions.clear()
        }
    }
}
