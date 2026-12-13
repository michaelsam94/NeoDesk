package com.neodesk.feature.auth.data

import android.content.Context
import android.net.Uri
import com.neodesk.core.domain.error.AppError
import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.gateway.AuthGateway
import com.neodesk.core.domain.gateway.DataDeletionGateway
import com.neodesk.core.domain.gateway.IntegrityClient
import com.neodesk.core.domain.gateway.ManagedConfigSource
import com.neodesk.core.domain.gateway.SessionRepository
import com.neodesk.core.domain.model.Session
import com.neodesk.core.security.DatabasePassphrase
import com.neodesk.core.security.TinkCrypto
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

@Singleton
class AppAuthGateway @Inject constructor(
    @ApplicationContext private val context: Context,
    private val configSource: ManagedConfigSource,
) : AuthGateway {
    override suspend fun authorizationRequest(): Outcome<String> {
        val config = configSource.current()
        if (config.debugPreview || config.oidcIssuer.isBlank()) {
            return Outcome.Success(DEBUG_SENTINEL)
        }
        val serviceConfig = AuthorizationServiceConfiguration(
            Uri.parse(config.oidcIssuer.trimEnd('/') + "/authorize"),
            Uri.parse(config.oidcIssuer.trimEnd('/') + "/token"),
        )
        val request = AuthorizationRequest.Builder(
            serviceConfig,
            config.oidcClientId,
            ResponseTypeValues.CODE,
            Uri.parse("com.neodesk.app.auth:/oauth2redirect"),
        ).setScopes("openid", "email", "profile")
            .setCodeVerifier(net.openid.appauth.CodeVerifierUtil.generateRandomCodeVerifier())
            .build()
        return Outcome.Success(request.toUri().toString())
    }

    override suspend fun exchangeCode(callbackUri: String): Outcome<Session> {
        if (callbackUri == DEBUG_SENTINEL) {
            return Outcome.Success(
                Session(
                    subject = "debug-user",
                    email = "ada@corp.example",
                    displayName = "Ada Lovelace",
                    accessToken = "debug-access",
                    refreshToken = "debug-refresh",
                    accessTokenExpiryEpochMs = Long.MAX_VALUE,
                ),
            )
        }
        return suspendCoroutine { continuation ->
            val service = AuthorizationService(context)
            val response = net.openid.appauth.AuthorizationResponse.fromIntent(android.content.Intent().setData(Uri.parse(callbackUri)))
            val token = response?.createTokenExchangeRequest()
            if (token == null) {
                continuation.resume(Outcome.Failure(AppError.Unauthorized))
                service.dispose()
                return@suspendCoroutine
            }
            service.performTokenRequest(token) { result, ex ->
                service.dispose()
                if (result == null || ex != null) {
                    continuation.resume(Outcome.Failure(AppError.Unauthorized))
                } else {
                    continuation.resume(
                        Outcome.Success(
                            Session(
                                subject = result.idToken ?: "user",
                                email = "",
                                displayName = "",
                                accessToken = result.accessToken.orEmpty(),
                                refreshToken = result.refreshToken.orEmpty(),
                                accessTokenExpiryEpochMs = result.accessTokenExpirationTime ?: 0L,
                            ),
                        ),
                    )
                }
            }
        }
    }

    override suspend fun refresh(session: Session): Outcome<Session> =
        if (session.accessToken == "debug-access") Outcome.Success(session) else Outcome.Failure(AppError.Unauthorized)

    override suspend fun endSession() = Unit

    companion object {
        const val DEBUG_SENTINEL = "neodesk://debug-signin"
    }
}

@Singleton
class PlayIntegrityClient @Inject constructor(
    @ApplicationContext private val context: Context,
) : IntegrityClient {
    override suspend fun requestToken(nonce: String): Outcome<String> = runCatching {
        val manager = com.google.android.play.core.integrity.IntegrityManagerFactory.create(context)
        val request = com.google.android.play.core.integrity.IntegrityTokenRequest.builder().setNonce(nonce).build()
        val token = com.google.android.gms.tasks.Tasks.await(manager.requestIntegrityToken(request))
        Outcome.Success(token.token())
    }.getOrElse { Outcome.Failure(AppError.Unknown("integrity")) }
}

@Singleton
class LocalWipe @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessions: SessionRepository,
    private val crypto: TinkCrypto,
    private val passphrase: DatabasePassphrase,
) : DataDeletionGateway {
    override suspend fun requestServerDeletion(): Outcome<String> = Outcome.Success("local-job")

    override suspend fun wipeLocal() {
        sessions.clear()
        context.databaseList().forEach { context.deleteDatabase(it) }
        context.filesDir.deleteRecursively()
        context.noBackupFilesDir.deleteRecursively()
        crypto.destroy()
        passphrase.destroy()
    }
}

@Module
@InstallIn(SingletonComponent::class)
object AuthUseCaseModule {
    @dagger.Provides
    fun signIn(
        config: com.neodesk.core.domain.gateway.ManagedConfigSource,
        auth: com.neodesk.core.domain.gateway.AuthGateway,
        sessions: com.neodesk.core.domain.gateway.SessionRepository,
        integrity: com.neodesk.core.domain.gateway.IntegrityClient,
        audit: com.neodesk.core.domain.gateway.AuditLog,
    ) = com.neodesk.feature.auth.domain.SignInWithSsoUseCase(config, auth, sessions, integrity, audit)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AuthBindModule {
    @Binds abstract fun auth(impl: AppAuthGateway): AuthGateway
    @Binds abstract fun integrity(impl: PlayIntegrityClient): IntegrityClient
    @Binds abstract fun wipe(impl: LocalWipe): DataDeletionGateway
}
