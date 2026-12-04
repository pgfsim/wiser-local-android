package dev.wiserlocal.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseNotesTest {

    @Test
    fun githubOnlyLinkGivesNoNotes() {
        assertEquals("", AppUpdater.releaseNotes("**Full Changelog**: https://github.com/o/r/commits/v0.2.0"))
    }

    @Test
    fun markdownBecomesPlainText() {
        val body = "## What's new\r\n\r\n- **Plug icons**: choose what a plug powers\r\n  - shown on the [Control](https://x/y) tab\r\n* Faster `refresh`\r\n\r\n\r\n\r\n" +
            "**Full Changelog**: https://github.com/o/r/compare/v0.2.0...v0.3.0"
        assertEquals(
            "What's new\n\n• Plug icons: choose what a plug powers\n    ◦ shown on the Control tab\n• Faster refresh",
            AppUpdater.releaseNotes(body),
        )
    }
}
