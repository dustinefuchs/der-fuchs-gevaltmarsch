package com.example.derfuchsgevaltmarsch.core.platform

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.concurrent.locks.ReentrantLock
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

actual class PlatformLock {
    private val delegate = ReentrantLock()
    actual fun lock() = delegate.lock()
    actual fun unlock() = delegate.unlock()
}

actual fun gzipCompress(data: ByteArray): ByteArray {
    val out = ByteArrayOutputStream()
    GZIPOutputStream(out).use { gzip ->
        gzip.write(data)
    }
    return out.toByteArray()
}

actual fun gzipDecompress(data: ByteArray): ByteArray {
    return GZIPInputStream(ByteArrayInputStream(data)).use { gzip ->
        gzip.readBytes()
    }
}
