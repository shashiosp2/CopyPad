package com.example.model

data class CopyPadSettings(
    val autoCopyOnExit: Boolean = true,
    val captureExternalCopies: Boolean = true,
    val autoClearAfterCopy: Boolean = false,
    val trimWhitespaceOnCopy: Boolean = false,
    val editorFontSizeSp: Int = 16,
    val showWordCount: Boolean = true,
    val showQuickTools: Boolean = false,
    val showSecondaryActions: Boolean = true,
    val showItemMetadata: Boolean = true,
    val maxHistoryItems: Int = 50, // 0 means unlimited
    val ignoreDuplicates: Boolean = true
)
