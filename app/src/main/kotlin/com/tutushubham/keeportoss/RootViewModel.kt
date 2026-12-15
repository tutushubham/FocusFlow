package com.tutushubham.keeportoss

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.tutushubham.prefs.Settings
import io.github.tutushubham.prefs.SettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The settings the whole app depends on; null until they have been read. */
@HiltViewModel
class RootViewModel
    @Inject
    constructor(
        repository: SettingsRepository,
    ) : ViewModel() {
        val settings: StateFlow<Settings?> =
            repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    }
