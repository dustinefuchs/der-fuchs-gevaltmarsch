package com.example.derfuchsgevaltmarsch.tracking

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.example.derfuchsgevaltmarsch.core.calculations.DemTileKey
import com.example.derfuchsgevaltmarsch.core.calculations.DemTileLookup
import com.example.derfuchsgevaltmarsch.core.calculations.DemTileRaster
import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.calculations.TerrainDemSlopeEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Offline-resilient RAM + disk cache for open-source AWS Terrain Tiles (Mapzen Terrarium RGB DEM).
 *
 * - Lookups via [getTile] are strictly non-blocking O(1) memory reads safe for 1 Hz tracking ticks.
 * - Calling [prefetchAround] asynchronously loads the current tile + 3×3 neighborhood (~4.5 mi²)
 *   from disk cache or network on [Dispatchers.IO], with failure cooldown so offline rucks never
 *   hammer the network or drain battery.
 */
class TerrariumDemTileCache(
    context: Context,
    private val ioScope: CoroutineScope,
) : DemTileLookup {

    companion object {
        private const val TAG = "TerrariumDemTileCache"
        private const val CACHE_DIR_NAME = "dem_terrarium_tiles"
        private const val MAX_RAM_TILES = 25
        private const val MAX_DISK_BYTES = 40L * 1024L * 1024L
        private const val RETRY_COOLDOWN_MS = 20_000L
        private const val CONNECT_TIMEOUT_MS = 6_000
        private const val READ_TIMEOUT_MS = 8_000
    }

    private val cacheDir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME).apply {
        if (!exists()) mkdirs()
    }

    private val ramLock = Any()
    private val ramCache = object : LinkedHashMap<DemTileKey, DemTileRaster>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<DemTileKey, DemTileRaster>?): Boolean {
            return size > MAX_RAM_TILES
        }
    }

    private val inFlight = ConcurrentHashMap.newKeySet<DemTileKey>()
    private val failedCooldownUntilMs = ConcurrentHashMap<DemTileKey, Long>()
    @Volatile
    private var lastPrefetchCenter: DemTileKey? = null

    override fun getTile(key: DemTileKey): DemTileRaster? {
        synchronized(ramLock) {
            return ramCache[key]
        }
    }

    /**
     * Triggers an asynchronous load/prefetch of the center DEM tile and its surrounding
     * 3×3 neighborhood around `(latitude, longitude)`. Safe to call on every GPS update.
     */
    fun prefetchAround(
        latitude: Double,
        longitude: Double,
        radiusTiles: Int = 1,
    ) {
        if (!GpsLocationFilter.isValidCoordinate(latitude, longitude)) return
        val keys = TerrainDemSlopeEngine.surroundingTileKeys(
            latitude = latitude,
            longitude = longitude,
            radiusTiles = radiusTiles,
        )
        val center = keys.firstOrNull() ?: return
        val allCached = keys.all { getTile(it) != null }
        if (center == lastPrefetchCenter && allCached) return
        lastPrefetchCenter = center

        val now = System.currentTimeMillis()

        for (key in keys) {
            if (getTile(key) != null) continue
            val retryAfter = failedCooldownUntilMs[key] ?: 0L
            if (now < retryAfter) continue
            if (!inFlight.add(key)) continue

            ioScope.launch(Dispatchers.IO) {
                try {
                    loadOrFetchTile(key)
                } finally {
                    inFlight.remove(key)
                }
            }
        }
    }

    private fun loadOrFetchTile(key: DemTileKey) {
        val file = File(cacheDir, key.cacheFileName)
        if (file.isFile && file.length() > 100L) {
            val decoded = decodePngFile(file, key)
            if (decoded != null) {
                file.setLastModified(System.currentTimeMillis())
                putRam(key, decoded)
                return
            } else {
                // Corrupt cached PNG — delete and re-fetch
                file.delete()
            }
        }

        val bytes = downloadTileBytes(key)
        if (bytes == null) {
            failedCooldownUntilMs[key] = System.currentTimeMillis() + RETRY_COOLDOWN_MS
            return
        }

        val decoded = decodePngBytes(bytes, key)
        if (decoded == null) {
            failedCooldownUntilMs[key] = System.currentTimeMillis() + RETRY_COOLDOWN_MS
            return
        }

        putRam(key, decoded)
        failedCooldownUntilMs.remove(key)

        // Persist atomically to disk cache for offline reuse
        try {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val tmp = File(cacheDir, "${key.cacheFileName}.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) {
                file.writeBytes(bytes)
                tmp.delete()
            }
            pruneDiskCacheIfNeeded()
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing DEM tile cache ${key.cacheFileName}: ${e.message}")
        }
    }

    private fun downloadTileBytes(key: DemTileKey): ByteArray? {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(key.terrariumUrl)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "DerFuchsGevaltmarsch-Android/1.0")
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                Log.d(TAG, "DEM tile HTTP $code for $key")
                return null
            }
            connection.inputStream.use { it.readBytes() }
        } catch (e: Exception) {
            Log.d(TAG, "DEM tile offline/fetch failed for $key: ${e.message}")
            null
        } finally {
            connection?.disconnect()
        }
    }

    private fun decodePngFile(file: File, key: DemTileKey): DemTileRaster? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            decodeBitmap(bmp, key)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodePngBytes(bytes: ByteArray, key: DemTileKey): DemTileRaster? {
        return try {
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            decodeBitmap(bmp, key)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeBitmap(bitmap: Bitmap, key: DemTileKey): DemTileRaster? {
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return null
            val argb = IntArray(w * h)
            bitmap.getPixels(argb, 0, w, 0, 0, w, h)
            TerrainDemSlopeEngine.decodeTerrariumArgbPixels(argb, key, width = w, height = h)
        } finally {
            bitmap.recycle()
        }
    }

    private fun putRam(key: DemTileKey, raster: DemTileRaster) {
        synchronized(ramLock) {
            ramCache[key] = raster
        }
    }

    private fun pruneDiskCacheIfNeeded() {
        val files = cacheDir.listFiles()?.filter { it.isFile && it.name.endsWith(".png") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_DISK_BYTES) return
        val sortedOldest = files.sortedBy { it.lastModified() }
        for (f in sortedOldest) {
            if (total <= MAX_DISK_BYTES * 8 / 10) break
            val len = f.length()
            if (f.delete()) {
                total -= len
            }
        }
    }
}
