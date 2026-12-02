package com.example

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CopyPadStorage
import com.example.model.ClippingItem
import com.example.model.CopyPadSettings
import com.example.viewmodel.CopyPadViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("CopyPad", appName)
    }

    @Test
    fun `auto copy on exit copies non-empty text to clipboard`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = CopyPadViewModel(context)
        val testText = "Line 1: Important meeting notes\nLine 2: Action items\nLine 3: Follow up"

        viewModel.updateText(testText)
        assertEquals(testText, viewModel.text.value)

        viewModel.handleAppExit(context)

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertNotNull(clipboard.primaryClip)
        assertEquals(testText, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test
    fun `settings and multiline clipboard xml round trip to dot files`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "test_sdcard_${System.nanoTime()}").apply { mkdirs() }
        val settingsFile = File(tempDir, ".copypad")
        val clipboardFile = File(tempDir, ".copypad_clipboard")

        val storage = CopyPadStorage(
            context = context,
            externalSettingsFile = settingsFile,
            externalClipboardFile = clipboardFile,
            permissionCheck = { true }
        )

        val customSettings = CopyPadSettings(
            autoCopyOnExit = false,
            captureExternalCopies = true,
            autoClearAfterCopy = true,
            trimWhitespaceOnCopy = true,
            editorFontSizeSp = 19,
            showWordCount = false,
            showQuickTools = true,
            showSecondaryActions = false,
            showItemMetadata = true,
            maxHistoryItems = 100,
            ignoreDuplicates = false
        )
        assertTrue(storage.saveSettings(customSettings))
        assertTrue(settingsFile.exists())
        assertEquals(customSettings, storage.loadSettings())

        val multilineText = "First line with <xml> & \"quotes\"\nSecond line\nThird line\nFourth line"
        val items = listOf(
            ClippingItem(
                id = "id_1",
                text = multilineText,
                timestamp = 1700000000000L,
                source = "Other App"
            ),
            ClippingItem(
                id = "id_2",
                text = "Simple single line",
                timestamp = 1699999000000L,
                source = "Manual Copy"
            )
        )
        assertTrue(storage.saveClipboardHistory(items))
        assertTrue(clipboardFile.exists())

        val rawXml = clipboardFile.readText(Charsets.UTF_8)
        assertTrue(rawXml.contains("<clipboard"))
        assertTrue(rawXml.contains("<item"))

        val loadedItems = storage.loadClipboardHistory()
        assertEquals(2, loadedItems.size)
        assertEquals(multilineText, loadedItems[0].text)
        assertEquals("Other App", loadedItems[0].source)
        assertEquals("Simple single line", loadedItems[1].text)
    }

    @Test
    fun `captures external clipboard text copied from other apps`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = CopyPadViewModel(context)
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        val externalText = "Copied from browser\nSecond line of URL\nThird line"
        clipboard.setPrimaryClip(ClipData.newPlainText("Chrome", externalText))

        val captured = viewModel.checkAndCaptureExternalClipboard(context)
        assertTrue(captured)
        assertEquals(externalText, viewModel.history.value.first().text)
        assertEquals("Other App", viewModel.history.value.first().source)

        // Calling again without a new clip should not duplicate
        val capturedAgain = viewModel.checkAndCaptureExternalClipboard(context)
        assertFalse(capturedAgain)
    }

    @Test
    fun `emojis and zwj sequences are preserved in clipboard xml`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempDir = File(context.cacheDir, "test_emoji_${System.nanoTime()}").apply { mkdirs() }
        val settingsFile = File(tempDir, ".copypad")
        val clipboardFile = File(tempDir, ".copypad_clipboard")

        val storage = CopyPadStorage(
            context = context,
            externalSettingsFile = settingsFile,
            externalClipboardFile = clipboardFile,
            permissionCheck = { true }
        )

        val emojiText = "Hello 😀🚀🎉\nThumbs 👍🏽 Family 👨‍👩‍👧‍👦 Flag 🇺🇸\nHearts ❤️✨"
        val item = ClippingItem(
            id = "emoji_1",
            text = emojiText,
            timestamp = 1700000000000L,
            source = "Manual Copy"
        )

        assertTrue(storage.saveClipboardHistory(listOf(item)))
        val loaded = storage.loadClipboardHistory()
        assertEquals(1, loaded.size)
        assertEquals(emojiText, loaded[0].text)
    }
}
