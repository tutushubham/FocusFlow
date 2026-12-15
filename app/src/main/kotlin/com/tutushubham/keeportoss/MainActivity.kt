package com.tutushubham.keeportoss

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tutushubham.keeportoss.core.ui.AppTheme
import com.tutushubham.keeportoss.core.ui.isDark
import com.tutushubham.keeportoss.navigation.RootNavHost
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: RootViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            // Nothing is drawn until the settings are read, so the theme and first screen never flip.
            // The first frame is empty meanwhile.
            val loaded = settings ?: return@setContent
            // The bar icons follow the chosen theme, which can differ from the phone's.
            val dark = loaded.themeMode.isDark()
            DisposableEffect(dark) {
                val style =
                    if (dark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            AppTheme(themeMode = loaded.themeMode) {
                Surface(Modifier.fillMaxSize()) {
                    RootNavHost(onboardingDone = loaded.onboardingDone)
                }
            }
        }
    }
}
