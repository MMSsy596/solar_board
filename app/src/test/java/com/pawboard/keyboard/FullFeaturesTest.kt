package com.pawboard.keyboard

import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.PawPrintMotion
import com.pawboard.keyboard.config.PawPrintStyle
import com.pawboard.keyboard.config.ThemePresets
import com.pawboard.keyboard.data.BackupImportResult
import com.pawboard.keyboard.data.FullBackupCodec
import com.pawboard.keyboard.data.TextShortcut
import com.pawboard.keyboard.data.TextShortcutCodec
import com.pawboard.keyboard.engine.InputComposer
import com.pawboard.keyboard.engine.UserLanguageModel
import com.pawboard.keyboard.mascot.MascotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FullFeaturesTest {
    @Test
    fun defaultLayoutMatchesUserScreenshotValues() {
        val l = KeyboardConfig().layout
        assertEquals(296f, l.keyboardHeightDp, 0.01f)
        assertEquals(23f, l.bottomPaddingDp, 0.01f)
        assertEquals(10f, l.horizontalPaddingDp, 0.01f)
        assertEquals(44f, l.toolbarHeightDp, 0.01f)
        assertEquals(1.0f, l.bottomRowScale, 0.01f)
        assertEquals(19f, l.keyCornerRadiusDp, 0.01f)
        assertEquals(22f, l.panelCornerRadiusDp, 0.01f)
        assertEquals(6f, l.keyGapXDp, 0.01f)
        assertEquals(8f, l.keyGapYDp, 0.01f)
        assertEquals(19f, l.keyTextSizeSp, 0.01f)
        assertEquals(2f, l.keyElevationDp, 0.01f)
        assertEquals(2f, l.keyBorderWidthDp, 0.01f)
        assertTrue(l.showToolbar)
        assertTrue(l.showNumberRow)
        assertTrue(l.showUtilityRow)
        assertTrue(l.showLanguageKey)
        assertTrue(l.showKeyPopup)
        assertEquals(PawPrintMotion.FALL_DOWN, KeyboardConfig().mascot.pawPrintMotion)
        assertTrue(ThemePresets.all.size >= 12)
    }

    @Test
    fun languageModelLearnsWordsAndBigramsAndRanksPersonalStyleFirst() {
        val lm = UserLanguageModel()
        repeat(4) {
            lm.learnWord("mình")
            lm.learnWord("ngủ")
            lm.learnWord("ngon")
        }
        lm.resetContext()
        lm.learnWord("mình")
        val next = lm.suggestNextWord(5)
        assertEquals("ngủ", next.first())

        val prefix = lm.suggestForPrefix("ng", 5)
        assertTrue(prefix.contains("ngon"))
        assertTrue(prefix.contains("ngủ"))
    }

    @Test
    fun shortcutExpandsOnSpaceAndAppearsInSuggestions() {
        val composer = InputComposer(InputMode.VI_TELEX)
        composer.shortcuts = listOf(TextShortcut("dc", "được"), TextShortcut("omw", "On my way!"))
        composer.processTextKey("d")
        val typed = composer.processTextKey("c")
        assertTrue(typed.candidates.contains("được"))
        val expanded = composer.processSpace()
        assertEquals("được ", expanded.commitText)
    }

    @Test
    fun fullBackupRoundTripsConfigStyleShortcutsAndPinnedClips() {
        val lm = UserLanguageModel()
        lm.learnWord("pawboard")
        lm.learnWord("xinh")
        lm.learnSentence("pawboard xinh quá")

        val cfg = ThemePresets.applyPreset(KeyboardConfig(), ThemePresets.strawberryMilk)
        val shortcuts = listOf(TextShortcut("pb", "PawBoard"))
        val pinned = listOf("Số nhà 123")

        val json = FullBackupCodec.encode(cfg, lm.snapshot(), shortcuts, pinned)
        val res = FullBackupCodec.decode(json)
        assertTrue(res is BackupImportResult.Success)
        val ok = (res as BackupImportResult.Success).bundle
        assertEquals("strawberry_milk", ok.config.presetId)
        assertEquals(PawPrintMotion.FLOAT_UP, ok.config.mascot.pawPrintMotion)
        assertEquals(2, ok.languageModel?.unigrams?.size)
        assertEquals("pb", ok.shortcuts?.first()?.trigger)
        assertEquals("Số nhà 123", ok.pinnedClips?.first())
    }

    @Test
    fun pawPrintMotionFallsDownFloatsUpOrStays() {
        val sFall = MascotState()
        sFall.triggerTap(100f, 100f, 300f, 40f, PawPrintStyle.PAW, PawPrintMotion.FALL_DOWN)
        val y0 = sFall.stamps[0].y
        repeat(10) { sFall.step(30f, 300f, 40f, false) }
        assertTrue("Expected falling paw print to move down", sFall.stamps[0].y > y0 + 5f)

        val sFloat = MascotState()
        sFloat.triggerTap(100f, 100f, 300f, 40f, PawPrintStyle.HEART, PawPrintMotion.FLOAT_UP)
        val fy0 = sFloat.stamps[0].y
        repeat(10) { sFloat.step(30f, 300f, 40f, false) }
        assertTrue("Expected floating heart to move up", sFloat.stamps[0].y < fy0 - 5f)

        val sStay = MascotState()
        sStay.triggerTap(100f, 100f, 300f, 40f, PawPrintStyle.PAW, PawPrintMotion.STAY_FADE)
        val sy0 = sStay.stamps[0].y
        repeat(5) { sStay.step(30f, 300f, 40f, false) }
        assertEquals(sy0, sStay.stamps[0].y, 0.01f)
    }

    @Test
    fun shortcutCodecHandlesDuplicatesAndCaseInsensitivity() {
        val list = listOf(TextShortcut("DC", "được"))
        assertEquals("được", TextShortcutCodec.findExact(list, "dc")?.expansion)
    }

    @Test
    fun toolbarButtonsNeverOverlapMascotAcrossPositions() {
        for (pos in listOf(0.15f, 0.50f, 0.81f, 0.90f)) {
            val mascot = com.pawboard.keyboard.config.MascotConfig(enabled = true, positionRatio = pos)
            val geo = com.pawboard.keyboard.layout.KeyboardLayoutBuilder.build(
                widthPx = 1080f,
                density = 3f,
                layout = KeyboardConfig().layout,
                mascot = mascot,
                page = com.pawboard.keyboard.layout.KeyboardPage.ALPHA,
                shifted = false,
                inputMode = InputMode.VI_TELEX
            )
            assertEquals("Expected all 9 toolbar icons visible at pos=$pos", 9, geo.toolbarButtons.size)
            assertTrue(
                "Expected UNDO action on toolbar at pos=$pos",
                geo.toolbarButtons.any { it.id == com.pawboard.keyboard.layout.ToolbarAction.UNDO }
            )
            for (btn in geo.toolbarButtons) {
                val overlaps = geo.mascotAnchorX > btn.bounds.left && geo.mascotAnchorX < btn.bounds.right
                assertTrue("Toolbar icon ${btn.id} overlapped mascot at pos=$pos", !overlaps)
            }
        }
    }

    @Test
    fun topRowExposesDigitLongPressHintsOnlyWhenNumberRowHidden() {
        val hidden = com.pawboard.keyboard.layout.KeyboardLayoutBuilder.build(
            1080f, 3f, KeyboardConfig().layout.copy(showNumberRow = false),
            com.pawboard.keyboard.config.MascotConfig(),
            com.pawboard.keyboard.layout.KeyboardPage.ALPHA, false, InputMode.VI_TELEX
        )
        assertEquals("1", hidden.keys.first { it.spec.id == "ch_q" }.spec.longPressOutput)
        assertEquals("0", hidden.keys.first { it.spec.id == "ch_p" }.spec.longPressOutput)

        val shown = com.pawboard.keyboard.layout.KeyboardLayoutBuilder.build(
            1080f, 3f, KeyboardConfig().layout.copy(showNumberRow = true),
            com.pawboard.keyboard.config.MascotConfig(),
            com.pawboard.keyboard.layout.KeyboardPage.ALPHA, false, InputMode.VI_TELEX
        )
        assertEquals("", shown.keys.first { it.spec.id == "ch_q" }.spec.longPressOutput)
    }

    @Test
    fun backspaceLastComposingCharTransitionsCleanlyToEmpty() {
        val composer = InputComposer(InputMode.VI_TELEX)
        composer.processTextKey("a")
        assertTrue(composer.isComposing)
        val after = composer.processBackspace()
        assertEquals(false, after.deleteSurrounding)
        assertEquals("", after.composingText)
        assertEquals(false, composer.isComposing)
    }

    @Test
    fun messengerExternalSendResetsStaleComposingBuffer() {
        val svc = com.pawboard.keyboard.ime.PawBoardService.Companion
        // Messenger cleared box -> candidatesStart=0, candidatesEnd=0, selection=0
        assertTrue(svc.shouldResetComposerOnSelection(5, 0, 0, 0, 0))
        // App removed composing span completely
        assertTrue(svc.shouldResetComposerOnSelection(5, 5, 5, -1, -1))
        // Cursor moved outside composing range
        assertTrue(svc.shouldResetComposerOnSelection(6, 2, 2, 4, 8))
        // Cursor dragged inside composing word or active range selection -> reset so next key inserts safely!
        assertTrue(svc.shouldResetComposerOnSelection(8, 4, 4, 4, 8))
        assertTrue(svc.shouldResetComposerOnSelection(8, 6, 6, 4, 8))
        assertTrue(svc.shouldResetComposerOnSelection(8, 4, 8, 4, 8))
        // Active valid composing stays intact
        assertEquals(false, svc.shouldResetComposerOnSelection(5, 6, 6, 3, 6))
        // Text before cursor no longer ends with stale word "dkdod"
        assertTrue(svc.shouldResetComposerOnBeforeCursor("dkdod", ""))
        assertTrue(svc.shouldResetComposerOnBeforeCursor("dkdod", "hi"))
        assertEquals(false, svc.shouldResetComposerOnBeforeCursor("dkdod", "dkdod"))
        assertEquals(false, svc.shouldResetComposerOnBeforeCursor("dkdod", null))
    }

    @Test
    fun commaKeyDoesNotOutputBangOnLongPress() {
        val geo = com.pawboard.keyboard.layout.KeyboardLayoutBuilder.build(
            1080f, 3f, KeyboardConfig().layout,
            com.pawboard.keyboard.config.MascotConfig(),
            com.pawboard.keyboard.layout.KeyboardPage.ALPHA, false, InputMode.VI_TELEX
        )
        val comma = geo.keys.first { it.spec.id == "comma" }
        assertEquals("", comma.spec.longPressOutput)
        val dot = geo.keys.first { it.spec.id == "dot" }
        assertEquals("?", dot.spec.longPressOutput)
    }

    @Test
    fun cursorOffsetStepsSafelyAcrossVietnameseAndEmoji() {
        val svc = com.pawboard.keyboard.ime.PawBoardService.Companion
        val text = "a🥰b" // length = 4 (emoji is 2 UTF-16 chars)
        assertEquals(4, text.length)
        // Forward from 0 -> 1 -> 3 (skips surrogate pair!) -> 4
        assertEquals(1, svc.computeCursorOffset(text, 0, 1))
        assertEquals(3, svc.computeCursorOffset(text, 1, 1))
        assertEquals(4, svc.computeCursorOffset(text, 3, 1))
        assertEquals(4, svc.computeCursorOffset(text, 4, 1))
        // Backward from 4 -> 3 -> 1 -> 0
        assertEquals(3, svc.computeCursorOffset(text, 4, -1))
        assertEquals(1, svc.computeCursorOffset(text, 3, -1))
        assertEquals(0, svc.computeCursorOffset(text, 1, -1))
        assertEquals(0, svc.computeCursorOffset(text, 0, -1))
        // Multi-step jump
        assertEquals(3, svc.computeCursorOffset(text, 0, 2))
    }

    @Test
    fun builtInGifsAssetPackHas48ValidGifFiles() {
        val dir = java.io.File("src/main/assets/gifs")
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".gif") } ?: emptyArray()
        assertEquals("Expected 48 animated GIF assets (27 meme + 10 love + 11 daily)", 48, files.size)
        for (f in files) {
            val bytes = f.readBytes()
            assertTrue("${f.name} is unexpectedly tiny", bytes.size > 1000)
            val header = String(bytes, 0, 6, Charsets.US_ASCII)
            assertTrue("${f.name} has invalid GIF header: $header", header == "GIF89a" || header == "GIF87a")
        }
    }

    @Test
    fun builtInStickerPackAssetsHave120ValidPngs() {
        val dir = java.io.File("src/main/assets/stickers")
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".png") } ?: emptyArray()
        assertEquals("Expected 120 bundled pack PNG stickers across 10 packs", 120, files.size)
        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (f in files) {
            val bytes = f.readBytes()
            assertTrue("${f.name} is unexpectedly tiny", bytes.size > 1000)
            assertTrue("${f.name} has invalid PNG header", bytes.copyOfRange(0, 8).contentEquals(pngMagic))
        }
    }

    @Test
    fun builtInStudioStickersAssetsHave60ValidPngs() {
        val dir = java.io.File("src/main/assets/stickers_builtin")
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".png") } ?: emptyArray()
        assertEquals("Expected 60 bundled built-in studio PNG stickers (meme + love + daily)", 60, files.size)
        val pngMagic = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (f in files) {
            val bytes = f.readBytes()
            assertTrue("${f.name} is unexpectedly tiny", bytes.size > 1000)
            assertTrue("${f.name} has invalid PNG header", bytes.copyOfRange(0, 8).contentEquals(pngMagic))
        }
    }

    @Test
    fun mascotPoseRoundTripsAndDefaultsCleanlyForLegacyBackup() {
        for (pose in com.pawboard.keyboard.config.MascotPose.entries) {
            val cfg = KeyboardConfig().copy(mascot = KeyboardConfig().mascot.copy(pose = pose))
            val json = com.pawboard.keyboard.config.ConfigJsonCodec.encode(cfg, pretty = false)
            val parsed = com.pawboard.keyboard.config.ConfigJsonCodec.decode(json)
            assertTrue(parsed is com.pawboard.keyboard.config.ConfigParseResult.Success)
            assertEquals(pose, (parsed as com.pawboard.keyboard.config.ConfigParseResult.Success).config.mascot.pose)
        }
        val legacyJson = """{"schemaVersion":1,"mascot":{"enabled":true,"species":"CAT"}}"""
        val legacyParsed = com.pawboard.keyboard.config.ConfigJsonCodec.decode(legacyJson)
        assertTrue(legacyParsed is com.pawboard.keyboard.config.ConfigParseResult.Success)
        assertEquals(
            com.pawboard.keyboard.config.MascotPose.SITTING,
            (legacyParsed as com.pawboard.keyboard.config.ConfigParseResult.Success).config.mascot.pose
        )
    }

    @Test
    fun customPetsNanBaoAndKinhDenRoundTripAcrossAllPoses() {
        for (species in listOf(
            com.pawboard.keyboard.config.MascotSpecies.NANBAO,
            com.pawboard.keyboard.config.MascotSpecies.KINH_DEN,
            com.pawboard.keyboard.config.MascotSpecies.SOLAR
        )) {
            for (pose in com.pawboard.keyboard.config.MascotPose.entries) {
                val cfg = KeyboardConfig().copy(mascot = KeyboardConfig().mascot.copy(species = species, pose = pose))
                val json = com.pawboard.keyboard.config.ConfigJsonCodec.encode(cfg, pretty = false)
                val parsed = com.pawboard.keyboard.config.ConfigJsonCodec.decode(json)
                assertTrue(parsed is com.pawboard.keyboard.config.ConfigParseResult.Success)
                val m = (parsed as com.pawboard.keyboard.config.ConfigParseResult.Success).config.mascot
                assertEquals(species, m.species)
                assertEquals(pose, m.pose)
            }
        }
        assertTrue(ThemePresets.findById("solar_glow")?.mascot?.species == com.pawboard.keyboard.config.MascotSpecies.SOLAR)
        assertTrue(com.pawboard.keyboard.update.AppUpdater.DEFAULT_MANIFEST_URL.contains("MMSsy596/solar_board"))
    }

    @Test
    fun petInteractionsTriggerBubbleHeartsAndReturnToIdle() {
        val state = MascotState()
        // Welcome greeting respects cooldown
        assertTrue(state.triggerGreeting(300f, 40f, "Chào buổi tối!", nowMs = 100_000L))
        assertEquals("Chào buổi tối!", state.happyBubbleText)
        assertEquals(false, state.triggerGreeting(300f, 40f, "Lặp lại", nowMs = 110_000L))
        assertTrue(state.triggerGreeting(300f, 40f, "Chào lại!", nowMs = 300_000L))

        // Tap spawns bubble + floating hearts
        state.triggerPetTap(300f, 40f, "NanBao đây!", isDoubleTap = false)
        assertEquals("NanBao đây!", state.happyBubbleText)
        assertTrue(state.isHappyMood)
        assertTrue(state.stamps.any { it.active && it.style == PawPrintStyle.HEART })

        // Rub activates petting mode and stops cleanly on endPetRub
        state.triggerPetRub(320f, 300f, 40f, "Êm quá~")
        assertTrue(state.pettingActive)
        assertEquals("Êm quá~", state.happyBubbleText)
        state.endPetRub()
        assertEquals(false, state.pettingActive)

        // Stepping long enough clears bubble and happy state cleanly
        repeat(80) { state.step(40f, 300f, 40f, idleBlinkEnabled = false) }
        assertEquals("", state.happyBubbleText)
        assertEquals(0f, state.happyBubbleMs, 0.01f)
        assertEquals(false, state.isHappyMood)
    }

    @Test
    fun deletingSpaceAfterVietnameseWordRecomposesForToneAndDiacritics() {
        val svc = com.pawboard.keyboard.ime.PawBoardService.Companion
        // After deleting trailing space from "â " -> editor has "â"
        assertEquals("â", svc.extractTrailingComposingWord("â"))
        assertEquals("tiếng", svc.extractTrailingComposingWord("nói tiếng"))
        assertEquals("", svc.extractTrailingComposingWord("â "))
        assertEquals("", svc.extractTrailingComposingWord("xong."))
        assertEquals("", svc.extractTrailingComposingWord(""))

        // Round-trip inside InputComposer: type "aa" -> "â", space -> "â ", delete space -> restore "â", type "s" -> "ấ"
        val composer = InputComposer(InputMode.VI_TELEX)
        composer.processTextKey("a")
        val circumflex = composer.processTextKey("a")
        assertEquals("â", circumflex.composingText)
        assertEquals("â ", composer.processSpace().commitText)
        assertEquals(false, composer.isComposing)

        val restored = composer.restoreComposingWord("â")
        assertEquals("â", restored.composingText)
        assertTrue(composer.isComposing)
        val toned = composer.processTextKey("s")
        assertEquals("ấ", toned.composingText)
        val removed = composer.processTextKey("z")
        assertEquals("â", removed.composingText)
    }
}
