package com.pocketmedia.tool

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.drawToBitmap
import java.io.File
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
    fun updatePrompt() {
        val vm =
            rule.runOnIdle {
                androidx.lifecycle
                    .ViewModelProvider(rule.activity)[
                        com.pocketmedia.tool.ui.MainViewModel::class.java]
            }
        rule.runOnIdle {
            vm.checkOnOpen { error("Disabled") }
            vm.setLaunchUpdates(true)
            vm.checkOnOpen { "v2.2.0" }
        }
        rule.onNodeWithText("下载 APK").assertIsDisplayed()
        rule.onNodeWithText("稍后").performClick()
        rule.runOnIdle { org.junit.Assert.assertTrue(vm.presentRelease("v2.2.0", false)) }
        rule.onNodeWithText("跳过此版").performClick()
        rule.runOnIdle {
            org.junit.Assert.assertFalse(vm.presentRelease("v2.2.0", false))
            org.junit.Assert.assertTrue(vm.presentRelease("v2.2.0", true))
            vm.dismissRelease()
            org.junit.Assert.assertTrue(vm.presentRelease("v2.2.1", false))
        }
        rule.onNodeWithText("正式版 v2.2.1 已发布").assertIsDisplayed()
    }

    @Test
    fun mainFlow() {
        rule.onNodeWithText("选择文件").assertIsDisplayed()
        shot("home")
        rule.onNodeWithText("图片处理").performClick()
        rule.onNodeWithText("限制文件大小").performClick()
        rule.onAllNodesWithText("2 MB")[0].assertExists()
        shot("image")
        rule.onNodeWithContentDescription("返回首页").performClick()
        rule.onNodeWithText("视频处理").performClick()
        rule.onNodeWithText("提取音频").performClick()
        rule.onNodeWithText("分辨率上限").assertDoesNotExist()
        rule.onNodeWithText("分段").performClick()
        rule.onNodeWithText("无损分段").assertExists()
        shot("video")
        rule.onNodeWithContentDescription("返回首页").performClick()
        rule.onNodeWithText("记录").performClick()
        rule.onNodeWithText("暂无记录").assertExists()
        rule.onNodeWithText("设置").performClick()
        rule.onNodeWithText("每天检查并通知").assertExists()
        shot("settings")
    }

    @Test
    @Config(qualifiers = "zh-rCN-w320dp-h640dp-night-xhdpi")
    fun smallScreen() {
        rule.onNodeWithText("选择文件").assertIsDisplayed()
        shot("night")
        rule.onNodeWithText("音频处理").performScrollTo().performClick()
        rule.onNodeWithText("压缩").performClick()
        rule.onNodeWithText("目标大小").assertExists()
        rule.onNodeWithContentDescription("返回首页").performClick()
        rule.onNodeWithText("RAW 转换").performScrollTo().performClick()
        rule.onNodeWithText("机内照片").performClick()
        rule.onNodeWithText("RAW 原片").performClick()
        rule.onNodeWithText("更多设置").performScrollTo().performClick()
        rule.onNodeWithText("半尺寸转换").performScrollTo().assertIsDisplayed()
    }
}
