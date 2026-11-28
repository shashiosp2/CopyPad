package com.example.viewmodel

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CopyPadStorage
import com.example.model.ClippingItem
import com.example.model.CopyPadSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CopyPadViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = CopyPadStorage(application)

    private val _text = MutableStateFlow(storage.getDraftText())
    val text: StateFlow<String> = _text.asStateFlow()

    private val _settings = MutableStateFlow(storage.loadSettings())
    val settings: StateFlow<CopyPadSettings> = _settings.asStateFlow()

    private val _history = MutableStateFlow(storage.loadClipboardHistory())
    val history: StateFlow<List<ClippingItem>> = _history.asStateFlow()

    private val _hasAllFilesAccess = MutableStateFlow(storage.hasExternalAccess())
    val hasAllFilesAccess: StateFlow<Boolean> = _hasAllFilesAccess.asStateFlow()

    private val _justCopied = MutableStateFlow(false)
    val justCopied: StateFlow<Boolean> = _justCopied.asStateFlow()

    private var lastAppWrittenClipboardText: String? = null
    private var lastObservedExternalText: String? = null
    private var lastExitSavedText: String? = null

    fun updateText(newText: String) {
        _text.value = newText
        lastExitSavedText = null
        storage.saveDraftText(newText)
    }

    fun updateSettings(transform: (CopyPadSettings) -> CopyPadSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        storage.saveSettings(updated)

        // Apply updated maxHistoryItems limit immediately if needed
        if (updated.maxHistoryItems > 0 && _history.value.size > updated.maxHistoryItems) {
            val trimmed = _history.value.take(updated.maxHistoryItems)
            _history.value = trimmed
            storage.saveClipboardHistory(trimmed)
        }
    }

    fun resetSettingsToDefaults() {
        val defaults = CopyPadSettings()
        _settings.value = defaults
        storage.saveSettings(defaults)
    }

    /**
     * Refreshes storage permission state and syncs /sdcard/.copypad and
     * /sdcard/.copypad_clipboard once All Files Access is granted.
     */
    fun refreshStorageState(forceReloadFromDisk: Boolean = false) {
        val granted = storage.hasExternalAccess()
        val previouslyGranted = _hasAllFilesAccess.value
        _hasAllFilesAccess.value = granted

        if (granted && (!previouslyGranted || forceReloadFromDisk)) {
            val (syncedSettings, syncedHistory) = storage.syncOnPermissionGranted(
                currentSettings = _settings.value,
                currentItems = _history.value
            )
            _settings.value = syncedSettings
            _history.value = syncedHistory
        }
    }

    fun activeSettingsPath(): String = storage.activeSettingsDisplayPath()

    fun activeClipboardPath(): String = storage.activeClipboardDisplayPath()

    fun onForegrounded() {
        lastExitSavedText = null
        refreshStorageState(forceReloadFromDisk = false)
    }

    /**
     * Copies current text box contents to the Android clipboard and persists to XML.
     */
    fun copyToClipboard(
        context: Context,
        source: String = "Manual Copy",
        showToast: Boolean = true
    ): Boolean {
        val rawText = _text.value
        val currentSettings = _settings.value
        val textToCopy = if (currentSettings.trimWhitespaceOnCopy) rawText.trim() else rawText

        if (textToCopy.isEmpty()) {
            if (showToast) {
                Toast.makeText(context, "Nothing to copy", Toast.LENGTH_SHORT).show()
            }
            return false
        }

        return writeToSystemClipboard(
            context = context,
            clipText = textToCopy,
            label = "CopyPad",
            source = source,
            showToast = showToast,
            triggerCopyAnimation = true
        ).also { success ->
            if (success && source == "Manual Copy" && currentSettings.autoClearAfterCopy) {
                updateText("")
            }
        }
    }

    /**
     * Copies a specific history item directly to the clipboard without altering the draft box.
     */
    fun copyHistoryItem(context: Context, item: ClippingItem): Boolean {
        return writeToSystemClipboard(
            context = context,
            clipText = item.text,
            label = "CopyPad",
            source = item.source,
            showToast = false,
            triggerCopyAnimation = false
        )
    }

    private fun writeToSystemClipboard(
        context: Context,
        clipText: String,
        label: String,
        source: String,
        showToast: Boolean,
        triggerCopyAnimation: Boolean
    ): Boolean {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                lastAppWrittenClipboardText = clipText
                lastObservedExternalText = clipText
                val clip = ClipData.newPlainText(label, clipText)
                clipboard.setPrimaryClip(clip)

                recordHistoryItem(clipText, source)

                if (triggerCopyAnimation) {
                    _justCopied.value = true
                    viewModelScope.launch {
                        delay(1800)
                        _justCopied.value = false
                    }
                }

                if (showToast && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                }
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Called when the app is exiting in any way (Back press, Home, App Switcher, Pause/Stop).
     * Automatically copies non-empty text to clipboard if enabled in Settings.
     */
    fun handleAppExit(context: Context) {
        val currentSettings = _settings.value
        val rawText = _text.value
        storage.saveDraftText(rawText)

        if (!currentSettings.autoCopyOnExit) return
        val textToCopy = if (currentSettings.trimWhitespaceOnCopy) rawText.trim() else rawText
        if (textToCopy.isEmpty()) return

        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                lastAppWrittenClipboardText = textToCopy
                lastObservedExternalText = textToCopy
                val clip = ClipData.newPlainText("CopyPad Auto-Copy", textToCopy)
                clipboard.setPrimaryClip(clip)

                if (lastExitSavedText != textToCopy) {
                    lastExitSavedText = textToCopy
                    recordHistoryItem(textToCopy, "Auto-Copy on Exit")
                }
            }
        } catch (_: Exception) {
            // Ignore clipboard errors during teardown
        }
    }

    /**
     * Checks the system clipboard for content copied in other apps.
     * Invoked when the window gains focus, on resume, and from OnPrimaryClipChangedListener.
     */
    fun checkAndCaptureExternalClipboard(context: Context): Boolean {
        if (!_settings.value.captureExternalCopies) return false

        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return false
            if (!clipboard.hasPrimaryClip()) return false

            val clip = clipboard.primaryClip ?: return false
            if (clip.itemCount <= 0) return false

            val clipLabel = clip.description?.label?.toString()
            val clipText = clip.getItemAt(0)?.coerceToText(context)?.toString()
            if (clipText.isNullOrEmpty()) return false

            // Skip items that CopyPad itself just wrote to the clipboard
            if (clipLabel == "CopyPad" || clipLabel == "CopyPad Auto-Copy") {
                if (clipText == lastAppWrittenClipboardText) {
                    return false
                }
            }

            if (clipText == lastAppWrittenClipboardText || clipText == lastObservedExternalText) {
                return false
            }

            // Avoid re-adding if it's already the most recent entry in history
            val topItem = _history.value.firstOrNull()
            if (topItem != null && topItem.text == clipText) {
                lastObservedExternalText = clipText
                return false
            }

            lastObservedExternalText = clipText
            recordHistoryItem(clipText, "Other App")
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun recordHistoryItem(text: String, source: String) {
        val currentSettings = _settings.value
        val now = System.currentTimeMillis()
        val newItem = ClippingItem(
            id = "${now}_${text.hashCode()}",
            text = text,
            timestamp = now,
            source = source
        )

        val updated = _history.value.toMutableList()
        if (currentSettings.ignoreDuplicates) {
            updated.removeAll { it.text == text }
        }
        updated.add(0, newItem)

        val maxItems = currentSettings.maxHistoryItems
        if (maxItems > 0 && updated.size > maxItems) {
            updated.subList(maxItems, updated.size).clear()
        }

        _history.value = updated
        storage.saveClipboardHistory(updated)
    }

    fun pasteFromClipboard(context: Context) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val item = clipboard?.primaryClip?.getItemAt(0)
            val clipText = item?.coerceToText(context)?.toString()
            if (!clipText.isNullOrEmpty()) {
                val updated = if (_text.value.isEmpty()) clipText else "${_text.value}\n$clipText"
                updateText(updated)
                Toast.makeText(context, "Pasted from clipboard", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(context, "Unable to paste", Toast.LENGTH_SHORT).show()
        }
    }

    fun clearText() {
        updateText("")
    }

    fun restoreItem(item: ClippingItem) {
        updateText(item.text)
    }

    fun deleteHistoryItem(itemId: String) {
        val updated = _history.value.filterNot { it.id == itemId }
        _history.value = updated
        storage.saveClipboardHistory(updated)
    }

    fun clearAllHistory() {
        _history.value = emptyList()
        storage.saveClipboardHistory(emptyList())
    }

    fun transformUpperCase() {
        updateText(_text.value.uppercase())
    }

    fun transformLowerCase() {
        updateText(_text.value.lowercase())
    }

    fun transformTitleCase() {
        val transformed = _text.value.split(" ").joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { it.uppercase() }
        }
        updateText(transformed)
    }

    fun transformTrimWhitespace() {
        val lines = _text.value.lines().map { it.trim() }
        updateText(lines.joinToString("\n").trim())
    }

    fun transformAddBullets() {
        val lines = _text.value.lines()
        val bulleted = lines.joinToString("\n") { line ->
            if (line.isBlank() || line.startsWith("• ")) line else "• $line"
        }
        updateText(bulleted)
    }

    fun shareText(context: Context) {
        val currentText = _text.value
        if (currentText.isEmpty()) {
            Toast.makeText(context, "Nothing to share", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, currentText)
        }
        context.startActivity(Intent.createChooser(intent, "Share via"))
    }
}
