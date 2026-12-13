package com.neodesk.feature.settings.data

import com.neodesk.core.domain.gateway.ModelRouter
import com.neodesk.feature.settings.domain.RouteRequestUseCase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object SettingsModule {
    @Provides
    fun router(): ModelRouter = RouteRequestUseCase()
}
