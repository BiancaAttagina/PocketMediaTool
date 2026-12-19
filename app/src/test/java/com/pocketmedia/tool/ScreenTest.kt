package com.pocketmedia.tool

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.drawToBitmap
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.engine.apkUrl
import com.pocketmedia.tool.engine.releaseTag
import com.pocketmedia.tool.engine.shouldOffer
import com.pocketmedia.tool.ui.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        rule.waitForIdle()
        val image = rule.runOnIdle { rule.activity.window.decorView.drawToBitmap() }
        val dir = File("build/previews").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun updateFeed() {
        fun release(tag: String, apk: String) =
            org.json
                .JSONObject()
                .put("tag_name", tag)
                .put(
                    "assets",
                    org.json
                        .JSONArray()
                        .put(org.json.JSONObject().put("name", apk).put("size", 23456)),
                )
        val stable = release("v2.0.1", "PocketMediaTool-v2.0.1.apk")
        org.junit.Assert.assertEquals("v2.0.1", com.pocketmedia.tool.engine.releaseTag(stable))
        org.junit.Assert.assertNull(
            com.pocketmedia.tool.engine.releaseTag(stable.put("prerelease", true))
        )
        org.junit.Assert.assertNull(
            com.pocketmedia.tool.engine.releaseTag(release("latest", "old.apk"))
        )
        org.junit.Assert.assertNull(
            com.pocketmedia.tool.engine.releaseTag(release("v2.0.1", "other.apk"))
        )
    }

    @Test
    fun stableReleaseIsDiscoverableFromBetaWithoutSelfUpdates() {
        val feed = org.json.JSONObject(
            """{"tag_name":"v2.3.0","draft":false,"prerelease":false,
                "assets":[{"name":"SHA256SUMS","size":120},
                {"name":"PocketMediaTool-v2.3.0.apk","size":59000000}]}"""
        )
        val tag = requireNotNull(releaseTag(feed))
        assertEquals("v2.3.0", tag)
        assertEquals(
            "https://github.com/BiancaAttagina/PocketMediaTool/releases/download/v2.3.0/PocketMediaTool-v2.3.0.apk",
            apkUrl(tag),
        )
        for (code in listOf(20100, 20200, 20300)) assertTrue(shouldOffer(tag, code, false, null))
        assertFalse(shouldOffer(tag, 20300, true, null))
        assertFalse(shouldOffer(tag, 20100, false, tag))
        assertTrue(shouldOffer("v2.3.1", 20300, true, null))
        assertNull(releaseTag(feed.put("draft", true)))
        assertNull(releaseTag(feed.put("draft", false).put("prerelease", true)))
    }

    @Test
    fun licensesAreAccessibleFromSettings() {
        rule.onNodeWithContentDescription("设置").performClick()
        rule.onNodeWithText("源代码与开源许可").performScrollTo().performClick()
        rule.onNodeWithText("本版本的源代码").assertIsDisplayed()
        rule.onNodeWithText("Project").performScrollTo().performClick()
        rule.onNodeWithText("GPL-3.0-only", substring = true).assertExists()
        rule.onNodeWithText("返回").performClick()
        rule.onNodeWithText("FFmpeg-Notices").performScrollTo().performClick()
        rule.onNodeWithText("FFmpeg n8.1.3", substring = true).assertExists()
        rule.onNodeWithText("返回").performClick()
        rule.onNodeWithText("关闭").performClick()
    }

    @Test
    fun updatePrompt() {
        val vm = rule.runOnIdle {
            androidx.lifecycle
                .ViewModelProvider(rule.activity)[com.pocketmedia.tool.ui.MainViewModel::class.java]
        }
        rule.runOnIdle {
            vm.checkOnOpen { error("Disabled") }
            vm.setLaunchUpdates(true)
            vm.checkOnOpen { "v2.3.0" }
        }
        rule.onNodeWithText("下载 APK").assertIsDisplayed()
        rule.onNodeWithText("稍后").performClick()
        rule.runOnIdle { org.junit.Assert.assertTrue(vm.presentRelease("v2.3.0", false)) }
        rule.onNodeWithText("跳过此版").performClick()
        rule.runOnIdle {
            org.junit.Assert.assertFalse(vm.presentRelease("v2.3.0", false))
            org.junit.Assert.assertTrue(vm.presentRelease("v2.3.0", true))
            vm.dismissRelease()
            org.junit.Assert.assertTrue(vm.presentRelease("v2.3.1", false))
        }
        rule.onNodeWithText("正式版 v2.3.1 已发布").assertIsDisplayed()
    }

    @Test
    fun mainFlow() {
        fun dock() {
            for (t in listOf("照片", "RAW", "视频", "音频")) rule.onNodeWithText(t).assertIsDisplayed()
        }
        dock()
        rule.onNodeWithText("照片").performClick()
        rule.onNodeWithText("压缩照片").assertIsDisplayed()
        rule.onNodeWithText("提取音频").assertDoesNotExist()
        shot("home")
        rule.onNodeWithText("RAW").performClick()
        dock()
        rule.onNodeWithText("调整尺寸").assertDoesNotExist()
        rule.onNodeWithText("RAW 转换").assertIsDisplayed()
        rule.onNodeWithText("提取机内照片").assertIsDisplayed()
        shot("raw")
        rule.onNodeWithText("视频").performClick()
        dock()
        rule.onNodeWithText("提取音频").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("分成多段").assertExists()
        rule.onNodeWithText("截取片段").assertExists()
        shot("video")
        rule.onNodeWithText("音频").performClick()
        dock()
        rule.onNodeWithText("提取音频").assertDoesNotExist()
        rule.onNodeWithText("压缩音频").assertIsDisplayed()
        shot("audio")
        rule.onNodeWithText("处理记录").performClick()
        rule.onNodeWithText("暂无记录").assertExists()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithText("音频").assertIsSelected()
        rule.onNodeWithContentDescription("设置").performClick()
        rule.onNodeWithText("每天检查并通知").assertExists()
        shot("settings")
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithText("音频").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-night-xhdpi")
    fun smallScreen() {
        rule.onNodeWithText("视频").performClick()
        rule.onNodeWithText("提取音频").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("照片").assertIsDisplayed()
        shot("night")
        rule.onNodeWithText("照片").performClick()
        rule.onNodeWithText("切分长图").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("RAW").performClick()
        rule.onNodeWithText("提取机内照片").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun actionDefaults() {
        val file =
            SelectedFile(
                android.net.Uri.parse("content://local/example"),
                "example.mp4",
                100000,
                "video/mp4",
            )
        val files = listOf(file)
        fun draft(op: Operation) = op.newDraft(files, MediaInfo(durationMs = 4560))
        assertTrue(draft(Operation.PHOTO_COMPRESS).image.enableTargetSize)
        assertFalse(draft(Operation.PHOTO_FORMAT).image.enableTargetSize)
        assertEquals(0, draft(Operation.PHOTO_FORMAT).image.maxLongEdge)
        assertEquals(1920, draft(Operation.PHOTO_RESIZE).image.maxLongEdge)
        assertEquals(ImageMode.SLICE_LONG, draft(Operation.PHOTO_SLICE).image.mode)
        assertEquals(RawDecodeMode.EMBEDDED_FIRST, draft(Operation.RAW_EMBEDDED).raw.decodeMode)
        assertEquals(RawDecodeMode.AUTO_DEVELOP, draft(Operation.RAW_DEVELOP).raw.decodeMode)
        assertEquals(VideoMode.TARGET_SIZE, draft(Operation.VIDEO_COMPRESS).video.mode)
        assertEquals(AudioMode.TARGET_SIZE, draft(Operation.AUDIO_COMPRESS).audio.mode)
        assertEquals(OutputKind.AUDIO, draft(Operation.VIDEO_EXTRACT).destination)
        assertEquals(OutputKind.VIDEO, draft(Operation.VIDEO_FORMAT).destination)
        assertEquals(SplitMode.RANGE, draft(Operation.VIDEO_TRIM).video.splitMode)
        assertFalse(draft(Operation.AUDIO_TRIM).audio.losslessSplit)
        assertEquals(4560L, draft(Operation.VIDEO_TRIM).video.endMs)
        assertEquals(4560L, draft(Operation.AUDIO_TRIM).audio.endMs)
        assertEquals(SplitMode.BY_DURATION, draft(Operation.VIDEO_SPLIT).video.splitMode)
        assertEquals(SplitMode.BY_DURATION, draft(Operation.AUDIO_SPLIT).audio.splitMode)
        Operation.entries.forEach { assertEquals(files, draft(it).request().files) }
    }

    @Test
    fun backKeepsInputsAndIsolatesEdits() {
        val photo =
            SelectedFile(android.net.Uri.parse("content://test/a"), "a.jpg", 9300000, "image/jpeg")
        val sound =
            photo.copy(
                displayName = "b.m4a",
                uri = android.net.Uri.parse("content://test/b"),
                mimeType = "audio/mp4",
            )
        val vm = rule.runOnIdle {
            androidx.lifecycle.ViewModelProvider(rule.activity)[MainViewModel::class.java]
        }
        rule.runOnIdle {
            val imageBytes =
                java.io
                    .ByteArrayOutputStream()
                    .apply {
                        Bitmap.createBitmap(30, 25, Bitmap.Config.ARGB_8888)
                            .compress(Bitmap.CompressFormat.PNG, 100, this)
                    }
                    .toByteArray()
            org.robolectric.Shadows.shadowOf(rule.activity.contentResolver)
                .registerInputStreamSupplier(photo.uri) { imageBytes.inputStream() }
            vm.acceptFiles(
                MediaTab.IMAGE,
                Selection(listOf(photo), MediaInfo(width = 4000, height = 3000)),
                Operation.PHOTO_COMPRESS,
            )
        }
        rule.onNodeWithText("指定大小").assertExists()
        rule.onNodeWithText("1 MB").performClick()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithText("转换格式").performClick()
        rule.onNodeWithText("PNG").performClick()
        rule.runOnIdle {
            assertEquals(photo, vm.draft.files.single())
            assertFalse(vm.draft.image.enableTargetSize)
            assertEquals(OutputImageFormat.PNG, vm.draft.image.outputFormat)
            vm.back()
            vm.acceptFiles(
                MediaTab.AUDIO,
                Selection(listOf(sound), MediaInfo(durationMs = 12000)),
                null,
            )
        }
        rule.onNodeWithText("压缩照片").assertDoesNotExist()
        rule.onNodeWithText("照片").performClick()
        rule.onNodeWithText("压缩照片").performClick()
        rule.runOnIdle {
            assertEquals(photo, vm.draft.files.single())
            assertEquals(1048576L, vm.draft.image.targetSizeBytes)
            assertEquals("压缩照片 · a.jpg", vm.draft.request().title)
            assertEquals(OutputImageFormat.JPEG, vm.draft.image.outputFormat)
            vm.back()
            vm.clearFiles()
            assertNull(vm.input)
            vm.choose(MediaTab.AUDIO)
            assertEquals(sound, vm.input?.files?.single())
        }
    }

    @Test
    fun smallerFilesStartWithSmallerTargets() {
        val file =
            SelectedFile(
                android.net.Uri.parse("content://test/clip"),
                "clip.mp4",
                1597197,
                "video/mp4",
            )
        val v = Operation.VIDEO_COMPRESS.newDraft(listOf(file), null)
        assertTrue(v.video.targetSizeBytes in 262144L until file.sizeBytes)
        assertEquals(779L * 1024, v.video.targetSizeBytes)
        assertEquals(2L * 1048576, sizeGoal(listOf(file.copy(sizeBytes = -1L)), 2L * 1048576))
        assertEquals(32L * 1024, sizeGoal(listOf(file.copy(sizeBytes = 30000)), 2097152))
        assertEquals(
            500L * 1024,
            sizeGoal(listOf(file, file.copy(sizeBytes = 1000L * 1024)), 2097152),
        )
    }
}
