package com.pawboard.keyboard

import com.pawboard.keyboard.config.ConfigJsonCodec
import com.pawboard.keyboard.config.ConfigParseResult
import com.pawboard.keyboard.config.ConfigValidator
import com.pawboard.keyboard.config.InputMode
import com.pawboard.keyboard.config.KeyboardConfig
import com.pawboard.keyboard.config.MascotSpecies
import com.pawboard.keyboard.config.PawPrintStyle
import com.pawboard.keyboard.config.ThemePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigCodecAndValidatorTest {
    @Test
    fun roundTripPreservesAllCustomizations() {
        val original = ThemePresets.applyPreset(KeyboardConfig(), ThemePresets.midnightKitty).copy(
            layout = KeyboardConfig().layout.copy(
                keyboardHeightDp = 310f,
                bottomPaddingDp = 42f,
                keyCornerRadiusDp = 20f,
                panelCornerRadiusDp = 24f,
                showNumberRow = true,
                showUtilityRow = false
            ),
            mascot = ThemePresets.midnightKitty.mascot.copy(
                positionRatio = 0.25f,
                scale = 1.25f,
                pawPrintStyle = PawPrintStyle.HEART
            ),
            typing = KeyboardConfig().typing.copy(
                inputMode = InputMode.JA_ROMAJI,
                soundVolume = 0.4f,
                hapticStrengthMs = 15
            )
        )
        val json = ConfigJsonCodec.encode(original)
        val decoded = ConfigJsonCodec.decode(json)
        assertTrue(decoded is ConfigParseResult.Success)
        val ok = decoded as ConfigParseResult.Success
        assertTrue(ok.warnings.isEmpty())
        assertEquals(310f, ok.config.layout.keyboardHeightDp, 0.01f)
        assertEquals(42f, ok.config.layout.bottomPaddingDp, 0.01f)
        assertEquals(20f, ok.config.layout.keyCornerRadiusDp, 0.01f)
        assertEquals(true, ok.config.layout.showNumberRow)
        assertEquals(false, ok.config.layout.showUtilityRow)
        assertEquals(0.25f, ok.config.mascot.positionRatio, 0.01f)
        assertEquals(PawPrintStyle.HEART, ok.config.mascot.pawPrintStyle)
        assertEquals(InputMode.JA_ROMAJI, ok.config.typing.inputMode)
    }

    @Test
    fun invalidJsonFailsClosed() {
        assertTrue(ConfigJsonCodec.decode("").let { it is ConfigParseResult.Failure })
        assertTrue(ConfigJsonCodec.decode("{broken").let { it is ConfigParseResult.Failure })
        assertTrue(ConfigJsonCodec.decode("[]").let { it is ConfigParseResult.Failure })
        assertTrue(ConfigJsonCodec.decode("""{"schemaVersion": 99}""").let { it is ConfigParseResult.Failure })
    }

    @Test
    fun sanitizerClampsOutOfRangeAndPreventsPathTraversal() {
        val hostile = KeyboardConfig(
            layout = KeyboardConfig().layout.copy(
                keyboardHeightDp = 9999f,
                bottomPaddingDp = -50f,
                keyCornerRadiusDp = Float.NaN,
                keyGapXDp = Float.POSITIVE_INFINITY
            ),
            mascot = KeyboardConfig().mascot.copy(
                species = MascotSpecies.CUSTOM_IMAGE,
                customImageFileName = "../../etc/passwd",
                positionRatio = 5f,
                scale = 0.01f
            )
        )
        val clean = ConfigValidator.sanitize(hostile)
        assertEquals(390f, clean.layout.keyboardHeightDp, 0.01f)
        assertEquals(0f, clean.layout.bottomPaddingDp, 0.01f)
        assertEquals(19f, clean.layout.keyCornerRadiusDp, 0.01f)
        assertEquals(6f, clean.layout.keyGapXDp, 0.01f)
        assertNull(clean.mascot.customImageFileName)
        assertEquals(MascotSpecies.CAT, clean.mascot.species)
        assertEquals(0.92f, clean.mascot.positionRatio, 0.01f)
        assertEquals(0.5f, clean.mascot.scale, 0.01f)
    }

    @Test
    fun unknownEnumsAndBadColorsEmitWarningsAndFallbackSafely() {
        val raw = """
            {
              "schemaVersion": 1,
              "colors": { "accentBg": "not-a-color" },
              "mascot": { "species": "DRAGON", "pawPrintStyle": "BUBBLE" }
            }
        """.trimIndent()
        val res = ConfigJsonCodec.decode(raw) as ConfigParseResult.Success
        assertEquals(3, res.warnings.size)
        assertEquals(MascotSpecies.CAT, res.config.mascot.species)
        assertEquals(PawPrintStyle.PAW, res.config.mascot.pawPrintStyle)
        assertNotNull(ConfigValidator.parseHexColor("#F25C78"))
        assertNull(ConfigValidator.parseHexColor("xyz"))
    }
}
