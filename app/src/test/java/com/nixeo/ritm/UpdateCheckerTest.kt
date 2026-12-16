package com.nixeo.ritm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    private val json = """
        {"versionCode": 3, "versionName": "1.2", "apkUrl": "https://example.com/ritm-1.2.apk", "notes": "Сравнение графиков"}
    """.trimIndent()

    @Test
    fun parsesUpdateJson() {
        val u = UpdateChecker.parse(json)!!
        assertEquals(3, u.versionCode)
        assertEquals("1.2", u.versionName)
        assertEquals("https://example.com/ritm-1.2.apk", u.apkUrl)
        assertEquals("Сравнение графиков", u.notes)
    }

    @Test
    fun rejectsBrokenOrIncompleteFiles() {
        assertNull(UpdateChecker.parse("<html>Google Drive: доступ запрещён</html>"))
        assertNull(UpdateChecker.parse("""{"versionName": "1.2", "apkUrl": "https://x/a.apk"}"""))
        assertNull(UpdateChecker.parse("""{"versionCode": 3, "apkUrl": "file:///sdcard/a.apk"}"""))
        assertNull(UpdateChecker.parse("""{"versionCode": 0, "apkUrl": "https://x/a.apk"}"""))
    }

    @Test
    fun missingNameFallsBackToCode() {
        assertEquals("7", UpdateChecker.parse("""{"versionCode": 7, "apkUrl": "https://x/a.apk"}""")!!.versionName)
    }

    @Test
    fun offersOnlyNewerAndNotDismissedVersions() {
        val u = UpdateChecker.parse(json)
        assertEquals(u, UpdateChecker.relevant(u, installedCode = 2, dismissedCode = 0))
        assertNull(UpdateChecker.relevant(u, installedCode = 3, dismissedCode = 0)) // уже установлена
        assertNull(UpdateChecker.relevant(u, installedCode = 2, dismissedCode = 3)) // нажали «Позже»
        assertNull(UpdateChecker.relevant(null, installedCode = 2, dismissedCode = 0))
    }

    @Test
    fun checksAtMostEverySixHours() {
        val h = 3600_000L
        assertTrue(UpdateChecker.isDue(lastCheckMs = 0, nowMs = 10 * h))
        assertFalse(UpdateChecker.isDue(lastCheckMs = 10 * h, nowMs = 15 * h))
        assertTrue(UpdateChecker.isDue(lastCheckMs = 10 * h, nowMs = 16 * h))
    }
}
