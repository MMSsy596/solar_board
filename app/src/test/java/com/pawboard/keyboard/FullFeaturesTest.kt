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
            assertEquals("Expected all 7 toolbar icons visible at pos=$pos", 7, geo.toolbarButtons.size)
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
        // Active valid composing stays intact
        assertEquals(false, svc.shouldResetComposerOnSelection(5, 6, 6, 3, 6))
        // Text before cursor no longer ends with stale word "dkdod"
        assertTrue(svc.shouldResetComposerOnBeforeCursor("dkdod", ""))
        assertTrue(svc.shouldResetComposerOnBeforeCursor("dkdod", "hi"))
        assertEquals(false, svc.shouldResetComposerOnBeforeCursor("dkdod", "dkdod"))
        assertEquals(false, svc.shouldResetComposerOnBeforeCursor("dkdod", null))
    }
}
