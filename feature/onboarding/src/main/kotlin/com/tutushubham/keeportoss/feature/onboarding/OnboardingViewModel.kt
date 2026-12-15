package com.tutushubham.keeportoss.feature.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tutushubham.prefs.SettingsRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        private val repository: SettingsRepository,
    ) : ViewModel() {
        private val finishedChannel = Channel<Unit>(Channel.CONFLATED)

        /** Emits once the user has finished or skipped. */
        val finished: Flow<Unit> = finishedChannel.receiveAsFlow()

        private var finishing = false

        fun finish() {
            if (finishing) return
            finishing = true
            viewModelScope.launch {
                try {
                    repository.setOnboardingDone(true)
                } catch (_: IOException) {
                    // Not saved: onboarding shows again next start. The user still gets in now.
                }
                finishedChannel.send(Unit)
            }
        }
    }
