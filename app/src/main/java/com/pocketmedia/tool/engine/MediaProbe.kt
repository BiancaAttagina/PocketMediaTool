package com.pocketmedia.tool.engine

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import com.arthenica.ffmpegkit.FFprobeKit
import com.pocketmedia.tool.model.MediaInfo
import com.pocketmedia.tool.model.SelectedFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

object MediaProbe {

    suspend fun probeFile(file: File): MediaInfo =
        withContext(Dispatchers.IO) {
            try {
                // The probe runs on an internal cache copy with an app-generated path.
                val session =
                    FFprobeKit.getMediaInformationFromCommand(
                        "-v error -hide_banner -protocol_whitelist file,pipe -print_format json -show_format -show_streams -i \"${file.absolutePath}\""
                    )
                val jsonStr = session.mediaInformation?.allProperties?.toString()
                if (jsonStr != null) {
                    return@withContext parseFfprobeJson(JSONObject(jsonStr), file.length())
                }
            } catch (_: Exception) {
                // Fallback below
            }
            MediaInfo(sizeBytes = file.length())
        }

    /** 对 SAF Uri 做快速信息探针（优先用 MediaMetadataRetriever，避免提前拷贝大视频到缓存）。 */
    suspend fun probeUriFast(context: Context, file: SelectedFile): MediaInfo =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, file.uri)
                val durationMs =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull() ?: 0L
                val width =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                        ?.toIntOrNull() ?: 0
                val height =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                        ?.toIntOrNull() ?: 0
                val rotation =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                        ?.toIntOrNull() ?: 0
                val bitRate =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                        ?.toLongOrNull() ?: 0L
                val sampleRate =
                    if (android.os.Build.VERSION.SDK_INT >= 31)
                        retriever
                            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                            ?.toIntOrNull() ?: 0
                    else 0
                val mime =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                        .orEmpty()

                val track = if (mime.startsWith("audio/") || file.mimeType?.startsWith("audio/") == true)
                    firstAudioTrack(context, file) else null
                val effectiveBitRate =
                    if (bitRate > 0) bitRate
                    else if (durationMs > 0 && file.sizeBytes > 0) {
                        (file.sizeBytes * 8L * 1000L) / durationMs
                    } else 0L

                MediaInfo(
                    durationMs = durationMs.takeIf { it > 0 } ?: track?.durationMs ?: 0L,
                    sizeBytes = file.sizeBytes,
                    width = width,
                    height = height,
                    videoCodec = if (mime.startsWith("video/")) mime.removePrefix("video/") else "",
                    audioCodec = if (mime.startsWith("audio/")) mime.removePrefix("audio/") else "",
                    channels = track?.channels ?: 0,
                    sampleRate = track?.sampleRate?.takeIf { it > 0 } ?: sampleRate,
                    bitRateBps = effectiveBitRate,
                    rotation = rotation,
                )
            } catch (_: Exception) {
                MediaInfo(sizeBytes = file.sizeBytes)
            } finally {
                runCatching { retriever.release() }
            }
        }

    private fun firstAudioTrack(context: Context, file: SelectedFile): MediaInfo? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, file.uri, null)
            val track = (0 until extractor.trackCount)
                .map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return null
            MediaInfo(
                channels = track.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                sampleRate = track.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                durationMs = if (track.containsKey(MediaFormat.KEY_DURATION))
                    track.getLong(MediaFormat.KEY_DURATION) / 1000 else 0,
            )
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        }
    }

    private fun parseFfprobeJson(root: JSONObject, fallbackSize: Long): MediaInfo {
        val format = root.optJSONObject("format")
        val durationSec = format?.optString("duration")?.toDoubleOrNull() ?: 0.0
        val sizeBytes = format?.optString("size")?.toLongOrNull() ?: fallbackSize
        val bitRateBps =
            format?.optString("bit_rate")?.toLongOrNull()
                ?: if (durationSec > 0 && sizeBytes > 0) (sizeBytes * 8.0 / durationSec).toLong()
                else 0L

        var width = 0
        var height = 0
        var fps = 0.0
        var videoCodec = ""
        var audioCodec = ""
        var sampleRate = 0
        var channels = 0
        var rotation = 0

        val streams = root.optJSONArray("streams")
        if (streams != null) {
            for (i in 0 until streams.length()) {
                val s = streams.optJSONObject(i) ?: continue
                when (s.optString("codec_type")) {
                    "video" -> {
                        if (videoCodec.isEmpty()) {
                            videoCodec = s.optString("codec_name")
                            width = s.optInt("width")
                            height = s.optInt("height")
                            fps =
                                parseFraction(s.optString("avg_frame_rate")).takeIf { it > 0.0 }
                                    ?: parseFraction(s.optString("r_frame_rate"))
                            rotation =
                                s.optJSONObject("tags")?.optString("rotate")?.toIntOrNull() ?: 0
                            if (rotation == 0) {
                                val sideData = s.optJSONArray("side_data_list")
                                if (sideData != null) {
                                    for (j in 0 until sideData.length()) {
                                        val sd = sideData.optJSONObject(j) ?: continue
                                        if (sd.has("rotation")) {
                                            rotation = sd.optInt("rotation")
                                            break
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "audio" -> {
                        if (audioCodec.isEmpty()) {
                            audioCodec = s.optString("codec_name")
                            sampleRate = s.optString("sample_rate").toIntOrNull() ?: 0
                            channels = s.optInt("channels")
                        }
                    }
                }
            }
        }

        return MediaInfo(
            durationMs = (durationSec * 1000.0).toLong().coerceAtLeast(0L),
            sizeBytes = sizeBytes,
            width = width,
            height = height,
            fps = fps,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            sampleRate = sampleRate,
            channels = channels,
            bitRateBps = bitRateBps,
            rotation = rotation,
        )
    }

    private fun parseFraction(value: String): Double {
        val parts = value.split("/")
        if (parts.size != 2) return value.toDoubleOrNull() ?: 0.0
        val num = parts[0].toDoubleOrNull() ?: return 0.0
        val den = parts[1].toDoubleOrNull() ?: return 0.0
        return if (den == 0.0) 0.0 else num / den
    }
}
