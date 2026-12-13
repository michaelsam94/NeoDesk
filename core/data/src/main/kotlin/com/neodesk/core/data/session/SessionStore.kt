package com.neodesk.core.data.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.datastore.dataStoreFile
import com.neodesk.core.data.proto.SessionPreferences
import com.neodesk.core.domain.di.IoDispatcher
import com.neodesk.core.domain.gateway.SessionRepository
import com.neodesk.core.domain.model.Session
import com.neodesk.core.domain.model.ThemePreference
import com.neodesk.core.domain.model.UserPreferences
import com.neodesk.core.security.TinkCrypto
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

class EncryptedSessionSerializer(
    private val crypto: TinkCrypto,
) : Serializer<SessionPreferences> {
    override val defaultValue: SessionPreferences = SessionPreferences.getDefaultInstance()

    override suspend fun readFrom(input: InputStream): SessionPreferences {
        val bytes = input.readBytes()
        if (bytes.isEmpty()) return defaultValue
        return SessionPreferences.parseFrom(crypto.decrypt(bytes, AAD))
    }

    override suspend fun writeTo(t: SessionPreferences, output: OutputStream) {
        output.write(crypto.encrypt(t.toByteArray(), AAD))
    }

    companion object {
        private val AAD = "neodesk-session".toByteArray()
    }
}

@Singleton
class DataStoreSessionRepository @Inject constructor(
    @ApplicationContext context: Context,
    crypto: TinkCrypto,
    @IoDispatcher private val io: CoroutineDispatcher,
) : SessionRepository {
    private val store: DataStore<SessionPreferences> = DataStoreFactory.create(
        serializer = EncryptedSessionSerializer(crypto),
        produceFile = { context.dataStoreFile("session.pb") },
    )

    override fun observe(): Flow<Session?> = store.data.map { it.toSession() }

    override suspend fun current(): Session? = withContext(io) { store.data.first().toSession() }

    override suspend fun save(session: Session) = withContext(io) {
        store.updateData { current ->
            current.toBuilder()
                .setSubject(session.subject)
                .setEmail(session.email)
                .setDisplayName(session.displayName)
                .setAccessTokenCiphertext(com.google.protobuf.ByteString.copyFromUtf8(session.accessToken))
                .setRefreshTokenCiphertext(com.google.protobuf.ByteString.copyFromUtf8(session.refreshToken))
                .setAccessTokenExpiryEpochMs(session.accessTokenExpiryEpochMs)
                .build()
        }
        Unit
    }

    override suspend fun clear() = withContext(io) {
        store.updateData { current ->
            current.toBuilder()
                .clearSubject()
                .clearEmail()
                .clearDisplayName()
                .clearAccessTokenCiphertext()
                .clearRefreshTokenCiphertext()
                .setAccessTokenExpiryEpochMs(0)
                .build()
        }
        Unit
    }

    override suspend fun preferences(): UserPreferences = withContext(io) { store.data.first().toPreferences(installId()) }

    override suspend fun updatePreferences(transform: (UserPreferences) -> UserPreferences) = withContext(io) {
        store.updateData { current ->
            val next = transform(current.toPreferences(current.installationId.ifBlank { UUID.randomUUID().toString() }))
            current.toBuilder()
                .setDisclosureAccepted(next.disclosureAccepted)
                .setOfflineOnly(next.offlineOnly)
                .setUseDynamicColor(next.useDynamicColor)
                .setReadAloudEnabled(next.readAloudEnabled)
                .setTheme(next.theme.name)
                .setNotificationDenialCount(next.notificationDenialCount)
                .setInstallationId(next.installationId)
                .setPreferOnDevice(next.preferOnDevice)
                .build()
        }
        Unit
    }

    private suspend fun installId(): String {
        val current = store.data.first()
        if (current.installationId.isNotBlank()) return current.installationId
        val id = UUID.randomUUID().toString()
        store.updateData { it.toBuilder().setInstallationId(id).build() }
        return id
    }
}

private fun SessionPreferences.toSession(): Session? {
    if (subject.isBlank() || accessTokenCiphertext.isEmpty) return null
    return Session(
        subject = subject,
        email = email,
        displayName = displayName,
        accessToken = accessTokenCiphertext.toStringUtf8(),
        refreshToken = refreshTokenCiphertext.toStringUtf8(),
        accessTokenExpiryEpochMs = accessTokenExpiryEpochMs,
    )
}

private fun SessionPreferences.toPreferences(installationIdFallback: String) = UserPreferences(
    disclosureAccepted = disclosureAccepted,
    offlineOnly = offlineOnly,
    useDynamicColor = useDynamicColor,
    readAloudEnabled = readAloudEnabled,
    theme = runCatching { ThemePreference.valueOf(theme.ifBlank { "SYSTEM" }) }.getOrDefault(ThemePreference.SYSTEM),
    notificationDenialCount = notificationDenialCount,
    installationId = installationId.ifBlank { installationIdFallback },
    preferOnDevice = preferOnDevice,
)
