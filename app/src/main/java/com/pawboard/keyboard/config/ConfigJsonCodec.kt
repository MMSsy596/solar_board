package com.pawboard.keyboard.config

import com.pawboard.keyboard.config.MinimalJson.Value

sealed class ConfigParseResult {
    data class Success(val config: KeyboardConfig, val warnings: List<String>) : ConfigParseResult()
    data class Failure(val reason: String) : ConfigParseResult()
}

object ConfigJsonCodec {
    fun encode(config: KeyboardConfig, pretty: Boolean = true): String {
        val safe = ConfigValidator.sanitize(config)
        val root = Value.Obj(linkedMapOf(
            "schemaVersion" to Value.Num(safe.schemaVersion.toDouble()),
            "presetId" to Value.Str(safe.presetId),
            "colors" to encodeColors(safe.colors),
            "layout" to encodeLayout(safe.layout),
            "mascot" to encodeMascot(safe.mascot),
            "typing" to encodeTyping(safe.typing)
        ))
        return MinimalJson.stringify(root, pretty)
    }

    fun decode(json: String): ConfigParseResult {
        if (json.isBlank()) return ConfigParseResult.Failure("File JSON rỗng.")
        val rootValue = try {
            MinimalJson.parse(json)
        } catch (e: MinimalJson.JsonSyntaxException) {
            return ConfigParseResult.Failure("JSON không hợp lệ: ${e.message}")
        }

        val root = rootValue as? Value.Obj
            ?: return ConfigParseResult.Failure("Cấu hình phải là một object JSON.")

        val warnings = mutableListOf<String>()
        val schemaVersionNum = root.map["schemaVersion"]?.let { v ->
            (v as? Value.Num)?.value?.toInt()
                ?: return ConfigParseResult.Failure("schemaVersion phải là số nguyên.")
        } ?: KeyboardConfig.SCHEMA_VERSION

        if (schemaVersionNum <= 0 || schemaVersionNum > KeyboardConfig.SCHEMA_VERSION) {
            return ConfigParseResult.Failure(
                "Phiên bản schema không được hỗ trợ: $schemaVersionNum (hỗ trợ tối đa ${KeyboardConfig.SCHEMA_VERSION})."
            )
        }

        val defaults = KeyboardConfig()
        val presetId = root.readString("presetId", defaults.presetId, warnings)
        val colors = decodeColors(root.map["colors"], defaults.colors, warnings)
        val layout = decodeLayout(root.map["layout"], defaults.layout, warnings)
        val mascot = decodeMascot(root.map["mascot"], defaults.mascot, warnings)
        val typing = decodeTyping(root.map["typing"], defaults.typing, warnings)

        val sanitized = ConfigValidator.sanitize(
            KeyboardConfig(
                schemaVersion = KeyboardConfig.SCHEMA_VERSION,
                presetId = presetId,
                colors = colors,
                layout = layout,
                mascot = mascot,
                typing = typing
            )
        )
        return ConfigParseResult.Success(sanitized, warnings)
    }

    private fun encodeColors(c: ThemeColors): Value.Obj = Value.Obj(linkedMapOf(
        "keyboardBg" to hex(c.keyboardBg),
        "toolbarBg" to hex(c.toolbarBg),
        "keyBg" to hex(c.keyBg),
        "keyPressedBg" to hex(c.keyPressedBg),
        "keyText" to hex(c.keyText),
        "modifierKeyBg" to hex(c.modifierKeyBg),
        "modifierKeyPressedBg" to hex(c.modifierKeyPressedBg),
        "modifierKeyText" to hex(c.modifierKeyText),
        "accentBg" to hex(c.accentBg),
        "accentPressedBg" to hex(c.accentPressedBg),
        "accentText" to hex(c.accentText),
        "shadowColor" to hex(c.shadowColor),
        "borderColor" to hex(c.borderColor),
        "toolbarIconColor" to hex(c.toolbarIconColor),
        "composingPillBg" to hex(c.composingPillBg),
        "composingPillText" to hex(c.composingPillText),
        "comboCounterText" to hex(c.comboCounterText),
        "popupBg" to hex(c.popupBg),
        "popupText" to hex(c.popupText)
    ))

    private fun encodeLayout(l: LayoutConfig): Value.Obj = Value.Obj(linkedMapOf(
        "keyboardHeightDp" to num(l.keyboardHeightDp),
        "bottomPaddingDp" to num(l.bottomPaddingDp),
        "horizontalPaddingDp" to num(l.horizontalPaddingDp),
        "keyGapXDp" to num(l.keyGapXDp),
        "keyGapYDp" to num(l.keyGapYDp),
        "keyCornerRadiusDp" to num(l.keyCornerRadiusDp),
        "panelCornerRadiusDp" to num(l.panelCornerRadiusDp),
        "keyTextSizeSp" to num(l.keyTextSizeSp),
        "keyElevationDp" to num(l.keyElevationDp),
        "keyBorderWidthDp" to num(l.keyBorderWidthDp),
        "toolbarHeightDp" to num(l.toolbarHeightDp),
        "showToolbar" to Value.Bool(l.showToolbar),
        "showNumberRow" to Value.Bool(l.showNumberRow),
        "showUtilityRow" to Value.Bool(l.showUtilityRow),
        "showKeyPopup" to Value.Bool(l.showKeyPopup),
        "showLanguageKey" to Value.Bool(l.showLanguageKey),
        "bottomRowScale" to num(l.bottomRowScale),
        "oneHandedMode" to Value.Str(l.oneHandedMode.name)
    ))

    private fun encodeMascot(m: MascotConfig): Value.Obj = Value.Obj(linkedMapOf(
        "enabled" to Value.Bool(m.enabled),
        "species" to Value.Str(m.species.name),
        "pose" to Value.Str(m.pose.name),
        "positionRatio" to num(m.positionRatio),
        "scale" to num(m.scale),
        "bodyColor" to hex(m.bodyColor),
        "innerEarColor" to hex(m.innerEarColor),
        "eyeColor" to hex(m.eyeColor),
        "pupilColor" to hex(m.pupilColor),
        "cheekColor" to hex(m.cheekColor),
        "showCheeks" to Value.Bool(m.showCheeks),
        "pawPrintStyle" to Value.Str(m.pawPrintStyle.name),
        "pawPrintMotion" to Value.Str(m.pawPrintMotion.name),
        "pawPrintColor" to hex(m.pawPrintColor),
        "pawPrintOpacity" to num(m.pawPrintOpacity),
        "pawPrintSizeScale" to num(m.pawPrintSizeScale),
        "elasticPawEnabled" to Value.Bool(m.elasticPawEnabled),
        "eyeTrackingEnabled" to Value.Bool(m.eyeTrackingEnabled),
        "idleBlinkEnabled" to Value.Bool(m.idleBlinkEnabled),
        "annoyedOnDeleteHold" to Value.Bool(m.annoyedOnDeleteHold),
        "showDeleteComboCounter" to Value.Bool(m.showDeleteComboCounter),
        "customImageFileName" to (m.customImageFileName?.let { Value.Str(it) } ?: Value.Null)
    ))

    private fun encodeTyping(t: TypingConfig): Value.Obj = Value.Obj(linkedMapOf(
        "inputMode" to Value.Str(t.inputMode.name),
        "autoCapitalize" to Value.Bool(t.autoCapitalize),
        "soundEnabled" to Value.Bool(t.soundEnabled),
        "soundPack" to Value.Str(t.soundPack.name),
        "soundVolume" to num(t.soundVolume),
        "soundUseMediaStream" to Value.Bool(t.soundUseMediaStream),
        "hapticEnabled" to Value.Bool(t.hapticEnabled),
        "hapticStrengthMs" to Value.Num(t.hapticStrengthMs.toDouble()),
        "learnUserStyle" to Value.Bool(t.learnUserStyle),
        "autoExpandShortcuts" to Value.Bool(t.autoExpandShortcuts),
        "spacebarCursorSwipe" to Value.Bool(t.spacebarCursorSwipe),
        "doubleSpacePeriod" to Value.Bool(t.doubleSpacePeriod),
        "captureClipboardHistory" to Value.Bool(t.captureClipboardHistory),
        "modernTonePlacement" to Value.Bool(t.modernTonePlacement),
        "stopDiacriticsForNonVietnamese" to Value.Bool(t.stopDiacriticsForNonVietnamese),
        "glideTypingEnabled" to Value.Bool(t.glideTypingEnabled),
        "suggestMediaOnType" to Value.Bool(t.suggestMediaOnType)
    ))

    private fun decodeColors(node: Value?, d: ThemeColors, warnings: MutableList<String>): ThemeColors {
        val obj = node as? Value.Obj ?: return d
        return ThemeColors(
            keyboardBg = obj.readColor("keyboardBg", d.keyboardBg, warnings),
            toolbarBg = obj.readColor("toolbarBg", d.toolbarBg, warnings),
            keyBg = obj.readColor("keyBg", d.keyBg, warnings),
            keyPressedBg = obj.readColor("keyPressedBg", d.keyPressedBg, warnings),
            keyText = obj.readColor("keyText", d.keyText, warnings),
            modifierKeyBg = obj.readColor("modifierKeyBg", d.modifierKeyBg, warnings),
            modifierKeyPressedBg = obj.readColor("modifierKeyPressedBg", d.modifierKeyPressedBg, warnings),
            modifierKeyText = obj.readColor("modifierKeyText", d.modifierKeyText, warnings),
            accentBg = obj.readColor("accentBg", d.accentBg, warnings),
            accentPressedBg = obj.readColor("accentPressedBg", d.accentPressedBg, warnings),
            accentText = obj.readColor("accentText", d.accentText, warnings),
            shadowColor = obj.readColor("shadowColor", d.shadowColor, warnings),
            borderColor = obj.readColor("borderColor", d.borderColor, warnings),
            toolbarIconColor = obj.readColor("toolbarIconColor", d.toolbarIconColor, warnings),
            composingPillBg = obj.readColor("composingPillBg", d.composingPillBg, warnings),
            composingPillText = obj.readColor("composingPillText", d.composingPillText, warnings),
            comboCounterText = obj.readColor("comboCounterText", d.comboCounterText, warnings),
            popupBg = obj.readColor("popupBg", d.popupBg, warnings),
            popupText = obj.readColor("popupText", d.popupText, warnings)
        )
    }

    private fun decodeLayout(node: Value?, d: LayoutConfig, warnings: MutableList<String>): LayoutConfig {
        val obj = node as? Value.Obj ?: return d
        return LayoutConfig(
            keyboardHeightDp = obj.readFloat("keyboardHeightDp", d.keyboardHeightDp, warnings),
            bottomPaddingDp = obj.readFloat("bottomPaddingDp", d.bottomPaddingDp, warnings),
            horizontalPaddingDp = obj.readFloat("horizontalPaddingDp", d.horizontalPaddingDp, warnings),
            keyGapXDp = obj.readFloat("keyGapXDp", d.keyGapXDp, warnings),
            keyGapYDp = obj.readFloat("keyGapYDp", d.keyGapYDp, warnings),
            keyCornerRadiusDp = obj.readFloat("keyCornerRadiusDp", d.keyCornerRadiusDp, warnings),
            panelCornerRadiusDp = obj.readFloat("panelCornerRadiusDp", d.panelCornerRadiusDp, warnings),
            keyTextSizeSp = obj.readFloat("keyTextSizeSp", d.keyTextSizeSp, warnings),
            keyElevationDp = obj.readFloat("keyElevationDp", d.keyElevationDp, warnings),
            keyBorderWidthDp = obj.readFloat("keyBorderWidthDp", d.keyBorderWidthDp, warnings),
            toolbarHeightDp = obj.readFloat("toolbarHeightDp", d.toolbarHeightDp, warnings),
            showToolbar = obj.readBool("showToolbar", d.showToolbar, warnings),
            showNumberRow = obj.readBool("showNumberRow", d.showNumberRow, warnings),
            showUtilityRow = obj.readBool("showUtilityRow", d.showUtilityRow, warnings),
            showKeyPopup = obj.readBool("showKeyPopup", d.showKeyPopup, warnings),
            showLanguageKey = obj.readBool("showLanguageKey", d.showLanguageKey, warnings),
            bottomRowScale = obj.readFloat("bottomRowScale", d.bottomRowScale, warnings),
            oneHandedMode = obj.readEnum("oneHandedMode", d.oneHandedMode, warnings)
        )
    }

    private fun decodeMascot(node: Value?, d: MascotConfig, warnings: MutableList<String>): MascotConfig {
        val obj = node as? Value.Obj ?: return d
        val customRaw = obj.map["customImageFileName"]
        val customFile = when (customRaw) {
            null, is Value.Null -> null
            is Value.Str -> customRaw.value.takeIf { it.isNotBlank() }
            else -> {
                warnings.add("customImageFileName không hợp lệ, đã bỏ qua.")
                null
            }
        }
        return MascotConfig(
            enabled = obj.readBool("enabled", d.enabled, warnings),
            species = obj.readEnum("species", d.species, warnings),
            pose = obj.readEnum("pose", d.pose, warnings),
            positionRatio = obj.readFloat("positionRatio", d.positionRatio, warnings),
            scale = obj.readFloat("scale", d.scale, warnings),
            bodyColor = obj.readColor("bodyColor", d.bodyColor, warnings),
            innerEarColor = obj.readColor("innerEarColor", d.innerEarColor, warnings),
            eyeColor = obj.readColor("eyeColor", d.eyeColor, warnings),
            pupilColor = obj.readColor("pupilColor", d.pupilColor, warnings),
            cheekColor = obj.readColor("cheekColor", d.cheekColor, warnings),
            showCheeks = obj.readBool("showCheeks", d.showCheeks, warnings),
            pawPrintStyle = obj.readEnum("pawPrintStyle", d.pawPrintStyle, warnings),
            pawPrintMotion = obj.readEnum("pawPrintMotion", d.pawPrintMotion, warnings),
            pawPrintColor = obj.readColor("pawPrintColor", d.pawPrintColor, warnings),
            pawPrintOpacity = obj.readFloat("pawPrintOpacity", d.pawPrintOpacity, warnings),
            pawPrintSizeScale = obj.readFloat("pawPrintSizeScale", d.pawPrintSizeScale, warnings),
            elasticPawEnabled = obj.readBool("elasticPawEnabled", d.elasticPawEnabled, warnings),
            eyeTrackingEnabled = obj.readBool("eyeTrackingEnabled", d.eyeTrackingEnabled, warnings),
            idleBlinkEnabled = obj.readBool("idleBlinkEnabled", d.idleBlinkEnabled, warnings),
            annoyedOnDeleteHold = obj.readBool("annoyedOnDeleteHold", d.annoyedOnDeleteHold, warnings),
            showDeleteComboCounter = obj.readBool("showDeleteComboCounter", d.showDeleteComboCounter, warnings),
            customImageFileName = customFile
        )
    }

    private fun decodeTyping(node: Value?, d: TypingConfig, warnings: MutableList<String>): TypingConfig {
        val obj = node as? Value.Obj ?: return d
        return TypingConfig(
            inputMode = obj.readEnum("inputMode", d.inputMode, warnings),
            autoCapitalize = obj.readBool("autoCapitalize", d.autoCapitalize, warnings),
            soundEnabled = obj.readBool("soundEnabled", d.soundEnabled, warnings),
            soundPack = obj.readEnum("soundPack", d.soundPack, warnings),
            soundVolume = obj.readFloat("soundVolume", d.soundVolume, warnings),
            soundUseMediaStream = obj.readBool("soundUseMediaStream", d.soundUseMediaStream, warnings),
            hapticEnabled = obj.readBool("hapticEnabled", d.hapticEnabled, warnings),
            hapticStrengthMs = obj.readInt("hapticStrengthMs", d.hapticStrengthMs, warnings),
            learnUserStyle = obj.readBool("learnUserStyle", d.learnUserStyle, warnings),
            autoExpandShortcuts = obj.readBool("autoExpandShortcuts", d.autoExpandShortcuts, warnings),
            spacebarCursorSwipe = obj.readBool("spacebarCursorSwipe", d.spacebarCursorSwipe, warnings),
            doubleSpacePeriod = obj.readBool("doubleSpacePeriod", d.doubleSpacePeriod, warnings),
            captureClipboardHistory = obj.readBool("captureClipboardHistory", d.captureClipboardHistory, warnings),
            modernTonePlacement = obj.readBool("modernTonePlacement", d.modernTonePlacement, warnings),
            stopDiacriticsForNonVietnamese = obj.readBool("stopDiacriticsForNonVietnamese", d.stopDiacriticsForNonVietnamese, warnings),
            glideTypingEnabled = obj.readBool("glideTypingEnabled", d.glideTypingEnabled, warnings),
            suggestMediaOnType = obj.readBool("suggestMediaOnType", d.suggestMediaOnType, warnings)
        )
    }

    private fun hex(color: Int): Value.Str = Value.Str(ConfigValidator.formatHexColor(color, true))
    private fun num(v: Float): Value.Num = Value.Num(v.toDouble())

    private fun Value.Obj.readString(key: String, fallback: String, warnings: MutableList<String>): String {
        val raw = map[key] ?: return fallback
        return if (raw is Value.Str) raw.value else {
            warnings.add("Trường '$key' không phải chuỗi, dùng giá trị mặc định.")
            fallback
        }
    }

    private fun Value.Obj.readFloat(key: String, fallback: Float, warnings: MutableList<String>): Float {
        val raw = map[key] ?: return fallback
        return if (raw is Value.Num) raw.value.toFloat() else {
            warnings.add("Trường '$key' không phải số, dùng giá trị mặc định.")
            fallback
        }
    }

    private fun Value.Obj.readInt(key: String, fallback: Int, warnings: MutableList<String>): Int {
        val raw = map[key] ?: return fallback
        return if (raw is Value.Num) raw.value.toInt() else {
            warnings.add("Trường '$key' không phải số nguyên, dùng giá trị mặc định.")
            fallback
        }
    }

    private fun Value.Obj.readBool(key: String, fallback: Boolean, warnings: MutableList<String>): Boolean {
        val raw = map[key] ?: return fallback
        return if (raw is Value.Bool) raw.value else {
            warnings.add("Trường '$key' không phải boolean, dùng giá trị mặc định.")
            fallback
        }
    }

    private fun Value.Obj.readColor(key: String, fallback: Int, warnings: MutableList<String>): Int {
        val raw = map[key] ?: return fallback
        if (raw is Value.Str) {
            val parsed = ConfigValidator.parseHexColor(raw.value)
            if (parsed != null) return parsed
        }
        warnings.add("Màu '$key' không hợp lệ, dùng giá trị mặc định.")
        return fallback
    }

    private inline fun <reified T : Enum<T>> Value.Obj.readEnum(
        key: String,
        fallback: T,
        warnings: MutableList<String>
    ): T {
        val raw = map[key] ?: return fallback
        if (raw is Value.Str) {
            enumValues<T>().firstOrNull { it.name.equals(raw.value, ignoreCase = true) }?.let { return it }
        }
        warnings.add("Giá trị '$key' không nhận diện được, dùng giá trị mặc định.")
        return fallback
    }
}
