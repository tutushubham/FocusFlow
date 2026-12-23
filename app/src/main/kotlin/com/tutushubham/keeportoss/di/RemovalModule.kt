package com.tutushubham.keeportoss.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.tutushubham.media.MediaRemover
import io.github.tutushubham.safety.HistoryStore
import io.github.tutushubham.safety.ProtectedList
import io.github.tutushubham.safety.Safety
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RemovalModule {
    @Provides
    @Singleton
    fun safety(
        @ApplicationContext context: Context,
    ): Safety = Safety(ProtectedList { false }, HistoryStore(context))

    @Provides
    fun mediaRemover(
        @ApplicationContext context: Context,
    ): MediaRemover = MediaRemover(context)
}
