package com.example

import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.ui.CopyPadScreen
import com.example.ui.SettingsScreen
import com.example.ui.theme.CopyPadTheme
import com.example.viewmodel.CopyPadViewModel

private enum class AppScreen {
    HOME,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    private val viewModel: CopyPadViewModel by viewModels()

    private var clipboardManager: ClipboardManager? = null

    private val primaryClipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        viewModel.checkAndCaptureExternalClipboard(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

        setContent {
            CopyPadTheme {
                var currentScreen by rememberSaveable { mutableStateOf(AppScreen.HOME) }

                Crossfade(targetState = currentScreen, label = "screenTransition") { screen ->
                    when (screen) {
                        AppScreen.HOME -> CopyPadScreen(
                            viewModel = viewModel,
                            onOpenSettings = { currentScreen = AppScreen.SETTINGS }
                        )
                        AppScreen.SETTINGS -> SettingsScreen(
                            viewModel = viewModel,
                            onNavigateBack = { currentScreen = AppScreen.HOME }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            clipboardManager?.addPrimaryClipChangedListener(primaryClipChangedListener)
        } catch (_: Exception) {
            // Ignore if clipboard service unavailable
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onForegrounded()
        viewModel.checkAndCaptureExternalClipboard(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android 10+ grants clipboard read access once the window actually gains focus.
        if (hasFocus) {
            viewModel.refreshStorageState(forceReloadFromDisk = false)
            viewModel.checkAndCaptureExternalClipboard(this)
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.handleAppExit(this)
    }

    override fun onStop() {
        super.onStop()
        try {
            clipboardManager?.removePrimaryClipChangedListener(primaryClipChangedListener)
        } catch (_: Exception) {
            // Ignore
        }
        viewModel.handleAppExit(this)
    }
}
