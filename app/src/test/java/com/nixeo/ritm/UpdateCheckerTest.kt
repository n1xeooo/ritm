package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    /** Сокращённый ответ GitHub `releases/latest`. */
    private fun release(
        tag: String = "v1.2.0",
        assets: String = """[{"name": "ritm-1.2.0.apk", "size": 4730035,
            "browser_download_url": "https://github.com/n1xeooo/ritm/releases/download/v1.2.0/ritm-1.2.0.apk"}]""",
        body: String = "## Что нового\\r\\n- **Сравнение** графиков\\r\\n- [Подробнее](https://example.com)",
        prerelease: Boolean = false
    ) = """
        {"tag_name": "$tag", "draft": false, "prerelease": $prerelease,
         "html_url": "https://github.com/n1xeooo/ritm/releases/tag/$tag",
         "body": "$body", "assets": $assets}
    """.trimIndent()

    @Test
    fun parsesGithubRelease() {
        val u = UpdateChecker.parseRelease(release())!!
        assertEquals("1.2.0", u.versionName)
        assertEquals("https://github.com/n1xeooo/ritm/releases/download/v1.2.0/ritm-1.2.0.apk", u.apkUrl)
        assertEquals(4730035L, u.apkSize)
        assertEquals("• Сравнение графиков\n• Подробнее", u.notes) // заголовок «Что нового» отбрасывается
    }

    @Test
    fun picksApkAmongOtherAssets() {
        val assets = """[
            {"name": "notes.txt", "size": 10, "browser_download_url": "https://x/notes.txt"},
            {"name": "Ritm.APK", "size": 5, "browser_download_url": "https://x/Ritm.APK"}]"""
        assertEquals("https://x/Ritm.APK", UpdateChecker.parseRelease(release(assets = assets))!!.apkUrl)
    }

    @Test
    fun rejectsReleasesWithoutApkOrVersion() {
        assertNull(UpdateChecker.parseRelease(release(assets = "[]")))
        assertNull(UpdateChecker.parseRelease(release(tag = "latest-build")))
        assertNull(UpdateChecker.parseRelease(release(prerelease = true)))
        assertNull(UpdateChecker.parseRelease("""{"message": "Not Found"}"""))
        assertNull(UpdateChecker.parseRelease("<html>rate limit</html>"))
    }

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(UpdateChecker.isNewer("1.10.0", "1.9.0"))
        assertTrue(UpdateChecker.isNewer("1.2", "1.1.9"))
        assertTrue(UpdateChecker.isNewer("2.0.0", "1.99.99"))
        assertFalse(UpdateChecker.isNewer("1.2.0", "1.2"))
        assertFalse(UpdateChecker.isNewer("1.1.0", "1.2.0"))
        assertFalse(UpdateChecker.isNewer("abc", "1.0"))
        assertTrue(UpdateChecker.isNewer("1.3.2a", "1.3.2"))
        assertTrue(UpdateChecker.isNewer("1.3.3", "1.3.2a"))
        assertFalse(UpdateChecker.isNewer("1.3.2.1", "1.3.2a"))
        assertTrue(UpdateChecker.isNewer("1.3.2.1", "1.3.2"))
    }

    @Test
    fun offersOnlyNewerAndNotDismissedVersions() {
        val u = UpdateChecker.parseRelease(release())
        assertEquals(u, UpdateChecker.relevant(u, installed = "1.1.0", dismissed = null))
        assertNull(UpdateChecker.relevant(u, installed = "1.2.0", dismissed = null)) // уже стоит
        assertNull(UpdateChecker.relevant(u, installed = "1.1.0", dismissed = "1.2.0")) // «Позже»
        assertEquals(u, UpdateChecker.relevant(u, installed = "1.1.0", dismissed = "1.1.5")) // отложили более старую
        assertNull(UpdateChecker.relevant(null, installed = "1.1.0", dismissed = null))
    }

    @Test
    fun foregroundCheckAtMostEveryFifteenMinutes() {
        val m = 60_000L
        assertTrue(UpdateChecker.isDue(lastCheckMs = 0, nowMs = 100 * m))
        assertFalse(UpdateChecker.isDue(lastCheckMs = 100 * m, nowMs = 114 * m))
        assertTrue(UpdateChecker.isDue(lastCheckMs = 100 * m, nowMs = 115 * m))
    }

    @Test
    fun readsVersionFromLatestReleaseRedirect() {
        assertEquals("1.3.4.4", UpdateChecker.versionFromLocation("https://github.com/n1xeooo/ritm/releases/tag/v1.3.4.4"))
        assertNull(UpdateChecker.versionFromLocation("https://github.com/n1xeooo/ritm/releases")) // релизов нет
        assertNull(UpdateChecker.versionFromLocation("https://github.com/n1xeooo/ritm/releases/tag/nightly"))
        assertNull(UpdateChecker.versionFromLocation(null))
    }
}
