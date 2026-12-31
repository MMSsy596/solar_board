package com.pawboard.keyboard

import com.pawboard.keyboard.update.UpdateManifestCodec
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
}
