package com.pawboard.keyboard

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.pawboard.keyboard.update.AppUpdater
import com.pawboard.keyboard.update.DownloadResult
import com.pawboard.keyboard.update.UpdateCheckResult
import com.pawboard.keyboard.update.UpdateManifest
import java.util.concurrent.Executors
import com.pawboard.keyboard.config.ConfigRepository
import com.pawboard.keyboard.config.ConfigValidator
import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.MascotPose
import com.pawboard.keyboard.config.MascotSpecies
import com.pawboard.keyboard.config.OneHandedMode
import com.pawboard.keyboard.config.PawPrintStyle
import com.pawboard.keyboard.config.SaveResult
import com.pawboard.keyboard.config.SoundPack
import com.pawboard.keyboard.config.ThemePresets
import com.pawboard.keyboard.data.BackupImportResult
import com.pawboard.keyboard.data.ClipboardStore
import com.pawboard.keyboard.data.FullBackupCodec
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
import com.pawboard.keyboard.engine.UserLanguageRepository
import com.pawboard.keyboard.layout.KeyRect
import com.pawboard.keyboard.ui.ColorPickerDialog
import com.pawboard.keyboard.view.KeyboardActionListener
import com.pawboard.keyboard.view.PawKeyboardView

class MainActivity : AppCompatActivity(), KeyboardActionListener {
    private enum class StudioTab(val title: String) {
        PRESETS("Giao diện"),
        COLORS("Màu sắc"),
        LAYOUT("Bố cục"),
        MASCOT("Linh vật"),
        TYPING("Ngôn ngữ & Âm"),
        TOOLS("Tiện ích")
    }

    private lateinit var repository: ConfigRepository
    private lateinit var lmRepo: UserLanguageRepository
    private lateinit var shortcutStore: TextShortcutStore
    private lateinit var clipboardStore: ClipboardStore
    private lateinit var mediaLibrary: MediaLibrary
    private lateinit var appUpdater: AppUpdater
    private val updateExecutor = Executors.newSingleThreadExecutor()
    private lateinit var config: KeyboardConfig
    private lateinit var previewKeyboard: PawKeyboardView
    private lateinit var testInput: EditText
    private lateinit var statusText: TextView
    private lateinit var tabBarContainer: LinearLayout
    private lateinit var controlsContainer: LinearLayout

    private var activeTab: StudioTab = StudioTab.PRESETS
    private lateinit var previewComposer: InputComposer
    private val previewUndoStack = UndoStack()
    private var lastComposingLen = 0
    private var previewRecentContext = ""
    private var previewStickers: List<MediaItem> = emptyList()
    private var previewGifs: List<MediaItem> = emptyList()
    private var internalPreviewEdit = false
    private var isCheckingUpdate = false
    private var isDownloadingUpdate = false
    private var promptedVersionInSession = -1L
    private var activeUpdateDialog: AlertDialog? = null

    private val pickMascotImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        repository.importCustomMascotImage(uri)
            .onSuccess { newFileName ->
                val oldFile = config.mascot.customImageFileName
                val next = config.copy(
                    mascot = config.mascot.copy(
                        enabled = true,
                        species = MascotSpecies.CUSTOM_IMAGE,
                        customImageFileName = newFileName
                    )
                )
                if (commitConfig(next)) {
                    if (oldFile != null && oldFile != newFileName) {
                        repository.deleteCustomMascotImage(oldFile)
                    }
                    toast("Đã cập nhật ảnh linh vật riêng!")
                    renderControls()
                } else {
                    repository.deleteCustomMascotImage(newFileName)
                }
            }
            .onFailure { err ->
                toast("Không nhập được ảnh: ${err.message}")
            }
    }

    private val pickStickerImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val item = mediaLibrary.importCustomSticker(uri, "Sticker riêng")
        if (item != null) {
            pushPreviewData()
            toast("Đã thêm Sticker riêng vào khay Sticker!")
            renderControls()
        } else {
            toast("Không nhập được ảnh Sticker.")
        }
    }

    private val pickGifFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val item = mediaLibrary.importCustomGif(uri, "GIF")
        if (item != null) {
            pushPreviewData()
            toast("Đã thêm file GIF vào khay GIF!")
            renderControls()
        } else {
            toast("File đã chọn không phải GIF hợp lệ (hoặc vượt quá 12 MB).")
        }
    }

    private val requestImagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val saved = clipboardStore.fetchLatestScreenshot()
            pushPreviewData()
            toast(if (saved != null) "Đã lấy ảnh chụp màn hình mới nhất!" else "Đã cấp quyền, chưa thấy ảnh chụp màn hình.")
        } else {
            toast("Chưa cấp quyền Ảnh — tính năng lấy ảnh chụp màn hình nhanh sẽ tạm tắt.")
        }
        renderControls()
    }

    private val requestVoicePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        toast(
            if (granted) "Đã cấp quyền Micro — chạm icon 🎙 trên bàn phím để gõ giọng nói!"
            else "Chưa cấp quyền Micro."
        )
        renderControls()
    }

    private val importJsonLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val raw = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull()
        if (raw == null) {
            toast("Không đọc được file JSON.")
            return@registerForActivityResult
        }
        when (val res = FullBackupCodec.decode(raw)) {
            is BackupImportResult.Success -> {
                val b = res.bundle
                if (commitConfig(b.config)) {
                    b.languageModel?.let { snap ->
                        previewComposer.languageModel.restore(snap)
                        lmRepo.save(previewComposer.languageModel)
                    }
                    b.shortcuts?.let { sc ->
                        shortcutStore.save(sc)
                        previewComposer.shortcuts = shortcutStore.load()
                    }
                    b.pinnedClips?.let { clips ->
                        clipboardStore.importPinnedTexts(clips)
                    }
                    pushPreviewData()
                    val details = buildList {
                        add("cài đặt")
                        if (b.languageModel != null) add("phong cách gõ (${b.languageModel.unigrams.size} từ)")
                        if (b.shortcuts != null) add("${b.shortcuts.size} cụm viết tắt")
                        if (b.pinnedClips != null) add("${b.pinnedClips.size} clip ghim")
                    }.joinToString(", ")
                    toast("Đã nhập full backup: $details!")
                    renderControls()
                }
            }
            is BackupImportResult.Failure -> {
                AlertDialog.Builder(this)
                    .setTitle("Nhập backup thất bại")
                    .setMessage(res.reason)
                    .setPositiveButton("Đóng", null)
                    .show()
            }
        }
    }

    private val exportJsonLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        val ok = runCatching {
            val payload = FullBackupCodec.encode(
                config = config,
                languageModel = lmRepo.load().snapshot(),
                shortcuts = shortcutStore.load(),
                pinnedClips = clipboardStore.exportPinnedTexts()
            )
            contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(payload) }
        }.isSuccess
        toast(if (ok) "Đã xuất FULL backup (cài đặt + phong cách gõ + viết tắt + ghim)!" else "Xuất JSON thất bại.")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = ConfigRepository(this)
        lmRepo = UserLanguageRepository(this)
        shortcutStore = TextShortcutStore(this)
        clipboardStore = ClipboardStore(this)
        mediaLibrary = MediaLibrary(this)
        appUpdater = AppUpdater(this)
        CjkDictionaryLoader.ensureLoadedAsync(this)

        val loaded = repository.load()
        config = loaded.config
        previewComposer = InputComposer(config.typing.inputMode, lmRepo.load()).apply {
            learningEnabled = config.typing.learnUserStyle
            autoExpandShortcuts = config.typing.autoExpandShortcuts
            modernTonePlacement = config.typing.modernTonePlacement
            stopDiacriticsForNonVietnamese = config.typing.stopDiacriticsForNonVietnamese
            shortcuts = shortcutStore.load()
        }

        handleTabIntent(intent)
        setContentView(buildRootView())
        pushPreviewData()
        loaded.warning?.let { toast(it) }
        refreshImeStatus()
        renderTabs()
        renderControls()
        startUpdateCheck(isAuto = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleTabIntent(intent)
        renderTabs()
        renderControls()
    }

    private fun handleTabIntent(intent: Intent?) {
        when (intent?.getStringExtra(EXTRA_OPEN_TAB)) {
            "media", "tools" -> activeTab = StudioTab.TOOLS
            "mascot" -> activeTab = StudioTab.MASCOT
            "voice" -> {
                activeTab = StudioTab.TYPING
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestVoicePermission.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshImeStatus()
        previewComposer.shortcuts = shortcutStore.load()
        pushPreviewData()
        if (appUpdater.shouldAutoCheck()) {
            startUpdateCheck(isAuto = true)
        }
    }

    override fun onDestroy() {
        activeUpdateDialog?.dismiss()
        activeUpdateDialog = null
        lmRepo.saveAsync(previewComposer.languageModel)
        updateExecutor.shutdownNow()
        previewKeyboard.release()
        repository.dispose()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun pushPreviewData() {
        if (!::previewKeyboard.isInitialized) return
        previewStickers = mediaLibrary.listStickers()
        previewGifs = mediaLibrary.listGifs()
        previewKeyboard.setClipboardData(clipboardStore.loadTextClips(), clipboardStore.loadImageClips())
        previewKeyboard.setMediaData(mediaLibrary.getRecentEmojis(), previewStickers, previewGifs)
    }

    private fun buildRootView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFF5F6FA.toInt())
        }

        // Top header with PROPER status-bar inset handling (fixes Android 15 edge-to-edge overlap!)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(dp(16), dp(14), dp(16), dp(10))
        }
        ViewCompat.setOnApplyWindowInsetsListener(header) { v, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()).top
            v.setPadding(dp(16), topInset + dp(12), dp(16), dp(10))
            insets
        }
        val title = TextView(this).apply {
            text = "SolarBoard Studio"
            textSize = 20f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFF1E222B.toInt())
        }
        statusText = TextView(this).apply {
            textSize = 12.5f
            setTextColor(0xFF667085.toInt())
            setPadding(0, dp(2), 0, dp(8))
        }
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnEnable = makePillButton("1. Bật bàn phím", 0xFFF25C78.toInt(), Color.WHITE) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        val btnSelect = makePillButton("2. Chọn SolarBoard", 0xFFEAEEF5.toInt(), 0xFF283040.toInt()) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showInputMethodPicker()
        }
        btnRow.addView(btnEnable, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(8) })
        btnRow.addView(btnSelect, LinearLayout.LayoutParams(0, dp(38), 1f))

        header.addView(title)
        header.addView(statusText)
        header.addView(btnRow)
        root.addView(header)

        testInput = object : EditText(this) {
            override fun onSelectionChanged(selStart: Int, selEnd: Int) {
                super.onSelectionChanged(selStart, selEnd)
                if (!internalPreviewEdit && ::previewComposer.isInitialized && (previewComposer.isComposing || lastComposingLen > 0)) {
                    previewComposer.reset()
                    lastComposingLen = 0
                    if (::previewKeyboard.isInitialized) {
                        previewKeyboard.setComposingState("", emptyList())
                    }
                }
            }
        }.apply {
            hint = getString(R.string.studio_test_hint)
            textSize = 14f
            setBackgroundColor(Color.WHITE)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            showSoftInputOnFocus = false
        }
        root.addView(testInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        })

        val tabScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(12), dp(6))
        }
        tabBarContainer = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabScroll.addView(tabBarContainer)
        root.addView(tabScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(6)
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        controlsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(16))
        }
        scroll.addView(controlsContainer)
        root.addView(scroll)

        previewKeyboard = PawKeyboardView(this).apply {
            listener = this@MainActivity
            setMascotFileProvider { fileName -> repository.getMascotFile(fileName) }
            setMediaResolvers(
                mediaResolver = { item -> mediaLibrary.getMediaFile(item) },
                clipImageResolver = { clip -> clipboardStore.getImageFile(clip.fileName) }
            )
            applyConfig(config)
        }
        root.addView(
            previewKeyboard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        return root
    }

    private fun refreshImeStatus() {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
        val enabled = imm?.enabledInputMethodList?.any { it.packageName == packageName } == true
        val currentDefault = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        val selected = currentDefault.contains(packageName)
        statusText.text = when {
            selected -> getString(R.string.ime_status_ready)
            enabled -> getString(R.string.ime_status_enabled)
            else -> getString(R.string.ime_status_disabled)
        }
    }

    private fun renderTabs() {
        tabBarContainer.removeAllViews()
        for (tab in StudioTab.entries) {
            val isActive = tab == activeTab
            val chip = TextView(this).apply {
                text = tab.title
                textSize = 13f
                setTypeface(typeface, if (isActive) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (isActive) Color.WHITE else 0xFF475467.toInt())
                setPadding(dp(14), dp(7), dp(14), dp(7))
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(if (isActive) 0xFFF25C78.toInt() else 0xFFEDF0F5.toInt())
                }
                setOnClickListener {
                    activeTab = tab
                    renderTabs()
                    renderControls()
                }
            }
            tabBarContainer.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(8)
            })
        }
    }

    private fun renderControls() {
        controlsContainer.removeAllViews()
        when (activeTab) {
            StudioTab.PRESETS -> renderPresetsTab()
            StudioTab.COLORS -> renderColorsTab()
            StudioTab.LAYOUT -> renderLayoutTab()
            StudioTab.MASCOT -> renderMascotTab()
            StudioTab.TYPING -> renderTypingTab()
            StudioTab.TOOLS -> renderToolsTab()
        }
    }

    private fun renderPresetsTab() {
        addSectionTitle("Bộ giao diện có sẵn")
        for (preset in ThemePresets.all) {
            val selected = config.presetId == preset.id
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(Color.WHITE)
                    setStroke(dp(if (selected) 2 else 1), if (selected) preset.colors.accentBg else 0xFFE6E9EF.toInt())
                }
                setOnClickListener {
                    commitConfig(ThemePresets.applyPreset(config, preset))
                    renderControls()
                }
            }
            val swatch = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(preset.colors.accentBg)
                }
            }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(TextView(this).apply {
                text = preset.name
                textSize = 14.5f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(0xFF1E222B.toInt())
            })
            col.addView(TextView(this).apply {
                text = preset.description
                textSize = 12f
                setTextColor(0xFF667085.toInt())
            })
            card.addView(swatch, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(12) })
            card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            controlsContainer.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            })
        }

        addSectionTitle("Sao lưu Full (Cài đặt + Phong cách gõ + Viết tắt + Ghim)")
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(makePillButton("Xuất Full JSON", 0xFFEAEEF5.toInt(), 0xFF283040.toInt()) {
            exportJsonLauncher.launch("solarboard-full-backup.json")
        }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(8) })
        row.addView(makePillButton("Nhập JSON", 0xFFEAEEF5.toInt(), 0xFF283040.toInt()) {
            importJsonLauncher.launch("application/json")
        }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(8) })
        row.addView(makePillButton("Mặc định", 0xFFFFE5EA.toInt(), 0xFFD94662.toInt()) {
            commitConfig(KeyboardConfig())
            renderControls()
        }, LinearLayout.LayoutParams(0, dp(40), 1f))
        controlsContainer.addView(row)
    }

    private fun renderColorsTab() {
        val c = config.colors
        addSectionTitle("Màu nền & Phím")
        addColorRow("Nền bàn phím", c.keyboardBg) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(keyboardBg = v))) }
        addColorRow("Nền thanh công cụ", c.toolbarBg) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(toolbarBg = v))) }
        addColorRow("Nền phím chữ", c.keyBg) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(keyBg = v))) }
        addColorRow("Màu phím khi nhấn", c.keyPressedBg) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(keyPressedBg = v))) }
        addColorRow("Màu chữ phím", c.keyText) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(keyText = v))) }
        addColorRow("Nền phím chức năng (Shift/⌫)", c.modifierKeyBg) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(modifierKeyBg = v))) }
        addColorRow("Màu chữ phím chức năng", c.modifierKeyText) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(modifierKeyText = v))) }
        addColorRow("Màu nhấn / Nút Gửi", c.accentBg) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(accentBg = v, composingPillBg = v))) }
        addColorRow("Chữ nút Gửi", c.accentText) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(accentText = v, composingPillText = v))) }
        addColorRow("Màu viền phím", c.borderColor, includeAlpha = true) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(borderColor = v))) }
        addColorRow("Màu bóng đổ phím", c.shadowColor, includeAlpha = true) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(shadowColor = v))) }
        addColorRow("Màu icon thanh công cụ", c.toolbarIconColor) { v -> commitConfig(config.copy(presetId = "custom", colors = c.copy(toolbarIconColor = v))) }
    }

    private fun renderLayoutTab() {
        val l = config.layout
        addSectionTitle("Kích thước & Khoảng trống")
        addSlider("Chiều cao bàn phím", l.keyboardHeightDp, 190f, 390f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(keyboardHeightDp = v))) }
        addSlider("Khoảng trống phía dưới (chin)", l.bottomPaddingDp, 0f, 96f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(bottomPaddingDp = v))) }
        addSlider("Lề trái/phải", l.horizontalPaddingDp, 0f, 24f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(horizontalPaddingDp = v))) }
        addSlider("Chiều cao thanh công cụ", l.toolbarHeightDp, 32f, 64f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(toolbarHeightDp = v))) }
        addSlider("Tỉ lệ hàng dưới cùng", l.bottomRowScale, 0.8f, 1.35f, "x") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(bottomRowScale = v))) }

        addSectionTitle("Bo góc & Khoảng cách phím")
        addSlider("Bo góc phím", l.keyCornerRadiusDp, 0f, 32f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(keyCornerRadiusDp = v))) }
        addSlider("Bo góc khung trên bàn phím", l.panelCornerRadiusDp, 0f, 32f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(panelCornerRadiusDp = v))) }
        addSlider("Khe ngang giữa phím", l.keyGapXDp, 1f, 14f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(keyGapXDp = v))) }
        addSlider("Khe dọc giữa hàng", l.keyGapYDp, 2f, 16f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(keyGapYDp = v))) }
        addSlider("Cỡ chữ trên phím", l.keyTextSizeSp, 12f, 26f, "sp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(keyTextSizeSp = v))) }
        addSlider("Độ bóng đổ phím", l.keyElevationDp, 0f, 8f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(keyElevationDp = v))) }
        addSlider("Độ dày viền phím", l.keyBorderWidthDp, 0f, 3f, "dp") { v -> commitConfigAsync(config.copy(layout = config.layout.copy(keyBorderWidthDp = v))) }

        addSectionTitle("Hiển thị thành phần")
        addSwitch("Hiện thanh công cụ trên cùng", l.showToolbar) { v -> commitConfig(config.copy(layout = config.layout.copy(showToolbar = v))) }
        addSwitch("Hiện hàng số (1–0)", l.showNumberRow) { v -> commitConfig(config.copy(layout = config.layout.copy(showNumberRow = v))) }
        addSwitch("Hiện hàng tiện ích đáy (🌐 / ⚙)", l.showUtilityRow) { v -> commitConfig(config.copy(layout = config.layout.copy(showUtilityRow = v))) }
        addSwitch("Hiện nút chuyển ngôn ngữ nhanh", l.showLanguageKey) { v -> commitConfig(config.copy(layout = config.layout.copy(showLanguageKey = v))) }
        addSwitch("Hiện bóng phóng to phím khi chạm", l.showKeyPopup) { v -> commitConfig(config.copy(layout = config.layout.copy(showKeyPopup = v))) }
        addSectionTitle("Chế độ một tay")
        addChipGroup(OneHandedMode.entries.map { it.displayName to (l.oneHandedMode == it) }) { idx ->
            commitConfig(config.copy(layout = config.layout.copy(oneHandedMode = OneHandedMode.entries[idx])))
            renderControls()
        }
    }

    private fun renderMascotTab() {
        val m = config.mascot
        addSectionTitle("Linh vật & Ảnh riêng")
        addSwitch("Hiển thị linh vật", m.enabled) { v -> commitConfig(config.copy(mascot = config.mascot.copy(enabled = v))) }
        addChipGroup(
            MascotSpecies.entries.filter { it != MascotSpecies.CUSTOM_IMAGE }.map { it.displayName to (m.species == it) }
        ) { idx ->
            val sp = MascotSpecies.entries.filter { it != MascotSpecies.CUSTOM_IMAGE }[idx]
            commitConfig(config.copy(mascot = config.mascot.copy(species = sp, enabled = true, customImageFileName = null)))
            renderControls()
        }

        addSectionTitle("Kiểu dáng linh vật")
        addChipGroup(
            MascotPose.entries.map { it.displayName to (m.pose == it) }
        ) { idx ->
            val pose = MascotPose.entries[idx]
            commitConfig(config.copy(mascot = config.mascot.copy(pose = pose, enabled = true)))
            renderControls()
        }
        addInfoCard("Tương tác trực tiếp: Chạm vào pet để chào hỏi · Chạm đúp để thả tim · Vuốt trái/phải lên đầu pet để xoa đầu! NanBao, Kính Đen & Solar đều vươn tay gõ phím y như thú cưng.")

        val imgRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        imgRow.addView(makePillButton("Chọn ảnh PNG/JPG riêng", 0xFFF25C78.toInt(), Color.WHITE) {
            pickMascotImage.launch("image/*")
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(8) })
        if (m.customImageFileName != null) {
            imgRow.addView(makePillButton("Xóa ảnh riêng", 0xFFEAEEF5.toInt(), 0xFF283040.toInt()) {
                val old = m.customImageFileName
                if (commitConfig(config.copy(mascot = config.mascot.copy(species = MascotSpecies.CAT, customImageFileName = null)))) {
                    repository.deleteCustomMascotImage(old)
                    renderControls()
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
        }
        controlsContainer.addView(imgRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8); bottomMargin = dp(8)
        })

        addSectionTitle("Vị trí, Kích thước & Màu linh vật")
        addSlider("Vị trí trái ↔ phải", m.positionRatio * 100f, 8f, 92f, "%") { v -> commitConfig(config.copy(mascot = config.mascot.copy(positionRatio = v / 100f))) }
        addSlider("Tỉ lệ kích thước", m.scale, 0.5f, 1.6f, "x") { v -> commitConfig(config.copy(mascot = config.mascot.copy(scale = v))) }
        addColorRow("Màu thân & tay", m.bodyColor) { v -> commitConfig(config.copy(mascot = config.mascot.copy(bodyColor = v))) }
        addColorRow("Màu trong tai & đệm tay", m.innerEarColor) { v -> commitConfig(config.copy(mascot = config.mascot.copy(innerEarColor = v))) }
        addColorRow("Màu mắt", m.eyeColor) { v -> commitConfig(config.copy(mascot = config.mascot.copy(eyeColor = v))) }
        addColorRow("Màu con ngươi", m.pupilColor) { v -> commitConfig(config.copy(mascot = config.mascot.copy(pupilColor = v))) }
        addColorRow("Màu má hồng", m.cheekColor) { v -> commitConfig(config.copy(mascot = config.mascot.copy(cheekColor = v))) }

        addSectionTitle("Hiệu ứng & Dấu chân")
        addChipGroup(PawPrintStyle.entries.map { it.displayName to (m.pawPrintStyle == it) }) { idx ->
            commitConfig(config.copy(mascot = config.mascot.copy(pawPrintStyle = PawPrintStyle.entries[idx])))
            renderControls()
        }
        addChipGroup(com.pawboard.keyboard.config.PawPrintMotion.entries.map { it.displayName to (m.pawPrintMotion == it) }) { idx ->
            commitConfig(config.copy(mascot = config.mascot.copy(pawPrintMotion = com.pawboard.keyboard.config.PawPrintMotion.entries[idx])))
            renderControls()
        }
        addColorRow("Màu dấu chân/hiệu ứng", m.pawPrintColor) { v -> commitConfig(config.copy(mascot = config.mascot.copy(pawPrintColor = v))) }
        addSlider("Độ rõ dấu chân", m.pawPrintOpacity * 100f, 10f, 100f, "%") { v -> commitConfig(config.copy(mascot = config.mascot.copy(pawPrintOpacity = v / 100f))) }
        addSlider("Kích cỡ dấu chân", m.pawPrintSizeScale, 0.5f, 1.8f, "x") { v -> commitConfig(config.copy(mascot = config.mascot.copy(pawPrintSizeScale = v))) }
        addSwitch("Tay co giãn vươn tới phím", m.elasticPawEnabled) { v -> commitConfig(config.copy(mascot = config.mascot.copy(elasticPawEnabled = v))) }
        addSwitch("Mắt liếc theo phím gõ", m.eyeTrackingEnabled) { v -> commitConfig(config.copy(mascot = config.mascot.copy(eyeTrackingEnabled = v))) }
        addSwitch("Chớp mắt / lim dim khi chờ", m.idleBlinkEnabled) { v -> commitConfig(config.copy(mascot = config.mascot.copy(idleBlinkEnabled = v))) }
        addSwitch("Hiện má hồng", m.showCheeks) { v -> commitConfig(config.copy(mascot = config.mascot.copy(showCheeks = v))) }
        addSwitch("Mặt nhíu bực bội khi giữ phím Xóa", m.annoyedOnDeleteHold) { v -> commitConfig(config.copy(mascot = config.mascot.copy(annoyedOnDeleteHold = v))) }
        addSwitch("Bộ đếm xóa nhanh (×N)", m.showDeleteComboCounter) { v -> commitConfig(config.copy(mascot = config.mascot.copy(showDeleteComboCounter = v))) }
    }

    private fun renderTypingTab() {
        val t = config.typing
        addSectionTitle("Ngôn ngữ mặc định (5 bộ gõ sẵn)")
        addChipGroup(InputMode.entries.map { "${it.label} · ${it.spaceTitle}" to (t.inputMode == it) }) { idx ->
            val mode = InputMode.entries[idx]
            previewComposer.switchMode(mode)
            previewKeyboard.setComposingState("", emptyList())
            commitConfig(config.copy(typing = config.typing.copy(inputMode = mode)))
            renderControls()
        }

        addSectionTitle("Âm thanh gõ phím (SoundPool)")
        addSwitch("Bật âm thanh khi gõ", t.soundEnabled) { v -> commitConfig(config.copy(typing = config.typing.copy(soundEnabled = v))) }
        addSwitch("Phát qua kênh Media (khuyên dùng Xiaomi/HyperOS)", t.soundUseMediaStream) { v ->
            commitConfig(config.copy(typing = config.typing.copy(soundUseMediaStream = v)))
        }
        addChipGroup(SoundPack.entries.map { it.displayName to (t.soundPack == it) }) { idx ->
            commitConfig(config.copy(typing = config.typing.copy(soundPack = SoundPack.entries[idx])))
            previewKeyboard.playPreviewSound()
            renderControls()
        }
        addSlider("Âm lượng", t.soundVolume * 100f, 0f, 100f, "%") { v -> commitConfig(config.copy(typing = config.typing.copy(soundVolume = v / 100f))) }
        controlsContainer.addView(makePillButton("🔊 Nghe thử âm gõ", 0xFFFFE5EA.toInt(), 0xFFD94662.toInt()) {
            previewKeyboard.playPreviewSound()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)).apply { bottomMargin = dp(8) })

        addSectionTitle("Thông minh & Cử chỉ")
        addSwitch("Tự viết hoa đầu câu (Auto-capitalize)", t.autoCapitalize) { v ->
            commitConfig(config.copy(typing = config.typing.copy(autoCapitalize = v)))
        }
        addSwitch("Gõ lướt (Glide / Swipe typing)", t.glideTypingEnabled) { v ->
            commitConfig(config.copy(typing = config.typing.copy(glideTypingEnabled = v)))
        }
        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        controlsContainer.addView(
            makePillButton(
                if (hasMic) "🎙 Quyền Micro đã bật (chạm icon mic trên bàn phím)" else "🎙 Cấp quyền Micro để gõ giọng nói",
                if (hasMic) 0xFFEAEEF5.toInt() else 0xFFF25C78.toInt(),
                if (hasMic) 0xFF283040.toInt() else Color.WHITE
            ) {
                if (!hasMic) requestVoicePermission.launch(Manifest.permission.RECORD_AUDIO)
                else toast("Đã sẵn sàng gõ giọng nói!")
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)).apply { bottomMargin = dp(8) }
        )
        addSwitch("Gợi ý Sticker / GIF meme khi gõ từ khóa (ôm, nhớ, không, vô tri...)", t.suggestMediaOnType) { v ->
            commitConfig(config.copy(typing = config.typing.copy(suggestMediaOnType = v)))
            if (!v) previewKeyboard.setSuggestedMedia(emptyList())
        }
        addSwitch("Ngừng bỏ dấu với từ không phải tiếng Việt (hello, code, solar, fast...)", t.stopDiacriticsForNonVietnamese) { v ->
            previewComposer.stopDiacriticsForNonVietnamese = v
            commitConfig(config.copy(typing = config.typing.copy(stopDiacriticsForNonVietnamese = v)))
        }
        addSwitch("Bỏ dấu kiểu mới (hoà, khoẻ, thuỷ — tắt = kiểu cũ Gboard/Laban)", t.modernTonePlacement) { v ->
            previewComposer.modernTonePlacement = v
            commitConfig(config.copy(typing = config.typing.copy(modernTonePlacement = v)))
        }
        addSwitch("Học phong cách nhắn để gợi ý tốt hơn", t.learnUserStyle) { v ->
            previewComposer.learningEnabled = v
            commitConfig(config.copy(typing = config.typing.copy(learnUserStyle = v)))
        }
        addSwitch("Tự bung cụm từ viết tắt (Space/Enter)", t.autoExpandShortcuts) { v ->
            previewComposer.autoExpandShortcuts = v
            commitConfig(config.copy(typing = config.typing.copy(autoExpandShortcuts = v)))
        }
        addSwitch("Vuốt Space / VI-EN / 🌐 để di chuyển con trỏ", t.spacebarCursorSwipe) { v ->
            commitConfig(config.copy(typing = config.typing.copy(spacebarCursorSwipe = v)))
        }
        addInfoCard("Mẹo nhanh: Nhấn giữ phím dấu phẩy (,) để mở nhanh Emoji, Kaomoji, Sticker & GIF động.")
        addSwitch("Chạm đúp Space tự thêm dấu chấm (. )", t.doubleSpacePeriod) { v ->
            commitConfig(config.copy(typing = config.typing.copy(doubleSpacePeriod = v)))
        }
        addSwitch("Tự lưu lịch sử Clipboard", t.captureClipboardHistory) { v ->
            commitConfig(config.copy(typing = config.typing.copy(captureClipboardHistory = v)))
        }

        addSectionTitle("Rung phản hồi (Haptics)")
        addSwitch("Bật rung nhẹ khi bấm", t.hapticEnabled) { v -> commitConfig(config.copy(typing = config.typing.copy(hapticEnabled = v))) }
        addSlider("Độ mạnh rung", t.hapticStrengthMs.toFloat(), 0f, 40f, "ms") { v -> commitConfig(config.copy(typing = config.typing.copy(hapticStrengthMs = v.toInt()))) }
    }

    private fun renderToolsTab() {
        addSectionTitle("Cập nhật ứng dụng (1 chạm)")
        val (curCode, curName) = appUpdater.getCurrentVersion()
        addInfoCard("Phiên bản hiện tại: v$curName (code $curCode)\nKhi mở app sẽ tự kiểm tra bản mới (có thể chọn Cập nhật ngay hoặc Để sau). Tự tải APK, kiểm tra SHA-256 & packageName rồi mở trình cài đặt 1 chạm.")
        val updRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        updRow.addView(makePillButton("🔄 Kiểm tra cập nhật", 0xFFF25C78.toInt(), Color.WHITE) {
            startUpdateCheck(isAuto = false)
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(8) })
        updRow.addView(makePillButton("Đổi link nguồn", 0xFFEAEEF5.toInt(), 0xFF283040.toInt()) {
            showEditUpdateUrlDialog()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38)))
        controlsContainer.addView(updRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })

        // 1. Learned Style stats
        val lm = lmRepo.load()
        addSectionTitle("Phong cách nhắn đã học (tự bỏ qua ô mật khẩu)")
        addInfoCard("Đã học ${lm.wordCount()} từ vựng · ${lm.bigramCount()} cặp từ hay đi cùng nhau · tổng ${lm.totalWordsLearned} lượt gõ.")
        controlsContainer.addView(makePillButton("Xóa dữ liệu đã học", 0xFFEAEEF5.toInt(), 0xFF283040.toInt()) {
            AlertDialog.Builder(this)
                .setTitle("Xóa dữ liệu học?")
                .setMessage("Bàn phím sẽ quên các từ và cặp từ đã học từ phong cách nhắn của bạn.")
                .setNegativeButton("Hủy", null)
                .setPositiveButton("Xóa") { _, _ ->
                    previewComposer.languageModel.reset()
                    lmRepo.save(previewComposer.languageModel)
                    toast("Đã xóa dữ liệu học.")
                    renderControls()
                }
                .show()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)).apply { bottomMargin = dp(8) })

        // 2. Text Shortcuts
        addSectionTitle("Cụm từ viết tắt")
        controlsContainer.addView(makePillButton("+ Thêm cụm viết tắt", 0xFFF25C78.toInt(), Color.WHITE) {
            showAddShortcutDialog()
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)).apply { bottomMargin = dp(8) })

        for (sc in shortcutStore.load()) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(8), dp(8))
                background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(Color.WHITE) }
            }
            val tv = TextView(this).apply {
                text = "${sc.trigger}  →  ${sc.expansion}"
                textSize = 13f
                setTextColor(0xFF1E222B.toInt())
            }
            val del = TextView(this).apply {
                text = "✕"
                textSize = 15f
                setTextColor(0xFF98A2B3.toInt())
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setOnClickListener {
                    shortcutStore.remove(sc.trigger)
                    previewComposer.shortcuts = shortcutStore.load()
                    renderControls()
                }
            }
            row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(del)
            controlsContainer.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            })
        }

        // 3. Screenshot & Clipboard
        addSectionTitle("Clipboard & Ảnh chụp màn hình")
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        val hasFullPerm = clipboardStore.hasFullImageAccessPermission()
        val hasPartialOnly = clipboardStore.hasPartialImageAccessOnly()
        val hasAnyPerm = clipboardStore.hasImageAccessPermission()
        addInfoCard(
            when {
                hasFullPerm -> "Đã cấp quyền Tất cả ảnh — ảnh chụp màn hình mới & ảnh vừa copy sẽ tự hiện trong khay Clipboard → Ảnh!"
                hasPartialOnly -> "⚠️ Đang ở chế độ 'Chỉ ảnh đã chọn' nên Android/HyperOS sẽ ẩn ảnh chụp màn hình mới! Hãy bấm nút bên dưới để chuyển sang 'Cho phép tất cả'."
                else -> "Cần cấp quyền Ảnh ('Cho phép tất cả') để tự lấy ảnh chụp màn hình mới nhất vào khay dán."
            }
        )
        val clipPermLabel = when {
            hasFullPerm -> "📸 Lấy ảnh chụp màn hình mới nhất"
            hasPartialOnly -> "Mở Cài đặt → chọn 'Cho phép tất cả ảnh'"
            else -> "Cấp quyền đọc Ảnh chụp màn hình"
        }
        controlsContainer.addView(makePillButton(clipPermLabel, 0xFFEAEEF5.toInt(), 0xFF283040.toInt()) {
            when {
                hasFullPerm -> {
                    when (val res = clipboardStore.fetchLatestScreenshotDetailed()) {
                        is ScreenshotFetchResult.Saved -> {
                            pushPreviewData()
                            toast(if (res.alreadyExists) "Ảnh mới nhất đã có sẵn trong khay Ảnh!" else "Đã lưu ảnh chụp màn hình vào Clipboard!")
                        }
                        is ScreenshotFetchResult.PartialAccessEmpty -> toast("Đang ở quyền 'Chỉ ảnh đã chọn' — hãy bật 'Cho phép tất cả'!")
                        is ScreenshotFetchResult.EmptyGallery -> toast("Không thấy ảnh trong kho ảnh.")
                        is ScreenshotFetchResult.NoPermission -> requestImagePermission.launch(perm)
                        is ScreenshotFetchResult.Failed -> toast(res.reason)
                    }
                }
                hasPartialOnly -> {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                    startActivity(intent)
                }
                else -> requestImagePermission.launch(perm)
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)).apply { bottomMargin = dp(8) })

        // 4. Custom Stickers & GIFs
        addSectionTitle("Sticker riêng & GIF cục bộ")
        val mediaRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        mediaRow.addView(makePillButton("+ Nhập Sticker PNG", 0xFFF25C78.toInt(), Color.WHITE) {
            pickStickerImage.launch("image/*")
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(8) })
        mediaRow.addView(makePillButton("+ Nhập file .GIF", 0xFFEAEEF5.toInt(), 0xFF283040.toInt()) {
            pickGifFile.launch("image/gif")
        }, LinearLayout.LayoutParams(0, dp(38), 1f))
        controlsContainer.addView(mediaRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
        addInfoCard("Hiện có ${mediaLibrary.listStickers().size} Sticker (gồm 36 Sticker minh họa Tình iu & Hằng ngày offline) và ${mediaLibrary.listGifs().size} GIF động (gồm 20 GIF Tình iu & Hằng ngày chạy động trực tiếp trong khay). Giữ phím , hoặc mở (•ᴗ•) để gửi!")
    }

    private fun showEditUpdateUrlDialog() {
        val input = EditText(this).apply {
            setText(appUpdater.getManifestUrl())
            hint = "Dán link JSON raw trên GitHub hoặc link/ID Google Drive"
            textSize = 12.5f
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Link manifest cập nhật")
            .setMessage("Hỗ trợ link HTTPS, link chia sẻ Google Drive hoặc ID file JSON.")
            .setView(box)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Lưu") { _, _ ->
                if (appUpdater.setManifestUrl(input.text.toString())) {
                    toast("Đã cập nhật link manifest!")
                } else {
                    toast("Link không hợp lệ (chỉ chấp nhận HTTPS hoặc Google Drive).")
                }
            }
            .show()
    }

    private fun startUpdateCheck(isAuto: Boolean) {
        if (isCheckingUpdate || isDownloadingUpdate) {
            if (!isAuto) toast("Đang kiểm tra hoặc tải bản cập nhật…")
            return
        }
        isCheckingUpdate = true
        if (!isAuto) toast("Đang kiểm tra phiên bản mới…")
        updateExecutor.execute {
            val result = appUpdater.checkForUpdate()
            runOnUiThread {
                isCheckingUpdate = false
                if (isFinishing || isDestroyed) return@runOnUiThread
                when (result) {
                    is UpdateCheckResult.UpToDate -> {
                        if (!isAuto) {
                            showUpdateDialog(
                                AlertDialog.Builder(this)
                                    .setTitle("Chưa tìm thấy bản mới hơn")
                                    .setMessage("Bạn đang dùng SolarBoard v${result.currentVersionName} (code ${result.currentVersionCode}).")
                                    .setPositiveButton("OK", null)
                            )
                        }
                    }
                    is UpdateCheckResult.Available -> {
                        val m = result.manifest
                        if (isAuto) {
                            if (promptedVersionInSession == m.versionCode) return@runOnUiThread
                            if (!appUpdater.shouldAutoPrompt(m.versionCode, result.currentVersionCode)) return@runOnUiThread
                        }
                        promptedVersionInSession = m.versionCode
                        val (_, curName) = appUpdater.getCurrentVersion()
                        val sizeText = if (m.sizeBytes > 0) String.format("\nDung lượng: %.2f MB", m.sizeBytes / 1048576.0) else ""
                        val notes = if (m.changelog.isNotEmpty()) "\n\nCó gì mới:\n${m.changelog}" else ""
                        showUpdateDialog(
                            AlertDialog.Builder(this)
                                .setTitle("Có phiên bản mới v${m.versionName}")
                                .setMessage("Hiện tại: v$curName (code ${result.currentVersionCode}) → Mới: v${m.versionName} (code ${m.versionCode})$sizeText$notes")
                                .setNegativeButton("Để sau") { _, _ ->
                                    appUpdater.deferVersion(m.versionCode)
                                }
                                .setPositiveButton("Cập nhật ngay") { _, _ ->
                                    startDownloadAndInstall(m)
                                }
                                .setOnCancelListener {
                                    appUpdater.deferVersion(m.versionCode)
                                }
                        )
                    }
                    is UpdateCheckResult.Failed -> {
                        if (!isAuto) {
                            showUpdateDialog(
                                AlertDialog.Builder(this)
                                    .setTitle("Chưa kiểm tra được cập nhật")
                                    .setMessage(result.reason)
                                    .setPositiveButton("Đóng", null)
                            )
                        }
                    }
                }
            }
        }
    }

    private fun showUpdateDialog(builder: AlertDialog.Builder) {
        activeUpdateDialog?.dismiss()
        activeUpdateDialog = builder.create().also { dialog ->
            dialog.setOnDismissListener {
                if (activeUpdateDialog === dialog) activeUpdateDialog = null
            }
            dialog.show()
        }
    }

    private fun startDownloadAndInstall(manifest: UpdateManifest) {
        if (isDownloadingUpdate) return
        if (!appUpdater.canInstallPackages()) {
            showUpdateDialog(
                AlertDialog.Builder(this)
                    .setTitle("Cần quyền cài đặt cập nhật")
                    .setMessage("Hãy bật công tắc 'Cho phép từ nguồn này' cho SolarBoard để mở trình cài đặt cập nhật 1 chạm.")
                    .setNegativeButton("Để sau", null)
                    .setPositiveButton("Mở cài đặt") { _, _ ->
                        appUpdater.openInstallPermissionSettings()
                    }
            )
            return
        }
        isDownloadingUpdate = true

        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        val statusTv = TextView(this).apply {
            text = "Đang kết nối…"
            textSize = 12.5f
            setPadding(0, 0, 0, dp(8))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(10))
            addView(statusTv)
            addView(progressBar)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Đang tải SolarBoard v${manifest.versionName}")
            .setView(box)
            .setCancelable(false)
            .show()
        activeUpdateDialog = dialog

        updateExecutor.execute {
            val res = appUpdater.downloadAndVerify(manifest) { got, total ->
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (total > 0) {
                        val pct = ((got * 100L) / total).toInt().coerceIn(0, 100)
                        progressBar.isIndeterminate = false
                        progressBar.progress = pct
                        statusTv.text = String.format("%.2f / %.2f MB (%d%%)", got / 1048576.0, total / 1048576.0, pct)
                    } else {
                        progressBar.isIndeterminate = true
                        statusTv.text = String.format("Đã tải %.2f MB…", got / 1048576.0)
                    }
                }
            }
            runOnUiThread {
                isDownloadingUpdate = false
                if (dialog.isShowing) dialog.dismiss()
                if (activeUpdateDialog === dialog) activeUpdateDialog = null
                if (isFinishing || isDestroyed) return@runOnUiThread
                when (res) {
                    is DownloadResult.Ready -> {
                        appUpdater.launchInstaller(res.apkFile)
                            .onFailure { toast("Không mở được trình cài đặt: ${it.message}") }
                    }
                    is DownloadResult.Failed -> {
                        showUpdateDialog(
                            AlertDialog.Builder(this)
                                .setTitle("Cập nhật thất bại")
                                .setMessage(res.reason)
                                .setPositiveButton("Kiểm tra lại") { _, _ -> startUpdateCheck(isAuto = false) }
                                .setNegativeButton("Đóng", null)
                        )
                    }
                }
            }
        }
    }

    private fun showAddShortcutDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), 0)
        }
        val trig = EditText(this).apply { hint = "Từ tắt (vd: dt, dc, diachi)" }
        val exp = EditText(this).apply { hint = "Nội dung đầy đủ (vd: điện thoại)" }
        box.addView(trig)
        box.addView(exp)
        AlertDialog.Builder(this)
            .setTitle("Thêm cụm từ viết tắt")
            .setView(box)
            .setNegativeButton("Hủy", null)
            .setPositiveButton("Lưu") { _, _ ->
                if (shortcutStore.addOrReplace(trig.text.toString(), exp.text.toString())) {
                    previewComposer.shortcuts = shortcutStore.load()
                    toast("Đã lưu cụm viết tắt!")
                    renderControls()
                } else {
                    toast("Vui lòng nhập đầy đủ từ tắt và nội dung.")
                }
            }
            .show()
    }

    private fun commitConfig(next: KeyboardConfig): Boolean {
        return when (val res = repository.save(next)) {
            is SaveResult.Ok -> {
                config = res.config
                if (::previewComposer.isInitialized) {
                    previewComposer.modernTonePlacement = config.typing.modernTonePlacement
                    previewComposer.stopDiacriticsForNonVietnamese = config.typing.stopDiacriticsForNonVietnamese
                }
                previewKeyboard.applyConfig(config)
                true
            }
            is SaveResult.Failed -> {
                toast(res.reason)
                false
            }
        }
    }

    private fun commitConfigAsync(next: KeyboardConfig) {
        config = repository.saveAsync(next)
        previewKeyboard.applyConfig(config)
    }

    // ---- Preview KeyboardActionListener ----
    override fun onTextKey(text: String) {
        val action = previewComposer.processTextKey(text)
        if (action.commitText.isNotEmpty()) previewUndoStack.recordInsert(action.commitText)
        applyPreviewAction(action)
        previewKeyboard.setCanUndo(previewUndoStack.canUndo)
    }
    override fun onSpace() {
        val wasComposing = previewComposer.isComposing
        val rawBefore = if (wasComposing) previewComposer.composingText else ""
        val mode = previewComposer.mode
        val action = previewComposer.processSpace()
        if (action.commitText.isNotEmpty()) {
            if (wasComposing && action.commitText != "$rawBefore " &&
                (mode == InputMode.VI_TELEX || mode == InputMode.EN_QWERTY)
            ) {
                previewUndoStack.recordReplace(rawBefore, action.commitText)
            } else {
                previewUndoStack.recordInsert(action.commitText)
            }
        }
        applyPreviewAction(action)
        previewKeyboard.setCanUndo(previewUndoStack.canUndo)
    }
    override fun onBackspace(isRepeat: Boolean) {
        internalPreviewEdit = true
        try {
            val action = previewComposer.processBackspace()
            if (action.deleteSurrounding) {
                lastComposingLen = 0
                val editable = testInput.text
                val pos = testInput.selectionStart.coerceIn(0, editable.length)
                val end = testInput.selectionEnd.coerceIn(pos, editable.length)
                if (end > pos) {
                    previewUndoStack.recordReplace(editable.subSequence(pos, end).toString(), "")
                    editable.delete(pos, end)
                    previewKeyboard.setComposingState("", emptyList())
                    previewKeyboard.setCanUndo(previewUndoStack.canUndo)
                } else if (pos > 0) {
                    val deletedChar = editable[pos - 1].toString()
                    editable.delete(pos - 1, pos)
                    val before = editable.subSequence(0, (pos - 1).coerceAtLeast(0)).toString()
                    val recompose = if (previewComposer.mode == InputMode.VI_TELEX) {
                        com.pawboard.keyboard.ime.PawBoardService.extractTrailingComposingWord(before)
                    } else ""
                    if (recompose.isNotEmpty()) {
                        val restored = previewComposer.restoreComposingWord(recompose)
                        lastComposingLen = restored.composingText.length
                        previewKeyboard.setComposingState(restored.previewLabel.ifEmpty { restored.composingText }, restored.candidates)
                    } else {
                        previewUndoStack.recordSingleBackspace(deletedChar)
                        previewKeyboard.setComposingState("", emptyList())
                        previewKeyboard.setCanUndo(previewUndoStack.canUndo)
                    }
                } else {
                    previewKeyboard.setComposingState("", emptyList())
                }
            } else {
                applyPreviewAction(action)
            }
        } finally {
            internalPreviewEdit = false
        }
    }
    override fun onDeleteWord() {
        internalPreviewEdit = true
        try {
            if (previewComposer.isComposing) {
                val erased = previewComposer.composingText
                previewComposer.reset()
                if (erased.isNotEmpty()) previewUndoStack.recordReplace(erased, "")
                applyPreviewAction(InputComposer.OutputAction())
                previewKeyboard.setCanUndo(previewUndoStack.canUndo)
                return
            }
            val editable = testInput.text
            var end = testInput.selectionStart.coerceIn(0, editable.length)
            var start = end
            while (start > 0 && editable[start - 1].isWhitespace()) start--
            while (start > 0 && !editable[start - 1].isWhitespace()) start--
            if (end > start) {
                previewUndoStack.recordReplace(editable.subSequence(start, end).toString(), "")
                editable.delete(start, end)
                previewKeyboard.setCanUndo(previewUndoStack.canUndo)
            }
        } finally {
            internalPreviewEdit = false
        }
    }
    override fun onUndo() {
        internalPreviewEdit = true
        try {
            if (previewComposer.isComposing) {
                previewComposer.reset()
                applyPreviewAction(InputComposer.OutputAction())
                previewKeyboard.setCanUndo(previewUndoStack.canUndo)
                return
            }
            val entry = previewUndoStack.pop() ?: run {
                previewKeyboard.setCanUndo(false)
                return
            }
            val editable = testInput.text
            val pos = testInput.selectionStart.coerceIn(0, editable.length)
            if (entry.insertedText.isNotEmpty()) {
                val start = (pos - entry.insertedText.length).coerceAtLeast(0)
                val before = editable.subSequence(start, pos).toString()
                if (before != entry.insertedText) {
                    previewUndoStack.clear()
                    previewKeyboard.setCanUndo(false)
                    toast("Không hoàn tác được do vị trí con trỏ đã thay đổi.")
                    return
                }
                editable.delete(start, pos)
                if (entry.deletedText.isNotEmpty()) editable.insert(start, entry.deletedText)
            } else if (entry.deletedText.isNotEmpty()) {
                editable.insert(pos, entry.deletedText)
            }
            lastComposingLen = 0
            previewKeyboard.setComposingState("", emptyList())
            previewKeyboard.setCanUndo(previewUndoStack.canUndo)
        } finally {
            internalPreviewEdit = false
        }
    }
    override fun onEnter() {
        internalPreviewEdit = true
        try {
            val action = previewComposer.processEnter()
            previewUndoStack.recordInsert(action.commitText + "\n")
            applyPreviewAction(action)
            val pos = testInput.selectionStart.coerceIn(0, testInput.text.length)
            testInput.text.insert(pos, "\n")
            previewKeyboard.setComposingState("", emptyList())
            previewKeyboard.setCanUndo(previewUndoStack.canUndo)
        } finally {
            internalPreviewEdit = false
        }
    }
    override fun onCandidateSelected(candidate: String) {
        val action = previewComposer.selectCandidate(candidate)
        if (action.commitText.isNotEmpty()) previewUndoStack.recordInsert(action.commitText)
        applyPreviewAction(action)
        previewKeyboard.setCanUndo(previewUndoStack.canUndo)
    }
    override fun onLanguageSwitched(nextMode: InputMode) {
        applyPreviewAction(previewComposer.switchMode(nextMode))
        commitConfig(config.copy(typing = config.typing.copy(inputMode = nextMode)))
        if (activeTab == StudioTab.TYPING) renderControls()
    }
    override fun onSwitchSystemIme() {
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.showInputMethodPicker()
    }
    override fun onOpenStudio(tabHint: String?) {
        activeTab = if (tabHint == "media" || tabHint == "tools") StudioTab.TOOLS else StudioTab.PRESETS
        renderTabs()
        renderControls()
    }
    override fun onConfigChanged(newConfig: KeyboardConfig) {
        commitConfig(newConfig)
        renderControls()
    }
    override fun onEmojiSelected(emoji: String) {
        val flushed = previewComposer.flush(learn = false)
        previewUndoStack.recordInsert(flushed + emoji)
        applyPreviewAction(InputComposer.OutputAction(commitText = flushed + emoji))
        previewKeyboard.setCanUndo(previewUndoStack.canUndo)
        mediaLibrary.recordEmoji(emoji)
        pushPreviewData()
    }
    override fun onKaomojiSelected(kaomoji: String) {
        val flushed = previewComposer.flush(learn = false)
        previewUndoStack.recordInsert(flushed + kaomoji)
        applyPreviewAction(InputComposer.OutputAction(commitText = flushed + kaomoji))
        previewKeyboard.setCanUndo(previewUndoStack.canUndo)
    }
    override fun onCursorMove(delta: Int) {
        internalPreviewEdit = true
        try {
            if (previewComposer.isComposing) {
                val flushed = previewComposer.flush(learn = false)
                applyPreviewAction(InputComposer.OutputAction(commitText = flushed))
            }
            lastComposingLen = 0
            val pos = (testInput.selectionStart + delta).coerceIn(0, testInput.text.length)
            testInput.setSelection(pos)
            previewKeyboard.setComposingState("", emptyList())
        } finally {
            internalPreviewEdit = false
        }
    }
    override fun onRequestClipboardRefresh() = pushPreviewData()
    override fun onPasteTextClip(text: String) {
        val flushed = previewComposer.flush(learn = false)
        if ((flushed + text).isNotEmpty()) {
            previewUndoStack.recordInsert(flushed + text)
            previewKeyboard.setCanUndo(previewUndoStack.canUndo)
        }
        applyPreviewAction(InputComposer.OutputAction(commitText = flushed + text))
    }
    override fun onTogglePinClip(id: String) {
        clipboardStore.togglePin(id)
        pushPreviewData()
    }
    override fun onDeleteTextClip(id: String) {
        clipboardStore.deleteTextClip(id)
        pushPreviewData()
    }
    override fun onClearUnpinnedClips() {
        clipboardStore.clearUnpinned()
        pushPreviewData()
    }
    override fun onPasteImageClip(clip: ImageClip) {
        toast("Trong app chat (Zalo/Messenger/Telegram), chạm ảnh này sẽ dán thẳng!")
    }
    override fun onDeleteImageClip(id: String) {
        clipboardStore.deleteImageClip(id)
        pushPreviewData()
    }
    override fun onRequestLatestScreenshot() {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (clipboardStore.hasImageAccessPermission()) {
            val saved = clipboardStore.fetchLatestScreenshot()
            pushPreviewData()
            toast(if (saved != null) "Đã lấy ảnh chụp màn hình mới nhất!" else "Không thấy ảnh chụp màn hình.")
        } else {
            requestImagePermission.launch(perm)
        }
    }
    override fun onSendMediaItem(item: MediaItem) {
        toast("Đã chọn '${item.label}' — mở app chat (Zalo/Messenger/Telegram) để gửi trực tiếp!")
    }

    override fun onGlideTrail(points: List<GlideDecoder.Point>, keys: List<KeyRect>) {
        if (!config.typing.glideTypingEnabled) return
        val matches = GlideDecoder.decode(points, keys, previewComposer.languageModel.glideVocabulary(), limit = 5)
        if (matches.isEmpty()) return
        val top = matches.first()
        previewComposer.reset()
        internalPreviewEdit = true
        try {
            val pos = testInput.selectionStart.coerceIn(0, testInput.text.length)
            testInput.text.insert(pos, "$top ")
            previewUndoStack.recordInsert("$top ")
            lastComposingLen = 0
            previewKeyboard.setComposingState("", matches.drop(1))
            previewKeyboard.setCanUndo(previewUndoStack.canUndo)
        } finally {
            internalPreviewEdit = false
        }
    }

    override fun onToggleVoiceInput() {
        toast("Mở bàn phím trong app chat để dùng gõ giọng nói trực tiếp!")
    }

    private fun applyPreviewAction(action: InputComposer.OutputAction) {
        internalPreviewEdit = true
        try {
            val editable = testInput.text
            var pos = testInput.selectionStart.coerceIn(0, editable.length)
            if (lastComposingLen > 0) {
                val start = (pos - lastComposingLen).coerceAtLeast(0)
                editable.delete(start, pos)
                pos = start
                lastComposingLen = 0
            }
            if (action.commitText.isNotEmpty()) {
                editable.insert(pos, action.commitText)
                pos += action.commitText.length
                val merged = "$previewRecentContext ${action.commitText}".trim()
                previewRecentContext = merged.split(Regex("\\s+")).filter { it.isNotEmpty() }.takeLast(3).joinToString(" ").takeLast(64)
            }
            if (action.composingText.isNotEmpty()) {
                editable.insert(pos, action.composingText)
                lastComposingLen = action.composingText.length
            }
            previewKeyboard.setComposingState(action.previewLabel.ifEmpty { action.composingText }, action.candidates)
            if (config.typing.suggestMediaOnType) {
                val items = MediaSuggester.suggestItems(
                    composingWord = action.composingText,
                    recentTextBeforeCursor = previewRecentContext,
                    stickers = previewStickers,
                    gifs = previewGifs,
                    limit = 2
                )
                previewKeyboard.setSuggestedMedia(items)
            } else {
                previewKeyboard.setSuggestedMedia(emptyList())
            }
        } finally {
            internalPreviewEdit = false
        }
    }

    // ---- UI helpers ----
    private fun addInfoCard(text: String) {
        val tv = TextView(this).apply {
            this.text = text
            textSize = 12.5f
            setTextColor(0xFF475467.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(0xFFFFFFFF.toInt()) }
        }
        controlsContainer.addView(tv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
    }

    private fun addSectionTitle(title: String) {
        val tv = TextView(this).apply {
            text = title
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFF475467.toInt())
            setPadding(0, dp(10), 0, dp(6))
        }
        controlsContainer.addView(tv)
    }

    private fun addColorRow(label: String, color: Int, includeAlpha: Boolean = false, onPicked: (Int) -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(Color.WHITE) }
            setOnClickListener {
                ColorPickerDialog.show(this@MainActivity, label, color, includeAlpha) { picked ->
                    onPicked(picked)
                    renderControls()
                }
            }
        }
        val tv = TextView(this).apply { text = label; textSize = 13.5f; setTextColor(0xFF1E222B.toInt()) }
        val hexTv = TextView(this).apply {
            text = ConfigValidator.formatHexColor(color, includeAlpha)
            textSize = 12f
            setTextColor(0xFF667085.toInt())
            setPadding(0, 0, dp(10), 0)
        }
        val swatch = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                setStroke(dp(1), 0x33000000)
            }
        }
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(hexTv)
        row.addView(swatch, LinearLayout.LayoutParams(dp(24), dp(24)))
        controlsContainer.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
    }

    private fun addSlider(label: String, value: Float, min: Float, max: Float, unit: String, onChanged: (Float) -> Unit) {
        val steps = 100
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(6), dp(12), dp(4))
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(Color.WHITE) }
        }
        val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val titleTv = TextView(this).apply { text = label; textSize = 13f; setTextColor(0xFF1E222B.toInt()) }
        val valueTv = TextView(this).apply {
            text = formatSlider(value, unit)
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(0xFFF25C78.toInt())
        }
        topRow.addView(titleTv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        topRow.addView(valueTv)

        val seek = SeekBar(this).apply {
            this.max = steps
            progress = (((value - min) / (max - min)) * steps).toInt().coerceIn(0, steps)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val v = min + (max - min) * (progress.toFloat() / steps)
                    valueTv.text = formatSlider(v, unit)
                    onChanged(v)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        container.addView(topRow)
        container.addView(seek)
        controlsContainer.addView(container, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
    }

    private fun addSwitch(label: String, checked: Boolean, onChanged: (Boolean) -> Unit) {
        val sw = Switch(this).apply {
            text = label
            isChecked = checked
            textSize = 13.5f
            setTextColor(0xFF1E222B.toInt())
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(Color.WHITE) }
            setOnCheckedChangeListener { _, isChecked -> onChanged(isChecked) }
        }
        controlsContainer.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
    }

    private fun addChipGroup(items: List<Pair<String, Boolean>>, onSelected: (Int) -> Unit) {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        items.forEachIndexed { idx, (label, selected) ->
            val chip = TextView(this).apply {
                text = label
                textSize = 12.5f
                setTextColor(if (selected) Color.WHITE else 0xFF344054.toInt())
                setPadding(dp(12), dp(6), dp(12), dp(6))
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (selected) 0xFFF25C78.toInt() else Color.WHITE)
                    setStroke(dp(1), if (selected) 0xFFF25C78.toInt() else 0xFFDDE2EB.toInt())
                }
                setOnClickListener { onSelected(idx) }
            }
            row.addView(chip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(8)
            })
        }
        scroll.addView(row)
        controlsContainer.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(6)
        })
    }

    private fun makePillButton(text: String, bg: Int, fg: Int, onClick: () -> Unit): Button {
        return Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 12.5f
            setTextColor(fg)
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(bg) }
            setOnClickListener { onClick() }
        }
    }

    private fun formatSlider(v: Float, unit: String): String =
        if (unit == "x") String.format("%.2f%s", v, unit) else String.format("%.0f %s", v, unit)

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    companion object {
        const val EXTRA_OPEN_TAB = "extra_open_tab"
    }
}
