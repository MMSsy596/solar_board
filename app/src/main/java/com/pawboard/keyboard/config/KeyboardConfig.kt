package com.pawboard.keyboard.config

enum class MascotSpecies(val displayName: String) {
    CAT("Mèo"),
    BUNNY("Thỏ"),
    SHIBA("Shiba"),
    BEAR("Gấu"),
    FROG("Ếch"),
    FOX("Cáo"),
    NANBAO("NanBao"),
    KINH_DEN("Kính Đen"),
    SOLAR("Solar"),
    CUSTOM_IMAGE("Ảnh riêng")
}

enum class MascotPose(val displayName: String) {
    SITTING("Ngồi"),
    STANDING("Đứng"),
    LYING("Nằm"),
    CURLED("Cuộn tròn"),
    PEEKING("Ló đầu"),
    STRETCH("Vươn vai")
}

enum class PawPrintStyle(val displayName: String) {
    PAW("Dấu chân"),
    HEART("Tim"),
    STAR("Sao"),
    DOT("Chấm tròn"),
    NONE("Tắt")
}

enum class PawPrintMotion(val displayName: String) {
    FALL_DOWN("Rơi xuống"),
    FLOAT_UP("Bay lên"),
    STAY_FADE("Tại phím"),
    BURST("Bắn tung")
}

enum class OneHandedMode(val displayName: String) {
    OFF("Đầy đủ"),
    LEFT("Trái"),
    RIGHT("Phải")
}

enum class InputMode(val label: String, val spaceTitle: String) {
    VI_TELEX("VI", "Tiếng Việt"),
    EN_QWERTY("EN", "English"),
    ZH_PINYIN("中", "拼音"),
    JA_ROMAJI("日", "日本語"),
    KO_HANGUL("한", "한국어");

    fun next(): InputMode {
        val values = entries
        return values[(ordinal + 1) % values.size]
    }
}

enum class SoundPack(val displayName: String) {
    POP("Pop bong bóng"),
    SOFT("Êm nhẹ"),
    MECHANICAL("Cơ giòn"),
    MEOW_POP("Meow pop")
}

data class ThemeColors(
    val keyboardBg: Int,
    val toolbarBg: Int,
    val keyBg: Int,
    val keyPressedBg: Int,
    val keyText: Int,
    val modifierKeyBg: Int,
    val modifierKeyPressedBg: Int,
    val modifierKeyText: Int,
    val accentBg: Int,
    val accentPressedBg: Int,
    val accentText: Int,
    val shadowColor: Int,
    val borderColor: Int,
    val toolbarIconColor: Int,
    val composingPillBg: Int,
    val composingPillText: Int,
    val comboCounterText: Int,
    val popupBg: Int,
    val popupText: Int
)

data class LayoutConfig(
    val keyboardHeightDp: Float = 296f,
    val bottomPaddingDp: Float = 23f,
    val horizontalPaddingDp: Float = 10f,
    val keyGapXDp: Float = 6f,
    val keyGapYDp: Float = 8f,
    val keyCornerRadiusDp: Float = 19f,
    val panelCornerRadiusDp: Float = 22f,
    val keyTextSizeSp: Float = 19f,
    val keyElevationDp: Float = 2f,
    val keyBorderWidthDp: Float = 2f,
    val toolbarHeightDp: Float = 44f,
    val showToolbar: Boolean = true,
    val showNumberRow: Boolean = true,
    val showUtilityRow: Boolean = true,
    val showKeyPopup: Boolean = true,
    val showLanguageKey: Boolean = true,
    val bottomRowScale: Float = 1.0f,
    val oneHandedMode: OneHandedMode = OneHandedMode.OFF
)

data class MascotConfig(
    val enabled: Boolean = true,
    val species: MascotSpecies = MascotSpecies.CAT,
    val pose: MascotPose = MascotPose.SITTING,
    val positionRatio: Float = 0.81f,
    val scale: Float = 1.0f,
    val bodyColor: Int = 0xFF1C1C22.toInt(),
    val innerEarColor: Int = 0xFFF48FB1.toInt(),
    val eyeColor: Int = 0xFFFFFFFF.toInt(),
    val pupilColor: Int = 0xFF1C1C22.toInt(),
    val cheekColor: Int = 0xFFFF9EB5.toInt(),
    val showCheeks: Boolean = false,
    val pawPrintStyle: PawPrintStyle = PawPrintStyle.PAW,
    val pawPrintMotion: PawPrintMotion = PawPrintMotion.FALL_DOWN,
    val pawPrintColor: Int = 0xFF1C1C22.toInt(),
    val pawPrintOpacity: Float = 0.65f,
    val pawPrintSizeScale: Float = 1.0f,
    val elasticPawEnabled: Boolean = true,
    val eyeTrackingEnabled: Boolean = true,
    val idleBlinkEnabled: Boolean = true,
    val annoyedOnDeleteHold: Boolean = true,
    val showDeleteComboCounter: Boolean = true,
    val customImageFileName: String? = null
)

data class TypingConfig(
    val inputMode: InputMode = InputMode.VI_TELEX,
    val autoCapitalize: Boolean = false,
    val soundEnabled: Boolean = true,
    val soundPack: SoundPack = SoundPack.POP,
    val soundVolume: Float = 0.85f,
    val soundUseMediaStream: Boolean = true,
    val hapticEnabled: Boolean = true,
    val hapticStrengthMs: Int = 10,
    val learnUserStyle: Boolean = true,
    val autoExpandShortcuts: Boolean = true,
    val spacebarCursorSwipe: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val captureClipboardHistory: Boolean = true,
    val modernTonePlacement: Boolean = false,
    val stopDiacriticsForNonVietnamese: Boolean = true,
    val glideTypingEnabled: Boolean = true,
    val suggestMediaOnType: Boolean = true
)

data class KeyboardConfig(
    val schemaVersion: Int = SCHEMA_VERSION,
    val presetId: String = "sakura_cat",
    val colors: ThemeColors = ThemePresets.sakuraCat.colors,
    val layout: LayoutConfig = LayoutConfig(),
    val mascot: MascotConfig = MascotConfig(),
    val typing: TypingConfig = TypingConfig()
) {
    companion object {
        const val SCHEMA_VERSION = 1
    }
}
