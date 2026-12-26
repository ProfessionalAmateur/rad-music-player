package com.radmusicplayer

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests run from the app folder, so the project's own files are one level up. */
class ChangeLogTest {
    @Test
    fun `the README has the same change log as the app`() {
        val inReadme = File("../README.md").readText().substringAfter("\n## Change log\n").lines()
            .filter { it.startsWith("| ") }
            .drop(2) // The headings, and the line under them.
        assertEquals(changeLog.map { "| ${it.version} | ${it.changes} |" }, inReadme)
    }

    @Test
    fun `the newest entry is the version being built`() {
        val version = File("build.gradle.kts").readText()
            .substringAfter("versionName = \"").substringBefore('"')
        assertEquals(version, changeLog.first().version)
    }
}
