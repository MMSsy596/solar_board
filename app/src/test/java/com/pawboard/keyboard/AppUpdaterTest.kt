package com.pawboard.keyboard

import com.pawboard.keyboard.update.UpdateCheckResult
import com.pawboard.keyboard.update.UpdateManifest
import com.pawboard.keyboard.update.UpdateManifestCodec
import com.pawboard.keyboard.update.UpdatePromptPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdaterTest {
    @Test
    fun normalizesGoogleDriveShareUrlsAndRejectsHttp() {
        val share = "https://drive.google.com/file/d/1QMrEem5C72ElL4BZdgsxQkgrsN2SVHCn/view?usp=drivesdk"
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1QMrEem5C72ElL4BZdgsxQkgrsN2SVHCn&export=download&confirm=t",
            UpdateManifestCodec.normalizeHttpsDownloadUrl(share)
        )
        assertEquals(
            "https://drive.usercontent.google.com/download?id=1QMrEem5C72ElL4BZdgsxQkgrsN2SVHCn&export=download&confirm=t",
            UpdateManifestCodec.normalizeHttpsDownloadUrl("1QMrEem5C72ElL4BZdgsxQkgrsN2SVHCn")
        )
        assertEquals("https://example.com/app.apk", UpdateManifestCodec.normalizeHttpsDownloadUrl("https://example.com/app.apk"))
        assertNull(UpdateManifestCodec.normalizeHttpsDownloadUrl("http://insecure.example.com/app.apk"))
    }

    @Test
    fun parsesValidManifestAndRejectsHtmlOrBrokenJson() {
        val valid = """
            {
              "versionCode": 5,
              "versionName": "0.5.0",
              "apkUrl": "https://drive.google.com/file/d/1QMrEem5C72ElL4BZdgsxQkgrsN2SVHCn/view",
              "sha256": "ABCDEF0123",
              "sizeBytes": 6182098,
              "changelog": "Bản thử nghiệm"
            }
        """.trimIndent()
        val ok = UpdateManifestCodec.parseManifest(valid).getOrThrow()
        assertEquals(5L, ok.versionCode)
        assertEquals("0.5.0", ok.versionName)
        assertEquals("abcdef0123", ok.sha256)
        assertEquals(6182098L, ok.sizeBytes)

        assertTrue(UpdateManifestCodec.parseManifest("<html>Sign in</html>").isFailure)
        assertTrue(UpdateManifestCodec.parseManifest("{broken").isFailure)
        assertTrue(UpdateManifestCodec.parseManifest("""{"versionCode": 2}""").isFailure)
    }

    @Test
    fun verifiesSha256CaseInsensitively() {
        assertTrue(UpdateManifestCodec.isSha256Match("", "anything"))
        assertTrue(UpdateManifestCodec.isSha256Match("ABCD1234", "abcd1234"))
        assertFalse(UpdateManifestCodec.isSha256Match("abcd1234", "ffff0000"))
    }

    @Test
    fun cacheBustsOnlyRawGithubUrls() {
        val gh = "https://raw.githubusercontent.com/MMSsy596/solar_board/main/release/solarboard-update.json"
        assertEquals("$gh?t=12345", UpdateManifestCodec.cacheBustManifestUrl(gh, 12345L))
        val ghWithQuery = "$gh?raw=1"
        assertEquals("$ghWithQuery&t=99", UpdateManifestCodec.cacheBustManifestUrl(ghWithQuery, 99L))
        val drive = "https://drive.usercontent.google.com/download?id=abc&export=download&confirm=t"
        assertEquals(drive, UpdateManifestCodec.cacheBustManifestUrl(drive, 12345L))
    }

    @Test
    fun enforcesAutoCheckAndDeferCooldownPolicy() {
        val now = 1_000_000_000L
        assertTrue(UpdatePromptPolicy.shouldAutoCheck(0L, now))
        assertFalse(UpdatePromptPolicy.shouldAutoCheck(now - 60_000L, now))
        assertTrue(UpdatePromptPolicy.shouldAutoCheck(now - UpdatePromptPolicy.AUTO_CHECK_COOLDOWN_MS, now))

        // Newer version prompts immediately unless skipped recently
        assertFalse(UpdatePromptPolicy.shouldAutoPrompt(12L, 12L, -1L, 0L, now))
        assertTrue(UpdatePromptPolicy.shouldAutoPrompt(13L, 12L, -1L, 0L, now))
        // Skipped version 13 stays deferred during cooldown
        assertFalse(UpdatePromptPolicy.shouldAutoPrompt(13L, 12L, 13L, now - 60_000L, now))
        // After cooldown expires, version 13 prompts again
        assertTrue(UpdatePromptPolicy.shouldAutoPrompt(13L, 12L, 13L, now - UpdatePromptPolicy.SKIP_VERSION_COOLDOWN_MS, now))
        // Even if version 13 was just deferred, a newer version 14 prompts immediately!
        assertTrue(UpdatePromptPolicy.shouldAutoPrompt(14L, 12L, 13L, now - 10_000L, now))
    }

    @Test
    fun picksNewestVersionAcrossStaleCdnAndDriveMirrors() {
        val v20 = UpdateCheckResult.UpToDate("0.6.3", 20L)
        val v21 = UpdateCheckResult.Available(UpdateManifest(21L, "0.6.4", "https://example.com/21.apk"), 20L)
        val v22 = UpdateCheckResult.Available(UpdateManifest(22L, "0.6.5", "https://example.com/22.apk"), 20L)
        val errPrimary = UpdateCheckResult.Failed("timeout")
        val errFallback = UpdateCheckResult.Failed("offline")

        // Stale GitHub UpToDate + fresh Drive Available -> picks Drive!
        assertEquals(v21, UpdateManifestCodec.pickBestResult(listOf(v20, v21)))
        // Both Available -> picks highest versionCode!
        assertEquals(v22, UpdateManifestCodec.pickBestResult(listOf(v21, v22)))
        // Primary failed + fallback UpToDate -> returns UpToDate!
        assertEquals(v20, UpdateManifestCodec.pickBestResult(listOf(errPrimary, v20)))
        // Both failed -> preserves primary failure!
        assertEquals(errPrimary, UpdateManifestCodec.pickBestResult(listOf(errPrimary, errFallback)))
    }
}
