package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import android.util.Xml
import com.example.model.ClippingItem
import com.example.model.CopyPadSettings
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.StringWriter
import java.util.Properties

/**
 * Persists CopyPad settings to /sdcard/.copypad (key-value properties) and
 * clipboard history to /sdcard/.copypad_clipboard (UTF-8 XML).
 *
 * When All Files Access is not yet granted, transparently falls back to app-private files
 * so no user data is lost, and migrates/syncs to /sdcard/ once permission is granted.
 */
class CopyPadStorage(
    private val context: Context,
    private val externalSettingsFile: File = File(Environment.getExternalStorageDirectory(), SETTINGS_FILENAME),
    private val externalClipboardFile: File = File(Environment.getExternalStorageDirectory(), CLIPBOARD_FILENAME),
    private val permissionCheck: () -> Boolean = { StoragePermissionHelper.hasAllFilesAccess(context) }
) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("copypad_prefs", Context.MODE_PRIVATE)

    private val fallbackSettingsFile: File
        get() = File(context.filesDir, SETTINGS_FILENAME)

    private val fallbackClipboardFile: File
        get() = File(context.filesDir, CLIPBOARD_FILENAME)

    companion object {
        const val SETTINGS_FILENAME = ".copypad"
        const val CLIPBOARD_FILENAME = ".copypad_clipboard"
        const val DISPLAY_SETTINGS_PATH = "/sdcard/.copypad"
        const val DISPLAY_CLIPBOARD_PATH = "/sdcard/.copypad_clipboard"

        private const val KEY_DRAFT_TEXT = "key_draft_text"
        private const val KEY_AUTO_COPY_ON_EXIT = "auto_copy_on_exit"
        private const val KEY_CAPTURE_EXTERNAL = "capture_external_copies"
        private const val KEY_AUTO_CLEAR_AFTER_COPY = "auto_clear_after_copy"
        private const val KEY_TRIM_WHITESPACE = "trim_whitespace_on_copy"
        private const val KEY_EDITOR_FONT_SIZE = "editor_font_size_sp"
        private const val KEY_SHOW_WORD_COUNT = "show_word_count"
        private const val KEY_SHOW_QUICK_TOOLS = "show_quick_tools"
        private const val KEY_SHOW_SECONDARY_ACTIONS = "show_secondary_actions"
        private const val KEY_SHOW_ITEM_METADATA = "show_item_metadata"
        private const val KEY_MAX_HISTORY_ITEMS = "max_history_items"
        private const val KEY_IGNORE_DUPLICATES = "ignore_duplicates"

        private const val XML_TAG_ROOT = "clipboard"
        private const val XML_TAG_ITEM = "item"
        private const val XML_ATTR_VERSION = "version"
        private const val XML_ATTR_ID = "id"
        private const val XML_ATTR_TIMESTAMP = "timestamp"
        private const val XML_ATTR_SOURCE = "source"
    }

    fun hasExternalAccess(): Boolean = permissionCheck()

    fun activeSettingsDisplayPath(): String =
        if (hasExternalAccess()) DISPLAY_SETTINGS_PATH else "${fallbackSettingsFile.absolutePath} (fallback)"

    fun activeClipboardDisplayPath(): String =
        if (hasExternalAccess()) DISPLAY_CLIPBOARD_PATH else "${fallbackClipboardFile.absolutePath} (fallback)"

    fun saveDraftText(text: String) {
        prefs.edit().putString(KEY_DRAFT_TEXT, text).apply()
    }

    fun getDraftText(): String {
        return prefs.getString(KEY_DRAFT_TEXT, "") ?: ""
    }

    fun loadSettings(): CopyPadSettings {
        val primaryFile = if (hasExternalAccess()) externalSettingsFile else fallbackSettingsFile
        val parsed = readSettingsFile(primaryFile)
            ?: readSettingsFile(fallbackSettingsFile)
            ?: CopyPadSettings()

        // Ensure external file exists if permission is already granted
        if (hasExternalAccess() && !externalSettingsFile.exists()) {
            writeSettingsFile(externalSettingsFile, parsed)
        }
        return parsed
    }

    fun saveSettings(settings: CopyPadSettings): Boolean {
        writeSettingsFile(fallbackSettingsFile, settings)
        return if (hasExternalAccess()) {
            writeSettingsFile(externalSettingsFile, settings)
        } else {
            false
        }
    }

    fun loadClipboardHistory(): List<ClippingItem> {
        if (hasExternalAccess()) {
            if (externalClipboardFile.exists()) {
                val externalItems = readClipboardXml(externalClipboardFile)
                // Keep fallback in sync
                writeClipboardXml(fallbackClipboardFile, externalItems)
                return externalItems
            } else {
                // Migrate fallback items to /sdcard/.copypad_clipboard on first grant
                val fallbackItems = readClipboardXml(fallbackClipboardFile)
                writeClipboardXml(externalClipboardFile, fallbackItems)
                return fallbackItems
            }
        }
        return readClipboardXml(fallbackClipboardFile)
    }

    fun saveClipboardHistory(items: List<ClippingItem>): Boolean {
        writeClipboardXml(fallbackClipboardFile, items)
        return if (hasExternalAccess()) {
            writeClipboardXml(externalClipboardFile, items)
        } else {
            false
        }
    }

    /**
     * Synchronizes storage once All Files Access has been granted or when the user
     * taps Reload from /sdcard/.
     */
    fun syncOnPermissionGranted(
        currentSettings: CopyPadSettings,
        currentItems: List<ClippingItem>
    ): Pair<CopyPadSettings, List<ClippingItem>> {
        if (!hasExternalAccess()) {
            return currentSettings to currentItems
        }

        val resolvedSettings = if (externalSettingsFile.exists()) {
            readSettingsFile(externalSettingsFile) ?: currentSettings
        } else {
            writeSettingsFile(externalSettingsFile, currentSettings)
            currentSettings
        }
        writeSettingsFile(fallbackSettingsFile, resolvedSettings)

        val resolvedItems = if (externalClipboardFile.exists()) {
            val diskItems = readClipboardXml(externalClipboardFile)
            val merged = mergeItems(diskItems, currentItems, resolvedSettings.maxHistoryItems)
            if (merged != diskItems) {
                writeClipboardXml(externalClipboardFile, merged)
            }
            merged
        } else {
            writeClipboardXml(externalClipboardFile, currentItems)
            currentItems
        }
        writeClipboardXml(fallbackClipboardFile, resolvedItems)

        return resolvedSettings to resolvedItems
    }

    private fun mergeItems(
        primary: List<ClippingItem>,
        secondary: List<ClippingItem>,
        maxItems: Int
    ): List<ClippingItem> {
        val seen = HashSet<String>()
        val combined = mutableListOf<ClippingItem>()
        for (item in (primary + secondary).sortedByDescending { it.timestamp }) {
            val key = "${item.text}::${item.timestamp}"
            if (seen.add(key)) {
                combined.add(item)
            }
        }
        return if (maxItems > 0 && combined.size > maxItems) {
            combined.take(maxItems)
        } else {
            combined
        }
    }

    private fun readSettingsFile(file: File): CopyPadSettings? {
        if (!file.exists() || !file.canRead()) return null
        return try {
            val props = Properties()
            FileInputStream(file).use { fis ->
                InputStreamReader(fis, Charsets.UTF_8).use { reader ->
                    props.load(reader)
                }
            }
            CopyPadSettings(
                autoCopyOnExit = props.getProperty(KEY_AUTO_COPY_ON_EXIT)?.toBooleanStrictOrNull() ?: true,
                captureExternalCopies = props.getProperty(KEY_CAPTURE_EXTERNAL)?.toBooleanStrictOrNull() ?: true,
                autoClearAfterCopy = props.getProperty(KEY_AUTO_CLEAR_AFTER_COPY)?.toBooleanStrictOrNull() ?: false,
                trimWhitespaceOnCopy = props.getProperty(KEY_TRIM_WHITESPACE)?.toBooleanStrictOrNull() ?: false,
                editorFontSizeSp = props.getProperty(KEY_EDITOR_FONT_SIZE)?.toIntOrNull()?.coerceIn(12, 28) ?: 16,
                showWordCount = props.getProperty(KEY_SHOW_WORD_COUNT)?.toBooleanStrictOrNull() ?: true,
                showQuickTools = props.getProperty(KEY_SHOW_QUICK_TOOLS)?.toBooleanStrictOrNull() ?: false,
                showSecondaryActions = props.getProperty(KEY_SHOW_SECONDARY_ACTIONS)?.toBooleanStrictOrNull() ?: true,
                showItemMetadata = props.getProperty(KEY_SHOW_ITEM_METADATA)?.toBooleanStrictOrNull() ?: true,
                maxHistoryItems = props.getProperty(KEY_MAX_HISTORY_ITEMS)?.toIntOrNull()?.coerceAtLeast(0) ?: 50,
                ignoreDuplicates = props.getProperty(KEY_IGNORE_DUPLICATES)?.toBooleanStrictOrNull() ?: true
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun writeSettingsFile(file: File, settings: CopyPadSettings): Boolean {
        return try {
            file.parentFile?.mkdirs()
            val props = Properties().apply {
                setProperty(KEY_AUTO_COPY_ON_EXIT, settings.autoCopyOnExit.toString())
                setProperty(KEY_CAPTURE_EXTERNAL, settings.captureExternalCopies.toString())
                setProperty(KEY_AUTO_CLEAR_AFTER_COPY, settings.autoClearAfterCopy.toString())
                setProperty(KEY_TRIM_WHITESPACE, settings.trimWhitespaceOnCopy.toString())
                setProperty(KEY_EDITOR_FONT_SIZE, settings.editorFontSizeSp.toString())
                setProperty(KEY_SHOW_WORD_COUNT, settings.showWordCount.toString())
                setProperty(KEY_SHOW_QUICK_TOOLS, settings.showQuickTools.toString())
                setProperty(KEY_SHOW_SECONDARY_ACTIONS, settings.showSecondaryActions.toString())
                setProperty(KEY_SHOW_ITEM_METADATA, settings.showItemMetadata.toString())
                setProperty(KEY_MAX_HISTORY_ITEMS, settings.maxHistoryItems.toString())
                setProperty(KEY_IGNORE_DUPLICATES, settings.ignoreDuplicates.toString())
            }
            FileOutputStream(file).use { fos ->
                OutputStreamWriter(fos, Charsets.UTF_8).use { writer ->
                    props.store(writer, "CopyPad Settings")
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    internal fun serializeItemsToXml(items: List<ClippingItem>): String {
        val writer = StringWriter()
        val serializer = Xml.newSerializer()
        serializer.setOutput(writer)
        serializer.startDocument("UTF-8", true)
        serializer.text("\n")
        serializer.startTag("", XML_TAG_ROOT)
        serializer.attribute("", XML_ATTR_VERSION, "1")
        for (item in items) {
            serializer.text("\n  ")
            serializer.startTag("", XML_TAG_ITEM)
            serializer.attribute("", XML_ATTR_ID, sanitizeXmlText(item.id))
            serializer.attribute("", XML_ATTR_TIMESTAMP, item.timestamp.toString())
            serializer.attribute("", XML_ATTR_SOURCE, sanitizeXmlText(item.source))
            serializer.text(sanitizeXmlText(item.text))
            serializer.endTag("", XML_TAG_ITEM)
        }
        serializer.text("\n")
        serializer.endTag("", XML_TAG_ROOT)
        serializer.text("\n")
        serializer.endDocument()
        return writer.toString()
    }

    internal fun parseItemsFromXml(xmlContent: String): List<ClippingItem> {
        if (xmlContent.isBlank()) return emptyList()
        val items = mutableListOf<ClippingItem>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(xmlContent.reader())

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.name == XML_TAG_ITEM) {
                val id = parser.getAttributeValue(null, XML_ATTR_ID)
                    ?: "${System.currentTimeMillis()}_${items.size}"
                val timestamp = parser.getAttributeValue(null, XML_ATTR_TIMESTAMP)?.toLongOrNull()
                    ?: System.currentTimeMillis()
                val source = parser.getAttributeValue(null, XML_ATTR_SOURCE) ?: "Copy"
                val text = parser.nextText()
                items.add(
                    ClippingItem(
                        id = id,
                        text = text,
                        timestamp = timestamp,
                        source = source
                    )
                )
            }
            eventType = parser.next()
        }
        return items
    }

    private fun readClipboardXml(file: File): List<ClippingItem> {
        if (!file.exists() || !file.canRead()) return emptyList()
        return try {
            val xmlContent = file.readText(Charsets.UTF_8)
            parseItemsFromXml(xmlContent)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeClipboardXml(file: File, items: List<ClippingItem>): Boolean {
        return try {
            file.parentFile?.mkdirs()
            val xmlContent = serializeItemsToXml(items)
            file.writeText(xmlContent, Charsets.UTF_8)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Strips illegal XML 1.0 control characters and unpaired surrogates while preserving
     * tabs, newlines, carriage returns, and all valid Unicode code points (including emojis).
     */
    private fun sanitizeXmlText(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val codePoint = input.codePointAt(i)
            val charCount = Character.charCount(codePoint)
            val isValidXmlChar = codePoint == 0x9 ||
                codePoint == 0xA ||
                codePoint == 0xD ||
                (codePoint in 0x20..0xD7FF) ||
                (codePoint in 0xE000..0xFFFD) ||
                (codePoint in 0x10000..0x10FFFF)
            if (isValidXmlChar) {
                sb.appendCodePoint(codePoint)
            }
            i += charCount
        }
        return sb.toString()
    }
}
