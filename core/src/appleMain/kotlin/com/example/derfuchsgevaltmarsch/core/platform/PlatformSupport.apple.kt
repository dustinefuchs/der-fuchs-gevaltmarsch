@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.example.derfuchsgevaltmarsch.core.platform

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.Foundation.NSRecursiveLock
import platform.zlib.MAX_MEM_LEVEL
import platform.zlib.MAX_WBITS
import platform.zlib.Z_DEFAULT_COMPRESSION
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream

actual class PlatformLock {
    private val delegate = NSRecursiveLock()
    actual fun lock() {
        delegate.lock()
    }

    actual fun unlock() {
        delegate.unlock()
    }
}

actual fun gzipCompress(data: ByteArray): ByteArray = memScoped {
    val stream = alloc<z_stream>()
    val initStatus = deflateInit2(
        strm = stream.ptr,
        level = Z_DEFAULT_COMPRESSION,
        method = Z_DEFLATED,
        windowBits = MAX_WBITS + 16, // GZIP wrapper
        memLevel = MAX_MEM_LEVEL,
        strategy = Z_DEFAULT_STRATEGY,
    )
    check(initStatus == Z_OK) { "zlib deflateInit2 failed with status $initStatus" }

    try {
        val chunkSize = 8192
        val chunk = ByteArray(chunkSize)
        val output = mutableListOf<ByteArray>()
        var totalOut = 0

        data.usePinned { pinnedIn ->
            if (data.isNotEmpty()) {
                stream.next_in = pinnedIn.addressOf(0).reinterpret()
                stream.avail_in = data.size.toUInt()
            } else {
                stream.next_in = null
                stream.avail_in = 0u
            }

            var status = Z_OK
            while (status != Z_STREAM_END) {
                chunk.usePinned { pinnedOut ->
                    stream.next_out = pinnedOut.addressOf(0).reinterpret()
                    stream.avail_out = chunkSize.toUInt()
                    status = deflate(stream.ptr, Z_FINISH)
                    check(status == Z_OK || status == Z_STREAM_END) {
                        "zlib deflate failed with status $status"
                    }
                    val produced = chunkSize - stream.avail_out.toInt()
                    if (produced > 0) {
                        output.add(chunk.copyOf(produced))
                        totalOut += produced
                    }
                }
            }
        }

        val result = ByteArray(totalOut)
        var offset = 0
        for (part in output) {
            part.copyInto(result, destinationOffset = offset)
            offset += part.size
        }
        result
    } finally {
        deflateEnd(stream.ptr)
    }
}

actual fun gzipDecompress(data: ByteArray): ByteArray = memScoped {
    if (data.isEmpty()) return@memScoped ByteArray(0)
    val stream = alloc<z_stream>()
    val initStatus = inflateInit2(
        strm = stream.ptr,
        windowBits = MAX_WBITS + 32, // Auto-detect zlib or gzip header
    )
    check(initStatus == Z_OK) { "zlib inflateInit2 failed with status $initStatus" }

    try {
        val chunkSize = 16384
        val chunk = ByteArray(chunkSize)
        val output = mutableListOf<ByteArray>()
        var totalOut = 0

        data.usePinned { pinnedIn ->
            stream.next_in = pinnedIn.addressOf(0).reinterpret()
            stream.avail_in = data.size.toUInt()

            var status = Z_OK
            while (status != Z_STREAM_END) {
                chunk.usePinned { pinnedOut ->
                    stream.next_out = pinnedOut.addressOf(0).reinterpret()
                    stream.avail_out = chunkSize.toUInt()
                    status = inflate(stream.ptr, Z_NO_FLUSH)
                    check(status == Z_OK || status == Z_STREAM_END) {
                        "zlib inflate failed with status $status"
                    }
                    val produced = chunkSize - stream.avail_out.toInt()
                    if (produced > 0) {
                        output.add(chunk.copyOf(produced))
                        totalOut += produced
                    }
                    if (status == Z_OK && produced == 0 && stream.avail_in == 0u) {
                        break
                    }
                }
            }
        }

        val result = ByteArray(totalOut)
        var offset = 0
        for (part in output) {
            part.copyInto(result, destinationOffset = offset)
            offset += part.size
        }
        result
    } finally {
        inflateEnd(stream.ptr)
    }
}
