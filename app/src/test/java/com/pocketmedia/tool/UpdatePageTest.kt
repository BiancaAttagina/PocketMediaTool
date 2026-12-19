package com.pocketmedia.tool

import com.pocketmedia.tool.engine.RELEASES
import com.pocketmedia.tool.engine.releaseFromPage
import org.junit.Assert.*
import org.junit.Test

class UpdatePageTest {
    @Test
    fun requiresExactPublicApk() {
        val target = "$RELEASES/tag/v2.4.0"
        val tag = releaseFromPage(target) { url ->
            assertEquals("$RELEASES/download/v2.4.0/PocketMediaTool-v2.4.0.apk", url)
            true
        }
        assertEquals("v2.4.0", tag)
        assertNull(releaseFromPage(target) { false })
    }

    @Test
    fun rejectsOtherRepositoriesAndNonReleaseTagsBeforeRequestingAnApk() {
        for (target in listOf(
            null,
            "https://github.com/other/PocketMediaTool/releases/tag/v2.4.0",
            "$RELEASES/tag/latest",
            "$RELEASES/tag/v2.4.0-beta",
            "$RELEASES/tag/v2.4.0/extra",
            "$RELEASES/tag/v2.4.0?download=other",
        )) {
            assertNull(releaseFromPage(target) { error("Unexpected APK request") })
        }
    }
}
