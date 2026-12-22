package com.tutushubham.keeportoss.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.tutushubham.media.MediaSource
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object MediaModule {
    @Provides
    @Singleton
    fun mediaSource(
        @ApplicationContext context: Context,
    ): MediaSource = MediaSource(context)
}
