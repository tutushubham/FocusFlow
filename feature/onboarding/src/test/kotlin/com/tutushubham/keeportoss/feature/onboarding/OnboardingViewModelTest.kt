package com.tutushubham.keeportoss.feature.onboarding

import io.github.tutushubham.testing.InMemorySettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {
    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun finishingIsRememberedAndAnnounced() =
        runTest {
            val repository = InMemorySettingsRepository()
            val viewModel = OnboardingViewModel(repository)

            viewModel.finish()

            viewModel.finished.first()
            assertTrue(repository.settings.first().onboardingDone)
        }
}
