package com.neodesk.core.data.di

import android.content.Context
import androidx.room.Room
import com.neodesk.core.data.db.NeoDeskDatabase
import com.neodesk.core.data.net.ManagedRestrictions
import com.neodesk.core.data.net.NetworkConnectivity
import com.neodesk.core.data.net.OkHttpLlmGateway
import com.neodesk.core.data.repo.RoomAuditLog
import com.neodesk.core.data.repo.RoomChatRepository
import com.neodesk.core.data.repo.RoomChunkStore
import com.neodesk.core.data.repo.RoomDocumentRepository
import com.neodesk.core.data.repo.RoomToolCallRepository
import com.neodesk.core.data.session.DataStoreSessionRepository
import com.neodesk.core.domain.di.ApplicationScope
import com.neodesk.core.domain.di.DefaultDispatcher
import com.neodesk.core.domain.di.IoDispatcher
import com.neodesk.core.domain.di.MlDispatcher
import com.neodesk.core.domain.gateway.AuditLog
import com.neodesk.core.domain.gateway.ChatRepository
import com.neodesk.core.domain.gateway.ChunkStore
import com.neodesk.core.domain.gateway.ConnectivityMonitor
import com.neodesk.core.domain.gateway.DocumentRepository
import com.neodesk.core.domain.gateway.IdGenerator
import com.neodesk.core.domain.gateway.LlmGateway
import com.neodesk.core.domain.gateway.ManagedConfigSource
import com.neodesk.core.domain.gateway.SessionRepository
import com.neodesk.core.domain.gateway.TimeSource
import com.neodesk.core.domain.gateway.ToolCallRepository
import com.neodesk.core.security.DatabasePassphrase
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DispatchersModule {
    @Provides @IoDispatcher
    fun io(): CoroutineDispatcher = Dispatchers.IO

    @Provides @DefaultDispatcher
    fun defaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides @Singleton @MlDispatcher
    fun ml(): CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)

    @Provides @Singleton @ApplicationScope
    fun appScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context, passphrase: DatabasePassphrase): NeoDeskDatabase {
        System.loadLibrary("sqlcipher")
        return Room.databaseBuilder(context, NeoDeskDatabase::class.java, "neodesk.db")
            .openHelperFactory(SupportOpenHelperFactory(passphrase.get()))
            .build()
    }

    @Provides @Singleton
    fun okHttp(config: ManagedRestrictions): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
        val current = config.let { runCatching { kotlinx.coroutines.runBlocking { it.current() } }.getOrNull() }
        val host = current?.gatewayUrl?.substringAfter("://")?.substringBefore("/")?.substringBefore(":")
        if (current != null && host != null && current.certPins.size >= 2) {
            val pinner = CertificatePinner.Builder().apply {
                current.certPins.forEach { pin -> add(host, pin) }
            }.build()
            builder.certificatePinner(pinner)
        }
        return builder.build()
    }
}

class UuidGenerator @javax.inject.Inject constructor() : IdGenerator {
    override fun newId(): String = UUID.randomUUID().toString()
}

class SystemTime @javax.inject.Inject constructor() : TimeSource {
    override fun nowEpochMs(): Long = System.currentTimeMillis()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
    @Binds abstract fun chat(impl: RoomChatRepository): ChatRepository
    @Binds abstract fun chunks(impl: RoomChunkStore): ChunkStore
    @Binds abstract fun documents(impl: RoomDocumentRepository): DocumentRepository
    @Binds abstract fun tools(impl: RoomToolCallRepository): ToolCallRepository
    @Binds abstract fun audit(impl: RoomAuditLog): AuditLog
    @Binds abstract fun session(impl: DataStoreSessionRepository): SessionRepository
    @Binds abstract fun config(impl: ManagedRestrictions): ManagedConfigSource
    @Binds abstract fun connectivity(impl: NetworkConnectivity): ConnectivityMonitor
    @Binds abstract fun ids(impl: UuidGenerator): IdGenerator
    @Binds abstract fun time(impl: SystemTime): TimeSource
    @Binds abstract fun gateway(impl: com.neodesk.core.data.net.DelegatingGateway): LlmGateway
}
