package com.neodesk.core.notifications

import android.content.Context
import androidx.work.WorkManager
import com.neodesk.core.domain.gateway.UserCancellationFlag
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class NotificationsBindModule {
    @Binds abstract fun flags(impl: MemoryCancellationFlag): UserCancellationFlag
}

@Module
@InstallIn(SingletonComponent::class)
object WorkManagerModule {
    @Provides @Singleton
    fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)
}
