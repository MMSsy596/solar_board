package com.pawboard.keyboard.config

import java.util.Locale

object ConfigValidator {
    fun clampFloat(value: Float, min: Float, max: Float, fallback: Float): Float {
        if (value.isNaN() || value.isInfinite()) return fallback
        return value.coerceIn(min, max)
    }

    fun clampInt(value: Int, min: Int, max: Int): Int = value.coerceIn(min, max)

    fun sanitize(config: KeyboardConfig): KeyboardConfig {
        val dLayout = LayoutConfig()
        val dMascot = MascotConfig()
        val dTyping = TypingConfig()
        val l = config.layout
        val m = config.mascot
        val t = config.typing

        val safeCustomFile = m.customImageFileName
            ?.takeIf { it.isNotBlank() && !it.contains('/') && !it.contains('\\') && !it.contains("..") }

        val safeSpecies = if (m.species == MascotSpecies.CUSTOM_IMAGE && safeCustomFile == null) {
            MascotSpecies.CAT
        } else {
            m.species
        }

        return config.copy(
            schemaVersion = KeyboardConfig.SCHEMA_VERSION,
            presetId = config.presetId.ifBlank { "custom" },
            layout = l.copy(
                keyboardHeightDp = clampFloat(l.keyboardHeightDp, 190f, 390f, dLayout.keyboardHeightDp),
                bottomPaddingDp = clampFloat(l.bottomPaddingDp, 0f, 96f, dLayout.bottomPaddingDp),
                horizontalPaddingDp = clampFloat(l.horizontalPaddingDp, 0f, 24f, dLayout.horizontalPaddingDp),
                keyGapXDp = clampFloat(l.keyGapXDp, 1f, 14f, dLayout.keyGapXDp),
                keyGapYDp = clampFloat(l.keyGapYDp, 2f, 16f, dLayout.keyGapYDp),
                keyCornerRadiusDp = clampFloat(l.keyCornerRadiusDp, 0f, 32f, dLayout.keyCornerRadiusDp),
                panelCornerRadiusDp = clampFloat(l.panelCornerRadiusDp, 0f, 32f, dLayout.panelCornerRadiusDp),
                keyTextSizeSp = clampFloat(l.keyTextSizeSp, 12f, 26f, dLayout.keyTextSizeSp),
                keyElevationDp = clampFloat(l.keyElevationDp, 0f, 8f, dLayout.keyElevationDp),
                keyBorderWidthDp = clampFloat(l.keyBorderWidthDp, 0f, 3f, dLayout.keyBorderWidthDp),
                toolbarHeightDp = clampFloat(l.toolbarHeightDp, 32f, 64f, dLayout.toolbarHeightDp),
                bottomRowScale = clampFloat(l.bottomRowScale, 0.8f, 1.35f, dLayout.bottomRowScale)
            ),
            mascot = m.copy(
                species = safeSpecies,
                positionRatio = clampFloat(m.positionRatio, 0.08f, 0.92f, dMascot.positionRatio),
                scale = clampFloat(m.scale, 0.5f, 1.6f, dMascot.scale),
                pawPrintOpacity = clampFloat(m.pawPrintOpacity, 0.1f, 1.0f, dMascot.pawPrintOpacity),
                pawPrintSizeScale = clampFloat(m.pawPrintSizeScale, 0.5f, 1.8f, dMascot.pawPrintSizeScale),
                customImageFileName = safeCustomFile
            ),
            typing = t.copy(
                soundVolume = clampFloat(t.soundVolume, 0f, 1f, dTyping.soundVolume),
                hapticStrengthMs = clampInt(t.hapticStrengthMs, 0, 40)
            )
        )
    }

    fun formatHexColor(color: Int, includeAlpha: Boolean = true): String {
        return if (includeAlpha) {
            String.format(Locale.US, "#%08X", color)
        } else {
            String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        }
    }

    fun parseHexColor(raw: String): Int? {
        val cleaned = raw.trim().removePrefix("#")
        return when (cleaned.length) {
            6 -> cleaned.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
            8 -> cleaned.toLongOrNull(16)?.toInt()
            else -> null
        }
    }
}
