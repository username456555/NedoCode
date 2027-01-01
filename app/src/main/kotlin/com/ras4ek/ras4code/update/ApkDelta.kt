package com.ras4ek.ras4code.update

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile

/** Applies classic BSDIFF40 patches (as produced by the bsdiff tool) to an APK. */
object ApkDelta {
    private const val MAGIC = "BSDIFF40"

    fun apply(oldApk: File, patch: File, outApk: File, onProgress: (Float) -> Unit = {}) {
        RandomAccessFile(patch, "r").use { patchRaf ->
            if (patchRaf.length() < 32) error("Patch is too small")
            val magic = ByteArray(8)
            patchRaf.readFully(magic)
            if (String(magic, Charsets.US_ASCII) != MAGIC) error("Bad patch header")
            val ctrlLen = readOffset(patchRaf)
            val diffLen = readOffset(patchRaf)
            val newSize = readOffset(patchRaf)
            val patchLen = patchRaf.length()
            if (ctrlLen < 0 || diffLen < 0 || newSize <= 0) error("Bad patch sizes")
            if (newSize > 400L * 1024 * 1024) error("Patch target is too big")
            if (ctrlLen > 64L * 1024 * 1024 || diffLen > 300L * 1024 * 1024) error("Patch is too big")
            if (32 + ctrlLen + diffLen > patchLen) error("Patch is truncated")
            val extraLen = patchLen - 32 - ctrlLen - diffLen
            if (extraLen > 300L * 1024 * 1024) error("Patch is too big")
            val ctrlBytes = ByteArray(ctrlLen.toInt())
            patchRaf.readFully(ctrlBytes)
            val diffBytes = ByteArray(diffLen.toInt())
            patchRaf.readFully(diffBytes)
            val extraBytes = ByteArray(extraLen.toInt())
            patchRaf.readFully(extraBytes)

            RandomAccessFile(oldApk, "r").use { oldRaf ->
                val oldLen = oldRaf.length()
                outApk.parentFile?.mkdirs()
                BZip2CompressorInputStream(ByteArrayInputStream(ctrlBytes), false).use { ctrlIn ->
                    BZip2CompressorInputStream(ByteArrayInputStream(diffBytes), false).use { diffIn ->
                        BZip2CompressorInputStream(ByteArrayInputStream(extraBytes), false).use { extraIn ->
                            FileOutputStream(outApk).use { fos ->
                                BufferedOutputStream(fos, 128 * 1024).use { out ->
                                    val ctrlBuf = ByteArray(24)
                                    val diffBuf = ByteArray(64 * 1024)
                                    val oldBuf = ByteArray(64 * 1024)
                                    val outBuf = ByteArray(64 * 1024)
                                    val extraBuf = ByteArray(64 * 1024)
                                    var oldPos = 0L
                                    var newPos = 0L
                                    var lastReport = 0L
                                    while (newPos < newSize) {
                                        readExact(ctrlIn, ctrlBuf, 0, 24)
                                        val x = decodeOffset(ctrlBuf, 0)
                                        val y = decodeOffset(ctrlBuf, 8)
                                        val z = decodeOffset(ctrlBuf, 16)
                                        if (x < 0 || y < 0) error("Bad patch control block")
                                        var remaining = x
                                        while (remaining > 0) {
                                            val n = minOf(remaining, diffBuf.size.toLong()).toInt()
                                            readExact(diffIn, diffBuf, 0, n)
                                            val blockStart = oldPos
                                            val validFrom = maxOf(blockStart, 0L)
                                            val validTo = minOf(blockStart + n, oldLen)
                                            if (validTo > validFrom) {
                                                oldRaf.seek(validFrom)
                                                readExact(oldRaf, oldBuf, (validFrom - blockStart).toInt(), (validTo - validFrom).toInt())
                                            }
                                            for (i in 0 until n) {
                                                val pos = blockStart + i
                                                val oldByte = if (pos >= 0 && pos < oldLen) oldBuf[i].toInt() and 0xFF else 0
                                                outBuf[i] = (((diffBuf[i].toInt() and 0xFF) + oldByte) and 0xFF).toByte()
                                            }
                                            out.write(outBuf, 0, n)
                                            oldPos += n
                                            newPos += n
                                            remaining -= n
                                        }
                                        remaining = y
                                        while (remaining > 0) {
                                            val n = minOf(remaining, extraBuf.size.toLong()).toInt()
                                            readExact(extraIn, extraBuf, 0, n)
                                            out.write(extraBuf, 0, n)
                                            newPos += n
                                            remaining -= n
                                        }
                                        oldPos += z
                                        if (newPos - lastReport >= 2L * 1024 * 1024 || newPos >= newSize) {
                                            lastReport = newPos
                                            onProgress((newPos.toDouble() / newSize.toDouble()).toFloat().coerceIn(0f, 1f))
                                        }
                                    }
                                    out.flush()
                                    if (newPos != newSize) error("Patch size mismatch")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun readOffset(raf: RandomAccessFile): Long {
        val buf = ByteArray(8)
        raf.readFully(buf)
        return decodeOffset(buf, 0)
    }

    private fun decodeOffset(buf: ByteArray, at: Int): Long {
        var value = (buf[at + 7].toInt() and 0x7F).toLong()
        for (i in 6 downTo 0) value = value * 256 + (buf[at + i].toInt() and 0xFF)
        return if (buf[at + 7].toInt() and 0x80 != 0) -value else value
    }

    private fun readExact(input: InputStream, buf: ByteArray, off: Int, len: Int) {
        var pos = off
        var left = len
        while (left > 0) {
            val n = input.read(buf, pos, left)
            if (n < 0) error("Unexpected end of patch data")
            pos += n
            left -= n
        }
    }

    private fun readExact(input: RandomAccessFile, buf: ByteArray, off: Int, len: Int) {
        var pos = off
        var left = len
        while (left > 0) {
            val n = input.read(buf, pos, left)
            if (n < 0) error("Unexpected end of old APK")
            pos += n
            left -= n
        }
    }
}
