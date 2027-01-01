package com.pawboard.keyboard.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.pawboard.keyboard.audio.KeySoundEngine
import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.MascotSpecies
import com.pawboard.keyboard.config.OneHandedMode
import com.pawboard.keyboard.config.ThemePresets
import com.pawboard.keyboard.data.ImageClip
import com.pawboard.keyboard.data.MediaItem
import com.pawboard.keyboard.data.MediaLibrary
import com.pawboard.keyboard.data.TextClip
import com.pawboard.keyboard.engine.GlideDecoder
import com.pawboard.keyboard.translate.TranslateTarget
import com.pawboard.keyboard.layout.KeyRect
import com.pawboard.keyboard.layout.KeySpec
import com.pawboard.keyboard.layout.KeyType
import com.pawboard.keyboard.layout.KeyboardGeometry
import com.pawboard.keyboard.layout.KeyboardLayoutBuilder
import com.pawboard.keyboard.layout.KeyboardPage
import com.pawboard.keyboard.layout.RectBounds
import com.pawboard.keyboard.layout.ToolbarAction
import com.pawboard.keyboard.mascot.MascotRenderer
import com.pawboard.keyboard.mascot.MascotState
import java.io.File
import kotlin.math.abs
import kotlin.math.max

interface KeyboardActionListener {
    fun onTextKey(text: String)
    fun onSpace()
    fun onBackspace(isRepeat: Boolean)
    fun onDeleteWord()
    fun onUndo() {}
    fun onEnter()
    fun onCandidateSelected(candidate: String)
    fun onLanguageSwitched(nextMode: InputMode)
    fun onSwitchSystemIme()
    fun onOpenStudio(tabHint: String? = null)
    fun onConfigChanged(newConfig: KeyboardConfig)
    fun onEmojiSelected(emoji: String)
    fun onKaomojiSelected(kaomoji: String)
    fun onCursorMove(delta: Int)
    fun onRequestClipboardRefresh()
    fun onPasteTextClip(text: String)
    fun onTogglePinClip(id: String)
    fun onDeleteTextClip(id: String)
    fun onClearUnpinnedClips()
    fun onPasteImageClip(clip: ImageClip)
    fun onDeleteImageClip(id: String)
    fun onRequestLatestScreenshot()
    fun onSendMediaItem(item: MediaItem)
    fun onGlideTrail(points: List<GlideDecoder.Point>, keys: List<KeyRect>) {}
    fun onToggleVoiceInput() {}
    fun onRequestTranslate(target: TranslateTarget) {}
    fun onInsertTranslation(text: String) {}
}

private enum class QuickDrawer {
    NONE,
    THEMES,
    MASCOTS,
    LAYOUT,
    CLIPBOARD,
    MEDIA,
    TRANSLATE
}

private enum class MediaTab(val label: String) {
    EMOJI("Emoji"),
    KAOMOJI("Kaomoji"),
    STICKER("Sticker"),
    GIF("GIF")
}

private enum class ClipTab(val label: String) {
    TEXT("Văn bản"),
    IMAGES("Ảnh")
}

private data class DrawerHit(
    val id: String,
    val bounds: RectF
)

class PawKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var listener: KeyboardActionListener? = null

    private var config: KeyboardConfig = KeyboardConfig()
    private var page: KeyboardPage = KeyboardPage.ALPHA
    private var shifted: Boolean = false
    private var capsLock: Boolean = false
    private var lastShiftTapMs: Long = 0L
    private var enterLabel: String = "Gửi"

    private var composingPreview: String = ""
    private var candidates: List<String> = emptyList()
    private val candidateRects = mutableListOf<Pair<String, RectF>>()
    private var suggestedMedia: List<MediaItem> = emptyList()
    private val suggestedMediaRects = mutableListOf<Pair<MediaItem, RectF>>()

    private var drawer: QuickDrawer = QuickDrawer.NONE
    private var mediaTab: MediaTab = MediaTab.EMOJI
    private var mediaCategory: String = "all"
    private var emojiCategoryIdx: Int = 0
    private var clipTab: ClipTab = ClipTab.TEXT
    private val drawerHits = mutableListOf<DrawerHit>()
    private var drawerScrollY: Float = 0f
    private var drawerMaxScrollY: Float = 0f
    private var stickerCatScrollX: Float = 0f
    private var stickerCatMaxScrollX: Float = 0f
    private val stickerCatStripRect = RectF()
    private var drawerCatStripTouch: Boolean = false
    private var drawerTouchDownX: Float = 0f
    private var drawerTouchLastX: Float = 0f
    private var drawerTouchDownY: Float = 0f
    private var drawerTouchLastY: Float = 0f
    private var drawerDragging: Boolean = false

    // Data sources provided by Service / Activity
    private var textClips: List<TextClip> = emptyList()
    private var imageClips: List<ImageClip> = emptyList()
    private var recentEmojis: List<String> = emptyList()
    private var stickers: List<MediaItem> = emptyList()
    private var gifs: List<MediaItem> = emptyList()
    private var voiceListening: Boolean = false
    private var canUndo: Boolean = false
    private val candidateUndoRect = RectF()
    private var translateTarget: TranslateTarget = TranslateTarget.EN
    private var translateSourceText: String = ""
    private var translateResultText: String = ""
    private var translateErrorText: String = ""
    private var translateLoading: Boolean = false
    private val glidePoints = ArrayList<GlideDecoder.Point>(64)
    private var glideActive: Boolean = false
    private var glideStartedOnLetter: Boolean = false
    private var glidePathDistPx: Float = 0f
    private var mediaFileResolver: ((MediaItem) -> File?)? = null
    private var clipImageFileResolver: ((ImageClip) -> File?)? = null
    private var mascotFileProvider: ((String?) -> File?)? = null

    // Tiny thumbnail bitmap cache (max 48 bitmaps) so 36 Stickers + clips stay buttery smooth
    private val thumbCache = LinkedHashMap<String, Bitmap>(48, 0.75f, true)
    // Live animated GIF drawables cache (API 28+, capped at 12, auto-stopped when tab/drawer closed)
    private val gifDrawableCache = LinkedHashMap<String, Drawable>(12, 0.75f, true)
    private val activeGifKeys = HashSet<String>()
    private val gifCallback = object : Drawable.Callback {
        override fun invalidateDrawable(who: Drawable) {
            if (drawer == QuickDrawer.MEDIA && mediaTab == MediaTab.GIF) {
                invalidate()
            }
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
            handler.postAtTime(what, who, `when`)
        }

        override fun unscheduleDrawable(who: Drawable, what: Runnable) {
            handler.removeCallbacks(what, who)
        }
    }

    private var geometry: KeyboardGeometry? = null
    private var pressedKeyId: String? = null
    private var pressedKeyRect: KeyRect? = null
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var shiftPointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var chordShiftActive: Boolean = false
    private var spaceDownX: Float = 0f
    private var spaceLastStepX: Float = 0f
    private var spaceSwiped: Boolean = false
    private var bsDownX: Float = 0f
    private var bsLastStepX: Float = 0f
    private var bsSwipedWord: Boolean = false
    private var longPressTriggered: Boolean = false
    private var touchingPet: Boolean = false
    private var petDownX: Float = 0f
    private var petRubTriggered: Boolean = false
    private var lastPetTapMs: Long = 0L
    private var petLineCursor: Int = 0

    private var customBitmap: Bitmap? = null
    private var loadedCustomFileName: String? = null

    private val mascotState = MascotState()
    private val mascotRenderer = MascotRenderer()
    private val soundEngine = KeySoundEngine(context)
    private var cachedVibrator: Vibrator? = null
    private var cachedVibratorResolved = false
    private var cachedTapEffectMs = -1L
    private var cachedTapEffect: VibrationEffect? = null
    private var cachedTickEffectMs = -1L
    private var cachedTickEffect: VibrationEffect? = null

    private val handler = Handler(Looper.getMainLooper())
    private var deleteRepeatCount = 0
    private var isDeleteRepeating = false
    private var lastFrameNanos = 0L
    private var animScheduled = false
    private var idleBlinkScheduled = false

    // Pre-allocated paints & geometry scratch objects (zero per-frame GC allocations)
    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }
    private val boldTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val leftTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.DEFAULT
    }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tempRect = RectF()
    private val panelPath = Path()
    private val iconPath = Path()
    private val cardClipPath = Path()
    private val panelRadii = FloatArray(8)

    private val frameRunnable = Runnable {
        animScheduled = false
        val now = System.nanoTime()
        val dtMs = if (lastFrameNanos == 0L) 16f else ((now - lastFrameNanos) / 1_000_000f).coerceIn(1f, 50f)
        lastFrameNanos = now

        val geo = geometry
        if (geo != null) {
            mascotState.step(dtMs, geo.mascotAnchorX, geo.mascotAnchorY, config.mascot.idleBlinkEnabled)
        }
        invalidate()
        if (isAttachedToWindow && mascotState.hasActiveAnimation) {
            scheduleNextFrame()
        } else {
            // TRUE idle sleep: stop 60/120Hz loop and wake lazily only for cute blink
            lastFrameNanos = 0L
            scheduleLazyBlinkWake()
        }
    }

    private val idleBlinkWakeRunnable = Runnable {
        idleBlinkScheduled = false
        if (!isAttachedToWindow || !config.mascot.enabled || !config.mascot.idleBlinkEnabled) return@Runnable
        if (!mascotState.hasActiveAnimation) {
            mascotState.blinkTimerMs = 2400f
            ensureAnimating()
        }
    }

    private val longPressRunnable = Runnable {
        val kr = pressedKeyRect ?: return@Runnable
        if (drawer != QuickDrawer.NONE) return@Runnable
        if (kr.spec.id == "comma") {
            longPressTriggered = true
            drawerScrollY = 0f
            mediaTab = MediaTab.EMOJI
            drawer = QuickDrawer.MEDIA
            pressedKeyId = null
            pressedKeyRect = null
            mascotState.releaseTouches()
            listener?.onRequestClipboardRefresh()
            playFeedback(isAccent = true)
            invalidate()
            return@Runnable
        }
        val out = kr.spec.longPressOutput
        if (out.isNotEmpty()) {
            longPressTriggered = true
            listener?.onTextKey(out)
            playFeedback(isAccent = true)
            invalidate()
        }
    }

    private fun isCursorSwipeKey(spec: KeySpec): Boolean =
        spec.type == KeyType.SPACE || spec.type == KeyType.LANGUAGE || spec.type == KeyType.GLOBE

    private fun hasLongPressAction(spec: KeySpec): Boolean =
        spec.longPressOutput.isNotEmpty() || spec.id == "comma"

    private fun stopAllGifDrawables() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            for (d in gifDrawableCache.values) {
                (d as? AnimatedImageDrawable)?.stop()
                d.callback = null
            }
        }
        activeGifKeys.clear()
    }

    private fun getOrLoadGifDrawable(key: String, file: File?): Drawable? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || file == null || !file.exists()) return null
        gifDrawableCache[key]?.let { existing ->
            if (existing.callback == null) existing.callback = gifCallback
            return existing
        }
        val drawable = runCatching {
            val src = ImageDecoder.createSource(file)
            ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maxDim = maxOf(info.size.width, info.size.height)
                if (maxDim > 180) {
                    val scale = 180f / maxDim
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(32),
                        (info.size.height * scale).toInt().coerceAtLeast(32)
                    )
                }
            }
        }.getOrNull() ?: return null
        if (gifDrawableCache.size >= 12) {
            val eldest = gifDrawableCache.entries.firstOrNull { it.key !in activeGifKeys }
                ?: gifDrawableCache.entries.firstOrNull()
            if (eldest != null) {
                (eldest.value as? AnimatedImageDrawable)?.stop()
                eldest.value.callback = null
                gifDrawableCache.remove(eldest.key)
            }
        }
        drawable.callback = gifCallback
        gifDrawableCache[key] = drawable
        return drawable
    }

    private val deleteRepeatRunnable = object : Runnable {
        override fun run() {
            val active = pressedKeyRect?.spec?.type == KeyType.BACKSPACE
            if (!active) return
            isDeleteRepeating = true
            deleteRepeatCount++
            listener?.onBackspace(isRepeat = true)
            playFeedback(isAccent = false)

            val geo = geometry
            val rect = pressedKeyRect?.bounds
            if (geo != null && rect != null && config.mascot.enabled) {
                mascotState.setDeleteHold(
                    active = true,
                    comboCount = deleteRepeatCount,
                    x = rect.centerX,
                    y = rect.centerY,
                    anchorX = geo.mascotAnchorX,
                    anchorY = geo.mascotAnchorY
                )
            }
            ensureAnimating()
            val delay = when {
                deleteRepeatCount > 18 -> 34L
                deleteRepeatCount > 8 -> 50L
                else -> 75L
            }
            handler.postDelayed(this, delay)
        }
    }

    init {
        isClickable = true
        isFocusable = false
    }

    fun setMascotFileProvider(provider: (String?) -> File?) {
        mascotFileProvider = provider
        reloadCustomMascotIfNeeded()
    }

    fun setMediaResolvers(
        mediaResolver: (MediaItem) -> File?,
        clipImageResolver: (ImageClip) -> File?
    ) {
        mediaFileResolver = mediaResolver
        clipImageFileResolver = clipImageResolver
    }

    fun setClipboardData(texts: List<TextClip>, images: List<ImageClip>) {
        textClips = texts
        imageClips = images
        if (drawer == QuickDrawer.CLIPBOARD) invalidate()
    }

    fun setMediaData(recents: List<String>, stickerItems: List<MediaItem>, gifItems: List<MediaItem>) {
        recentEmojis = recents
        stickers = stickerItems
        gifs = gifItems
        if (drawer == QuickDrawer.MEDIA) invalidate()
    }

    fun applyConfig(newConfig: KeyboardConfig) {
        val heightChanged =
            newConfig.layout.keyboardHeightDp != config.layout.keyboardHeightDp ||
                newConfig.layout.bottomPaddingDp != config.layout.bottomPaddingDp ||
                newConfig.layout.toolbarHeightDp != config.layout.toolbarHeightDp ||
                newConfig.layout.showToolbar != config.layout.showToolbar ||
                newConfig.layout.showNumberRow != config.layout.showNumberRow ||
                newConfig.layout.showUtilityRow != config.layout.showUtilityRow
        config = newConfig
        if (config.typing.soundEnabled) {
            soundEngine.ensureReady(config.typing.soundUseMediaStream)
        }
        reloadCustomMascotIfNeeded()
        rebuildGeometry(width.toFloat())
        if (heightChanged) requestLayout()
        ensureAnimating()
        invalidate()
    }

    fun playPreviewSound() {
        soundEngine.playKey(
            pack = config.typing.soundPack,
            volume = config.typing.soundVolume.coerceAtLeast(0.4f),
            useMediaStream = config.typing.soundUseMediaStream,
            isAccent = true
        )
    }

    fun setComposingState(preview: String, items: List<String>) {
        if (preview == composingPreview && items == candidates && drawer == QuickDrawer.NONE) return
        composingPreview = preview
        candidates = items
        if (preview.isNotEmpty() && drawer != QuickDrawer.NONE) {
            stopAllGifDrawables()
            drawer = QuickDrawer.NONE
        }
        invalidate()
    }

    fun setEnterLabel(label: String) {
        if (enterLabel == label) return
        enterLabel = label
        rebuildGeometry(width.toFloat())
        invalidate()
    }

    fun setDefaultPage(targetPage: KeyboardPage) {
        if (page == targetPage) return
        page = targetPage
        rebuildGeometry(width.toFloat())
        invalidate()
    }

    fun setAutoShift(enable: Boolean) {
        if (capsLock || page != KeyboardPage.ALPHA) return
        if (shifted == enable) return
        shifted = enable
        rebuildGeometry(width.toFloat())
        invalidate()
    }

    fun setVoiceListening(listening: Boolean) {
        if (voiceListening == listening) return
        voiceListening = listening
        invalidate()
    }

    fun setCanUndo(enabled: Boolean) {
        if (canUndo == enabled) return
        canUndo = enabled
        invalidate()
    }

    fun setSuggestedMedia(items: List<MediaItem>) {
        if (items.map { it.id } == suggestedMedia.map { it.id }) return
        suggestedMedia = items
        invalidate()
    }

    fun setTranslateState(
        source: String = translateSourceText,
        result: String = translateResultText,
        error: String = translateErrorText,
        loading: Boolean = translateLoading,
        target: TranslateTarget = translateTarget
    ) {
        translateSourceText = source
        translateResultText = result
        translateErrorText = error
        translateLoading = loading
        translateTarget = target
        if (drawer == QuickDrawer.TRANSLATE) invalidate()
    }

    fun triggerWelcomeGreeting() {
        val geo = geometry ?: return
        if (!config.mascot.enabled) return
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 5..10 -> "Chào buổi sáng!"
            in 11..13 -> "Nghỉ trưa nhé!"
            in 14..17 -> "Buổi chiều vui!"
            in 18..22 -> "Chào buổi tối!"
            else -> "Ngủ sớm nha~"
        }
        val showed = mascotState.triggerGreeting(
            anchorX = geo.mascotAnchorX,
            anchorY = geo.mascotAnchorY,
            text = greeting,
            nowMs = System.currentTimeMillis()
        )
        if (showed) {
            ensureAnimating()
            invalidate()
        }
    }

    private fun pickPetTapLine(isDoubleTap: Boolean): String {
        val lines = when (config.mascot.species) {
            MascotSpecies.NANBAO -> if (isDoubleTap) listOf("Yêu nhất nè!", "Thương quá!") else listOf("NanBao đây!", "Gõ vui nhé!", "Hì hì~")
            MascotSpecies.KINH_DEN -> if (isDoubleTap) listOf("Thương em!", "Ở đây nè!") else listOf("Chào bạn!", "Có mình rồi!", "Hả gì nè?")
            MascotSpecies.CAT -> if (isDoubleTap) listOf("Purr purr~", "Yêu quá!") else listOf("Meow~", "Mình nè!", "Gõ vui nha!")
            MascotSpecies.BUNNY -> if (isDoubleTap) listOf("Nhảy tưng~", "Thương lắm!") else listOf("Chào nha!", "Hí hí!", "Tai cụp nè!")
            MascotSpecies.SHIBA -> if (isDoubleTap) listOf("Gâu yêu!", "Vui quá!") else listOf("Woof~", "Ngoan nè!", "Hello!")
            MascotSpecies.BEAR -> if (isDoubleTap) listOf("Ôm chặt~", "Ấm áp!") else listOf("Chào nha!", "Mũm mĩm~", "Hì hì!")
            MascotSpecies.FROG -> if (isDoubleTap) listOf("Ộp yêu!", "Cố lên!") else listOf("Ộp ộp~", "Chào nhé!", "Vui lên!")
            MascotSpecies.FOX -> if (isDoubleTap) listOf("Thả tim~", "Cưng quá!") else listOf("Hế lô!", "Mình đây!", "Xinh nha!")
            MascotSpecies.SOLAR -> if (isDoubleTap) listOf("Kết nối yêu thương!", "Ấm áp quá!") else listOf("Solar đây!", "Tỏa nắng nè!", "Chào bạn nắng!")
            MascotSpecies.CUSTOM_IMAGE -> if (isDoubleTap) listOf("Thương lắm!", "Yêu quá!") else listOf("Chào bạn!", "Hì hì!", "Mình nè!")
        }
        return lines[(petLineCursor++).mod(lines.size)]
    }

    private fun pickPetRubLine(): String {
        val lines = listOf("Êm quá~", "Thích ghê!", "Xoa nữa đi!", "Ngoan lắm~")
        return lines[(petLineCursor++).mod(lines.size)]
    }

    private fun isHitOnPet(x: Float, y: Float, geo: KeyboardGeometry, d: Float): Boolean {
        if (!config.mascot.enabled) return false
        val s = d * config.mascot.scale
        val dx = abs(x - geo.mascotAnchorX)
        return dx <= 28f * s && y in (geo.mascotAnchorY - 40f * s)..(geo.mascotAnchorY + 20f * s)
    }

    fun closeDrawers() {
        if (drawer != QuickDrawer.NONE) {
            stopAllGifDrawables()
            drawer = QuickDrawer.NONE
            invalidate()
        }
    }

    fun release() {
        handler.removeCallbacks(deleteRepeatRunnable)
        handler.removeCallbacks(longPressRunnable)
        handler.removeCallbacks(idleBlinkWakeRunnable)
        removeCallbacks(frameRunnable)
        animScheduled = false
        idleBlinkScheduled = false
        stopAllGifDrawables()
        gifDrawableCache.clear()
        soundEngine.release()
        customBitmap?.recycle()
        customBitmap = null
        loadedCustomFileName = null
        thumbCache.values.forEach { if (!it.isRecycled) it.recycle() }
        thumbCache.clear()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (config.typing.soundEnabled) {
            soundEngine.ensureReady(config.typing.soundUseMediaStream)
        }
        scheduleLazyBlinkWake()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        handler.removeCallbacks(deleteRepeatRunnable)
        handler.removeCallbacks(longPressRunnable)
        handler.removeCallbacks(idleBlinkWakeRunnable)
        removeCallbacks(frameRunnable)
        stopAllGifDrawables()
        animScheduled = false
        idleBlinkScheduled = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val density = resources.displayMetrics.density
        val widthPx = MeasureSpec.getSize(widthMeasureSpec).coerceAtLeast((320 * density).toInt())
        val desiredHeight = KeyboardLayoutBuilder.computeTotalHeightPx(config.layout, density).toInt()
        val heightPx = resolveSize(desiredHeight, heightMeasureSpec)
        setMeasuredDimension(widthPx, heightPx)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuildGeometry(w.toFloat())
    }

    private fun rebuildGeometry(w: Float) {
        if (w <= 0f) return
        val density = resources.displayMetrics.density
        geometry = KeyboardLayoutBuilder.build(
            widthPx = w,
            density = density,
            layout = config.layout,
            mascot = config.mascot,
            page = page,
            shifted = shifted || capsLock,
            inputMode = config.typing.inputMode,
            enterLabel = enterLabel
        )
    }

    private fun reloadCustomMascotIfNeeded() {
        val fileName = config.mascot.customImageFileName
        if (fileName == loadedCustomFileName && (fileName == null || customBitmap != null)) return
        customBitmap?.recycle()
        customBitmap = null
        loadedCustomFileName = fileName
        if (fileName != null) {
            val file = mascotFileProvider?.invoke(fileName)
            if (file != null && file.exists()) {
                customBitmap = runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            }
        }
    }

    private fun getCachedThumb(key: String, file: File?, maxEdge: Int, preferOpaque: Boolean = false): Bitmap? {
        if (file == null || !file.exists()) return null
        thumbCache[key]?.let { if (!it.isRecycled) return it }
        val bmp = runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            val longest = maxOf(opts.outWidth, opts.outHeight)
            while (longest / sample > maxEdge) sample *= 2
            BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply {
                    inSampleSize = sample
                    if (preferOpaque) inPreferredConfig = Bitmap.Config.RGB_565
                }
            )
        }.getOrNull() ?: return null
        if (thumbCache.size >= 48) {
            val eldest = thumbCache.entries.firstOrNull()
            if (eldest != null) {
                eldest.value.recycle()
                thumbCache.remove(eldest.key)
            }
        }
        thumbCache[key] = bmp
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val geo = geometry ?: return
        val d = resources.displayMetrics.density
        val c = config.colors
        val l = config.layout

        val panelRadius = l.panelCornerRadiusDp * d
        panelRadii[0] = panelRadius; panelRadii[1] = panelRadius
        panelRadii[2] = panelRadius; panelRadii[3] = panelRadius
        panelRadii[4] = 0f; panelRadii[5] = 0f
        panelRadii[6] = 0f; panelRadii[7] = 0f
        panelPath.reset()
        tempRect.set(0f, geo.panelTopPx, geo.widthPx, height.toFloat())
        panelPath.addRoundRect(tempRect, panelRadii, Path.Direction.CW)
        panelPaint.color = c.keyboardBg
        canvas.drawPath(panelPath, panelPaint)

        geo.toolbarBounds?.let { tb ->
            panelPaint.color = c.toolbarBg
            canvas.save()
            canvas.clipPath(panelPath)
            canvas.drawRect(tb.left, tb.top, tb.right, tb.bottom, panelPaint)
            canvas.restore()

            if (drawer == QuickDrawer.NONE && (candidates.isNotEmpty() || composingPreview.isNotEmpty() || suggestedMedia.isNotEmpty())) {
                drawCandidateStrip(canvas, tb, d)
            } else {
                candidateUndoRect.setEmpty()
                suggestedMediaRects.clear()
                drawToolbarIcons(canvas, geo, d)
            }
        }

        if (drawer != QuickDrawer.NONE) {
            drawDrawer(canvas, geo, d)
        } else {
            drawKeys(canvas, geo, d)
            drawOneHandedGutter(canvas, geo, d)
            drawGlideTrail(canvas, d)
        }

        // Voice listening indicator banner right over toolbar
        if (voiceListening && geo.toolbarBounds != null && drawer == QuickDrawer.NONE) {
            val tb = geo.toolbarBounds
            pillPaint.color = Color.argb(235, Color.red(c.accentBg), Color.green(c.accentBg), Color.blue(c.accentBg))
            tempRect.set(tb.left + 8f * d, tb.top + 6f * d, (geo.mascotAnchorX - 30f * d).coerceAtLeast(tb.left + 120f * d), tb.bottom - 6f * d)
            canvas.drawRoundRect(tempRect, 14f * d, 14f * d, pillPaint)
            boldTextPaint.color = c.accentText
            boldTextPaint.textSize = 12.5f * d
            canvas.drawText("🎙 Đang nghe… (chạm dừng)", tempRect.centerX(), tempRect.centerY() + 4.5f * d, boldTextPaint)
        }

        // Bottom chin visual gesture bar
        if (geo.bottomPaddingPx >= 12f * d) {
            val handleY = height - minOf(geo.bottomPaddingPx * 0.42f, 10f * d)
            val handleW = 96f * d
            pillPaint.color = Color.argb(38, Color.red(c.keyText), Color.green(c.keyText), Color.blue(c.keyText))
            tempRect.set(geo.widthPx * 0.5f - handleW * 0.5f, handleY - 2f * d, geo.widthPx * 0.5f + handleW * 0.5f, handleY + 2f * d)
            canvas.drawRoundRect(tempRect, 2f * d, 2f * d, pillPaint)
        }

        if (drawer == QuickDrawer.NONE) {
            mascotRenderer.drawStamps(canvas, mascotState, config.mascot, d)
        }

        if (config.mascot.enabled) {
            mascotRenderer.drawMascot(
                canvas = canvas,
                state = mascotState,
                config = config.mascot,
                anchorX = geo.mascotAnchorX,
                anchorY = geo.mascotAnchorY,
                density = d,
                customBitmap = customBitmap
            )
            mascotRenderer.drawGreetingBubble(
                canvas = canvas,
                state = mascotState,
                config = config.mascot,
                anchorX = geo.mascotAnchorX,
                anchorY = geo.mascotAnchorY,
                canvasWidth = geo.widthPx,
                accentColor = c.accentBg,
                density = d
            )
        }

        if (config.mascot.showDeleteComboCounter && mascotState.comboFadeMs > 0f && mascotState.deleteComboCount >= 2) {
            val alpha = (mascotState.comboFadeMs / 400f).coerceIn(0f, 1f)
            boldTextPaint.color = c.comboCounterText
            boldTextPaint.alpha = (alpha * 255).toInt()
            boldTextPaint.textSize = 14f * d
            val cx = (geo.mascotAnchorX - 42f * d).coerceAtLeast(32f * d)
            val cy = (geo.toolbarBounds?.centerY ?: 22f * d) - 4f * d
            canvas.drawText("×${mascotState.deleteComboCount}", cx, cy, boldTextPaint)
            boldTextPaint.alpha = 255
        }

        if (config.layout.showKeyPopup && drawer == QuickDrawer.NONE) {
            val kr = pressedKeyRect
            if (kr != null && kr.spec.type == KeyType.CHAR) {
                drawKeyPopup(canvas, kr, d)
            }
        }
    }

    private fun drawToolbarIcons(canvas: Canvas, geo: KeyboardGeometry, d: Float) {
        val c = config.colors
        val r = 8.5f * d
        val activeColor = c.accentBg
        val idleColor = c.toolbarIconColor

        for (btn in geo.toolbarButtons) {
            val cx = btn.bounds.centerX
            val cy = btn.bounds.centerY
            if (config.mascot.enabled && abs(cx - geo.mascotAnchorX) < 26f * d) continue

            val isActive = when (btn.id) {
                ToolbarAction.THEMES -> drawer == QuickDrawer.THEMES
                ToolbarAction.MASCOTS -> drawer == QuickDrawer.MASCOTS
                ToolbarAction.UNDO -> false
                ToolbarAction.CLIPBOARD -> drawer == QuickDrawer.CLIPBOARD
                ToolbarAction.MEDIA -> drawer == QuickDrawer.MEDIA
                ToolbarAction.TRANSLATE -> drawer == QuickDrawer.TRANSLATE
                ToolbarAction.VOICE -> voiceListening
                ToolbarAction.LAYOUT_QUICK -> drawer == QuickDrawer.LAYOUT
                ToolbarAction.NUMBERS_TOGGLE -> config.layout.showNumberRow
                ToolbarAction.OPEN_STUDIO -> false
            }
            val color = when {
                btn.id == ToolbarAction.UNDO && !canUndo -> Color.argb(95, Color.red(idleColor), Color.green(idleColor), Color.blue(idleColor))
                isActive -> activeColor
                else -> idleColor
            }
            iconPaint.color = color
            iconPaint.strokeWidth = 1.8f * d
            if (isActive) {
                pillPaint.color = Color.argb(34, Color.red(activeColor), Color.green(activeColor), Color.blue(activeColor))
                canvas.drawCircle(cx, cy, 15f * d, pillPaint)
            }

            when (btn.id) {
                ToolbarAction.THEMES -> {
                    tempRect.set(cx - r, cy - r * 0.7f, cx + r, cy + r * 0.7f)
                    canvas.drawRoundRect(tempRect, 3f * d, 3f * d, iconPaint)
                    canvas.drawLine(cx - r * 0.45f, cy, cx + r * 0.45f, cy, iconPaint)
                }
                ToolbarAction.MASCOTS -> {
                    iconPath.reset()
                    iconPath.moveTo(cx - r * 0.68f, cy + r * 0.42f)
                    iconPath.lineTo(cx - r * 0.56f, cy - r * 0.68f)
                    iconPath.lineTo(cx, cy - r * 0.08f)
                    iconPath.lineTo(cx + r * 0.56f, cy - r * 0.68f)
                    iconPath.lineTo(cx + r * 0.68f, cy + r * 0.42f)
                    canvas.drawPath(iconPath, iconPaint)
                }
                ToolbarAction.UNDO -> {
                    drawUndoIcon(canvas, cx, cy, r * 0.88f, color, d)
                }
                ToolbarAction.CLIPBOARD -> {
                    tempRect.set(cx - r * 0.66f, cy - r * 0.75f, cx + r * 0.66f, cy + r * 0.85f)
                    canvas.drawRoundRect(tempRect, 2.5f * d, 2.5f * d, iconPaint)
                    tempRect.set(cx - r * 0.34f, cy - r * 0.95f, cx + r * 0.34f, cy - r * 0.52f)
                    pillPaint.color = color
                    canvas.drawRoundRect(tempRect, 1.5f * d, 1.5f * d, pillPaint)
                }
                ToolbarAction.MEDIA -> {
                    boldTextPaint.color = color
                    boldTextPaint.textSize = 10.5f * d
                    canvas.drawText("(•ᴗ•)", cx, cy + 4f * d, boldTextPaint)
                }
                ToolbarAction.TRANSLATE -> {
                    boldTextPaint.color = color
                    boldTextPaint.textSize = 12.5f * d
                    canvas.drawText("译", cx, cy + 4.5f * d, boldTextPaint)
                }
                ToolbarAction.VOICE -> {
                    // Clean vector microphone icon
                    tempRect.set(cx - 3.2f * d, cy - 7.2f * d, cx + 3.2f * d, cy + 1.2f * d)
                    canvas.drawRoundRect(tempRect, 3.2f * d, 3.2f * d, iconPaint)
                    tempRect.set(cx - 6.0f * d, cy - 3.0f * d, cx + 6.0f * d, cy + 4.4f * d)
                    canvas.drawArc(tempRect, 0f, 180f, false, iconPaint)
                    canvas.drawLine(cx, cy + 4.4f * d, cx, cy + 7.5f * d, iconPaint)
                    canvas.drawLine(cx - 3.8f * d, cy + 7.5f * d, cx + 3.8f * d, cy + 7.5f * d, iconPaint)
                }
                ToolbarAction.NUMBERS_TOGGLE -> {
                    boldTextPaint.color = color
                    boldTextPaint.textSize = 11.5f * d
                    canvas.drawText("123", cx, cy + 4f * d, boldTextPaint)
                }
                ToolbarAction.LAYOUT_QUICK -> {
                    canvas.drawLine(cx - r * 0.75f, cy - r * 0.38f, cx + r * 0.75f, cy - r * 0.38f, iconPaint)
                    canvas.drawLine(cx - r * 0.75f, cy + r * 0.38f, cx + r * 0.75f, cy + r * 0.38f, iconPaint)
                    pillPaint.color = color
                    canvas.drawCircle(cx - r * 0.25f, cy - r * 0.38f, 2.4f * d, pillPaint)
                    canvas.drawCircle(cx + r * 0.30f, cy + r * 0.38f, 2.4f * d, pillPaint)
                }
                ToolbarAction.OPEN_STUDIO -> {
                    boldTextPaint.color = color
                    boldTextPaint.textSize = 15f * d
                    canvas.drawText("⚙", cx, cy + 5.5f * d, boldTextPaint)
                }
            }
        }
    }

    private fun drawUndoIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int, d: Float) {
        iconPaint.color = color
        iconPaint.strokeWidth = 1.9f * d
        // Curved arrow body looping clockwise from left-top back to bottom-right
        tempRect.set(cx - r * 0.72f, cy - r * 0.42f, cx + r * 0.78f, cy + r * 0.92f)
        canvas.drawArc(tempRect, 200f, 155f, false, iconPaint)
        // Arrowhead pointing left-down on the left end of the arc
        val tipX = cx - r * 0.82f
        val tipY = cy + r * 0.05f
        iconPath.reset()
        iconPath.moveTo(tipX - r * 0.04f, tipY - r * 0.56f)
        iconPath.lineTo(tipX, tipY)
        iconPath.lineTo(tipX + r * 0.56f, tipY - r * 0.08f)
        canvas.drawPath(iconPath, iconPaint)
    }

    private fun drawCandidateStrip(canvas: Canvas, tb: RectBounds, d: Float) {
        val c = config.colors
        candidateRects.clear()
        candidateUndoRect.setEmpty()
        suggestedMediaRects.clear()
        var curX = 10f * d
        var maxRight = (geometry?.mascotAnchorX ?: tb.right) - 34f * d

        // Reserve space on the right edge for 1–2 contextual Sticker/GIF suggestion thumbnails
        if (suggestedMedia.isNotEmpty()) {
            val thumbSize = 28f * d
            val thumbGap = 5f * d
            val maxThumbs = if (maxRight - curX >= 170f * d) 2 else if (maxRight - curX >= 100f * d) 1 else 0
            val shown = suggestedMedia.take(maxThumbs)
            var rx = maxRight
            for (item in shown.reversed()) {
                val rect = RectF(rx - thumbSize, tb.centerY - thumbSize * 0.5f, rx, tb.centerY + thumbSize * 0.5f)
                suggestedMediaRects.add(item to rect)
                val file = mediaFileResolver?.invoke(item)
                val isGif = item.mimeType == "image/gif"
                val cacheKey = if (isGif) "gif_${item.fileName}" else "st_${item.fileName}"
                val bmp = getCachedThumb(cacheKey, file, 128, preferOpaque = isGif)
                canvas.save()
                cardClipPath.reset()
                cardClipPath.addRoundRect(rect, 8f * d, 8f * d, Path.Direction.CW)
                canvas.clipPath(cardClipPath)
                if (bmp != null) {
                    canvas.drawBitmap(bmp, null, rect, bitmapPaint)
                } else {
                    pillPaint.color = c.composingPillBg
                    canvas.drawRect(rect, pillPaint)
                }
                canvas.restore()
                // Subtle accent border + tiny "G" dot for GIFs so user sees animated media at a glance
                iconPaint.color = Color.argb(120, Color.red(c.accentBg), Color.green(c.accentBg), Color.blue(c.accentBg))
                iconPaint.strokeWidth = 1.2f * d
                canvas.drawRoundRect(rect, 8f * d, 8f * d, iconPaint)
                if (isGif) {
                    pillPaint.color = 0xAA000000.toInt()
                    canvas.drawRoundRect(RectF(rect.right - 13f * d, rect.top + 1.5f * d, rect.right - 1.5f * d, rect.top + 9.5f * d), 3f * d, 3f * d, pillPaint)
                    boldTextPaint.color = Color.WHITE
                    boldTextPaint.textSize = 6.5f * d
                    canvas.drawText("G", rect.right - 7.2f * d, rect.top + 7.7f * d, boldTextPaint)
                }
                rx -= thumbSize + thumbGap
            }
            if (shown.isNotEmpty()) {
                maxRight = rx - 2f * d
            }
        }

        // Gboard-style compact Undo button pinned to the left edge of the candidate strip
        if ((canUndo || composingPreview.isNotEmpty()) && maxRight - curX >= 110f * d) {
            val btnSize = 28f * d
            candidateUndoRect.set(curX - 2f * d, tb.centerY - btnSize * 0.5f, curX + btnSize - 2f * d, tb.centerY + btnSize * 0.5f)
            pillPaint.color = Color.argb(26, Color.red(c.toolbarIconColor), Color.green(c.toolbarIconColor), Color.blue(c.toolbarIconColor))
            canvas.drawCircle(candidateUndoRect.centerX(), candidateUndoRect.centerY(), btnSize * 0.46f, pillPaint)
            drawUndoIcon(canvas, candidateUndoRect.centerX(), candidateUndoRect.centerY(), 6.8f * d, c.toolbarIconColor, d)
            curX += btnSize + 6f * d
        }

        val showSubRaw = composingPreview.isNotEmpty() && candidates.firstOrNull() != composingPreview
        if (showSubRaw) {
            leftTextPaint.textSize = 10.5f * d
            leftTextPaint.color = Color.argb(185, Color.red(c.toolbarIconColor), Color.green(c.toolbarIconColor), Color.blue(c.toolbarIconColor))
            canvas.drawText(composingPreview, curX, tb.top + 11f * d, leftTextPaint)
        }

        val items = if (candidates.isNotEmpty()) candidates else if (composingPreview.isNotEmpty()) listOf(composingPreview) else emptyList()
        val centerY = tb.centerY + (if (showSubRaw) 5.5f * d else 0f)
        val chipH = 26f * d

        items.forEachIndexed { idx, word ->
            textPaint.textSize = 14.5f * d
            val w = max(36f * d, textPaint.measureText(word) + 20f * d)
            if (curX + w > maxRight && idx > 0) return@forEachIndexed
            val chipRect = RectF(curX, centerY - chipH * 0.5f, curX + w, centerY + chipH * 0.5f)
            candidateRects.add(word to chipRect)

            if (idx == 0) {
                pillPaint.color = c.composingPillBg
                canvas.drawRoundRect(chipRect, chipH * 0.5f, chipH * 0.5f, pillPaint)
                textPaint.color = c.composingPillText
            } else {
                textPaint.color = c.toolbarIconColor
            }
            val baseline = chipRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(word, chipRect.centerX(), baseline, textPaint)
            curX += w + 8f * d
        }
    }

    private fun drawOneHandedGutter(canvas: Canvas, geo: KeyboardGeometry, d: Float) {
        val g = geo.oneHandedGutterBounds ?: return
        val c = config.colors
        geo.oneHandedSwapBounds?.let { b ->
            keyPaint.color = c.modifierKeyBg
            canvas.drawCircle(b.centerX, b.centerY, b.width * 0.5f, keyPaint)
            boldTextPaint.color = c.modifierKeyText
            boldTextPaint.textSize = 18f * d
            val base = b.centerY - (boldTextPaint.descent() + boldTextPaint.ascent()) * 0.5f
            canvas.drawText("⇄", b.centerX, base, boldTextPaint)
        }
        geo.oneHandedExpandBounds?.let { b ->
            keyPaint.color = c.modifierKeyBg
            canvas.drawCircle(b.centerX, b.centerY, b.width * 0.5f, keyPaint)
            boldTextPaint.color = c.modifierKeyText
            boldTextPaint.textSize = 17f * d
            val base = b.centerY - (boldTextPaint.descent() + boldTextPaint.ascent()) * 0.5f
            canvas.drawText("⤢", b.centerX, base, boldTextPaint)
        }
        // Subtle separator line between gutter and active keyboard
        iconPaint.color = Color.argb(30, Color.red(c.keyText), Color.green(c.keyText), Color.blue(c.keyText))
        iconPaint.strokeWidth = 1f * d
        val lineX = if (config.layout.oneHandedMode == OneHandedMode.LEFT) g.left else g.right
        canvas.drawLine(lineX, geo.keysAreaTopPx, lineX, geo.keysAreaBottomPx, iconPaint)
    }

    private fun drawGlideTrail(canvas: Canvas, d: Float) {
        if (!glideActive || glidePoints.size < 2) return
        val accent = config.colors.accentBg
        iconPath.reset()
        iconPath.moveTo(glidePoints[0].x, glidePoints[0].y)
        for (i in 1 until glidePoints.size) {
            iconPath.lineTo(glidePoints[i].x, glidePoints[i].y)
        }
        iconPaint.color = Color.argb(145, Color.red(accent), Color.green(accent), Color.blue(accent))
        iconPaint.strokeWidth = 5.5f * d
        canvas.drawPath(iconPath, iconPaint)
        iconPaint.color = Color.argb(235, 255, 255, 255)
        iconPaint.strokeWidth = 2.0f * d
        canvas.drawPath(iconPath, iconPaint)
    }

    private fun drawTranslateDrawer(canvas: Canvas, geo: KeyboardGeometry, d: Float) {
        val c = config.colors
        val pad = 12f * d
        var y = geo.keysAreaTopPx + 8f * d
        val w = geo.widthPx - pad * 2f

        // Row 1: target language selector chips
        val targets = TranslateTarget.entries
        val gap = 6f * d
        val chipW = (w - gap * (targets.size - 1)) / targets.size
        val chipH = 34f * d
        targets.forEachIndexed { idx, t ->
            val l = pad + idx * (chipW + gap)
            val rect = RectF(l, y, l + chipW, y + chipH)
            val selected = t == translateTarget
            drawerHits.add(DrawerHit("tr_target:${t.name}", rect))
            keyPaint.color = if (selected) c.accentBg else c.keyBg
            canvas.drawRoundRect(rect, 12f * d, 12f * d, keyPaint)
            boldTextPaint.color = if (selected) c.accentText else c.keyText
            boldTextPaint.textSize = 13.5f * d
            val base = rect.centerY() - (boldTextPaint.descent() + boldTextPaint.ascent()) * 0.5f
            canvas.drawText(t.label, rect.centerX(), base, boldTextPaint)
        }
        y += chipH + 10f * d

        // Source & result card
        val cardH = (geo.keysAreaBottomPx - y - 48f * d).coerceAtLeast(66f * d)
        val card = RectF(pad, y, pad + w, y + cardH)
        keyPaint.color = c.keyBg
        canvas.drawRoundRect(card, 14f * d, 14f * d, keyPaint)

        leftTextPaint.textSize = 12f * d
        leftTextPaint.color = Color.argb(180, Color.red(c.keyText), Color.green(c.keyText), Color.blue(c.keyText))
        val srcLine = if (translateSourceText.isBlank()) "Chưa có chữ — hãy gõ hoặc bôi đen văn bản." else "Gốc: ${translateSourceText.take(44)}"
        canvas.drawText(srcLine, card.left + 12f * d, card.top + 22f * d, leftTextPaint)

        leftTextPaint.textSize = 14.5f * d
        val displayResult = when {
            translateLoading -> "Đang dịch…"
            translateErrorText.isNotEmpty() -> translateErrorText
            translateResultText.isNotEmpty() -> translateResultText
            else -> "Chạm 'Dịch câu vừa gõ' để dịch nhanh."
        }
        leftTextPaint.color = if (translateErrorText.isNotEmpty()) 0xFFD94662.toInt() else c.keyText
        canvas.drawText(displayResult.take(44), card.left + 12f * d, card.top + 46f * d, leftTextPaint)
        if (displayResult.length > 44) {
            canvas.drawText(displayResult.drop(44).take(44), card.left + 12f * d, card.top + 66f * d, leftTextPaint)
        }
        y += cardH + 10f * d

        // Action row: Dịch lại | Chèn bản dịch
        val btnH = 38f * d
        val halfW = (w - gap) * 0.5f
        val goRect = RectF(pad, y, pad + halfW, y + btnH)
        val insRect = RectF(pad + halfW + gap, y, pad + w, y + btnH)
        drawerHits.add(DrawerHit("tr_go", goRect))
        keyPaint.color = c.modifierKeyBg
        canvas.drawRoundRect(goRect, 12f * d, 12f * d, keyPaint)
        boldTextPaint.color = c.modifierKeyText
        boldTextPaint.textSize = 13f * d
        canvas.drawText("Dịch câu vừa gõ", goRect.centerX(), goRect.centerY() + 4.5f * d, boldTextPaint)

        val canInsert = translateResultText.isNotEmpty() && !translateLoading
        drawerHits.add(DrawerHit("tr_insert", insRect))
        keyPaint.color = if (canInsert) c.accentBg else c.modifierKeyBg
        canvas.drawRoundRect(insRect, 12f * d, 12f * d, keyPaint)
        boldTextPaint.color = if (canInsert) c.accentText else Color.argb(110, Color.red(c.modifierKeyText), Color.green(c.modifierKeyText), Color.blue(c.modifierKeyText))
        canvas.drawText("Chèn vào ô chat", insRect.centerX(), insRect.centerY() + 4.5f * d, boldTextPaint)
    }

    private fun drawKeys(canvas: Canvas, geo: KeyboardGeometry, d: Float) {
        val c = config.colors
        val l = config.layout
        val cornerR = l.keyCornerRadiusDp * d
        val elev = l.keyElevationDp * d
        val borderW = l.keyBorderWidthDp * d

        for (kr in geo.keys) {
            val spec = kr.spec
            val b = kr.bounds
            val isPressed = spec.id == pressedKeyId
            val isUtilityIcon = spec.type == KeyType.GLOBE || spec.type == KeyType.VOICE_OR_STUDIO

            if (isUtilityIcon) {
                textPaint.color = c.toolbarIconColor
                textPaint.textSize = 19f * d
                val baseline = b.centerY - (textPaint.descent() + textPaint.ascent()) * 0.5f
                canvas.drawText(spec.label, b.centerX, baseline, textPaint)
                continue
            }

            val pressOffsetY = if (isPressed) 1.5f * d else 0f
            tempRect.set(b.left, b.top + pressOffsetY, b.right, b.bottom + pressOffsetY)

            if (elev > 0.2f && !isPressed) {
                shadowPaint.color = c.shadowColor
                canvas.drawRoundRect(
                    tempRect.left, tempRect.top + elev,
                    tempRect.right, tempRect.bottom + elev,
                    cornerR, cornerR, shadowPaint
                )
            }

            keyPaint.color = when {
                spec.isAccent -> if (isPressed) c.accentPressedBg else c.accentBg
                spec.isModifier -> if (isPressed) c.modifierKeyPressedBg else c.modifierKeyBg
                else -> if (isPressed) c.keyPressedBg else c.keyBg
            }
            canvas.drawRoundRect(tempRect, cornerR, cornerR, keyPaint)

            if (borderW > 0.1f) {
                borderPaint.color = c.borderColor
                borderPaint.strokeWidth = borderW
                canvas.drawRoundRect(tempRect, cornerR, cornerR, borderPaint)
            }

            if (spec.type == KeyType.SHIFT && (shifted || capsLock)) {
                pillPaint.color = c.accentBg
                canvas.drawCircle(tempRect.centerX(), tempRect.top + 6f * d, 2.5f * d, pillPaint)
            }

            val p = if (spec.isAccent) boldTextPaint else textPaint
            p.color = when {
                spec.isAccent -> c.accentText
                spec.isModifier -> c.modifierKeyText
                else -> c.keyText
            }
            val sizeSp = when (spec.type) {
                KeyType.SPACE, KeyType.LANGUAGE, KeyType.MODE_SYMBOLS_1, KeyType.MODE_SYMBOLS_2, KeyType.MODE_ALPHA ->
                    max(11.5f, l.keyTextSizeSp * 0.68f)
                KeyType.ENTER -> max(13f, l.keyTextSizeSp * 0.78f)
                else -> l.keyTextSizeSp
            }
            p.textSize = sizeSp * d
            val baseline = tempRect.centerY() - (p.descent() + p.ascent()) * 0.5f
            val labelToDraw = if (spec.type == KeyType.SPACE && spaceSwiped) "◄   ►" else spec.label
            canvas.drawText(labelToDraw, tempRect.centerX(), baseline, p)

            // Subtle vector smiley hint on top-right corner of comma key (hold for Emoji/Sticker/GIF)
            if (spec.id == "comma") {
                val hx = tempRect.right - 8.5f * d
                val hy = tempRect.top + 8.5f * d
                val hr = 4.0f * d
                iconPaint.color = Color.argb(135, Color.red(c.keyText), Color.green(c.keyText), Color.blue(c.keyText))
                iconPaint.strokeWidth = 1.15f * d
                canvas.drawCircle(hx, hy, hr, iconPaint)
                pillPaint.color = iconPaint.color
                canvas.drawCircle(hx - 1.4f * d, hy - 0.8f * d, 0.7f * d, pillPaint)
                canvas.drawCircle(hx + 1.4f * d, hy - 0.8f * d, 0.7f * d, pillPaint)
                canvas.drawArc(hx - 2.1f * d, hy - 1.2f * d, hx + 2.1f * d, hy + 2.3f * d, 18f, 144f, false, iconPaint)
            }

            // Subtle long-press hint digit on top-right corner of q..p when number row is hidden
            if (spec.longPressOutput.isNotEmpty() && spec.type == KeyType.CHAR) {
                leftTextPaint.color = Color.argb(115, Color.red(c.keyText), Color.green(c.keyText), Color.blue(c.keyText))
                leftTextPaint.textSize = 9.5f * d
                leftTextPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText(spec.longPressOutput, tempRect.right - 4.5f * d, tempRect.top + 11f * d, leftTextPaint)
                leftTextPaint.textAlign = Paint.Align.LEFT
            }
        }
    }

    private fun drawDrawer(canvas: Canvas, geo: KeyboardGeometry, d: Float) {
        drawerHits.clear()
        when (drawer) {
            QuickDrawer.THEMES -> drawSimpleChipDrawer(
                canvas, geo, d, 2,
                ThemePresets.all.map { Triple("preset:${it.id}", it.name, it.colors.accentBg) }
            )
            QuickDrawer.MASCOTS -> drawSimpleChipDrawer(
                canvas, geo, d, 2,
                MascotSpecies.entries.filter { it != MascotSpecies.CUSTOM_IMAGE }
                    .map { Triple("species:${it.name}", it.displayName, null) } +
                    listOf(
                        Triple("mascot_pose_cycle", "Dáng: ${config.mascot.pose.displayName}", null),
                        Triple("mascot_toggle", if (config.mascot.enabled) "Ẩn linh vật" else "Hiện linh vật", null)
                    )
            )
            QuickDrawer.LAYOUT -> drawSimpleChipDrawer(
                canvas, geo, d, 2,
                listOf(
                    Triple("h_minus", "Cao -16", null),
                    Triple("h_plus", "Cao +16", null),
                    Triple("b_minus", "Đáy -8", null),
                    Triple("b_plus", "Đáy +8", null),
                    Triple("r_minus", "Bo -3", null),
                    Triple("r_plus", "Bo +3", null),
                    Triple("num_toggle", "Hàng số (1–0)", null),
                    Triple("lang_toggle", "Phím ngôn ngữ", null),
                    Triple("onehand:LEFT", "1 tay Trái", null),
                    Triple("onehand:RIGHT", "1 tay Phải", null),
                    Triple("onehand:OFF", "Mở rộng", null),
                    Triple("glide_toggle", "Gõ lướt (Glide)", null)
                )
            )
            QuickDrawer.CLIPBOARD -> drawClipboardDrawer(canvas, geo, d)
            QuickDrawer.MEDIA -> drawMediaDrawer(canvas, geo, d)
            QuickDrawer.TRANSLATE -> drawTranslateDrawer(canvas, geo, d)
            QuickDrawer.NONE -> Unit
        }
    }

    private fun drawSimpleChipDrawer(
        canvas: Canvas,
        geo: KeyboardGeometry,
        d: Float,
        cols: Int,
        entries: List<Triple<String, String, Int?>>
    ) {
        val c = config.colors
        val pad = 12f * d
        val top = geo.keysAreaTopPx + 8f * d
        val w = geo.widthPx - pad * 2f
        val rows = ((entries.size + cols - 1) / cols).coerceAtLeast(1)
        val gap = 8f * d
        val cellW = (w - gap * (cols - 1)) / cols
        val cellH = minOf(48f * d, ((geo.keysAreaBottomPx - top) - gap * (rows - 1)) / rows).coerceAtLeast(30f * d)

        entries.forEachIndexed { idx, (id, label, swatch) ->
            val r = idx / cols
            val col = idx % cols
            val left = pad + col * (cellW + gap)
            val t = top + r * (cellH + gap)
            val rect = RectF(left, t, left + cellW, t + cellH)
            val selected = when {
                id.startsWith("preset:") -> config.presetId == id.removePrefix("preset:")
                id.startsWith("species:") -> config.mascot.species.name == id.removePrefix("species:")
                id == "num_toggle" -> config.layout.showNumberRow
                id == "lang_toggle" -> config.layout.showLanguageKey
                id == "glide_toggle" -> config.typing.glideTypingEnabled
                id.startsWith("onehand:") -> config.layout.oneHandedMode.name == id.removePrefix("onehand:")
                else -> false
            }
            drawerHits.add(DrawerHit(id, rect))
            keyPaint.color = if (selected) c.accentBg else c.keyBg
            canvas.drawRoundRect(rect, 14f * d, 14f * d, keyPaint)
            if (swatch != null) {
                pillPaint.color = swatch
                canvas.drawCircle(rect.left + 16f * d, rect.centerY(), 7f * d, pillPaint)
            }
            textPaint.color = if (selected) c.accentText else c.keyText
            textPaint.textSize = 13.5f * d
            val baseline = rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(label, rect.centerX() + (if (swatch != null) 8f * d else 0f), baseline, textPaint)
        }
    }

    private fun drawClipboardDrawer(canvas: Canvas, geo: KeyboardGeometry, d: Float) {
        val c = config.colors
        val pad = 10f * d
        val top = geo.keysAreaTopPx + 4f * d
        val tabH = 32f * d
        val gap = 6f * d

        // Header bar: [Văn bản] [Ảnh] [📸 Chụp mới] [✕]
        val tabs = listOf(
            "cliptab:TEXT" to ClipTab.TEXT.label,
            "cliptab:IMAGES" to ClipTab.IMAGES.label,
            "clip:screenshot" to "📸 Ảnh mới",
            "drawer:close" to "✕"
        )
        val tabW = (geo.widthPx - pad * 2f - gap * 3f - 34f * d) / 3f
        var x = pad
        tabs.forEachIndexed { i, (id, label) ->
            val w = if (i == 3) 34f * d else tabW
            val rect = RectF(x, top, x + w, top + tabH)
            val active = (i == 0 && clipTab == ClipTab.TEXT) || (i == 1 && clipTab == ClipTab.IMAGES)
            drawerHits.add(DrawerHit(id, rect))
            keyPaint.color = if (active) c.accentBg else c.modifierKeyBg
            canvas.drawRoundRect(rect, 10f * d, 10f * d, keyPaint)
            boldTextPaint.color = if (active) c.accentText else c.modifierKeyText
            boldTextPaint.textSize = 11.5f * d
            val base = rect.centerY() - (boldTextPaint.descent() + boldTextPaint.ascent()) * 0.5f
            canvas.drawText(label, rect.centerX(), base, boldTextPaint)
            x += w + gap
        }

        val bodyTop = top + tabH + 8f * d
        val bodyBottom = minOf(
            geo.keysAreaBottomPx + (if (config.layout.showUtilityRow) 28f * d else 0f),
            height - geo.bottomPaddingPx - 4f * d
        )
        val viewH = (bodyBottom - bodyTop).coerceAtLeast(40f * d)

        if (clipTab == ClipTab.TEXT) {
            if (textClips.isEmpty()) {
                drawerMaxScrollY = 0f
                textPaint.color = c.toolbarIconColor
                textPaint.textSize = 13f * d
                canvas.drawText("Chưa có mục clipboard nào. Sao chép văn bản để lưu!", geo.widthPx * 0.5f, (bodyTop + bodyBottom) * 0.5f, textPaint)
                return
            }
            val rowH = 40f * d
            val rowGap = 6f * d
            val hasClearBtn = textClips.any { !it.pinned }
            val contentH = textClips.size * (rowH + rowGap) + (if (hasClearBtn) 36f * d else 0f)
            drawerMaxScrollY = (contentH - viewH).coerceAtLeast(0f)
            drawerScrollY = drawerScrollY.coerceIn(0f, drawerMaxScrollY)

            canvas.save()
            canvas.clipRect(0f, bodyTop, geo.widthPx, bodyBottom)
            var y = bodyTop - drawerScrollY
            textClips.forEach { clip ->
                val card = RectF(pad, y, geo.widthPx - pad - 68f * d, y + rowH)
                val pinRect = RectF(geo.widthPx - pad - 64f * d, y, geo.widthPx - pad - 34f * d, y + rowH)
                val delRect = RectF(geo.widthPx - pad - 30f * d, y, geo.widthPx - pad, y + rowH)
                if (card.bottom > bodyTop && card.top < bodyBottom) {
                    val visTop = max(card.top, bodyTop)
                    val visBot = minOf(card.bottom, bodyBottom)
                    drawerHits.add(DrawerHit("clip_paste:${clip.id}", RectF(card.left, visTop, card.right, visBot)))
                    drawerHits.add(DrawerHit("clip_pin:${clip.id}", RectF(pinRect.left, visTop, pinRect.right, visBot)))
                    drawerHits.add(DrawerHit("clip_del:${clip.id}", RectF(delRect.left, visTop, delRect.right, visBot)))

                    keyPaint.color = c.keyBg
                    canvas.drawRoundRect(card, 10f * d, 10f * d, keyPaint)
                    canvas.drawRoundRect(pinRect, 10f * d, 10f * d, keyPaint)
                    canvas.drawRoundRect(delRect, 10f * d, 10f * d, keyPaint)

                    val preview = clip.text.replace('\n', ' ').let { if (it.length > 34) it.take(34) + "…" else it }
                    leftTextPaint.color = c.keyText
                    leftTextPaint.textSize = 12.5f * d
                    val base = card.centerY() - (leftTextPaint.descent() + leftTextPaint.ascent()) * 0.5f
                    canvas.drawText(preview, card.left + 10f * d, base, leftTextPaint)

                    textPaint.textSize = 14f * d
                    textPaint.color = if (clip.pinned) c.accentBg else c.toolbarIconColor
                    canvas.drawText(if (clip.pinned) "★" else "☆", pinRect.centerX(), base, textPaint)
                    textPaint.color = c.toolbarIconColor
                    canvas.drawText("🗑", delRect.centerX(), base, textPaint)
                }
                y += rowH + rowGap
            }
            if (hasClearBtn && y + 28f * d > bodyTop && y < bodyBottom) {
                val clearRect = RectF(pad, y, geo.widthPx - pad, y + 28f * d)
                drawerHits.add(DrawerHit("clip:clear_unpinned", RectF(clearRect.left, max(clearRect.top, bodyTop), clearRect.right, minOf(clearRect.bottom, bodyBottom))))
                keyPaint.color = c.modifierKeyBg
                canvas.drawRoundRect(clearRect, 10f * d, 10f * d, keyPaint)
                textPaint.color = c.modifierKeyText
                textPaint.textSize = 11.5f * d
                val b = clearRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
                canvas.drawText("Xóa các mục chưa ghim", clearRect.centerX(), b, textPaint)
            }
            canvas.restore()
            drawDrawerScrollbar(canvas, geo, bodyTop, bodyBottom, d)
        } else {
            if (imageClips.isEmpty()) {
                drawerMaxScrollY = 0f
                textPaint.color = c.toolbarIconColor
                textPaint.textSize = 12.5f * d
                canvas.drawText("Chưa có ảnh/screenshot. Bấm '📸 Ảnh mới' ở trên!", geo.widthPx * 0.5f, (bodyTop + bodyBottom) * 0.5f, textPaint)
                return
            }
            val cols = 3
            val cellW = (geo.widthPx - pad * 2f - gap * (cols - 1)) / cols
            val cellH = 74f * d
            val rows = (imageClips.size + cols - 1) / cols
            drawerMaxScrollY = (rows * (cellH + gap) - viewH).coerceAtLeast(0f)
            drawerScrollY = drawerScrollY.coerceIn(0f, drawerMaxScrollY)

            canvas.save()
            canvas.clipRect(0f, bodyTop, geo.widthPx, bodyBottom)
            imageClips.forEachIndexed { idx, img ->
                val r = idx / cols
                val col = idx % cols
                val left = pad + col * (cellW + gap)
                val t = bodyTop + r * (cellH + gap) - drawerScrollY
                if (t + cellH <= bodyTop || t >= bodyBottom) return@forEachIndexed
                val rect = RectF(left, t, left + cellW, t + cellH)
                drawerHits.add(DrawerHit("clip_img:${img.id}", RectF(rect.left, max(rect.top, bodyTop), rect.right, minOf(rect.bottom, bodyBottom))))

                keyPaint.color = c.keyBg
                canvas.drawRoundRect(rect, 10f * d, 10f * d, keyPaint)
                val thumb = getCachedThumb("clip_${img.fileName}", clipImageFileResolver?.invoke(img), 220, preferOpaque = true)
                if (thumb != null) {
                    tempRect.set(rect.left + 4f * d, rect.top + 4f * d, rect.right - 4f * d, rect.bottom - 4f * d)
                    canvas.drawBitmap(thumb, null, tempRect, bitmapPaint)
                } else {
                    textPaint.color = c.keyText
                    textPaint.textSize = 11f * d
                    canvas.drawText(img.label, rect.centerX(), rect.centerY(), textPaint)
                }
            }
            canvas.restore()
            drawDrawerScrollbar(canvas, geo, bodyTop, bodyBottom, d)
        }
    }

    private fun drawMediaDrawer(canvas: Canvas, geo: KeyboardGeometry, d: Float) {
        val c = config.colors
        val pad = 10f * d
        val top = geo.keysAreaTopPx + 4f * d
        val tabH = 30f * d
        val gap = 6f * d

        // Tabs: Emoji | Kaomoji | Sticker | GIF | ✕
        val entries = MediaTab.entries
        val tabW = (geo.widthPx - pad * 2f - gap * entries.size - 34f * d) / entries.size
        var x = pad
        entries.forEach { tab ->
            val rect = RectF(x, top, x + tabW, top + tabH)
            drawerHits.add(DrawerHit("mtab:${tab.name}", rect))
            val active = mediaTab == tab
            keyPaint.color = if (active) c.accentBg else c.modifierKeyBg
            canvas.drawRoundRect(rect, 10f * d, 10f * d, keyPaint)
            boldTextPaint.color = if (active) c.accentText else c.modifierKeyText
            boldTextPaint.textSize = 12f * d
            val b = rect.centerY() - (boldTextPaint.descent() + boldTextPaint.ascent()) * 0.5f
            canvas.drawText(tab.label, rect.centerX(), b, boldTextPaint)
            x += tabW + gap
        }
        val closeRect = RectF(x, top, geo.widthPx - pad, top + tabH)
        drawerHits.add(DrawerHit("drawer:close", closeRect))
        keyPaint.color = c.modifierKeyBg
        canvas.drawRoundRect(closeRect, 10f * d, 10f * d, keyPaint)
        boldTextPaint.color = c.modifierKeyText
        boldTextPaint.textSize = 13f * d
        canvas.drawText("✕", closeRect.centerX(), closeRect.centerY() - (boldTextPaint.descent() + boldTextPaint.ascent()) * 0.5f, boldTextPaint)

        val bodyTop = top + tabH + 8f * d
        val bodyBottom = minOf(
            geo.keysAreaBottomPx + (if (config.layout.showUtilityRow) 28f * d else 0f),
            height - geo.bottomPaddingPx - 4f * d
        )

        when (mediaTab) {
            MediaTab.EMOJI -> {
                val cats = listOf("🕘") + MediaLibrary.EMOJI_CATEGORIES.map { it.first }
                val catGap = 4f * d
                val catH = 32f * d
                val cw = (geo.widthPx - pad * 2f - catGap * (cats.size - 1)) / cats.size
                cats.forEachIndexed { i, ic ->
                    val r = RectF(pad + i * (cw + catGap), bodyTop, pad + i * (cw + catGap) + cw, bodyTop + catH)
                    drawerHits.add(DrawerHit("ecat:$i", r))
                    keyPaint.color = if (emojiCategoryIdx == i) c.composingPillBg else c.keyBg
                    canvas.drawRoundRect(r, 9f * d, 9f * d, keyPaint)
                    textPaint.textSize = 18f * d
                    textPaint.color = c.keyText
                    canvas.drawText(ic, r.centerX(), r.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
                }
                val emojis = if (emojiCategoryIdx == 0) recentEmojis else MediaLibrary.EMOJI_CATEGORIES[emojiCategoryIdx - 1].second
                val gTop = bodyTop + catH + 6f * d
                val cols = 6
                val cellW = (geo.widthPx - pad * 2f) / cols
                val cellH = 50f * d
                val rows = (emojis.size + cols - 1) / cols
                drawerMaxScrollY = (rows * cellH - (bodyBottom - gTop)).coerceAtLeast(0f)
                drawerScrollY = drawerScrollY.coerceIn(0f, drawerMaxScrollY)

                canvas.save()
                canvas.clipRect(0f, gTop, geo.widthPx, bodyBottom)
                textPaint.textSize = 30f * d
                emojis.forEachIndexed { i, em ->
                    val row = i / cols
                    val col = i % cols
                    val l = pad + col * cellW
                    val t = gTop + row * cellH - drawerScrollY
                    if (t + cellH <= gTop || t >= bodyBottom) return@forEachIndexed
                    val r = RectF(l, t, l + cellW, t + cellH)
                    drawerHits.add(DrawerHit("emoji:$em", RectF(r.left, max(r.top, gTop), r.right, minOf(r.bottom, bodyBottom))))
                    canvas.drawText(em, r.centerX(), r.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
                }
                canvas.restore()
                drawDrawerScrollbar(canvas, geo, gTop, bodyBottom, d)
            }
            MediaTab.KAOMOJI -> {
                val cols = 3
                val cellW = (geo.widthPx - pad * 2f - gap * (cols - 1)) / cols
                val cellH = 42f * d
                val rows = (MediaLibrary.KAOMOJI_LIST.size + cols - 1) / cols
                drawerMaxScrollY = (rows * (cellH + gap) - (bodyBottom - bodyTop)).coerceAtLeast(0f)
                drawerScrollY = drawerScrollY.coerceIn(0f, drawerMaxScrollY)

                canvas.save()
                canvas.clipRect(0f, bodyTop, geo.widthPx, bodyBottom)
                MediaLibrary.KAOMOJI_LIST.forEachIndexed { i, kao ->
                    val row = i / cols
                    val col = i % cols
                    val l = pad + col * (cellW + gap)
                    val t = bodyTop + row * (cellH + gap) - drawerScrollY
                    if (t + cellH <= bodyTop || t >= bodyBottom) return@forEachIndexed
                    val r = RectF(l, t, l + cellW, t + cellH)
                    drawerHits.add(DrawerHit("kao:$kao", RectF(r.left, max(r.top, bodyTop), r.right, minOf(r.bottom, bodyBottom))))
                    keyPaint.color = c.keyBg
                    canvas.drawRoundRect(r, 10f * d, 10f * d, keyPaint)
                    textPaint.color = c.keyText
                    textPaint.textSize = 13f * d
                    canvas.drawText(kao, r.centerX(), r.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
                }
                canvas.restore()
                drawDrawerScrollbar(canvas, geo, bodyTop, bodyBottom, d)
            }
            MediaTab.STICKER -> {
                val catTop = bodyTop
                val catH = 26f * d
                val cats = listOf(
                    "all" to "Tất cả",
                    "meme" to "🤣 Meme",
                    "meme_cn" to "🐼 Bựa TQ",
                    "meme_cat" to "😹 Mèo meme",
                    "meme_dog" to "🐶 Chó",
                    "meme_bear" to "🐻 Gấu",
                    "meme_human" to "🧍 Người",
                    "cat_bua" to "🐱 Mèo bựa",
                    "love" to "💕 Tình iu",
                    "couple" to "💑 Đôi",
                    "office" to "💼 Việc",
                    "food" to "🧋 Ăn",
                    "tet" to "🧧 Tết",
                    "daily" to "☀️ Ngày"
                )
                stickerCatStripRect.set(pad, catTop, geo.widthPx - pad, catTop + catH)
                textPaint.textSize = 11f * d
                var totalW = 0f
                val pillWidths = FloatArray(cats.size) { i ->
                    val w = maxOf(52f * d, textPaint.measureText(cats[i].second) + 18f * d)
                    totalW += w + if (i > 0) gap else 0f
                    w
                }
                stickerCatMaxScrollX = (totalW - stickerCatStripRect.width()).coerceAtLeast(0f)
                stickerCatScrollX = stickerCatScrollX.coerceIn(0f, stickerCatMaxScrollX)

                canvas.save()
                canvas.clipRect(stickerCatStripRect)
                var px = stickerCatStripRect.left - stickerCatScrollX
                cats.forEachIndexed { i, (cid, label) ->
                    val pw = pillWidths[i]
                    val r = RectF(px, catTop, px + pw, catTop + catH)
                    if (r.right > stickerCatStripRect.left && r.left < stickerCatStripRect.right) {
                        val hitLeft = maxOf(r.left, stickerCatStripRect.left)
                        val hitRight = minOf(r.right, stickerCatStripRect.right)
                        drawerHits.add(DrawerHit("mcat:$cid", RectF(hitLeft, r.top, hitRight, r.bottom)))
                        val active = mediaCategory == cid
                        keyPaint.color = if (active) c.composingPillBg else c.keyBg
                        canvas.drawRoundRect(r, 10f * d, 10f * d, keyPaint)
                        textPaint.color = if (active) c.composingPillText else c.keyText
                        textPaint.textSize = 10.6f * d
                        canvas.drawText(label, r.centerX(), r.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
                    }
                    px += pw + gap
                }
                canvas.restore()

                val filtered = if (mediaCategory == "all") stickers else stickers.filter { it.category == mediaCategory || it.category == "custom" }
                val gTop = catTop + catH + 6f * d
                val listBottom = bodyBottom - 32f * d
                val cols = 3
                val cellW = (geo.widthPx - pad * 2f - gap * (cols - 1)) / cols
                val cellH = minOf(cellW, 92f * d)
                val rows = (filtered.size + cols - 1) / cols
                drawerMaxScrollY = (rows * (cellH + gap) - (listBottom - gTop)).coerceAtLeast(0f)
                drawerScrollY = drawerScrollY.coerceIn(0f, drawerMaxScrollY)

                canvas.save()
                canvas.clipRect(0f, gTop, geo.widthPx, listBottom)
                filtered.forEachIndexed { i, item ->
                    val row = i / cols
                    val col = i % cols
                    val l = pad + col * (cellW + gap)
                    val t = gTop + row * (cellH + gap) - drawerScrollY
                    if (t + cellH <= gTop || t >= listBottom) return@forEachIndexed
                    val r = RectF(l, t, l + cellW, t + cellH)
                    drawerHits.add(DrawerHit("media:${item.id}", RectF(r.left, max(r.top, gTop), r.right, minOf(r.bottom, listBottom))))
                    val bmp = getCachedThumb("st_${item.fileName}", mediaFileResolver?.invoke(item), 256)
                    if (bmp != null) {
                        val s = minOf(r.width(), r.height()) - 2f * d
                        tempRect.set(r.centerX() - s * 0.5f, r.centerY() - s * 0.5f, r.centerX() + s * 0.5f, r.centerY() + s * 0.5f)
                        canvas.drawBitmap(bmp, null, tempRect, bitmapPaint)
                    } else {
                        keyPaint.color = c.keyBg
                        canvas.drawRoundRect(r, 14f * d, 14f * d, keyPaint)
                        textPaint.color = c.keyText
                        textPaint.textSize = 11.5f * d
                        canvas.drawText(item.label, r.centerX(), r.centerY(), textPaint)
                    }
                }
                canvas.restore()
                drawDrawerScrollbar(canvas, geo, gTop, listBottom, d)
                val addBtn = RectF(pad, bodyBottom - 26f * d, geo.widthPx - pad, bodyBottom)
                drawerHits.add(DrawerHit("studio:media", addBtn))
                keyPaint.color = c.modifierKeyBg
                canvas.drawRoundRect(addBtn, 10f * d, 10f * d, keyPaint)
                textPaint.color = c.modifierKeyText
                textPaint.textSize = 11f * d
                canvas.drawText("+ Thêm Sticker riêng trong SolarBoard Studio", addBtn.centerX(), addBtn.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
            }
            MediaTab.GIF -> {
                val catTop = bodyTop
                val catH = 24f * d
                val cats = listOf("all" to "Tất cả", "meme" to "🤣 Meme", "love" to "💕 Tình iu", "daily" to "☀️ Ngày")
                val cw = (geo.widthPx - pad * 2f - gap * (cats.size - 1)) / cats.size
                cats.forEachIndexed { i, (cid, label) ->
                    val r = RectF(pad + i * (cw + gap), catTop, pad + i * (cw + gap) + cw, catTop + catH)
                    drawerHits.add(DrawerHit("mcat:$cid", r))
                    val active = mediaCategory == cid
                    keyPaint.color = if (active) c.composingPillBg else c.keyBg
                    canvas.drawRoundRect(r, 8f * d, 8f * d, keyPaint)
                    textPaint.color = if (active) c.composingPillText else c.keyText
                    textPaint.textSize = 11f * d
                    canvas.drawText(label, r.centerX(), r.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
                }

                val filtered = if (mediaCategory == "all") gifs else gifs.filter { it.category == mediaCategory || it.category == "custom" }
                val gTop = catTop + catH + 6f * d
                val listBottom = bodyBottom - 32f * d
                val nowVisible = HashSet<String>()
                if (filtered.isEmpty()) {
                    drawerMaxScrollY = 0f
                    textPaint.color = c.toolbarIconColor
                    textPaint.textSize = 12.5f * d
                    canvas.drawText("Chưa có GIF nào. Nhập file .gif từ máy trong Studio!", geo.widthPx * 0.5f, (gTop + listBottom) * 0.5f, textPaint)
                } else {
                    val cols = 3
                    val cellW = (geo.widthPx - pad * 2f - gap * (cols - 1)) / cols
                    val cellH = minOf(cellW, 92f * d)
                    val rows = (filtered.size + cols - 1) / cols
                    drawerMaxScrollY = (rows * (cellH + gap) - (listBottom - gTop)).coerceAtLeast(0f)
                    drawerScrollY = drawerScrollY.coerceIn(0f, drawerMaxScrollY)

                    canvas.save()
                    canvas.clipRect(0f, gTop, geo.widthPx, listBottom)
                    filtered.forEachIndexed { i, item ->
                        val row = i / cols
                        val col = i % cols
                        val l = pad + col * (cellW + gap)
                        val t = gTop + row * (cellH + gap) - drawerScrollY
                        if (t + cellH <= gTop || t >= listBottom) return@forEachIndexed
                        val r = RectF(l, t, l + cellW, t + cellH)
                        drawerHits.add(DrawerHit("media:${item.id}", RectF(r.left, max(r.top, gTop), r.right, minOf(r.bottom, listBottom))))

                        val s = minOf(r.width(), r.height()) - 2f * d
                        tempRect.set(r.centerX() - s * 0.5f, r.centerY() - s * 0.5f, r.centerX() + s * 0.5f, r.centerY() + s * 0.5f)
                        val file = mediaFileResolver?.invoke(item)
                        val cacheKey = "gif_${item.fileName}"
                        val animDrawable = getOrLoadGifDrawable(cacheKey, file)

                        canvas.save()
                        cardClipPath.reset()
                        cardClipPath.addRoundRect(tempRect, 14f * d, 14f * d, Path.Direction.CW)
                        canvas.clipPath(cardClipPath)
                        if (animDrawable != null) {
                            nowVisible.add(cacheKey)
                            animDrawable.setBounds(
                                tempRect.left.toInt(), tempRect.top.toInt(),
                                tempRect.right.toInt(), tempRect.bottom.toInt()
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && animDrawable is AnimatedImageDrawable && !animDrawable.isRunning) {
                                animDrawable.start()
                            }
                            animDrawable.draw(canvas)
                        } else {
                            keyPaint.color = c.keyBg
                            canvas.drawRect(tempRect, keyPaint)
                            val bmp = getCachedThumb(cacheKey, file, 180, preferOpaque = true)
                            if (bmp != null) {
                                canvas.drawBitmap(bmp, null, tempRect, bitmapPaint)
                            }
                        }
                        canvas.restore()

                        // Subtle tiny translucent GIF pill tucked at top-right corner
                        pillPaint.color = 0x6E000000
                        val bw = 24f * d
                        val bh = 12.5f * d
                        tempRect.set(
                            r.centerX() + s * 0.5f - bw - 5f * d,
                            r.centerY() - s * 0.5f + 5f * d,
                            r.centerX() + s * 0.5f - 5f * d,
                            r.centerY() - s * 0.5f + 5f * d + bh
                        )
                        canvas.drawRoundRect(tempRect, 4f * d, 4f * d, pillPaint)
                        boldTextPaint.color = Color.WHITE
                        boldTextPaint.textSize = 7.8f * d
                        canvas.drawText("GIF", tempRect.centerX(), tempRect.centerY() - (boldTextPaint.descent() + boldTextPaint.ascent()) * 0.5f, boldTextPaint)
                    }
                    canvas.restore()
                    drawDrawerScrollbar(canvas, geo, gTop, listBottom, d)
                }
                // Stop any GIF drawable that scrolled out of view so CPU stays minimal
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    for ((k, dr) in gifDrawableCache) {
                        if (k !in nowVisible) {
                            (dr as? AnimatedImageDrawable)?.stop()
                        }
                    }
                }
                activeGifKeys.clear()
                activeGifKeys.addAll(nowVisible)

                val addBtn = RectF(pad, bodyBottom - 26f * d, geo.widthPx - pad, bodyBottom)
                drawerHits.add(DrawerHit("studio:media", addBtn))
                keyPaint.color = c.modifierKeyBg
                canvas.drawRoundRect(addBtn, 10f * d, 10f * d, keyPaint)
                textPaint.color = c.modifierKeyText
                textPaint.textSize = 11f * d
                canvas.drawText("+ Nhập file .GIF từ điện thoại trong Studio", addBtn.centerX(), addBtn.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f, textPaint)
            }
        }
    }

    private fun drawDrawerScrollbar(canvas: Canvas, geo: KeyboardGeometry, top: Float, bottom: Float, d: Float) {
        if (drawerMaxScrollY <= 1f) return
        val trackH = (bottom - top).coerceAtLeast(20f * d)
        val thumbH = (trackH * (trackH / (trackH + drawerMaxScrollY))).coerceIn(22f * d, trackH * 0.7f)
        val ratio = (drawerScrollY / drawerMaxScrollY).coerceIn(0f, 1f)
        val y = top + (trackH - thumbH) * ratio
        pillPaint.color = Color.argb(72, Color.red(config.colors.accentBg), Color.green(config.colors.accentBg), Color.blue(config.colors.accentBg))
        tempRect.set(geo.widthPx - 5f * d, y, geo.widthPx - 2f * d, y + thumbH)
        canvas.drawRoundRect(tempRect, 2f * d, 2f * d, pillPaint)
    }

    private fun drawKeyPopup(canvas: Canvas, kr: KeyRect, d: Float) {
        val c = config.colors
        val pw = max(kr.bounds.width * 1.18f, 40f * d)
        val ph = kr.bounds.height * 1.18f
        val left = (kr.bounds.centerX - pw * 0.5f).coerceIn(4f * d, width - pw - 4f * d)
        val top = (kr.bounds.top - ph - 6f * d).coerceAtLeast(4f * d)
        tempRect.set(left, top, left + pw, top + ph)

        shadowPaint.color = c.shadowColor
        canvas.drawRoundRect(tempRect.left, tempRect.top + 3f * d, tempRect.right, tempRect.bottom + 3f * d, 12f * d, 12f * d, shadowPaint)
        pillPaint.color = c.popupBg
        canvas.drawRoundRect(tempRect, 12f * d, 12f * d, pillPaint)

        textPaint.color = c.popupText
        textPaint.textSize = (config.layout.keyTextSizeSp + 7f) * d
        val baseline = tempRect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText(kr.spec.label, tempRect.centerX(), baseline, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val geo = geometry ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                if (drawer != QuickDrawer.NONE) {
                    drawerTouchDownX = event.x
                    drawerTouchLastX = event.x
                    drawerTouchDownY = event.y
                    drawerTouchLastY = event.y
                    drawerDragging = false
                    drawerCatStripTouch = drawer == QuickDrawer.MEDIA && mediaTab == MediaTab.STICKER &&
                        stickerCatStripRect.contains(event.x, event.y)
                }
                handleDownAt(event.x, event.y, geo)
                return true
            }

            // Fast multi-thumb typing + Chorded Shift support!
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (drawer == QuickDrawer.NONE) {
                    val idx = event.actionIndex
                    val newPtrId = event.getPointerId(idx)
                    val prev = pressedKeyRect
                    if (prev != null) {
                        handler.removeCallbacks(longPressRunnable)
                        if (prev.spec.type == KeyType.SHIFT) {
                            // Hold Shift with one thumb while tapping letter with the other!
                            shiftPointerId = activePointerId
                            chordShiftActive = true
                            shifted = true
                            rebuildGeometry(width.toFloat())
                            pressedKeyId = null
                            pressedKeyRect = null
                        } else if (prev.spec.type != KeyType.BACKSPACE) {
                            // Flush ANY pending key on fast thumb roll (never drop LANGUAGE / 123 / ABC!)
                            if (!longPressTriggered && !(isCursorSwipeKey(prev.spec) && spaceSwiped)) {
                                dispatchKey(prev.spec)
                            }
                            pressedKeyId = null
                            pressedKeyRect = null
                        }
                    }
                    handler.removeCallbacks(deleteRepeatRunnable)
                    activePointerId = newPtrId
                    handleDownAt(event.getX(idx), event.getY(idx), geometry ?: geo)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val ptrIdx = event.findPointerIndex(activePointerId)
                if (ptrIdx < 0) return true
                val x = event.getX(ptrIdx)
                val y = event.getY(ptrIdx)
                val d = resources.displayMetrics.density

                if (drawer == QuickDrawer.CLIPBOARD || drawer == QuickDrawer.MEDIA) {
                    if (drawerCatStripTouch) {
                        val dx = x - drawerTouchLastX
                        drawerTouchLastX = x
                        if (abs(x - drawerTouchDownX) > 6f * d) {
                            drawerDragging = true
                        }
                        if (drawerDragging && stickerCatMaxScrollX > 0f) {
                            stickerCatScrollX = (stickerCatScrollX - dx).coerceIn(0f, stickerCatMaxScrollX)
                            invalidate()
                        }
                        return true
                    }
                    val dy = y - drawerTouchLastY
                    drawerTouchLastY = y
                    if (abs(y - drawerTouchDownY) > 8f * d) {
                        drawerDragging = true
                    }
                    if (drawerDragging && drawerMaxScrollY > 0f) {
                        drawerScrollY = (drawerScrollY - dy).coerceIn(0f, drawerMaxScrollY)
                        invalidate()
                    }
                    return true
                }
                if (touchingPet) {
                    if (abs(x - petDownX) > 10f * d || petRubTriggered) {
                        petRubTriggered = true
                        mascotState.triggerPetRub(x, geo.mascotAnchorX, geo.mascotAnchorY, pickPetRubLine())
                        ensureAnimating()
                        invalidate()
                    }
                    return true
                }
                if (drawer != QuickDrawer.NONE) return true

                // IME / Spacebar horizontal cursor swipe (Space, VI/EN, 🌐)
                if (config.typing.spacebarCursorSwipe && pressedKeyRect?.spec?.let { isCursorSwipeKey(it) } == true) {
                    val deadzonePx = 12f * d
                    val stepPx = 14f * d
                    if (!spaceSwiped && abs(x - spaceDownX) > deadzonePx) {
                        spaceSwiped = true
                        spaceLastStepX = x
                        invalidate()
                    }
                    if (spaceSwiped) {
                        val dx = x - spaceLastStepX
                        if (abs(dx) >= stepPx) {
                            val steps = (abs(dx) / stepPx).toInt().coerceAtMost(6)
                            val dir = if (dx > 0) 1 else -1
                            repeat(steps) { listener?.onCursorMove(dir) }
                            playLightTick()
                            spaceLastStepX += dir * steps * stepPx
                        }
                    }
                    return true
                }

                // Backspace swipe-left to delete whole words!
                if (pressedKeyRect?.spec?.type == KeyType.BACKSPACE) {
                    val wordStepPx = 32f * d
                    if (bsDownX - x > wordStepPx * 0.8f) {
                        bsSwipedWord = true
                        handler.removeCallbacks(deleteRepeatRunnable)
                    }
                    if (bsSwipedWord && bsLastStepX - x >= wordStepPx) {
                        listener?.onDeleteWord()
                        playLightTick()
                        deleteRepeatCount++
                        mascotState.setDeleteHold(
                            active = true,
                            comboCount = deleteRepeatCount,
                            x = x,
                            y = y,
                            anchorX = geo.mascotAnchorX,
                            anchorY = geo.mascotAnchorY
                        )
                        ensureAnimating()
                        bsLastStepX -= wordStepPx
                    }
                    return true
                }

                // Glide / Swipe typing trail when sliding across alpha letter keys!
                if (config.typing.glideTypingEnabled &&
                    glideStartedOnLetter &&
                    page == KeyboardPage.ALPHA &&
                    (config.typing.inputMode == InputMode.VI_TELEX || config.typing.inputMode == InputMode.EN_QWERTY) &&
                    !isDeleteRepeating &&
                    !longPressTriggered
                ) {
                    val lastPt = glidePoints.lastOrNull()
                    if (lastPt != null) {
                        val stepDist = kotlin.math.hypot(x - lastPt.x, y - lastPt.y)
                        if (stepDist >= 4f * d) {
                            glidePathDistPx += stepDist
                            if (glidePoints.size < 96) {
                                glidePoints.add(GlideDecoder.Point(x, y))
                            }
                            if (!glideActive && glidePathDistPx >= 42f * d) {
                                glideActive = true
                                handler.removeCallbacks(longPressRunnable)
                            }
                            if (glideActive) {
                                invalidate()
                                return true
                            }
                        }
                    }
                }

                if (!isDeleteRepeating && !longPressTriggered) {
                    val current = pressedKeyRect
                    if (current != null) {
                        // Stick to current key across tiny thumb micro-rolls so adjacent letters don't flip!
                        val slopX = current.bounds.width * 0.28f
                        val slopY = current.bounds.height * 0.28f
                        val stillWithinSlop =
                            x >= current.bounds.left - slopX &&
                                x <= current.bounds.right + slopX &&
                                y >= current.bounds.top - slopY &&
                                y <= current.bounds.bottom + slopY
                        if (stillWithinSlop) return true
                    }
                    val hit = geo.hitTestKey(x, y)
                    if (hit != null && hit.spec.id != pressedKeyId) {
                        handler.removeCallbacks(longPressRunnable)
                        pressedKeyId = hit.spec.id
                        pressedKeyRect = hit
                        if (hasLongPressAction(hit.spec)) {
                            handler.postDelayed(longPressRunnable, if (hit.spec.id == "comma") 340L else 360L)
                        }
                        invalidate()
                    }
                }
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val idx = event.actionIndex
                val liftedId = event.getPointerId(idx)
                if (liftedId == shiftPointerId) {
                    shiftPointerId = MotionEvent.INVALID_POINTER_ID
                    chordShiftActive = false
                    if (!capsLock) {
                        shifted = false
                        rebuildGeometry(width.toFloat())
                    }
                    invalidate()
                } else if (liftedId == activePointerId) {
                    finishActiveTouch(event.getX(idx), event.getY(idx))
                }
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val ptrIdx = event.findPointerIndex(activePointerId)
                    val upX = if (ptrIdx >= 0) event.getX(ptrIdx) else event.x
                    val upY = if (ptrIdx >= 0) event.getY(ptrIdx) else event.y
                    finishActiveTouch(upX, upY)
                } else {
                    handler.removeCallbacks(deleteRepeatRunnable)
                    handler.removeCallbacks(longPressRunnable)
                    mascotState.releaseTouches()
                    pressedKeyId = null
                    pressedKeyRect = null
                    isDeleteRepeating = false
                    spaceSwiped = false
                    bsSwipedWord = false
                    longPressTriggered = false
                    touchingPet = false
                    petRubTriggered = false
                    drawerDragging = false
                    drawerCatStripTouch = false
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    shiftPointerId = MotionEvent.INVALID_POINTER_ID
                    if (chordShiftActive && !capsLock) {
                        chordShiftActive = false
                        shifted = false
                        rebuildGeometry(width.toFloat())
                    }
                    ensureAnimating()
                    invalidate()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleDownAt(x: Float, y: Float, geo: KeyboardGeometry) {
        if (drawer == QuickDrawer.NONE && (candidates.isNotEmpty() || composingPreview.isNotEmpty() || suggestedMedia.isNotEmpty())) {
            if (!candidateUndoRect.isEmpty && candidateUndoRect.contains(x, y)) {
                listener?.onUndo()
                playFeedback(isAccent = false)
                return
            }
            val hitMedia = suggestedMediaRects.firstOrNull { it.second.contains(x, y) }
            if (hitMedia != null) {
                listener?.onSendMediaItem(hitMedia.first)
                playFeedback(isAccent = true)
                return
            }
            val hitCand = candidateRects.firstOrNull { it.second.contains(x, y) }
            if (hitCand != null) {
                listener?.onCandidateSelected(hitCand.first)
                playFeedback(isAccent = true)
                return
            }
        }

        // Direct pet interaction: tap, double-tap, or rub head!
        if (isHitOnPet(x, y, geo, resources.displayMetrics.density)) {
            touchingPet = true
            petDownX = x
            petRubTriggered = false
            return
        }

        // One-handed mode gutter quick buttons (Swap left<->right, Expand full width)
        if (drawer == QuickDrawer.NONE) {
            geo.oneHandedSwapBounds?.let { b ->
                if (b.contains(x, y)) {
                    val next = if (config.layout.oneHandedMode == OneHandedMode.LEFT) OneHandedMode.RIGHT else OneHandedMode.LEFT
                    updateLayout { it.copy(oneHandedMode = next) }
                    playFeedback(isAccent = false)
                    return
                }
            }
            geo.oneHandedExpandBounds?.let { b ->
                if (b.contains(x, y)) {
                    updateLayout { it.copy(oneHandedMode = OneHandedMode.OFF) }
                    playFeedback(isAccent = false)
                    return
                }
            }
        }

        // Tap active voice listening banner to stop immediately
        if (voiceListening && geo.toolbarBounds?.contains(x, y) == true && drawer == QuickDrawer.NONE) {
            listener?.onToggleVoiceInput()
            playFeedback(isAccent = false)
            return
        }

        geo.hitTestToolbar(x, y)?.let { btn ->
            handleToolbarAction(btn.id)
            playFeedback(isAccent = false)
            return
        }

        if (drawer != QuickDrawer.NONE) {
            // Defer item click until ACTION_UP if user might be scrolling inside Clipboard/Media drawer
            if (drawer == QuickDrawer.CLIPBOARD || drawer == QuickDrawer.MEDIA) {
                return
            }
            val hit = drawerHits.firstOrNull { it.bounds.contains(x, y) }
            if (hit != null) {
                handleDrawerHit(hit.id)
                playFeedback(isAccent = false)
            } else {
                drawer = QuickDrawer.NONE
            }
            invalidate()
            return
        }

        val hit = geo.hitTestKey(x, y)
        if (hit != null) {
            pressedKeyId = hit.spec.id
            pressedKeyRect = hit
            spaceDownX = x
            spaceLastStepX = x
            spaceSwiped = false
            bsDownX = x
            bsLastStepX = x
            bsSwipedWord = false
            longPressTriggered = false
            glidePoints.clear()
            glidePathDistPx = 0f
            glideActive = false
            glideStartedOnLetter = hit.spec.type == KeyType.CHAR && hit.spec.output.length == 1 && hit.spec.output[0].isLetter()
            if (glideStartedOnLetter) {
                glidePoints.add(GlideDecoder.Point(x, y))
            }
            triggerMascotForKey(hit, geo)
            playFeedback(isAccent = hit.spec.isAccent)

            if (hit.spec.type == KeyType.BACKSPACE) {
                deleteRepeatCount = 1
                isDeleteRepeating = false
                listener?.onBackspace(isRepeat = false)
                handler.removeCallbacks(deleteRepeatRunnable)
                handler.postDelayed(deleteRepeatRunnable, 310L)
            } else if (hasLongPressAction(hit.spec)) {
                handler.removeCallbacks(longPressRunnable)
                handler.postDelayed(longPressRunnable, if (hit.spec.id == "comma") 340L else 360L)
            }
            invalidate()
        }
    }

    private fun finishActiveTouch(upX: Float, upY: Float) {
        handler.removeCallbacks(deleteRepeatRunnable)
        handler.removeCallbacks(longPressRunnable)

        if (touchingPet) {
            if (petRubTriggered) {
                mascotState.endPetRub()
            } else {
                val now = System.currentTimeMillis()
                val isDouble = now - lastPetTapMs in 50L..340L
                lastPetTapMs = if (isDouble) 0L else now
                val geo = geometry
                if (geo != null) {
                    mascotState.triggerPetTap(
                        geo.mascotAnchorX,
                        geo.mascotAnchorY,
                        pickPetTapLine(isDouble),
                        isDoubleTap = isDouble
                    )
                    playFeedback(isAccent = isDouble)
                }
            }
            touchingPet = false
            petRubTriggered = false
            activePointerId = MotionEvent.INVALID_POINTER_ID
            ensureAnimating()
            invalidate()
            return
        }

        if ((drawer == QuickDrawer.CLIPBOARD || drawer == QuickDrawer.MEDIA) && !drawerDragging) {
            val hit = drawerHits.firstOrNull { it.bounds.contains(upX, upY) }
            if (hit != null) {
                handleDrawerHit(hit.id)
                playFeedback(isAccent = false)
            }
        }
        drawerDragging = false

        val kr = pressedKeyRect
        val finishedGlide = glideActive && glidePoints.size >= 3
        val glideSnapshot = if (finishedGlide) glidePoints.toList() else emptyList()
        glidePoints.clear()
        glideActive = false
        glideStartedOnLetter = false
        glidePathDistPx = 0f

        if (finishedGlide) {
            val geo = geometry
            if (geo != null) {
                listener?.onGlideTrail(glideSnapshot, geo.keys)
            }
        } else if (kr != null && kr.spec.type != KeyType.BACKSPACE && !longPressTriggered) {
            if (!(isCursorSwipeKey(kr.spec) && spaceSwiped)) {
                dispatchKey(kr.spec)
            }
        }
        mascotState.releaseTouches()
        pressedKeyId = null
        pressedKeyRect = null
        isDeleteRepeating = false
        spaceSwiped = false
        bsSwipedWord = false
        longPressTriggered = false
        drawerCatStripTouch = false
        activePointerId = MotionEvent.INVALID_POINTER_ID
        if (chordShiftActive && shiftPointerId == MotionEvent.INVALID_POINTER_ID && !capsLock) {
            chordShiftActive = false
            shifted = false
            rebuildGeometry(width.toFloat())
        }
        ensureAnimating()
        invalidate()
    }

    private fun handleToolbarAction(action: ToolbarAction) {
        val prevDrawer = drawer
        when (action) {
            ToolbarAction.THEMES -> drawer = if (drawer == QuickDrawer.THEMES) QuickDrawer.NONE else QuickDrawer.THEMES
            ToolbarAction.MASCOTS -> drawer = if (drawer == QuickDrawer.MASCOTS) QuickDrawer.NONE else QuickDrawer.MASCOTS
            ToolbarAction.UNDO -> {
                drawer = QuickDrawer.NONE
                listener?.onUndo()
            }
            ToolbarAction.CLIPBOARD -> {
                drawerScrollY = 0f
                drawer = if (drawer == QuickDrawer.CLIPBOARD) QuickDrawer.NONE else QuickDrawer.CLIPBOARD
                if (drawer == QuickDrawer.CLIPBOARD) listener?.onRequestClipboardRefresh()
            }
            ToolbarAction.MEDIA -> {
                drawerScrollY = 0f
                drawer = if (drawer == QuickDrawer.MEDIA) QuickDrawer.NONE else QuickDrawer.MEDIA
                if (drawer == QuickDrawer.MEDIA) listener?.onRequestClipboardRefresh()
            }
            ToolbarAction.TRANSLATE -> {
                drawerScrollY = 0f
                drawer = if (drawer == QuickDrawer.TRANSLATE) QuickDrawer.NONE else QuickDrawer.TRANSLATE
                if (drawer == QuickDrawer.TRANSLATE) {
                    listener?.onRequestTranslate(translateTarget)
                }
            }
            ToolbarAction.VOICE -> {
                drawer = QuickDrawer.NONE
                listener?.onToggleVoiceInput()
            }
            ToolbarAction.LAYOUT_QUICK -> drawer = if (drawer == QuickDrawer.LAYOUT) QuickDrawer.NONE else QuickDrawer.LAYOUT
            ToolbarAction.NUMBERS_TOGGLE -> {
                listener?.onConfigChanged(config.copy(layout = config.layout.copy(showNumberRow = !config.layout.showNumberRow)))
            }
            ToolbarAction.OPEN_STUDIO -> {
                drawer = QuickDrawer.NONE
                listener?.onOpenStudio(null)
            }
        }
        if (prevDrawer == QuickDrawer.MEDIA && drawer != QuickDrawer.MEDIA) {
            stopAllGifDrawables()
        }
        invalidate()
    }

    private fun handleDrawerHit(id: String) {
        when {
            id == "drawer:close" -> {
                stopAllGifDrawables()
                drawer = QuickDrawer.NONE
            }
            id.startsWith("preset:") -> {
                val preset = ThemePresets.findById(id.removePrefix("preset:")) ?: return
                listener?.onConfigChanged(ThemePresets.applyPreset(config, preset))
                drawer = QuickDrawer.NONE
            }
            id.startsWith("species:") -> {
                val sp = runCatching { MascotSpecies.valueOf(id.removePrefix("species:")) }.getOrNull() ?: return
                listener?.onConfigChanged(config.copy(mascot = config.mascot.copy(species = sp, enabled = true, customImageFileName = null)))
            }
            id == "mascot_pose_cycle" -> {
                val poses = com.pawboard.keyboard.config.MascotPose.entries
                val next = poses[(config.mascot.pose.ordinal + 1) % poses.size]
                listener?.onConfigChanged(config.copy(mascot = config.mascot.copy(pose = next, enabled = true)))
            }
            id == "mascot_toggle" -> {
                listener?.onConfigChanged(config.copy(mascot = config.mascot.copy(enabled = !config.mascot.enabled)))
            }
            id == "h_minus" -> updateLayout { it.copy(keyboardHeightDp = (it.keyboardHeightDp - 16f).coerceIn(190f, 390f)) }
            id == "h_plus" -> updateLayout { it.copy(keyboardHeightDp = (it.keyboardHeightDp + 16f).coerceIn(190f, 390f)) }
            id == "b_minus" -> updateLayout { it.copy(bottomPaddingDp = (it.bottomPaddingDp - 8f).coerceIn(0f, 96f)) }
            id == "b_plus" -> updateLayout { it.copy(bottomPaddingDp = (it.bottomPaddingDp + 8f).coerceIn(0f, 96f)) }
            id == "r_minus" -> updateLayout { it.copy(keyCornerRadiusDp = (it.keyCornerRadiusDp - 3f).coerceIn(0f, 32f)) }
            id == "r_plus" -> updateLayout { it.copy(keyCornerRadiusDp = (it.keyCornerRadiusDp + 3f).coerceIn(0f, 32f)) }
            id == "num_toggle" -> updateLayout { it.copy(showNumberRow = !it.showNumberRow) }
            id == "lang_toggle" -> updateLayout { it.copy(showLanguageKey = !it.showLanguageKey) }
            id == "glide_toggle" -> listener?.onConfigChanged(config.copy(typing = config.typing.copy(glideTypingEnabled = !config.typing.glideTypingEnabled)))
            id.startsWith("onehand:") -> {
                val mode = runCatching { OneHandedMode.valueOf(id.removePrefix("onehand:")) }.getOrNull() ?: return
                updateLayout { it.copy(oneHandedMode = mode) }
            }
            id.startsWith("tr_target:") -> {
                val t = runCatching { TranslateTarget.valueOf(id.removePrefix("tr_target:")) }.getOrNull() ?: return
                translateTarget = t
                listener?.onRequestTranslate(t)
            }
            id == "tr_go" -> listener?.onRequestTranslate(translateTarget)
            id == "tr_insert" -> {
                if (translateResultText.isNotEmpty()) {
                    listener?.onInsertTranslation(translateResultText)
                    drawer = QuickDrawer.NONE
                }
            }
            id == "cliptab:TEXT" -> { clipTab = ClipTab.TEXT; drawerScrollY = 0f }
            id == "cliptab:IMAGES" -> { clipTab = ClipTab.IMAGES; drawerScrollY = 0f }
            id == "clip:screenshot" -> {
                clipTab = ClipTab.IMAGES
                drawerScrollY = 0f
                listener?.onRequestLatestScreenshot()
            }
            id == "clip:clear_unpinned" -> listener?.onClearUnpinnedClips()
            id.startsWith("clip_paste:") -> {
                val clipId = id.removePrefix("clip_paste:")
                textClips.firstOrNull { it.id == clipId }?.let { listener?.onPasteTextClip(it.text) }
                drawer = QuickDrawer.NONE
            }
            id.startsWith("clip_pin:") -> listener?.onTogglePinClip(id.removePrefix("clip_pin:"))
            id.startsWith("clip_del:") -> listener?.onDeleteTextClip(id.removePrefix("clip_del:"))
            id.startsWith("clip_img:") -> {
                val cid = id.removePrefix("clip_img:")
                imageClips.firstOrNull { it.id == cid }?.let { listener?.onPasteImageClip(it) }
                drawer = QuickDrawer.NONE
            }
            id.startsWith("mtab:") -> {
                val nextTab = MediaTab.valueOf(id.removePrefix("mtab:"))
                if (mediaTab == MediaTab.GIF && nextTab != MediaTab.GIF) stopAllGifDrawables()
                mediaTab = nextTab
                drawerScrollY = 0f
            }
            id.startsWith("mcat:") -> {
                mediaCategory = id.removePrefix("mcat:")
                drawerScrollY = 0f
            }
            id.startsWith("ecat:") -> { emojiCategoryIdx = id.removePrefix("ecat:").toIntOrNull() ?: 0; drawerScrollY = 0f }
            id.startsWith("emoji:") -> listener?.onEmojiSelected(id.removePrefix("emoji:"))
            id.startsWith("kao:") -> {
                listener?.onKaomojiSelected(id.removePrefix("kao:"))
                stopAllGifDrawables()
                drawer = QuickDrawer.NONE
            }
            id.startsWith("media:") -> {
                val mid = id.removePrefix("media:")
                val found = stickers.firstOrNull { it.id == mid } ?: gifs.firstOrNull { it.id == mid }
                found?.let { listener?.onSendMediaItem(it) }
                stopAllGifDrawables()
                drawer = QuickDrawer.NONE
            }
            id == "studio:media" -> {
                stopAllGifDrawables()
                drawer = QuickDrawer.NONE
                listener?.onOpenStudio("media")
            }
        }
    }

    private fun updateLayout(transform: (com.pawboard.keyboard.config.LayoutConfig) -> com.pawboard.keyboard.config.LayoutConfig) {
        listener?.onConfigChanged(config.copy(layout = transform(config.layout)))
    }

    private fun dispatchKey(spec: KeySpec) {
        when (spec.type) {
            KeyType.CHAR -> {
                listener?.onTextKey(spec.output)
                if (shifted && !capsLock) {
                    shifted = false
                    rebuildGeometry(width.toFloat())
                }
            }
            KeyType.SHIFT -> {
                val now = System.currentTimeMillis()
                if (now - lastShiftTapMs < 320L && shifted) {
                    capsLock = true
                } else if (capsLock) {
                    capsLock = false
                    shifted = false
                } else {
                    shifted = !shifted
                }
                lastShiftTapMs = now
                rebuildGeometry(width.toFloat())
            }
            KeyType.SPACE -> listener?.onSpace()
            KeyType.ENTER -> listener?.onEnter()
            KeyType.MODE_SYMBOLS_1 -> {
                page = KeyboardPage.SYMBOLS_1
                rebuildGeometry(width.toFloat())
            }
            KeyType.MODE_SYMBOLS_2 -> {
                page = KeyboardPage.SYMBOLS_2
                rebuildGeometry(width.toFloat())
            }
            KeyType.MODE_ALPHA -> {
                page = KeyboardPage.ALPHA
                rebuildGeometry(width.toFloat())
            }
            KeyType.LANGUAGE -> listener?.onLanguageSwitched(config.typing.inputMode.next())
            KeyType.GLOBE -> listener?.onSwitchSystemIme()
            KeyType.VOICE_OR_STUDIO -> listener?.onOpenStudio(null)
            KeyType.BACKSPACE -> Unit
        }
        invalidate()
    }

    private fun triggerMascotForKey(kr: KeyRect, geo: KeyboardGeometry) {
        if (!config.mascot.enabled) return
        if (kr.spec.type == KeyType.GLOBE || kr.spec.type == KeyType.VOICE_OR_STUDIO) return
        mascotState.triggerTap(
            x = kr.bounds.centerX,
            y = kr.bounds.centerY,
            mascotAnchorX = geo.mascotAnchorX,
            mascotAnchorY = geo.mascotAnchorY,
            pawPrintStyle = config.mascot.pawPrintStyle,
            pawPrintMotion = config.mascot.pawPrintMotion
        )
        ensureAnimating()
    }

    private fun playFeedback(isAccent: Boolean) {
        if (config.typing.soundEnabled) {
            soundEngine.playKey(
                pack = config.typing.soundPack,
                volume = config.typing.soundVolume,
                useMediaStream = config.typing.soundUseMediaStream,
                isAccent = isAccent
            )
        }
        if (config.typing.hapticEnabled && config.typing.hapticStrengthMs > 0) {
            triggerHaptic(config.typing.hapticStrengthMs.toLong())
        }
    }

    private fun playLightTick() {
        if (config.typing.hapticEnabled && config.typing.hapticStrengthMs > 0) {
            triggerHaptic((config.typing.hapticStrengthMs / 2).coerceAtLeast(4).toLong(), isTick = true)
        }
    }

    private fun triggerHaptic(ms: Long, isTick: Boolean = false) {
        runCatching {
            val vibrator = if (cachedVibratorResolved) {
                cachedVibrator
            } else {
                cachedVibratorResolved = true
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }).also { cachedVibrator = it }
            } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = if (isTick) {
                    if (cachedTickEffectMs != ms || cachedTickEffect == null) {
                        cachedTickEffectMs = ms
                        cachedTickEffect = VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
                    }
                    cachedTickEffect!!
                } else {
                    if (cachedTapEffectMs != ms || cachedTapEffect == null) {
                        cachedTapEffectMs = ms
                        cachedTapEffect = VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)
                    }
                    cachedTapEffect!!
                }
                vibrator.vibrate(effect)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(ms)
            }
        }
    }

    private fun ensureAnimating() {
        handler.removeCallbacks(idleBlinkWakeRunnable)
        idleBlinkScheduled = false
        if (!animScheduled && isAttachedToWindow) {
            scheduleNextFrame()
        }
    }

    private fun scheduleNextFrame() {
        animScheduled = true
        postOnAnimation(frameRunnable)
    }

    private fun scheduleLazyBlinkWake() {
        if (idleBlinkScheduled || !isAttachedToWindow || !config.mascot.enabled || !config.mascot.idleBlinkEnabled) return
        idleBlinkScheduled = true
        handler.postDelayed(idleBlinkWakeRunnable, 3000L)
    }
}
