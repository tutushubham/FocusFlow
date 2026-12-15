package com.tutushubham.keeportoss.feature.settings

import io.github.tutushubham.prefs.SettingsRepository
import io.github.tutushubham.prefs.ThemeMode
import io.github.tutushubham.testing.InMemorySettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun changesAreStored() =
        runTest {
            val repository = InMemorySettingsRepository()
            val viewModel = SettingsViewModel(repository)

            viewModel.setThemeMode(ThemeMode.Dark)
            viewModel.setHaptics(false)

            val stored = repository.settings.first()
            assertEquals(ThemeMode.Dark, stored.themeMode)
            assertFalse(stored.haptics)
        }

    @Test
    fun aFailedWriteIsReported() =
        runTest {
            val failing =
                object : SettingsRepository by InMemorySettingsRepository() {
                    override suspend fun setHaptics(enabled: Boolean): Unit = throw IOException("disk full")
                }
            val viewModel = SettingsViewModel(failing)

            viewModel.setHaptics(false)

            assertTrue(viewModel.saveFailed.value)
        }
}
