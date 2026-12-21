package com.fmyron.exifbox.platform

import android.content.ContentResolver
import android.content.res.AssetFileDescriptor
import android.net.Uri
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * 基于 [ContentResolver.openAssetFileDescriptor] 的按区间随机读取器。
 *
 * [AssetFileDescriptor] 返回的流按文件起始位置读取，需要先处理 [AssetFileDescriptor.getStartOffset]。
 * 这里统一用 [FileInputStream.getChannel] 的绝对位置读（`channel.read(buffer, position)`）：
 * 每次只申请所需长度，不把整份文件读入内存，供相册动态照片 XMP 段探测与文件尾 SEFT 标记探测复用。
 *
 * 注意：部分 Provider（管道/云盘未落盘）的 fd 不支持绝对位置读取，调用方需要按原样捕获异常并降级。
 */
internal class ContentFileRangeReader private constructor(
    private val afd: AssetFileDescriptor,
    private val stream: FileInputStream,
    private val channel: FileChannel,
    private val baseOffset: Long,
    val fileSize: Long,
) : Closeable {

    /** 读取 `[offset, offset + length)`，文件尾不足时返回实际可读字节；越界返回空数组。 */
    fun readRange(offset: Long, length: Int): ByteArray {
        if (offset < 0L || offset >= fileSize || length <= 0) return ByteArray(0)
        val toRead = minOf(length.toLong(), fileSize - offset).toInt()
        val buffer = ByteBuffer.allocate(toRead)
        var position = baseOffset + offset
        while (buffer.hasRemaining()) {
            val read = channel.read(buffer, position)
            if (read <= 0) break
            position += read
        }
        val count = buffer.position()
        return if (count == toRead) buffer.array() else buffer.array().copyOf(count)
    }

    /** 读取文件末尾最多 [maxBytes] 字节。 */
    fun readTail(maxBytes: Int): ByteArray {
        if (fileSize <= 0L || maxBytes <= 0) return ByteArray(0)
        val tailSize = minOf(fileSize, maxBytes.toLong()).toInt()
        return readRange(fileSize - tailSize, tailSize)
    }

    override fun close() {
        try {
            channel.close()
        } catch (_: Throwable) {
        }
        try {
            stream.close()
        } catch (_: Throwable) {
        }
        try {
            afd.close()
        } catch (_: Throwable) {
        }
    }

    companion object {
        fun open(resolver: ContentResolver, uri: Uri): ContentFileRangeReader? {
            val afd = resolver.openAssetFileDescriptor(uri, "r") ?: return null
            return try {
                val baseOffset = afd.startOffset.coerceAtLeast(0L)
                val stream = afd.createInputStream()
                val channel = stream.channel
                // 与相册探测原有逻辑一致：优先使用 Provider 声明的长度（即文件自身长度），
                // 缺失时回退到 channel 大小扣除起始偏移，避免把 startOffset 计入逻辑长度。
                val fileSize = when {
                    afd.declaredLength > 0L -> afd.declaredLength
                    else -> (channel.size() - baseOffset).coerceAtLeast(0L)
                }
                ContentFileRangeReader(
                    afd = afd,
                    stream = stream,
                    channel = channel,
                    baseOffset = baseOffset,
                    fileSize = fileSize,
                )
            } catch (throwable: Throwable) {
                try {
                    afd.close()
                } catch (_: Throwable) {
                }
                throw throwable
            }
        }
    }
}
