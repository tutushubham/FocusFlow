package com.tutushubham.keeportoss.di

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import com.tutushubham.keeportoss.core.decisions.ProgressStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ProgressModule {
    @Provides
    @Singleton
    fun progressStore(
        @ApplicationContext context: Context,
    ): ProgressStore = ProgressStore(PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("deck") })
}
