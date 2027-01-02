package com.pawboard.keyboard

import com.pawboard.keyboard.update.AppUpdater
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
              "sha256": "${"AB".repeat(32)}",
              "sizeBytes": 6182098,
              "changelog": "Bản thử nghiệm"
            }
        """.trimIndent()
        val ok = UpdateManifestCodec.parseManifest(valid).getOrThrow()
        assertEquals(5L, ok.versionCode)
        assertEquals("0.5.0", ok.versionName)
        assertEquals("ab".repeat(32), ok.sha256)
        assertEquals(6182098L, ok.sizeBytes)

        assertTrue(UpdateManifestCodec.parseManifest("<html>Sign in</html>").isFailure)
        assertTrue(UpdateManifestCodec.parseManifest("{broken").isFailure)
        assertTrue(UpdateManifestCodec.parseManifest("""{"versionCode": 2}""").isFailure)
    }

    @Test
    fun verifiesSha256CaseInsensitively() {
        assertFalse(UpdateManifestCodec.isSha256Match("", "anything"))
        assertTrue(UpdateManifestCodec.isSha256Match("AB".repeat(32), "ab".repeat(32)))
        assertFalse(UpdateManifestCodec.isSha256Match("ABCD1234", "abcd1234"))
        assertFalse(UpdateManifestCodec.isSha256Match("abcd1234", "ffff0000"))
    }

    @Test
    fun cacheBustsKnownHostsAndLeavesCustomSignaturesIntact() {
        val gh = "https://raw.githubusercontent.com/MMSsy596/solar_board/main/release/solarboard-update.json"
        assertEquals("$gh?t=12345", UpdateManifestCodec.cacheBustManifestUrl(gh, 12345L))
        val ghWithQuery = "$gh?raw=1"
        assertEquals("$ghWithQuery&t=99", UpdateManifestCodec.cacheBustManifestUrl(ghWithQuery, 99L))
        val drive = "https://drive.usercontent.google.com/download?id=abc&export=download&confirm=t"
        assertEquals("$drive&t=12345", UpdateManifestCodec.cacheBustManifestUrl(drive, 12345L))
        val signed = "https://other.test/file?sig=raw.githubusercontent.com"
        assertEquals(signed, UpdateManifestCodec.cacheBustManifestUrl(signed, 1L))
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

    @Test
    fun historicalDriveUrlDoesNotIdentifyARelease() {
        val url = "https://drive.usercontent.google.com/download?id=1QMrEem5C72ElL4BZdgsxQkgrsN2SVHCn&export=download&confirm=t"
        val old = UpdateManifest(22, "0.6.5", url, "ab038d91527532ed47cd2644a30b5fa74f4994f93c9f628e88668f0a215630df", 7766851)
        val fresh = UpdateManifest(25, "0.6.8", url, "c9a2ec3348001e9745dbd35aecb7bfe0b696f3a695c86e5abe2c7b5c722ca485", 14218512)
        val a = UpdateCheckResult.Available(old, 21)
        val b = UpdateCheckResult.Available(fresh, 21)
        assertEquals(b, UpdateManifestCodec.pickBestResult(listOf(a, b)))
        assertEquals(b, UpdateManifestCodec.pickBestResult(listOf(b, a)))
        assertFalse(UpdateManifestCodec.isSha256Match(old.sha256, fresh.sha256))
        assertFalse(AppUpdater.matchesRelease(fresh, 22, "0.6.5", 21))
        assertFalse(AppUpdater.matchesRelease(fresh, 25, "0.6.7", 22))
        assertFalse(AppUpdater.matchesRelease(fresh, 25, "0.6.8", 25))
        assertTrue(AppUpdater.matchesRelease(fresh, 25, "0.6.8", 22))
    }

    @Test
    fun conflictingMetadataAtSameCodeBlocksInstall() {
        val m = UpdateManifest(25, "0.6.8", "https://a.test/app", "a".repeat(64), 10)
        val first = UpdateCheckResult.Available(m, 22)
        for (other in listOf(m.copy(sha256 = "b".repeat(64)), m.copy(sizeBytes = 11), m.copy(versionName = "0.6.9"))) {
            val second = UpdateCheckResult.Available(other, 22)
            assertTrue(UpdateManifestCodec.pickBestResult(listOf(first, second)) is UpdateCheckResult.Failed)
        }
        val mirror = first.copy(manifest = m.copy(apkUrl = "https://b.test/app"))
        assertEquals(first, UpdateManifestCodec.pickBestResult(listOf(first, mirror)))
    }

    @Test
    fun rejectsMissingOrMalformedDigestAndLossyNumbers() {
        val base = """{"versionCode":25,"versionName":"0.6.8","apkUrl":"https://a.test/app"}"""
        assertTrue(UpdateManifestCodec.parseManifest(base).isFailure)
        val json = base.dropLast(1) + ""","sha256":"${"a".repeat(64)}","sizeBytes":10}"""
        assertTrue(UpdateManifestCodec.parseManifest(json).isSuccess)
        for (bad in listOf("", "a".repeat(63), "z".repeat(64))) {
            assertTrue(UpdateManifestCodec.parseManifest(json.replace("a".repeat(64), bad)).isFailure)
        }
        assertTrue(UpdateManifestCodec.parseManifest(json.replace(":25", ":25.9")).isFailure)
        assertTrue(UpdateManifestCodec.parseManifest(json.replace(":10", ":-1")).isFailure)
    }

    @Test
    fun explicitAndPrivateSourcesNeverMixWithPublicMirror() {
        val default = AppUpdater.DEFAULT_MANIFEST_URL
        assertEquals(2, AppUpdater.manifestSources(default, false).size)
        assertEquals(listOf(default), AppUpdater.manifestSources(default, true))
        val privateUrl = "https://private.test/update.json"
        assertEquals(listOf(privateUrl), AppUpdater.manifestSources(privateUrl, false))
    }
}
