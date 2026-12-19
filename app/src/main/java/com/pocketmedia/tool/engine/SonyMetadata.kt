package com.pocketmedia.tool.engine

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

// TIFF offsets relative to the ARW header. Never search image data for style names.
// Sony MakerNote 0xb020 records Creative Style/Look, not the PP slot or its parameters.
internal fun sonyStyle(file: File): String? =
    runCatching {
            val bytes =
                RandomAccessFile(file, "r").use { f ->
                    ByteArray(minOf(f.length(), 2L * 1024 * 1024).toInt()).also(f::readFully)
                }
            val buf = ByteBuffer.wrap(bytes)
            buf.order(
                when (buf.getShort(0).toInt()) {
                    0x4949 -> ByteOrder.LITTLE_ENDIAN
                    0x4d4d -> ByteOrder.BIG_ENDIAN
                    else -> return null
                }
            )
            fun u16(i: Int) = buf.getShort(i).toInt() and 65535
            fun offset(i: Int) = buf.getInt(i).also { require(it in 8 until bytes.size) }
            fun tag(base: Int, id: Int, type: Int, end: Int = bytes.size): Int {
                val count = u16(base)
                require(count <= 1024 && base + 2 + count * 12 <= end)
                val p = base + 2 + 12 * (0 until count).first { u16(base + 2 + it * 12) == id }
                require(u16(p + 2) == type)
                return p
            }
            fun ascii(p: Int, start: Int = 0, end: Int = bytes.size): String {
                val n = buf.getInt(p + 4)
                require(n in 1..64)
                val at = if (n <= 4) p + 8 else offset(p + 8)
                require(at >= start && at + n <= end)
                return String(bytes, at, n, Charsets.US_ASCII).substringBefore('\u0000').trim()
            }
            require(u16(2) == 42)
            val root = offset(4)
            require(ascii(tag(root, 0x10f, 2)).equals("SONY", true))
            val exif = tag(root, 0x8769, 4)
            require(buf.getInt(exif + 4) == 1)
            val note = tag(offset(exif + 8), 0x927c, 7)
            val start = offset(note + 8)
            val size = buf.getInt(note + 4)
            require(size in 14..bytes.size - start)
            val end = start + size
            val directory =
                if (String(bytes, start, 8, Charsets.US_ASCII) == "SONY DSC") start + 12 else start
            ascii(tag(directory, 0xb020, 2, end), start, end).takeIf {
                it.matches(Regex("[A-Za-z0-9 &_-]{1,32}"))
            }
        }
        .getOrNull()
