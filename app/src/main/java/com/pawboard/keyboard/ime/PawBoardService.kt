package com.pawboard.keyboard.ime

import android.Manifest
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import com.pawboard.keyboard.MainActivity
import com.pawboard.keyboard.config.ConfigRepository
import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.SaveResult
import com.pawboard.keyboard.data.ClipboardStore
import com.pawboard.keyboard.data.ImageClip
import com.pawboard.keyboard.data.MediaItem
import com.pawboard.keyboard.data.MediaLibrary
import com.pawboard.keyboard.data.MediaSuggester
import com.pawboard.keyboard.data.ScreenshotFetchResult
import com.pawboard.keyboard.data.TextShortcutStore
import com.pawboard.keyboard.engine.CjkDictionaryLoader
import com.pawboard.keyboard.engine.GlideDecoder
import com.pawboard.keyboard.engine.InputComposer
import com.pawboard.keyboard.engine.UndoStack
import com.pawboard.keyboard.engine.UserLanguageModel
import com.pawboard.keyboard.engine.UserLanguageRepository
import com.pawboard.keyboard.layout.KeyRect
import com.pawboard.keyboard.layout.KeyboardPage
import com.pawboard.keyboard.translate.InlineTranslator
import com.pawboard.keyboard.translate.TranslateTarget
import com.pawboard.keyboard.view.KeyboardActionListener
import com.pawboard.keyboard.view.PawKeyboardView
import java.io.File
import java.util.concurrent.Executors

class PawBoardService : InputMethodService(), KeyboardActionListener {
    private lateinit var repository: ConfigRepository
    private lateinit var lmRepo: UserLanguageRepository
    private lateinit var shortcutStore: TextShortcutStore
    private lateinit var clipboardStore: ClipboardStore
    private lateinit var mediaLibrary: MediaLibrary
    private lateinit var clipboardManager: ClipboardManager

    private var keyboardView: PawKeyboardView? = null
    private var currentConfig: KeyboardConfig = KeyboardConfig()
    private lateinit var composer: InputComposer
    private val undoStack = UndoStack()
    @Volatile private var cachedStickers: List<MediaItem> = emptyList()
    @Volatile private var cachedGifs: List<MediaItem> = emptyList()
    private var recentContext: String = ""

    private var isSensitiveField = false
    private var isNumericField = false
    private var lastSpaceTapMs = 0L
    private var lastKeystrokeMs = 0L
    private var editorSyncPending = true
    private var freshAfterCursorMove = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var isVoiceListening = false
    private var lastTranslateHadSelection = false
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val configListener: (KeyboardConfig) -> Unit = { updated ->
        currentConfig = updated
        if (composer.mode != updated.typing.inputMode) {
            val action = composer.switchMode(updated.typing.inputMode)
            applyOutputAction(action)
        }
        composer.learningEnabled = updated.typing.learnUserStyle && !isSensitiveField
        composer.autoExpandShortcuts = updated.typing.autoExpandShortcuts
        composer.modernTonePlacement = updated.typing.modernTonePlacement
        composer.stopDiacriticsForNonVietnamese = updated.typing.stopDiacriticsForNonVietnamese
        keyboardView?.applyConfig(updated)
    }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (!currentConfig.typing.captureClipboardHistory) return@OnPrimaryClipChangedListener
        ioExecutor.execute {
            clipboardStore.captureFromPrimaryClip(clipboardManager)
            pushClipboardAndMediaToView()
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = ConfigRepository(this)
        lmRepo = UserLanguageRepository(this)
        shortcutStore = TextShortcutStore(this)
        clipboardStore = ClipboardStore(this)
        mediaLibrary = MediaLibrary(this)
        clipboardManager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager

        currentConfig = repository.load().config
        composer = InputComposer(currentConfig.typing.inputMode, lmRepo.load()).apply {
            learningEnabled = currentConfig.typing.learnUserStyle
            autoExpandShortcuts = currentConfig.typing.autoExpandShortcuts
            modernTonePlacement = currentConfig.typing.modernTonePlacement
            stopDiacriticsForNonVietnamese = currentConfig.typing.stopDiacriticsForNonVietnamese
            shortcuts = shortcutStore.load()
        }
        repository.addListener(configListener)
        CjkDictionaryLoader.ensureLoadedAsync(this)
        runCatching { clipboardManager.addPrimaryClipChangedListener(clipListener) }
    }

    override fun onCreateInputView(): View {
        val view = PawKeyboardView(this).apply {
            listener = this@PawBoardService
            setMascotFileProvider { fileName -> repository.getMascotFile(fileName) }
            setMediaResolvers(
                mediaResolver = { item -> mediaLibrary.getMediaFile(item) },
                clipImageResolver = { clip -> clipboardStore.getImageFile(clip.fileName) }
            )
            applyConfig(currentConfig)
        }
        keyboardView = view
        pushClipboardAndMediaToView()
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        currentConfig = repository.load().config
        isSensitiveField = info != null && UserLanguageModel.isSensitiveInputType(info.inputType)
        val inputClass = (info?.inputType ?: 0) and android.text.InputType.TYPE_MASK_CLASS
        isNumericField = inputClass == android.text.InputType.TYPE_CLASS_NUMBER ||
            inputClass == android.text.InputType.TYPE_CLASS_PHONE
        composer.learningEnabled = currentConfig.typing.learnUserStyle && !isSensitiveField
        composer.autoExpandShortcuts = currentConfig.typing.autoExpandShortcuts
        composer.modernTonePlacement = currentConfig.typing.modernTonePlacement
        composer.stopDiacriticsForNonVietnamese = currentConfig.typing.stopDiacriticsForNonVietnamese
        composer.shortcuts = shortcutStore.load()
        if (!restarting) {
            composer.reset()
            undoStack.clear()
            recentContext = ""
        }
        editorSyncPending = true
        freshAfterCursorMove = true
        lastKeystrokeMs = 0L
        if (composer.mode != currentConfig.typing.inputMode) {
            composer.switchMode(currentConfig.typing.inputMode)
        }
        keyboardView?.closeDrawers()
        keyboardView?.applyConfig(currentConfig)
        keyboardView?.setDefaultPage(if (isNumericField) KeyboardPage.NUMBER_PAD else KeyboardPage.ALPHA)
        keyboardView?.setEnterLabel(resolveEnterLabel(info))
        keyboardView?.setComposingState("", emptyList())
        keyboardView?.setCanUndo(undoStack.canUndo)
        keyboardView?.setSuggestedMedia(emptyList())
        updateAutoShift(info)
        keyboardView?.post { keyboardView?.triggerWelcomeGreeting() }
        if (currentConfig.typing.captureClipboardHistory) {
            ioExecutor.execute {
                clipboardStore.captureFromPrimaryClip(clipboardManager)
                if (clipboardStore.hasFullImageAccessPermission()) {
                    clipboardStore.fetchLatestScreenshotDetailed()
                }
                pushClipboardAndMediaToView()
            }
        } else {
            pushClipboardAndMediaToView()
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        if (!restarting && ::composer.isInitialized) {
            composer.reset()
        }
    }

    override fun onFinishInput() {
        if (::composer.isInitialized) {
            composer.reset()
        }
        undoStack.clear()
        recentContext = ""
        keyboardView?.setCanUndo(false)
        keyboardView?.setSuggestedMedia(emptyList())
        super.onFinishInput()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        // ALWAYS force-sync before flushing so an external Send button never gets its last word re-stamped!
        syncComposerWithEditor(force = true)
        if (composer.isComposing) {
            val mode = composer.mode
            composer.flush(learn = composer.learningEnabled)
            if (mode == InputMode.VI_TELEX || mode == InputMode.EN_QWERTY || mode == InputMode.KO_HANGUL) {
                // Text is already in the editor composing span — ONLY finishComposingText(), NEVER commitText()!
                currentInputConnection?.finishComposingText()
            }
        }
        lmRepo.saveAsync(composer.languageModel)
        stopVoiceInput()
        keyboardView?.setComposingState("", emptyList())
        super.onFinishInputView(finishingInput)
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        val hasStaleComposingSpan = candidatesStart >= 0 && candidatesEnd > candidatesStart &&
            (newSelStart != newSelEnd || newSelStart != candidatesEnd || newSelEnd != candidatesEnd)
        if (composer.isComposing && shouldResetComposerOnSelection(
                oldSelStart = oldSelStart,
                newSelStart = newSelStart,
                newSelEnd = newSelEnd,
                candidatesStart = candidatesStart,
                candidatesEnd = candidatesEnd
            )
        ) {
            composer.reset()
            currentInputConnection?.finishComposingText()
            freshAfterCursorMove = true
            editorSyncPending = true
            keyboardView?.setComposingState("", emptyList())
        } else if (hasStaleComposingSpan) {
            // Host app still holds a composing span away from cursor (e.g. after dragging cursor handle):
            // clear it immediately so the next typed letter inserts instead of replacing the whole text!
            currentInputConnection?.finishComposingText()
            freshAfterCursorMove = true
        } else if (candidatesStart < 0 && composer.isComposing) {
            editorSyncPending = true
        }
    }

    override fun onDestroy() {
        stopVoiceInput()
        runCatching { clipboardManager.removePrimaryClipChangedListener(clipListener) }
        repository.removeListener(configListener)
        repository.dispose()
        lmRepo.saveAsync(composer.languageModel)
        ioExecutor.shutdownNow()
        keyboardView?.release()
        keyboardView = null
        super.onDestroy()
    }

    // ---- Typing actions ----
    override fun onTextKey(text: String) {
        syncComposerWithEditor()
        lastKeystrokeMs = System.currentTimeMillis()
        lastSpaceTapMs = 0L
        val wasComposing = composer.isComposing
        val action = composer.processTextKey(text)
        if (!isSensitiveField && action.commitText.isNotEmpty()) {
            undoStack.recordInsert(action.commitText)
            appendRecentContext(action.commitText)
        }
        applyOutputAction(action, wasComposing)
        keyboardView?.setCanUndo(undoStack.canUndo)
        updateMediaSuggestions(action.composingText)
    }

    override fun onSpace() {
        syncComposerWithEditor()
        val now = System.currentTimeMillis()
        lastKeystrokeMs = now
        val ic = currentInputConnection
        if (currentConfig.typing.doubleSpacePeriod &&
            !composer.isComposing &&
            now - lastSpaceTapMs in 80L..340L &&
            ic != null
        ) {
            val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
            if (before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(". ", 1)
                if (!isSensitiveField) {
                    undoStack.recordReplace(" ", ". ")
                }
                lastSpaceTapMs = 0L
                keyboardView?.setComposingState("", emptyList())
                keyboardView?.setCanUndo(undoStack.canUndo)
                return
            }
        }
        lastSpaceTapMs = now
        val wasComposing = composer.isComposing
        val rawBefore = if (wasComposing) composer.composingText else ""
        val mode = composer.mode
        val action = composer.processSpace()
        if (!isSensitiveField && action.commitText.isNotEmpty()) {
            if (wasComposing && action.commitText != "$rawBefore " &&
                (mode == InputMode.VI_TELEX || mode == InputMode.EN_QWERTY)
            ) {
                // Shortcut auto-expansion: Undo restores raw trigger text!
                undoStack.recordReplace(rawBefore, action.commitText)
            } else {
                undoStack.recordInsert(action.commitText)
            }
            appendRecentContext(action.commitText)
        }
        if (wasComposing && ic != null &&
            (mode == InputMode.VI_TELEX || mode == InputMode.EN_QWERTY || mode == InputMode.KO_HANGUL) &&
            action.commitText == "$rawBefore "
        ) {
            // Word is already displayed in the editor — finishComposingText() + append ONLY " "
            // so even if a chat app dropped the composing span, the last word is NEVER duplicated!
            ic.beginBatchEdit()
            ic.finishComposingText()
            ic.commitText(" ", 1)
            ic.endBatchEdit()
            freshAfterCursorMove = false
            keyboardView?.setComposingState(action.previewLabel.ifEmpty { action.composingText }, action.candidates)
        } else {
            applyOutputAction(action, wasComposing)
        }
        keyboardView?.setCanUndo(undoStack.canUndo)
        updateMediaSuggestions("")
        updateAutoShift(currentInputEditorInfo)
    }

    override fun onBackspace(isRepeat: Boolean) {
        if (!isRepeat) syncComposerWithEditor()
        lastKeystrokeMs = System.currentTimeMillis()
        lastSpaceTapMs = 0L
        val wasComposing = composer.isComposing
        val action = composer.processBackspace()
        if (action.deleteSurrounding) {
            val ic = currentInputConnection ?: return
            val selected = ic.getSelectedText(0)
            if (!selected.isNullOrEmpty()) {
                if (!isSensitiveField) {
                    undoStack.recordReplace(selected.toString(), "")
                }
                ic.commitText("", 1)
                keyboardView?.setComposingState("", emptyList())
                keyboardView?.setCanUndo(undoStack.canUndo)
            } else {
                val beforeDelete = ic.getTextBeforeCursor(33, 0)?.toString().orEmpty()
                val afterDeleteExpected = if (beforeDelete.isNotEmpty()) beforeDelete.dropLast(1) else ""
                val recomposeCandidate = if (!isRepeat && !isSensitiveField && composer.mode == InputMode.VI_TELEX) {
                    extractTrailingComposingWord(afterDeleteExpected)
                } else ""
                if (recomposeCandidate.isNotEmpty() && beforeDelete.isNotEmpty()) {
                    ic.beginBatchEdit()
                    ic.finishComposingText()
                    ic.deleteSurroundingText(1 + recomposeCandidate.length, 0)
                    val restored = composer.restoreComposingWord(recomposeCandidate)
                    ic.setComposingText(restored.composingText, 1)
                    ic.endBatchEdit()
                    freshAfterCursorMove = false
                    keyboardView?.setComposingState(restored.previewLabel.ifEmpty { restored.composingText }, restored.candidates)
                } else {
                    if (!isSensitiveField && beforeDelete.isNotEmpty()) {
                        undoStack.recordSingleBackspace(beforeDelete.last().toString())
                    }
                    ic.deleteSurroundingText(1, 0)
                    keyboardView?.setComposingState("", emptyList())
                    keyboardView?.setCanUndo(undoStack.canUndo)
                }
            }
        } else {
            applyOutputAction(action, wasComposing)
        }
    }

    override fun onDeleteWord() {
        lastSpaceTapMs = 0L
        if (composer.isComposing) {
            val erased = composer.composingText
            composer.reset()
            currentInputConnection?.let { ic ->
                ic.setComposingText("", 1)
                ic.finishComposingText()
            }
            if (!isSensitiveField && erased.isNotEmpty()) {
                undoStack.recordReplace(erased, "")
            }
            keyboardView?.setComposingState("", emptyList())
            keyboardView?.setCanUndo(undoStack.canUndo)
            return
        }
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            if (!isSensitiveField) {
                undoStack.recordReplace(selected.toString(), "")
            }
            ic.commitText("", 1)
            keyboardView?.setCanUndo(undoStack.canUndo)
            return
        }
        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
        var idx = before.length
        while (idx > 0 && before[idx - 1].isWhitespace()) idx--
        while (idx > 0 && !before[idx - 1].isWhitespace()) idx--
        val count = before.length - idx
        if (count > 0) {
            if (!isSensitiveField) {
                undoStack.recordReplace(before.substring(idx), "")
            }
            ic.deleteSurroundingText(count, 0)
            keyboardView?.setCanUndo(undoStack.canUndo)
        }
    }

    override fun onUndo() {
        val ic = currentInputConnection ?: return
        lastSpaceTapMs = 0L
        if (composer.isComposing) {
            composer.reset()
            ic.setComposingText("", 1)
            ic.finishComposingText()
            freshAfterCursorMove = true
            editorSyncPending = true
            keyboardView?.setComposingState("", emptyList())
            keyboardView?.setCanUndo(undoStack.canUndo)
            return
        }
        val entry = undoStack.pop() ?: run {
            keyboardView?.setCanUndo(false)
            return
        }
        if (entry.insertedText.isNotEmpty()) {
            val before = runCatching {
                ic.getTextBeforeCursor(entry.insertedText.length, 0)?.toString()
            }.getOrNull()
            if (before != entry.insertedText) {
                undoStack.clear()
                keyboardView?.setCanUndo(false)
                showToast("Không hoàn tác được do vị trí con trỏ đã thay đổi.")
                return
            }
        }
        ic.beginBatchEdit()
        ic.finishComposingText()
        if (entry.insertedText.isNotEmpty()) {
            ic.deleteSurroundingText(entry.insertedText.length, 0)
        }
        if (entry.deletedText.isNotEmpty()) {
            ic.commitText(entry.deletedText, 1)
        }
        ic.endBatchEdit()
        freshAfterCursorMove = true
        editorSyncPending = true
        recentContext = ""
        keyboardView?.setComposingState("", emptyList())
        keyboardView?.setCanUndo(undoStack.canUndo)
        keyboardView?.setSuggestedMedia(emptyList())
    }

    override fun onEnter() {
        // Force-check editor so tapping Send after an external clear never duplicates the last word!
        syncComposerWithEditor(force = true)
        val wasComposing = composer.isComposing
        val rawBefore = if (wasComposing) composer.composingText else ""
        val mode = composer.mode
        val action = composer.processEnter()
        val ic = currentInputConnection ?: return
        if (wasComposing) {
            val isSameText = (mode == InputMode.VI_TELEX || mode == InputMode.EN_QWERTY || mode == InputMode.KO_HANGUL) &&
                action.commitText == rawBefore
            if (isSameText) {
                // Already in editor! Finalize in-place so Messenger/Zalo/HyperOS can NEVER duplicate it!
                ic.finishComposingText()
            } else if (action.commitText.isNotEmpty()) {
                ic.commitText(action.commitText, 1)
            } else {
                ic.finishComposingText()
            }
        }
        freshAfterCursorMove = true
        editorSyncPending = true
        lastKeystrokeMs = 0L
        recentContext = ""
        keyboardView?.setComposingState("", emptyList())
        keyboardView?.setSuggestedMedia(emptyList())

        val info = currentInputEditorInfo
        val imeAction = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val isMultiLine = (info?.inputType ?: 0) and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        if (!isMultiLine && imeAction != EditorInfo.IME_ACTION_NONE && imeAction != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(imeAction)
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
            updateAutoShift(info)
        }
    }

    override fun onCandidateSelected(candidate: String) {
        syncComposerWithEditor()
        val action = composer.selectCandidate(candidate)
        if (!isSensitiveField && action.commitText.isNotEmpty()) {
            undoStack.recordInsert(action.commitText)
            appendRecentContext(action.commitText)
        }
        applyOutputAction(action)
        keyboardView?.setCanUndo(undoStack.canUndo)
        updateMediaSuggestions(action.composingText)
    }

    override fun onLanguageSwitched(nextMode: InputMode) {
        val ic = currentInputConnection
        syncComposerWithEditor(force = true)
        val prevMode = composer.mode
        val flushed = composer.switchMode(nextMode)
        if (ic != null) {
            if ((prevMode == InputMode.ZH_PINYIN || prevMode == InputMode.JA_ROMAJI) && flushed.commitText.isNotEmpty()) {
                ic.commitText(flushed.commitText, 1)
            } else {
                ic.finishComposingText()
            }
        }
        keyboardView?.setComposingState("", emptyList())
        val updated = currentConfig.copy(typing = currentConfig.typing.copy(inputMode = nextMode))
        currentConfig = repository.saveAsync(updated)
        keyboardView?.applyConfig(currentConfig)
    }

    override fun onSwitchSystemIme() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (!switchToNextInputMethod(false)) {
                imm.showInputMethodPicker()
            }
        } else {
            imm.showInputMethodPicker()
        }
    }

    override fun onOpenStudio(tabHint: String?) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (tabHint != null) putExtra(MainActivity.EXTRA_OPEN_TAB, tabHint)
        }
        startActivity(intent)
    }

    override fun onConfigChanged(newConfig: KeyboardConfig) {
        currentConfig = repository.saveAsync(newConfig)
        keyboardView?.applyConfig(currentConfig)
    }

    override fun onEmojiSelected(emoji: String) {
        val ic = currentInputConnection ?: return
        syncComposerWithEditor(force = true)
        val mode = composer.mode
        val flushed = composer.flush(learn = composer.learningEnabled)
        val committedEmoji = if (flushed.isNotEmpty() && (mode == InputMode.ZH_PINYIN || mode == InputMode.JA_ROMAJI)) {
            ic.commitText(flushed + emoji, 1)
            flushed + emoji
        } else {
            ic.beginBatchEdit()
            ic.finishComposingText()
            ic.commitText(emoji, 1)
            ic.endBatchEdit()
            emoji
        }
        if (!isSensitiveField) {
            undoStack.recordInsert(committedEmoji)
            keyboardView?.setCanUndo(undoStack.canUndo)
        }
        ioExecutor.execute {
            mediaLibrary.recordEmoji(emoji)
            pushClipboardAndMediaToView()
        }
    }

    override fun onKaomojiSelected(kaomoji: String) {
        val ic = currentInputConnection ?: return
        syncComposerWithEditor(force = true)
        val mode = composer.mode
        val flushed = composer.flush(learn = composer.learningEnabled)
        val committedKaomoji = if (flushed.isNotEmpty() && (mode == InputMode.ZH_PINYIN || mode == InputMode.JA_ROMAJI)) {
            ic.commitText(flushed + kaomoji, 1)
            flushed + kaomoji
        } else {
            ic.beginBatchEdit()
            ic.finishComposingText()
            ic.commitText(kaomoji, 1)
            ic.endBatchEdit()
            kaomoji
        }
        if (!isSensitiveField) {
            undoStack.recordInsert(committedKaomoji)
            keyboardView?.setCanUndo(undoStack.canUndo)
        }
        keyboardView?.setComposingState("", emptyList())
    }

    override fun onCursorMove(delta: Int) {
        val ic = currentInputConnection ?: return
        if (composer.isComposing) {
            syncComposerWithEditor(force = true)
            if (composer.isComposing) {
                val mode = composer.mode
                val flushed = composer.flush(learn = false)
                if ((mode == InputMode.ZH_PINYIN || mode == InputMode.JA_ROMAJI) && flushed.isNotEmpty()) {
                    ic.commitText(flushed, 1)
                }
            }
            keyboardView?.setComposingState("", emptyList())
        }
        // Always clear any residual composing span before moving cursor so subsequent typing inserts safely!
        ic.finishComposingText()
        freshAfterCursorMove = true
        editorSyncPending = true
        lastKeystrokeMs = 0L

        val movedBySelection = runCatching {
            val extracted = ic.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) ?: return@runCatching false
            val text = extracted.text ?: return@runCatching false
            val selStart = extracted.selectionStart
            val selEnd = extracted.selectionEnd
            if (selStart < 0 || selEnd < 0) return@runCatching false
            val base = if (delta > 0) maxOf(selStart, selEnd) else minOf(selStart, selEnd)
            val next = computeCursorOffset(text, base, delta)
            val absNext = (extracted.startOffset + next).coerceAtLeast(0)
            if (next != base || selStart != selEnd) {
                ic.setSelection(absNext, absNext)
            }
            true
        }.getOrDefault(false)
        if (!movedBySelection) {
            val keyCode = if (delta > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    // ---- Clipboard & Screenshot actions ----
    override fun onRequestClipboardRefresh() {
        ioExecutor.execute {
            if (currentConfig.typing.captureClipboardHistory) {
                clipboardStore.captureFromPrimaryClip(clipboardManager)
                if (clipboardStore.hasFullImageAccessPermission()) {
                    clipboardStore.fetchLatestScreenshotDetailed()
                }
            }
            pushClipboardAndMediaToView()
        }
    }

    override fun onPasteTextClip(text: String) {
        val ic = currentInputConnection ?: return
        syncComposerWithEditor(force = true)
        val mode = composer.mode
        val flushed = composer.flush(learn = false)
        val committedPaste = if (flushed.isNotEmpty() && (mode == InputMode.ZH_PINYIN || mode == InputMode.JA_ROMAJI)) {
            ic.commitText(flushed + text, 1)
            flushed + text
        } else {
            ic.beginBatchEdit()
            ic.finishComposingText()
            ic.commitText(text, 1)
            ic.endBatchEdit()
            text
        }
        if (!isSensitiveField && committedPaste.isNotEmpty()) {
            undoStack.recordInsert(committedPaste)
            keyboardView?.setCanUndo(undoStack.canUndo)
        }
        keyboardView?.setComposingState("", emptyList())
    }

    override fun onTogglePinClip(id: String) {
        ioExecutor.execute {
            clipboardStore.togglePin(id)
            pushClipboardAndMediaToView()
        }
    }

    override fun onDeleteTextClip(id: String) {
        ioExecutor.execute {
            clipboardStore.deleteTextClip(id)
            pushClipboardAndMediaToView()
        }
    }

    override fun onClearUnpinnedClips() {
        ioExecutor.execute {
            clipboardStore.clearUnpinned()
            pushClipboardAndMediaToView()
        }
    }

    override fun onPasteImageClip(clip: ImageClip) {
        val file = clipboardStore.getImageFile(clip.fileName) ?: return
        sendImageViaCommitContent(file, clip.mimeType, clip.label)
    }

    override fun onDeleteImageClip(id: String) {
        ioExecutor.execute {
            clipboardStore.deleteImageClip(id)
            pushClipboardAndMediaToView()
        }
    }

    override fun onRequestLatestScreenshot() {
        ioExecutor.execute {
            // 1. Always check active primary clipboard for a freshly copied image first
            if (currentConfig.typing.captureClipboardHistory) {
                clipboardStore.captureFromPrimaryClip(clipboardManager)
            }
            if (!clipboardStore.hasImageAccessPermission()) {
                pushClipboardAndMediaToView()
                showToast("Hãy cấp quyền Ảnh trong SolarBoard Studio → Tiện ích.")
                mainHandler.post { onOpenStudio("tools") }
                return@execute
            }
            val result = clipboardStore.fetchLatestScreenshotDetailed()
            pushClipboardAndMediaToView()
            when (result) {
                is ScreenshotFetchResult.Saved -> {
                    showToast(
                        if (result.alreadyExists) "Ảnh chụp mới nhất đã có sẵn bên dưới — chạm để dán!"
                        else "Đã lấy ảnh chụp màn hình mới nhất — chạm để dán!"
                    )
                }
                is ScreenshotFetchResult.PartialAccessEmpty -> {
                    showToast("Đang ở quyền 'Chỉ ảnh đã chọn'. Hãy bật 'Cho phép tất cả' trong Cài đặt ứng dụng!")
                }
                is ScreenshotFetchResult.EmptyGallery -> {
                    showToast("Kho ảnh trống hoặc HyperOS đang ẩn ảnh khỏi app.")
                }
                is ScreenshotFetchResult.NoPermission -> {
                    showToast("Chưa có quyền đọc ảnh.")
                }
                is ScreenshotFetchResult.Failed -> {
                    showToast(result.reason)
                }
            }
        }
    }

    override fun onSendMediaItem(item: MediaItem) {
        val file = mediaLibrary.getMediaFile(item) ?: return
        sendImageViaCommitContent(file, item.mimeType, item.label)
        recentContext = ""
        keyboardView?.setSuggestedMedia(emptyList())
    }

    override fun onGlideTrail(points: List<GlideDecoder.Point>, keys: List<KeyRect>) {
        if (!currentConfig.typing.glideTypingEnabled) return
        val matches = GlideDecoder.decode(points, keys, composer.languageModel.glideVocabulary(), limit = 5)
        if (matches.isEmpty()) return
        val ic = currentInputConnection ?: return
        val top = matches.first()
        syncComposerWithEditor(force = true)
        composer.reset()
        ic.beginBatchEdit()
        ic.finishComposingText()
        ic.commitText("$top ", 1)
        ic.endBatchEdit()
        if (!isSensitiveField) {
            undoStack.recordInsert("$top ")
            keyboardView?.setCanUndo(undoStack.canUndo)
        }
        composer.languageModel.learnWord(top, composer.learningEnabled)
        freshAfterCursorMove = false
        val suggestions = (matches.drop(1) + composer.languageModel.suggestNextWord(3)).distinct().take(6)
        keyboardView?.setComposingState("", suggestions)
    }

    override fun onToggleVoiceInput() {
        if (isVoiceListening) {
            stopVoiceInput()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            showToast("Hãy cấp quyền Micro trong SolarBoard Studio để dùng gõ giọng nói!")
            onOpenStudio("voice")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showToast("Thiết bị chưa có dịch vụ nhận giọng nói.")
            return
        }
        mainHandler.post {
            runCatching {
                stopVoiceInput()
                val sr = SpeechRecognizer.createSpeechRecognizer(this)
                speechRecognizer = sr
                sr.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isVoiceListening = true
                        keyboardView?.setVoiceListening(true)
                    }
                    override fun onBeginningOfSpeech() = Unit
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() {
                        keyboardView?.setVoiceListening(false)
                    }
                    override fun onError(error: Int) {
                        val msg = when (error) {
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Cần kết nối mạng để nhận giọng nói."
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Chưa nghe rõ, hãy thử nói lại."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Chưa có quyền Micro."
                            else -> "Không nhận diện được giọng nói (mã $error)."
                        }
                        stopVoiceInput()
                        showToast(msg)
                    }
                    override fun onResults(results: Bundle?) {
                        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                        stopVoiceInput()
                        if (text.isNotEmpty()) {
                            val ic = currentInputConnection
                            if (ic != null) {
                                ic.beginBatchEdit()
                                ic.finishComposingText()
                                ic.commitText("$text ", 1)
                                ic.endBatchEdit()
                                if (!isSensitiveField) {
                                    undoStack.recordInsert("$text ")
                                    keyboardView?.setCanUndo(undoStack.canUndo)
                                }
                            }
                            composer.reset()
                            keyboardView?.setComposingState("", emptyList())
                        }
                    }
                    override fun onPartialResults(partialResults: Bundle?) = Unit
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
                val langTag = when (composer.mode) {
                    InputMode.VI_TELEX -> "vi-VN"
                    InputMode.EN_QWERTY -> "en-US"
                    InputMode.ZH_PINYIN -> "zh-CN"
                    InputMode.JA_ROMAJI -> "ja-JP"
                    InputMode.KO_HANGUL -> "ko-KR"
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                isVoiceListening = true
                keyboardView?.setVoiceListening(true)
                sr.startListening(intent)
            }.onFailure {
                stopVoiceInput()
                showToast("Không mở được micro: ${it.message}")
            }
        }
    }

    private fun stopVoiceInput() {
        isVoiceListening = false
        keyboardView?.setVoiceListening(false)
        val sr = speechRecognizer
        speechRecognizer = null
        if (sr != null) {
            runCatching { sr.stopListening() }
            runCatching { sr.cancel() }
            runCatching { sr.destroy() }
        }
    }

    override fun onRequestTranslate(target: TranslateTarget) {
        val ic = currentInputConnection
        val selected = ic?.getSelectedText(0)?.toString()?.trim().orEmpty()
        val rawBefore = ic?.getTextBeforeCursor(200, 0)?.toString()?.trim().orEmpty()
        val source = when {
            selected.isNotEmpty() -> {
                lastTranslateHadSelection = true
                selected
            }
            composer.isComposing -> {
                lastTranslateHadSelection = false
                composer.composingText
            }
            rawBefore.isNotEmpty() -> {
                lastTranslateHadSelection = false
                rawBefore.substringAfterLast('\n').trim()
            }
            else -> {
                lastTranslateHadSelection = false
                ""
            }
        }
        if (source.isEmpty()) {
            keyboardView?.setTranslateState(
                source = "",
                result = "",
                error = "Chưa có chữ để dịch. Hãy gõ hoặc chọn văn bản trước!",
                loading = false,
                target = target
            )
            return
        }
        keyboardView?.setTranslateState(source = source, result = "", error = "", loading = true, target = target)
        ioExecutor.execute {
            val res = InlineTranslator.translate(source, target)
            mainHandler.post {
                res.onSuccess { tr ->
                    keyboardView?.setTranslateState(
                        source = source,
                        result = tr.translatedText,
                        error = "",
                        loading = false,
                        target = target
                    )
                }.onFailure { err ->
                    keyboardView?.setTranslateState(
                        source = source,
                        result = "",
                        error = err.message ?: "Cần mạng để dịch trực tiếp.",
                        loading = false,
                        target = target
                    )
                }
            }
        }
    }

    override fun onInsertTranslation(text: String) {
        val ic = currentInputConnection ?: return
        syncComposerWithEditor(force = true)
        composer.reset()
        ic.beginBatchEdit()
        ic.finishComposingText()
        val inserted = if (lastTranslateHadSelection) {
            ic.commitText(text, 1)
            text
        } else {
            ic.commitText(" $text", 1)
            " $text"
        }
        ic.endBatchEdit()
        if (!isSensitiveField && inserted.isNotEmpty()) {
            undoStack.recordInsert(inserted)
            keyboardView?.setCanUndo(undoStack.canUndo)
        }
        lastTranslateHadSelection = false
        keyboardView?.setComposingState("", emptyList())
    }

    private fun sendImageViaCommitContent(file: File, mimeType: String, description: String) {
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo ?: return
        val supported = EditorInfoCompat.getContentMimeTypes(info)
        val accepts = supported.any { mime ->
            mime.equals(mimeType, ignoreCase = true) ||
                mime.equals("image/*", ignoreCase = true) ||
                (mimeType == "image/gif" && mime.equals("image/gif", ignoreCase = true))
        }
        if (!accepts) {
            showToast("Ô nhập hiện tại không hỗ trợ gửi ảnh/sticker/GIF trực tiếp.")
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val contentInfo = InputContentInfoCompat(
                uri,
                ClipDescription(description, arrayOf(mimeType)),
                null
            )
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
                InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION
            } else 0
            val ok = InputConnectionCompat.commitContent(ic, info, contentInfo, flags, null)
            if (!ok) {
                showToast("Ứng dụng này từ chối nhận tệp media.")
            }
        }.onFailure {
            showToast("Không gửi được ảnh: ${it.message}")
        }
    }

    private fun pushClipboardAndMediaToView() {
        val texts = clipboardStore.loadTextClips()
        val images = clipboardStore.loadImageClips()
        val recents = mediaLibrary.getRecentEmojis()
        val stickers = mediaLibrary.listStickers()
        val gifs = mediaLibrary.listGifs()
        cachedStickers = stickers
        cachedGifs = gifs
        mainHandler.post {
            keyboardView?.setClipboardData(texts, images)
            keyboardView?.setMediaData(recents, stickers, gifs)
        }
    }

    private fun appendRecentContext(text: String) {
        val merged = "$recentContext $text".trim()
        val words = merged.split(Regex("\\s+")).filter { it.isNotEmpty() }
        recentContext = words.takeLast(3).joinToString(" ").takeLast(64)
    }

    private fun updateMediaSuggestions(composingWord: String = composer.composingText) {
        if (!currentConfig.typing.suggestMediaOnType || isSensitiveField || isNumericField) {
            keyboardView?.setSuggestedMedia(emptyList())
            return
        }
        val items = MediaSuggester.suggestItems(
            composingWord = composingWord,
            recentTextBeforeCursor = recentContext,
            stickers = cachedStickers,
            gifs = cachedGifs,
            limit = 2
        )
        keyboardView?.setSuggestedMedia(items)
    }

    private fun showToast(msg: String) {
        mainHandler.post { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    private fun applyOutputAction(action: InputComposer.OutputAction, wasComposing: Boolean = false) {
        val ic = currentInputConnection ?: return
        val hasCommit = action.commitText.isNotEmpty()
        val hasComposing = action.composingText.isNotEmpty()
        if (hasCommit && hasComposing) {
            ic.beginBatchEdit()
            ic.commitText(action.commitText, 1)
            if (freshAfterCursorMove) ic.finishComposingText()
            ic.setComposingText(action.composingText, 1)
            ic.endBatchEdit()
            freshAfterCursorMove = false
        } else if (hasCommit) {
            ic.commitText(action.commitText, 1)
            freshAfterCursorMove = false
        } else if (hasComposing) {
            if (freshAfterCursorMove && !wasComposing) {
                // Guarantee any stale host composing span is closed before starting a new word at cursor!
                ic.beginBatchEdit()
                ic.finishComposingText()
                ic.setComposingText(action.composingText, 1)
                ic.endBatchEdit()
                freshAfterCursorMove = false
            } else {
                ic.setComposingText(action.composingText, 1)
                freshAfterCursorMove = false
            }
        } else if (wasComposing && !composer.isComposing) {
            // CRITICAL: Actually DELETE the last composing character instead of committing it!
            ic.setComposingText("", 1)
            ic.finishComposingText()
            freshAfterCursorMove = false
        }
        keyboardView?.setComposingState(action.previewLabel.ifEmpty { action.composingText }, action.candidates)
    }

    /**
     * Guards against host chat apps (Messenger, Zalo, Telegram, etc.) clearing the EditText
     * when the user taps the app's own Send button without properly clearing composing state.
     * Skips blocking Binder IPC during rapid typing (< 650ms between taps unless flagged).
     */
    private fun syncComposerWithEditor(force: Boolean = false) {
        if (!composer.isComposing) {
            editorSyncPending = false
            return
        }
        val now = System.currentTimeMillis()
        if (!force && !editorSyncPending && lastKeystrokeMs > 0L && (now - lastKeystrokeMs) < 650L) {
            return
        }
        editorSyncPending = false
        val ic = currentInputConnection ?: return
        val composing = composer.composingText
        if (composing.isEmpty()) return
        val before = runCatching { ic.getTextBeforeCursor(composing.length, 0)?.toString() }.getOrNull()
        if (shouldResetComposerOnBeforeCursor(composing, before)) {
            composer.reset()
            keyboardView?.setComposingState("", emptyList())
        }
    }

    private fun updateAutoShift(info: EditorInfo?) {
        if (!currentConfig.typing.autoCapitalize || isNumericField || composer.isComposing) return
        if (composer.mode != InputMode.VI_TELEX && composer.mode != InputMode.EN_QWERTY) return
        val ic = currentInputConnection ?: return
        val inputType = info?.inputType ?: return
        val caps = runCatching { ic.getCursorCapsMode(inputType) }.getOrDefault(0)
        keyboardView?.setAutoShift(caps != 0)
    }

    private fun resolveEnterLabel(info: EditorInfo?): String {
        val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        return when (action) {
            EditorInfo.IME_ACTION_SEND -> "Gửi"
            EditorInfo.IME_ACTION_SEARCH -> "Tìm"
            EditorInfo.IME_ACTION_GO -> "Đi"
            EditorInfo.IME_ACTION_NEXT -> "Tiếp"
            EditorInfo.IME_ACTION_DONE -> "Xong"
            else -> "⏎"
        }
    }

    companion object {
        fun shouldResetComposerOnSelection(
            oldSelStart: Int,
            newSelStart: Int,
            newSelEnd: Int,
            candidatesStart: Int,
            candidatesEnd: Int
        ): Boolean {
            if (candidatesStart < 0 || candidatesEnd <= candidatesStart) return true
            if (newSelStart != newSelEnd) return true
            if (newSelStart != candidatesEnd || newSelEnd != candidatesEnd) return true
            if (oldSelStart > 0 && newSelStart == 0) return true
            return false
        }

        fun shouldResetComposerOnBeforeCursor(composingText: String, textBeforeCursor: String?): Boolean {
            if (composingText.isEmpty() || textBeforeCursor == null) return false
            return !textBeforeCursor.endsWith(composingText)
        }

        fun computeCursorOffset(text: CharSequence, currentPos: Int, delta: Int): Int {
            var pos = currentPos.coerceIn(0, text.length)
            if (delta == 0) return pos
            val step = if (delta > 0) 1 else -1
            repeat(kotlin.math.abs(delta)) {
                val next = runCatching {
                    java.lang.Character.offsetByCodePoints(text, pos, step)
                }.getOrNull() ?: return@repeat
                pos = next.coerceIn(0, text.length)
            }
            return pos
        }

        fun extractTrailingComposingWord(textBeforeCursor: String?): String {
            if (textBeforeCursor.isNullOrEmpty()) return ""
            val word = textBeforeCursor.takeLastWhile { it.isLetter() }
            return if (word.length in 1..18) word else ""
        }
    }
}
