package com.pocketmedia.tool.ui.screens

import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import com.pocketmedia.tool.model.*
import com.pocketmedia.tool.ui.Draft
import com.pocketmedia.tool.ui.components.*
import kotlinx.coroutines.delay

// The first input is used for auditioning a batch. No playback until the play button is tapped.
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun ClipPreview(d: Draft) {
    val input = d.files.firstOrNull() ?: return
    val video = d.tool == MediaTab.VIDEO
    val start = if (video) d.video.startMs else d.audio.startMs
    val end = if (video) d.video.endMs else d.audio.endMs
    val context = LocalContext.current.applicationContext
    val owner = LocalLifecycleOwner.current
    val player = remember(input.uri, owner) { ExoPlayer.Builder(context).build() }
    var playing by remember(player) { mutableStateOf(false) }
    var resumed by remember(player) { mutableStateOf(false) }
    var unavailable by remember(player) { mutableStateOf(false) }
    var position by remember(player) { mutableLongStateOf(start) }
    var ratio by remember(player) { mutableFloatStateOf(16f / 9f) }
    DisposableEffect(player, owner) {
        val listener =
            object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    unavailable = true
                    playing = false
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_ENDED) {
                        player.pause()
                        playing = false
                        resumed = false
                    }
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.height > 0 && videoSize.width > 0)
                        ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                player.pause()
                playing = false
            }
        }
        owner.lifecycle.addObserver(observer)
        player.addListener(listener)
        player.setAudioAttributes(AudioAttributes.DEFAULT, true)
        player.setHandleAudioBecomingNoisy(true)
        player.setMediaItem(MediaItem.fromUri(input.uri))
        player.prepare()
        onDispose {
            owner.lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    var lastEnd by remember(player) { mutableLongStateOf(end) }
    LaunchedEffect(player, start, end) {
        player.pause()
        playing = false
        resumed = false
        val at = if (end != lastEnd) (end - 40).coerceAtLeast(start) else start
        lastEnd = end
        position = at
        delay(55)
        if (!playing) player.seekTo(at)
    }
    LaunchedEffect(player, playing) {
        if (playing)
            while (true) {
                delay(40)
                position = player.currentPosition.coerceAtLeast(start)
                if (position >= end || player.playbackState == Player.STATE_ENDED) {
                    player.pause()
                    playing = false
                    resumed = false
                    position = end
                    break
                }
            }
    }
    if (unavailable) {
        Small("当前格式无法预览，仍可按时间截取。")
        return
    }
    if (video)
        Box(
            Modifier.fillMaxWidth()
                .height(154.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            key(player) {
                AndroidView(
                    factory = { cv -> TextureView(cv).also { player.setVideoTextureView(it) } },
                    modifier = Modifier.aspectRatio(ratio),
                )
            }
        }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            {
                if (playing) {
                    player.pause()
                    playing = false
                    resumed = true
                } else {
                    if (!resumed || player.currentPosition !in start until end) {
                        player.seekTo(start)
                        position = start
                    }
                    player.play()
                    playing = true
                }
            },
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
            Text(
                if (playing) "暂停"
                else if (resumed) "继续播放"
                else if (d.files.size > 1) "试听首个片段" else if (video) "播放片段" else "试听片段"
            )
        }
        Spacer(Modifier.weight(1f))
        Small(
            Formatters.formatDuration(position) +
                "  /  " +
                Formatters.formatDuration(d.info?.durationMs ?: end)
        )
    }
}
