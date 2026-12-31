package com.pawboard.keyboard.layout

enum class KeyboardPage {
    ALPHA,
    SYMBOLS_1,
    SYMBOLS_2
}

enum class KeyType {
    CHAR,
    SHIFT,
    BACKSPACE,
    SPACE,
    ENTER,
    MODE_SYMBOLS_1,
    MODE_SYMBOLS_2,
    MODE_ALPHA,
    LANGUAGE,
    GLOBE,
    VOICE_OR_STUDIO
}

data class KeySpec(
    val id: String,
    val label: String,
    val output: String = "",
    val type: KeyType = KeyType.CHAR,
    val weight: Float = 1.0f,
    val isModifier: Boolean = false,
    val isAccent: Boolean = false,
    val isSpacer: Boolean = false,
    val longPressOutput: String = ""
)

data class RectBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun contains(x: Float, y: Float): Boolean =
        x in left..right && y in top..bottom
}

data class KeyRect(
    val spec: KeySpec,
    val bounds: RectBounds
)

data class ToolbarButtonSpec(
    val id: ToolbarAction,
    val bounds: RectBounds
)

enum class ToolbarAction {
    THEMES,
    MASCOTS,
    CLIPBOARD,
    MEDIA,
    NUMBERS_TOGGLE,
    LAYOUT_QUICK,
    OPEN_STUDIO
}

data class KeyboardGeometry(
    val widthPx: Float,
    val heightPx: Float,
    val panelTopPx: Float,
    val toolbarBounds: RectBounds?,
    val keysAreaTopPx: Float,
    val keysAreaBottomPx: Float,
    val bottomPaddingPx: Float,
    val mascotAnchorX: Float,
    val mascotAnchorY: Float,
    val keys: List<KeyRect>,
    val toolbarButtons: List<ToolbarButtonSpec>
) {
    fun hitTestKey(x: Float, y: Float): KeyRect? {
        // Exact hit first
        keys.firstOrNull { it.bounds.contains(x, y) }?.let { return it }
        // Forgiving nearest-key lookup inside the key area so tiny gaps never drop taps
        if (y < keysAreaTopPx - 8f || y > keysAreaBottomPx + 8f) return null
        var best: KeyRect? = null
        var bestDistSq = Float.MAX_VALUE
        for (kr in keys) {
            val clampedX = x.coerceIn(kr.bounds.left, kr.bounds.right)
            val clampedY = y.coerceIn(kr.bounds.top, kr.bounds.bottom)
            val dx = x - clampedX
            val dy = y - clampedY
            val distSq = dx * dx + dy * dy
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                best = kr
            }
        }
        return best
    }

    fun hitTestToolbar(x: Float, y: Float): ToolbarButtonSpec? {
        val tb = toolbarBounds ?: return null
        if (!tb.contains(x, y)) return null
        return toolbarButtons.firstOrNull { it.bounds.contains(x, y) }
    }
}
