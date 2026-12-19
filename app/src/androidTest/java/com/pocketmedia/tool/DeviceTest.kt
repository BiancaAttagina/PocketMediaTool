package com.pocketmedia.tool

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.pocketmedia.tool.engine.*
import com.pocketmedia.tool.model.*
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Synthetic media only. Run on a dedicated Android 10+ ARM64 test image. */
@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = StorageHelper.createWorkDir(context, UUID.randomUUID().toString())
    private val outputs = mutableListOf<OutputFileRecord>()
    private val images = ImageProcessor(context, { false }, { _, _ -> }) { outputs.add(it) }
    private val media = VideoAudioProcessor(context, { false }, { _, _ -> }) { outputs.add(it) }

    private fun save(file: File, mime: String, kind: OutputKind): SelectedFile {
        val record =
            StorageHelper.saveToGalleryOrMusic(context, file, "pm-test-" + file.name, mime, kind)
        outputs.add(record)
        return StorageHelper.querySelectedFile(context, record.uri)
    }

    @After
    fun clean() {
        outputs.forEach { context.contentResolver.delete(it.uri, null, null) }
        StorageHelper.cleanDir(dir)
    }

    @Test
    fun nativeAvailable() {
        assertTrue(RawNative.isLoaded)
        assertTrue(RawNative.version().contains("0.22"))
    }

    @Test
    fun nativeColorCube() {
        val image = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val original = 0xff3355cc.toInt()
        image.eraseColor(original)
        val swap =
            Cube.read(
                ("LUT_3D_SIZE 2\n" + "0 0 0\n0 0 1\n0 1 0\n0 1 1\n1 0 0\n1 0 1\n1 1 0\n1 1 1")
                    .byteInputStream()
            )
        assertTrue(RawNative.nativeGrade(image, swap.rgb, 2, 100))
        assertEquals(0xffcc5533.toInt(), image.getPixel(2, 2))
        assertTrue(RawNative.nativeGrade(image, swap.rgb, 2, 50))
        assertEquals(0xff805580.toInt(), image.getPixel(2, 2))
        assertFalse(RawNative.nativeGrade(image, swap.rgb, 3, 100))
        for (look in listOf(Look.X, Look.M, Look.VV, Look.BW)) {
            image.eraseColor(original)
            image.setPixel(1, 0, android.graphics.Color.WHITE)
            image.setPixel(2, 0, android.graphics.Color.BLACK)
            assertTrue(applyGrade(image, Grade(look), look))
            val value = image.getPixel(0, 0)
            if (look == Look.M) {
                // This curve leaves the middle range untouched. Check both ends separately.
                assertEquals(original, value)
                assertEquals(227, image.getPixel(1, 0) and 255)
                assertEquals(13, image.getPixel(2, 0) and 255)
            } else assertNotEquals(look.title, original, value)
            if (look == Look.BW) assertEquals((value shr 16) and 255, value and 255)
        }
        image.recycle()
    }

    @Test
    fun exposurePreview() {
        val image = Bitmap.createBitmap(256, 1, Bitmap.Config.ARGB_8888)
        val ramp = IntArray(256) { android.graphics.Color.rgb(it, it, it) }
        fun adjust(ev: Int): IntArray {
            image.setPixels(ramp, 0, 256, 0, 0, 256, 1)
            assertTrue(RawNative.nativeExposure(image, ev, true))
            return IntArray(256) { image.getPixel(it, 0) and 255 }
        }
        assertArrayEquals(IntArray(256) { it }, adjust(0))
        val dark = adjust(-10)
        val bright = adjust(10)
        // For an sRGB midtone of 118 a one-stop gain gives about 162.
        assertTrue(dark[118] in 84..87)
        assertTrue(bright[118] in 160..164)
        assertTrue(bright[220] in 221..254)
        for (r in listOf(dark, bright, adjust(-30), adjust(30))) {
            assertEquals(0, r.first())
            assertTrue((1..255).all { r[it] >= r[it - 1] })
        }
        image.recycle()
    }

    @Test
    fun syntheticDng() {
        // Minimal 16-bit uncompressed Bayer test chart, no camera or user metadata.
        val buf =
            java.nio.ByteBuffer.allocate(1024 + 256 * 256 * 2)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.putShort(0x4949).putShort(42).putInt(8).putShort(22)
        fun entry(tag: Int, type: Int, count: Int, value: Int) {
            buf.putShort(tag.toShort()).putShort(type.toShort()).putInt(count).putInt(value)
        }
        entry(254, 4, 1, 0)
        entry(256, 4, 1, 256)
        entry(257, 4, 1, 256)
        entry(258, 3, 1, 16)
        entry(259, 3, 1, 1)
        entry(262, 3, 1, 32803)
        entry(271, 2, 7, 400)
        entry(272, 2, 7, 420)
        entry(273, 4, 1, 1024)
        entry(277, 3, 1, 1)
        entry(278, 4, 1, 256)
        entry(279, 4, 1, 256 * 256 * 2)
        entry(284, 3, 1, 1)
        entry(33421, 3, 2, 0x00020002)
        entry(33422, 1, 4, 0x02010100)
        entry(50706, 1, 4, 0x00000401)
        entry(50707, 1, 4, 0x00000101)
        entry(50708, 2, 7, 420)
        entry(50717, 4, 1, 65535)
        entry(50721, 10, 9, 480)
        entry(50728, 5, 3, 600)
        entry(50778, 3, 1, 21)
        buf.putInt(0)
        buf.position(400)
        buf.put("Pocket".toByteArray())
        buf.position(420)
        buf.put("Test01".toByteArray())
        buf.position(480)
        repeat(9) { buf.putInt(if (it % 4 == 0) 1 else 0).putInt(1) }
        buf.position(600)
        repeat(3) { buf.putInt(1).putInt(1) }
        buf.position(1024)
        repeat(256 * 256) { buf.putShort(it.toShort()) }
        val dng = File(dir, "chart.dng")
        dng.writeBytes(buf.array())
        val error = IntArray(1)
        val bmp = RawNative.nativeDecodeToBitmap(dng.absolutePath, true, false, true, error)
        assertNotNull("LibRaw error ${error[0]}", bmp)
        assertEquals(256, bmp!!.width)
        fun render(ev: Int, reference: IntArray? = null, auto: Boolean = true) =
            checkNotNull(
                RawNative.nativeDecodeToBitmap(
                    dng.absolutePath,
                    auto,
                    false,
                    true,
                    error,
                    reference,
                    ev,
                )
            )
        val dim = render(-10)
        val light = render(10)
        val meterOn = render(0, intArrayOf(2048, 4096, 8192))
        val manual = render(0, null, false)
        val ignoreMeter = render(0, intArrayOf(2048, 4096, 8192), false)
        assertTrue(manual.sameAs(ignoreMeter))
        fun mean(image: Bitmap) = (10..245 step 3).map { image.getPixel(100, it) and 255 }.average()
        assertTrue(mean(dim) < mean(bmp))
        assertTrue(mean(light) > mean(bmp))
        assertTrue(mean(meterOn) < mean(bmp))
        listOf(dim, light, meterOn, manual, ignoreMeter, bmp).forEach { it.recycle() }
        val file = save(dng, "image/x-adobe-dng", OutputKind.IMAGE)
        val result = images.processRawBatch(listOf(file), RawTaskConfig(), dir)
        assertEquals(result.warnings.toString(), 1, result.outputs.size)
        assertEquals("image/jpeg", result.outputs.single().mimeType)
    }

    @Test
    fun imageRoundTrip() {
        val png = File(dir, "long.png")
        val bitmap = Bitmap.createBitmap(200, 1601, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xff468489.toInt())
        png.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        val input = save(png, "image/png", OutputKind.IMAGE)
        val split =
            images.processImageBatch(
                listOf(input),
                ImageTaskConfig(
                    mode = ImageMode.SLICE_LONG,
                    sliceMode = ImageSliceMode.BY_COUNT,
                    sliceCount = 3,
                ),
                dir,
            )
        assertEquals(split.warnings.toString(), 3, split.outputs.size)
        val heights =
            split.outputs.map { out ->
                assertEquals("image/jpeg", out.mimeType)
                context.contentResolver.openInputStream(out.uri)!!.use {
                    BitmapFactory.decodeStream(it).height
                }
            }
        assertEquals(1601, heights.sum())
        val web =
            images.processImageBatch(
                listOf(input),
                ImageTaskConfig(
                    outputFormat = OutputImageFormat.WEBP,
                    enableTargetSize = true,
                    targetSizeBytes = 65536,
                ),
                dir,
            )
        assertTrue(web.warnings.toString(), web.outputs.single().sizeBytes in 1..65536)
    }

    @Test
    fun completeLimitedAudioOrNoOutput() = runBlocking {
        val mp3 = File(dir, "meeting.mp3")
        val seed = FFmpegKit.executeWithArguments(
            arrayOf("-y", "-f", "lavfi", "-i", "sine=frequency=890:sample_rate=48000",
                "-t", "45", "-ac", "2", "-c:a", "libmp3lame", "-b:a", "160k", mp3.absolutePath)
        )
        assertTrue(ReturnCode.isSuccess(seed.returnCode))
        val source = save(mp3, "audio/mpeg", OutputKind.AUDIO)
        val info = MediaProbe.probeUriFast(context, source)
        assertEquals(2, info.channels)
        assertTrue(info.durationMs in 44900L..45200L)
        val config = AudioTaskConfig(mode = AudioMode.TARGET_SIZE, targetSizeBytes = 90000L)
        for (fmt in listOf(AudioOutputFormat.AAC, AudioOutputFormat.MP3, AudioOutputFormat.OPUS)) {
            val cap = if (fmt == AudioOutputFormat.MP3) 110000L else 90000L
            val result = media.processAudioBatch(
                listOf(source), config.copy(outputFormat = fmt, targetSizeBytes = cap), dir
            )
            assertEquals(result.warnings.toString(), 1, result.outputs.size)
            val file = result.outputs.single()
            assertTrue(file.sizeBytes in 1..cap)
            val copy = StorageHelper.copyUriToCache(context, StorageHelper.querySelectedFile(context, file.uri), dir)
            assertEquals(file.sizeBytes, copy.length())
            val out = MediaProbe.probeFile(copy)
            assertTrue("$fmt truncated: ${out.durationMs}", out.durationMs in 44900L..45300L)
        }
        val before = outputs.size
        val rejected = media.processAudioBatch(
            listOf(source), config.copy(targetSizeBytes = 32000L), dir
        )
        assertTrue(rejected.outputs.isEmpty())
        assertTrue(rejected.warnings.single().contains("上限过小"))
        assertEquals(before, outputs.size)
        assertFalse(dir.listFiles().orEmpty().any { it.name.startsWith("limited_") })
    }

    @Test
    fun outputDirectoriesAreDocumentsNotPlayers() {
        for (kind in OutputKind.entries) {
            val intent = StorageHelper.folderIntent(kind)
            assertEquals(android.content.Intent.ACTION_VIEW, intent.action)
            assertEquals(android.provider.DocumentsContract.Document.MIME_TYPE_DIR, intent.type)
            assertEquals("primary:" + StorageHelper.outputDirectory(kind),
                android.provider.DocumentsContract.getDocumentId(requireNotNull(intent.data)))
        }
    }

    @Test
    fun videoAndAudio() = runBlocking {
        val mp4 = File(dir, "test.mp4")
        val session =
            FFmpegKit.executeWithArguments(
                arrayOf(
                    "-y",
                    "-f",
                    "lavfi",
                    "-i",
                    "testsrc=size=320x240:rate=15",
                    "-f",
                    "lavfi",
                    "-i",
                    "sine=frequency=880:sample_rate=44100",
                    "-t",
                    "2",
                    "-pix_fmt",
                    "yuv420p",
                    "-c:v",
                    "libx264",
                    "-c:a",
                    "aac",
                    mp4.absolutePath,
                )
            )
        assertTrue(session.allLogsAsString.takeLast(600), ReturnCode.isSuccess(session.returnCode))
        val input = save(mp4, "video/mp4", OutputKind.VIDEO)
        val audio =
            media
                .processVideoJob(
                    input,
                    VideoTaskConfig(
                        mode = VideoMode.CONVERT,
                        outputFormat = VideoOutputFormat.EXTRACT_MP3,
                    ),
                    dir,
                )
                .outputs
                .single()
        assertTrue(audio.sizeBytes > 1000)
        val split =
            media.processAudioBatch(
                listOf(StorageHelper.querySelectedFile(context, audio.uri)),
                AudioTaskConfig(
                    mode = AudioMode.SPLIT,
                    splitMode = SplitMode.BY_COUNT,
                    segmentCount = 2,
                    losslessSplit = false,
                ),
                dir,
            )
        assertEquals(split.warnings.toString(), 2, split.outputs.size)
        val compressed =
            media.processVideoJob(input, VideoTaskConfig(targetSizeBytes = 262144), dir)
        assertTrue(compressed.outputs.single().sizeBytes in 1..262144)
    }
}
