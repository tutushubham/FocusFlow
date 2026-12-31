package com.tutushubham.keeportoss.di

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.tutushubham.media.MediaRemover
import io.github.tutushubham.media.MediaSource
import io.github.tutushubham.prefs.SettingsRepository
import io.github.tutushubham.safety.HistoryStore
import io.github.tutushubham.safety.ProtectedList
import io.github.tutushubham.safety.Safety
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun settingsRepository(
        @ApplicationContext context: Context,
    ): SettingsRepository = SettingsRepository(context)

    @Provides
    @Singleton
    fun progressStore(
        @ApplicationContext context: Context,
    ): ProgressStore =
        ProgressStore(
            PreferenceDataStoreFactory.create(
                // A damaged file costs the saved choices, not the app.
                corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            ) { context.preferencesDataStoreFile("deck") },
        )

    @Provides
    @Singleton
    fun mediaSource(
        @ApplicationContext context: Context,
    ): MediaSource = MediaSource(context)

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
