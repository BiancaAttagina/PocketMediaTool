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

    @org.junit.After
    fun resetSettings() {
        // Robolectric can reuse the AndroidViewModel factory's Application across tests.
        rule.runOnIdle {
            val vm = androidx.lifecycle.ViewModelProvider(rule.activity)[MainViewModel::class.java]
            vm.preferences.edit().clear().commit()
        }
    }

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
    fun updateFrom23KeepsTheStableChannel() {
        val feed = org.json.JSONObject(
            """{"tag_name":"v2.4.0","draft":false,"prerelease":false,
                "assets":[{"name":"PocketMediaTool-v2.4.0-source.zip","size":400000},
                {"name":"PocketMediaTool-v2.4.0.apk","size":59000000}]}"""
        )
        val tag = requireNotNull(releaseTag(feed))
        assertTrue(shouldOffer(tag, 20300, true, null))
        assertFalse(shouldOffer(tag, 20300, true, tag))
        assertFalse(shouldOffer(tag, 20400, true, null))
        assertEquals(
            "https://github.com/BiancaAttagina/PocketMediaTool/releases/download/v2.4.0/PocketMediaTool-v2.4.0.apk",
            apkUrl(tag),
        )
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
            vm.checkOnOpen { "v2.5.0" }
        }
        rule.onNodeWithText("下载 APK").assertIsDisplayed()
        rule.onNodeWithText("稍后").performClick()
        rule.runOnIdle { org.junit.Assert.assertTrue(vm.presentRelease("v2.5.0", false)) }
        rule.onNodeWithText("跳过此版").performClick()
        rule.runOnIdle {
            org.junit.Assert.assertFalse(vm.presentRelease("v2.5.0", false))
            org.junit.Assert.assertTrue(vm.presentRelease("v2.5.0", true))
            vm.dismissRelease()
            org.junit.Assert.assertTrue(vm.presentRelease("v2.5.1", false))
        }
        rule.onNodeWithText("正式版 v2.5.1 已发布").assertIsDisplayed()
    }

    @Test
    fun mainFlow() {
        fun dock() {
            for (t in listOf("音频", "照片", "视频")) rule.onNodeWithText(t).assertIsDisplayed()
        }
        dock()
        rule.onNodeWithText("音频").assertIsSelected()
        rule.onNodeWithText("RAW").assertDoesNotExist()
        rule.onNodeWithText("RAW 原片").assertDoesNotExist()
        val tabPositions = listOf("音频", "照片", "视频").map {
            rule.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.center.x
        }
        assertTrue(tabPositions.zipWithNext().all { (a, b) -> a < b })
        rule.onNodeWithText("照片").performClick()
        rule.onNodeWithText("压缩照片").assertIsDisplayed()
        rule.onNodeWithText("提取音频").assertDoesNotExist()
        shot("home")
        val lastPhoto = rule.onNodeWithText("切分长图").fetchSemanticsNode().boundsInRoot
        val raw = rule.onNodeWithText("RAW 原片").fetchSemanticsNode().boundsInRoot
        assertTrue(lastPhoto.bottom <= raw.top)
        rule.onNodeWithText("RAW 原片").performClick()
        dock()
        rule.onNodeWithText("照片").assertIsSelected()
        rule.onNodeWithText("调整尺寸").assertDoesNotExist()
        rule.onNodeWithText("RAW 转换").assertIsDisplayed()
        rule.onNodeWithText("提取机内照片").assertIsDisplayed()
        shot("raw")
        rule.onNodeWithText("返回照片").performClick()
        rule.onNodeWithText("压缩照片").assertIsDisplayed()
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
        rule.onNodeWithText("处理历史").performClick()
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
        rule.onNodeWithText("RAW 原片").performScrollTo().performClick()
        rule.onNodeWithText("提取机内照片").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun photoAndRawKeepSeparateSelectionsAndBackPaths() {
        assertEquals(MediaTab.AUDIO, restoredTab(null))
        assertEquals(MediaTab.IMAGE, restoredTab("RAW"))
        assertEquals(MediaTab.VIDEO, restoredTab("VIDEO"))
        val photo = SelectedFile(android.net.Uri.parse("content://test/a"), "a.jpg", 9300000, "image/jpeg")
        val raw = photo.copy(uri = android.net.Uri.parse("content://test/b"), displayName = "b.ARW")
        assertEquals(MediaTab.RAW, detect(raw))
        rule.runOnIdle {
            val vm = androidx.lifecycle.ViewModelProvider(rule.activity)[MainViewModel::class.java]
            vm.acceptFiles(MediaTab.IMAGE, Selection(listOf(photo), null), Operation.PHOTO_COMPRESS)
            vm.draft.image = vm.draft.image.copy(quality = 79)
            vm.back()
            vm.acceptFiles(MediaTab.RAW, Selection(listOf(raw), null), Operation.RAW_DEVELOP)
            vm.back()
            assertEquals(MediaTab.RAW, vm.category)
            assertEquals("IMAGE", vm.preferences.getString("category", null))
            vm.back()
            assertEquals(MediaTab.IMAGE, vm.category)
            assertEquals(photo, vm.input!!.files.single())
            vm.edit(Operation.PHOTO_COMPRESS)
            assertEquals(79, vm.draft.image.quality)
            vm.back()
            vm.choose(MediaTab.RAW)
            assertEquals(raw, vm.input!!.files.single())
            vm.edit(Operation.RAW_EMBEDDED)
            assertEquals(RawDecodeMode.EMBEDDED_FIRST, vm.draft.raw.decodeMode)
            vm.back()
            vm.clearFiles()
            vm.back()
            assertEquals(photo, vm.input!!.files.single())
            vm.clearFiles()
        }
    }

    @Test
    fun savedFileCountDoesNotImplyFailureOnAutomaticDownscaling() {
        val file = OutputFileRecord(
            "clip.mp4", android.net.Uri.parse("content://test/1"), "video/mp4", 12000, OutputKind.VIDEO
        )
        val task = TaskRecord(
            "video", "压缩视频", TaskStatus.PARTIAL, outputs = listOf(file),
            warnings = listOf("已自动调整分辨率为 720p")
        )
        assertEquals("已保存 1 个文件", task.savedLabel)
        assertEquals("已保存", task.copy(status = TaskStatus.SUCCESS).savedLabel)
        assertEquals("已保存 2 个文件", task.copy(outputs = listOf(file, file.copy(name = "part.mp4"))).savedLabel)
    }

    @Test
    fun orderMatchesProcessorEvenWithIdenticalTimestamps() {
        val running = TaskRecord("a", "first", TaskStatus.RUNNING, createdAtMs = 100)
        val b = running.copy(id = "b", status = TaskStatus.QUEUED)
        val c = b.copy(id = "c")
        val done = b.copy(id = "old", status = TaskStatus.SUCCESS)
        val records = listOf(c, b, running, done)
        assertEquals(listOf("a", "b", "c"), records.executionOrder().map { it.id })
        assertEquals("前面还有 2 个任务", records.waitingLabel("c"))
        assertEquals("前面还有 1 个任务", (records - running).waitingLabel("c"))
        assertEquals("即将开始", listOf(c, done).waitingLabel("c"))
    }

    @Test
    fun progressExplainsBackgroundAndOffersReturnWithoutCancelling() {
        val vm = rule.runOnIdle {
            androidx.lifecycle.ViewModelProvider(rule.activity)[MainViewModel::class.java]
        }
        val service = com.pocketmedia.tool.engine.TaskRunnerService
        val file = SelectedFile(android.net.Uri.parse("content://test/a"), "a.wav", 12000, "audio/wav")
        val task = Operation.AUDIO_COMPRESS.newDraft(listOf(file), null).request()
        val next = Operation.AUDIO_FORMAT.newDraft(listOf(file), null).request()
        try {
            rule.runOnIdle {
                assertTrue(service.enqueue(vm.context, task))
                assertTrue(service.enqueue(vm.context, next))
                vm.result(next.id, false)
            }
            rule.onNodeWithText("前面还有 1 个任务").assertIsDisplayed()
            rule.onNodeWithText("轮到后会自动在后台处理").assertIsDisplayed()
            rule.onNodeWithText("取消排队").performClick()
            rule.onNodeWithText("保留任务").performClick()
            rule.onNodeWithText("返回首页，添加任务").performClick()
            rule.onNodeWithText("处理历史").assertIsDisplayed()
            rule.runOnIdle {
                assertEquals(2, vm.tasks.value.executionOrder().size)
                assertEquals(Page.HOME, vm.page)
            }
            rule.onNodeWithText("处理历史").performClick()
            rule.onNodeWithText("任务队列").assertIsDisplayed()
            rule.onNodeWithText(next.title).performClick()
            rule.onNodeWithText("取消排队").performClick()
            rule.onNodeWithText("确认取消").performClick()
            rule.onNodeWithText("已取消").assertIsDisplayed()
            rule.runOnIdle { assertEquals(task.id, vm.tasks.value.executionOrder().single().id) }
        } finally {
            rule.runOnIdle {
                service.cancelTask(vm.context, task.id)
                service.cancelTask(vm.context, next.id)
                service.clearFinished(vm.context)
            }
        }
    }

    @Test
    fun longRecordingSizePickerWarnsBeforeStarting() {
        val file = SelectedFile(android.net.Uri.parse("content://test/long"), "meeting.mp3", 216000000, "audio/mpeg")
        val info = MediaInfo(durationMs = 10800000L, channels = 2, sampleRate = 48000)
        val vm = rule.runOnIdle {
            androidx.lifecycle.ViewModelProvider(rule.activity)[MainViewModel::class.java]
        }
        rule.runOnIdle {
            vm.acceptFiles(MediaTab.AUDIO, Selection(listOf(file), info), Operation.AUDIO_COMPRESS)
            assertEquals(100000000L, vm.draft.audio.targetSizeBytes)
        }
        rule.onNodeWithText("20 MB").performClick()
        rule.onNodeWithText("13.8 kbps · 16 kHz · 单声道").assertIsDisplayed()
        rule.onNodeWithText("将转为单声道", substring = true).assertIsDisplayed()
        rule.onNodeWithText("导出 M4A").assertIsEnabled()
        rule.onNodeWithContentDescription("调整大小上限").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.SetProgress
        ) { it(5000000f) }
        rule.onNodeWithText("请调整大小上限").assertIsNotEnabled()
        rule.onNodeWithText("改为 18 MB").performClick()
        rule.onNodeWithText("导出 M4A").assertIsEnabled()
        for (n in listOf(20, 50, 70, 100)) {
            rule.onAllNodesWithText("$n MB").onLast().performClick()
            rule.runOnIdle { assertEquals(n * 1000000L, vm.draft.audio.targetSizeBytes) }
        }
        rule.runOnIdle {
            vm.draft.audio = vm.draft.audio.copy(targetSizeBytes = 20000000L)
            val other = file.copy(uri = android.net.Uri.parse("content://test/other"))
            vm.draft.files = listOf(file, other)
            vm.draft.audioMetadata = mapOf(other to info.copy(durationMs = 21600000L))
            assertTrue(requireNotNull(vm.draft.audioPreflight()).blocked)
        }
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
