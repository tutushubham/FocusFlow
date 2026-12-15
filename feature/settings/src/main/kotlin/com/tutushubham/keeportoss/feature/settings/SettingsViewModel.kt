package com.tutushubham.keeportoss.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tutushubham.prefs.Settings
import io.github.tutushubham.prefs.SettingsRepository
import io.github.tutushubham.prefs.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val repository: SettingsRepository,
    ) : ViewModel() {
        val settings: StateFlow<Settings> =
            repository.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())

        private val failed = MutableStateFlow(false)

        /** True after a change could not be written; cleared by the next one that is. */
        val saveFailed: StateFlow<Boolean> = failed.asStateFlow()

        fun setThemeMode(mode: ThemeMode) = save { repository.setThemeMode(mode) }

        fun setHaptics(enabled: Boolean) = save { repository.setHaptics(enabled) }

        private fun save(write: suspend () -> Unit) {
            viewModelScope.launch {
                failed.value =
                    try {
                        write()
                        false
                    } catch (_: IOException) {
                        true
                    }
            }
        }
    }
