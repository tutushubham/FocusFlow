package com.tutushubham.keeportoss

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tutushubham.keeportoss.core.ui.AppTheme
import com.tutushubham.keeportoss.navigation.RootNavHost
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: RootViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            // Nothing is drawn until the settings are read, so the theme and first screen never flip.
            val loaded = settings ?: return@setContent
            AppTheme(themeMode = loaded.themeMode) {
                Surface(Modifier.fillMaxSize()) {
                    RootNavHost(onboardingDone = loaded.onboardingDone)
                }
            }
        }
    }
}
