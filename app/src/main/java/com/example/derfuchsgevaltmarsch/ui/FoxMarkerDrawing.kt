package com.example.derfuchsgevaltmarsch.ui

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import java.util.Locale
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.tan

data class HeatmapTrackPoint(
    val latitude: Double,
    val longitude: Double,
    val progress: Double,
    val smoothedSpeedMps: Double,
)

data class HeatmapGradientStop(
    val progress: Double,
    val red: Int,
    val green: Int,
    val blue: Int,
)

data class ContinuousHeatmapTrack(
    val points: List<HeatmapTrackPoint>,
    val gradientStops: List<HeatmapGradientStop>,
)

/**
 * Shared thermal speed heatmap palette, continuous route smoothing/gradient builder,
 * and geometric Fox scrubber icon renderer used across the MapLibre route map,
 * Elevation Profile, and Heart Rate Profile.
 */
object SpeedHeatmapPalette {

    // 5-stop thermal heatmap: Slowest -> Cool Blue -> Cyan -> Green -> Amber -> Fastest Red-Orange
    val gradientStops: List<Color> = listOf(
        Color(0xFF2979FF),
        Color(0xFF00E5FF),
        Color(0xFF00E676),
        Color(0xFFFFD600),
        Color(0xFFFF3D00),
    )

    private val rgbStops: List<Triple<Int, Int, Int>> = listOf(
        Triple(0x29, 0x79, 0xFF),
        Triple(0x00, 0xE5, 0xFF),
        Triple(0x00, 0xE6, 0x76),
        Triple(0xFF, 0xD6, 0x00),
        Triple(0xFF, 0x3D, 0x00),
    )

    fun computeSpeedBounds(samples: List<RuckSample>): Pair<Double, Double> {
        val validSpeeds = samples.map { it.speedMetersPerSec }.filter { it > 0.1 }.sorted()
        if (validSpeeds.isEmpty()) return 0.8 to 2.2
        val minSpeed = if (validSpeeds.size >= 10) {
            validSpeeds[(validSpeeds.lastIndex * 0.05).roundToInt().coerceIn(0, validSpeeds.lastIndex)]
        } else {
            validSpeeds.first()
        }
        val maxSpeed = if (validSpeeds.size >= 10) {
            validSpeeds[(validSpeeds.lastIndex * 0.95).roundToInt().coerceIn(0, validSpeeds.lastIndex)]
        } else {
            validSpeeds.last()
        }
        return if ((maxSpeed - minSpeed) < 0.05) {
            (minSpeed - 0.25).coerceAtLeast(0.1) to (maxSpeed + 0.25)
        } else {
            minSpeed to maxSpeed
        }
    }

    fun normalizeSpeed(speedMps: Double, minSpeedMps: Double, maxSpeedMps: Double): Float {
        val span = (maxSpeedMps - minSpeedMps).coerceAtLeast(0.05)
        return ((speedMps - minSpeedMps) / span).toFloat().coerceIn(0f, 1f)
    }

    private fun interpolateRgb(fraction: Float): Triple<Int, Int, Int> {
        val clamped = fraction.coerceIn(0f, 1f)
        val scaled = clamped * (rgbStops.size - 1)
        val lowIndex = scaled.toInt().coerceIn(0, rgbStops.lastIndex)
        val highIndex = (lowIndex + 1).coerceAtMost(rgbStops.lastIndex)
        val localT = scaled - lowIndex

        val (r0, g0, b0) = rgbStops[lowIndex]
        val (r1, g1, b1) = rgbStops[highIndex]

        val r = (r0 + (r1 - r0) * localT).roundToInt().coerceIn(0, 255)
        val g = (g0 + (g1 - g0) * localT).roundToInt().coerceIn(0, 255)
        val b = (b0 + (b1 - b0) * localT).roundToInt().coerceIn(0, 255)
        return Triple(r, g, b)
    }

    fun speedToRgb(speedMps: Double, minSpeedMps: Double, maxSpeedMps: Double): Triple<Int, Int, Int> {
        return interpolateRgb(normalizeSpeed(speedMps, minSpeedMps, maxSpeedMps))
    }

    fun speedToHexColor(speedMps: Double, minSpeedMps: Double, maxSpeedMps: Double): String {
        val (r, g, b) = speedToRgb(speedMps, minSpeedMps, maxSpeedMps)
        return String.format(Locale.US, "#%02X%02X%02X", r, g, b)
    }

    fun speedToComposeColor(speedMps: Double, minSpeedMps: Double, maxSpeedMps: Double): Color {
        val (r, g, b) = speedToRgb(speedMps, minSpeedMps, maxSpeedMps)
        return Color(r, g, b)
    }

    /**
     * Applies a symmetric triangular (Bartlett) moving average to sample speeds so single-second
     * GPS speed jitter blends into smooth, natural thermal color transitions.
     */
    fun smoothSpeeds(samples: List<RuckSample>, windowRadius: Int = 4): DoubleArray {
        if (samples.isEmpty()) return DoubleArray(0)
        if (samples.size <= 2 || windowRadius <= 0) {
            return DoubleArray(samples.size) { samples[it].speedMetersPerSec.coerceAtLeast(0.0) }
        }
        val radius = windowRadius.coerceAtMost(samples.size / 2)
        val smoothed = DoubleArray(samples.size)
        for (i in samples.indices) {
            var weightedSum = 0.0
            var weightTotal = 0.0
            val start = (i - radius).coerceAtLeast(0)
            val end = (i + radius).coerceAtMost(samples.lastIndex)
            for (j in start..end) {
                val weight = (radius + 1 - kotlin.math.abs(j - i)).toDouble()
                val speed = samples[j].speedMetersPerSec.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                weightedSum += speed * weight
                weightTotal += weight
            }
            smoothed[i] = if (weightTotal > 0.0) weightedSum / weightTotal else 0.0
        }
        return smoothed
    }

    /**
     * Builds a single continuous, spatially smoothed polyline and strictly-increasing MapLibre
     * `line-progress` gradient stops so the speed heatmap renders seamlessly at every zoom level
     * (never vanishing when zoomed out and never showing choppy discrete segments when zoomed in).
     */
    fun buildContinuousHeatmapTrack(
        samples: List<RuckSample>,
        minSpeedMps: Double,
        maxSpeedMps: Double,
        minVertexSpacingMeters: Double = 1.5,
        maxGradientStops: Int = 160,
    ): ContinuousHeatmapTrack {
        if (samples.size < 2) {
            return ContinuousHeatmapTrack(emptyList(), emptyList())
        }

        val smoothedSpeeds = smoothSpeeds(samples)

        // 1. Collapse stationary / <1.5m GPS micro-jitter clusters while preserving averaged speed
        val rawLat = ArrayList<Double>(samples.size)
        val rawLon = ArrayList<Double>(samples.size)
        val rawSpeed = ArrayList<Double>(samples.size)

        rawLat.add(samples[0].latitude)
        rawLon.add(samples[0].longitude)
        rawSpeed.add(smoothedSpeeds[0])

        var clusterSpeedSum = smoothedSpeeds[0]
        var clusterCount = 1

        for (i in 1 until samples.lastIndex) {
            val s = samples[i]
            val dist = GpsLocationFilter.haversineDistanceMeters(
                rawLat.last(),
                rawLon.last(),
                s.latitude,
                s.longitude,
            )
            if (dist >= minVertexSpacingMeters) {
                rawSpeed[rawSpeed.lastIndex] = clusterSpeedSum / clusterCount
                rawLat.add(s.latitude)
                rawLon.add(s.longitude)
                rawSpeed.add(smoothedSpeeds[i])
                clusterSpeedSum = smoothedSpeeds[i]
                clusterCount = 1
            } else {
                clusterSpeedSum += smoothedSpeeds[i]
                clusterCount++
            }
        }
        rawSpeed[rawSpeed.lastIndex] = clusterSpeedSum / clusterCount

        val last = samples.last()
        val tailDist = GpsLocationFilter.haversineDistanceMeters(
            rawLat.last(),
            rawLon.last(),
            last.latitude,
            last.longitude,
        )
        if (tailDist >= 0.25 || rawLat.size == 1) {
            rawLat.add(last.latitude)
            rawLon.add(last.longitude)
            rawSpeed.add(smoothedSpeeds.last())
        } else {
            rawSpeed[rawSpeed.lastIndex] = (rawSpeed.last() + smoothedSpeeds.last()) / 2.0
        }

        // 2. Gentle 1-pass spatial smoothing on interior vertices to soften zoomed-in 1 Hz GPS wiggle
        val count = rawLat.size
        val smoothLat = DoubleArray(count)
        val smoothLon = DoubleArray(count)
        smoothLat[0] = rawLat[0]
        smoothLon[0] = rawLon[0]
        smoothLat[count - 1] = rawLat[count - 1]
        smoothLon[count - 1] = rawLon[count - 1]
        for (i in 1 until count - 1) {
            smoothLat[i] = rawLat[i - 1] * 0.15 + rawLat[i] * 0.70 + rawLat[i + 1] * 0.15
            smoothLon[i] = rawLon[i - 1] * 0.15 + rawLon[i] * 0.70 + rawLon[i + 1] * 0.15
        }

        // 3. Compute cumulative Web Mercator arc length matching MapLibre's internal line-progress
        val cumDist = DoubleArray(count)
        var prevX = mercatorX(smoothLon[0])
        var prevY = mercatorY(smoothLat[0])
        for (i in 1 until count) {
            val mx = mercatorX(smoothLon[i])
            val my = mercatorY(smoothLat[i])
            cumDist[i] = cumDist[i - 1] + hypot(mx - prevX, my - prevY)
            prevX = mx
            prevY = my
        }
        val totalArc = cumDist[count - 1]

        val points = ArrayList<HeatmapTrackPoint>(count)
        for (i in 0 until count) {
            val progress = if (totalArc > 1e-12) {
                (cumDist[i] / totalArc).coerceIn(0.0, 1.0)
            } else {
                i.toDouble() / (count - 1).coerceAtLeast(1).toDouble()
            }
            points.add(
                HeatmapTrackPoint(
                    latitude = smoothLat[i],
                    longitude = smoothLon[i],
                    progress = progress,
                    smoothedSpeedMps = rawSpeed[i],
                ),
            )
        }

        // 4. Build strictly monotonically increasing gradient stops in [0.0, 1.0]
        val stops = buildMonotonicGradientStops(
            points = points,
            minSpeedMps = minSpeedMps,
            maxSpeedMps = maxSpeedMps,
            maxStops = maxGradientStops.coerceAtLeast(2),
        )
        return ContinuousHeatmapTrack(points = points, gradientStops = stops)
    }

    data class SegmentedHeatmapChunk(
        val hexColor: String,
        val points: List<Pair<Double, Double>>,
    )

    /**
     * Builds disjoint color-bucketed polylines for multi-segment (paused) routes so MapLibre GL
     * renders smooth speed-heatmap colors on every active leg without EVER drawing a straight
     * bridge line across a pause gap.
     */
    fun buildSegmentedHeatmapChunks(
        segments: List<List<RuckSample>>,
        minSpeedMps: Double,
        maxSpeedMps: Double,
        colorBuckets: Int = 24,
    ): List<SegmentedHeatmapChunk> {
        val chunks = mutableListOf<SegmentedHeatmapChunk>()
        val buckets = colorBuckets.coerceAtLeast(4)
        for (segment in segments) {
            if (segment.size < 2) continue
            val track = buildContinuousHeatmapTrack(
                samples = segment,
                minSpeedMps = minSpeedMps,
                maxSpeedMps = maxSpeedMps,
            )
            val pts = track.points
            if (pts.size < 2) continue

            var currentHex: String? = null
            var currentCoords = mutableListOf<Pair<Double, Double>>()

            for (i in 0 until pts.lastIndex) {
                val p0 = pts[i]
                val p1 = pts[i + 1]
                val avgSpeed = (p0.smoothedSpeedMps + p1.smoothedSpeedMps) * 0.5
                val norm = normalizeSpeed(avgSpeed, minSpeedMps, maxSpeedMps)
                val quantized = (norm * (buckets - 1)).roundToInt().toFloat() / (buckets - 1).toFloat()
                val (r, g, b) = interpolateRgb(quantized)
                val hex = String.format(Locale.US, "#%02X%02X%02X", r, g, b)

                if (hex == currentHex && currentCoords.isNotEmpty()) {
                    currentCoords.add(p1.latitude to p1.longitude)
                } else {
                    if (currentHex != null && currentCoords.size >= 2) {
                        chunks.add(SegmentedHeatmapChunk(currentHex, currentCoords))
                    }
                    currentHex = hex
                    currentCoords = mutableListOf(
                        p0.latitude to p0.longitude,
                        p1.latitude to p1.longitude,
                    )
                }
            }
            if (currentHex != null && currentCoords.size >= 2) {
                chunks.add(SegmentedHeatmapChunk(currentHex, currentCoords))
            }
        }
        return chunks
    }

    /**
     * Builds strictly monotonically increasing Compose gradient stops in [0f, 1f] for seamless
     * single-path curve/fill rendering in Elevation and Heart Rate profile charts.
     */
    fun buildChartGradientStops(
        fractions: FloatArray,
        smoothedSpeeds: DoubleArray,
        minSpeedMps: Double,
        maxSpeedMps: Double,
        alpha: Float = 1f,
        maxStops: Int = 140,
    ): Array<Pair<Float, Color>> {
        if (fractions.isEmpty() || smoothedSpeeds.isEmpty()) return emptyArray()
        val n = minOf(fractions.size, smoothedSpeeds.size)
        if (n == 1) {
            val c = speedToComposeColor(smoothedSpeeds[0], minSpeedMps, maxSpeedMps).copy(alpha = alpha)
            return arrayOf(0f to c, 1f to c)
        }

        val targetCount = minOf(n, maxStops.coerceAtLeast(2))
        val stops = ArrayList<Pair<Float, Color>>(targetCount)
        var lastFrac = -1f
        for (k in 0 until targetCount) {
            val frac = if (targetCount == 1) 0f else k.toFloat() / (targetCount - 1).toFloat()
            val speed = sampleSpeedAtFraction(fractions, smoothedSpeeds, n, frac)
            val color = speedToComposeColor(speed, minSpeedMps, maxSpeedMps).copy(alpha = alpha)
            if (frac > lastFrac + 1e-5f) {
                stops.add(frac to color)
                lastFrac = frac
            }
        }
        if (stops.isEmpty()) {
            val c = speedToComposeColor(smoothedSpeeds[0], minSpeedMps, maxSpeedMps).copy(alpha = alpha)
            return arrayOf(0f to c, 1f to c)
        }
        if (stops.first().first > 0f) {
            stops[0] = 0f to stops[0].second
        }
        if (stops.last().first < 1f) {
            val cEnd = speedToComposeColor(smoothedSpeeds[n - 1], minSpeedMps, maxSpeedMps).copy(alpha = alpha)
            stops.add(1f to cEnd)
        }
        return stops.toTypedArray()
    }

    private fun buildMonotonicGradientStops(
        points: List<HeatmapTrackPoint>,
        minSpeedMps: Double,
        maxSpeedMps: Double,
        maxStops: Int,
    ): List<HeatmapGradientStop> {
        if (points.isEmpty()) return emptyList()
        if (points.size == 1) {
            val (r, g, b) = speedToRgb(points[0].smoothedSpeedMps, minSpeedMps, maxSpeedMps)
            return listOf(
                HeatmapGradientStop(0.0, r, g, b),
                HeatmapGradientStop(1.0, r, g, b),
            )
        }

        val stopCount = minOf(points.size, maxStops).coerceAtLeast(2)
        val stops = ArrayList<HeatmapGradientStop>(stopCount)
        var cursor = 0
        for (k in 0 until stopCount) {
            val targetProgress = k.toDouble() / (stopCount - 1).toDouble()
            while (cursor < points.lastIndex - 1 && points[cursor + 1].progress < targetProgress) {
                cursor++
            }
            val p0 = points[cursor]
            val p1 = points[(cursor + 1).coerceAtMost(points.lastIndex)]
            val span = p1.progress - p0.progress
            val speed = if (span > 1e-9) {
                val t = ((targetProgress - p0.progress) / span).coerceIn(0.0, 1.0)
                p0.smoothedSpeedMps + (p1.smoothedSpeedMps - p0.smoothedSpeedMps) * t
            } else {
                p0.smoothedSpeedMps
            }
            val (r, g, b) = speedToRgb(speed, minSpeedMps, maxSpeedMps)
            stops.add(HeatmapGradientStop(targetProgress, r, g, b))
        }
        return stops
    }

    private fun sampleSpeedAtFraction(
        fractions: FloatArray,
        speeds: DoubleArray,
        count: Int,
        targetFrac: Float,
    ): Double {
        if (targetFrac <= fractions[0]) return speeds[0]
        if (targetFrac >= fractions[count - 1]) return speeds[count - 1]
        var lo = 0
        var hi = count - 1
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (fractions[mid] <= targetFrac) lo = mid else hi = mid
        }
        val span = fractions[hi] - fractions[lo]
        if (span <= 1e-6f) return speeds[lo]
        val t = ((targetFrac - fractions[lo]) / span).coerceIn(0f, 1f).toDouble()
        return speeds[lo] + (speeds[hi] - speeds[lo]) * t
    }

    private fun mercatorX(lonDeg: Double): Double = (lonDeg + 180.0) / 360.0

    private fun mercatorY(latDeg: Double): Double {
        val clamped = latDeg.coerceIn(-85.05112878, 85.05112878)
        val rad = clamped * PI / 180.0
        return (1.0 - ln(tan(PI / 4.0 + rad / 2.0)) / PI) / 2.0
    }
}

/**
 * Renders a small circular badge containing the Der Fuchs geometric fox head
 * onto a [Bitmap] for MapLibre SymbolLayer markers.
 *
 * When [haloColor] is provided (e.g., green when camera-locked or red when unlocked on the live map),
 * a bright outer status halo is drawn around the fox badge.
 */
fun createFoxMarkerBitmap(
    sizePx: Int = 84,
    haloColor: Int? = null,
): Bitmap {
    val bitmap = createBitmap(sizePx, sizePx)
    val canvas = AndroidCanvas(bitmap)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val r = if (haloColor != null) sizePx * 0.31f else sizePx * 0.44f

    val fillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.FILL
    }
    val strokePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
    }

    if (haloColor != null) {
        val hr = AndroidColor.red(haloColor)
        val hg = AndroidColor.green(haloColor)
        val hb = AndroidColor.blue(haloColor)
        // Outer translucent status halo
        fillPaint.color = AndroidColor.argb(95, hr, hg, hb)
        canvas.drawCircle(cx, cy, r * 1.54f, fillPaint)
        // Inner vivid halo ring
        fillPaint.color = AndroidColor.argb(185, hr, hg, hb)
        canvas.drawCircle(cx, cy, r * 1.24f, fillPaint)
    } else {
        // Subtle outer dark halo for readability over satellite imagery
        fillPaint.color = AndroidColor.argb(110, 0, 0, 0)
        canvas.drawCircle(cx, cy + r * 0.06f, r * 1.08f, fillPaint)
    }

    // Badge background circle
    fillPaint.color = "#141F27".toColorInt()
    canvas.drawCircle(cx, cy, r, fillPaint)

    // Crisp border ring (colored accent when halo is active, white otherwise)
    strokePaint.color = haloColor ?: AndroidColor.WHITE
    strokePaint.strokeWidth = r * 0.16f
    canvas.drawCircle(cx, cy, r * 0.94f, strokePaint)

    fun px(nx: Float): Float = cx + nx * r
    fun py(ny: Float): Float = cy + ny * r

    // Left ear
    val leftEar = AndroidPath().apply {
        moveTo(px(-0.56f), py(-0.04f))
        lineTo(px(-0.62f), py(-0.68f))
        lineTo(px(-0.14f), py(-0.34f))
        close()
    }
    fillPaint.color = "#FF7E00".toColorInt()
    canvas.drawPath(leftEar, fillPaint)

    // Right ear
    val rightEar = AndroidPath().apply {
        moveTo(px(0.56f), py(-0.04f))
        lineTo(px(0.62f), py(-0.68f))
        lineTo(px(0.14f), py(-0.34f))
        close()
    }
    fillPaint.color = "#EB6B00".toColorInt()
    canvas.drawPath(rightEar, fillPaint)

    // Dark ear tips
    val leftTip = AndroidPath().apply {
        moveTo(px(-0.62f), py(-0.68f))
        lineTo(px(-0.58f), py(-0.42f))
        lineTo(px(-0.36f), py(-0.48f))
        close()
    }
    val rightTip = AndroidPath().apply {
        moveTo(px(0.62f), py(-0.68f))
        lineTo(px(0.58f), py(-0.42f))
        lineTo(px(0.36f), py(-0.48f))
        close()
    }
    fillPaint.color = "#182026".toColorInt()
    canvas.drawPath(leftTip, fillPaint)
    canvas.drawPath(rightTip, fillPaint)

    // Main orange fox head polygon
    val head = AndroidPath().apply {
        moveTo(px(-0.64f), py(0.02f))
        lineTo(px(-0.38f), py(-0.34f))
        lineTo(px(0f), py(-0.42f))
        lineTo(px(0.38f), py(-0.34f))
        lineTo(px(0.64f), py(0.02f))
        lineTo(px(0.38f), py(0.42f))
        lineTo(px(0f), py(0.66f))
        lineTo(px(-0.38f), py(0.42f))
        close()
    }
    fillPaint.color = "#FF8400".toColorInt()
    canvas.drawPath(head, fillPaint)

    // Cream cheeks
    val leftCheek = AndroidPath().apply {
        moveTo(px(-0.64f), py(0.02f))
        lineTo(px(-0.28f), py(0.14f))
        lineTo(px(0f), py(0.66f))
        lineTo(px(-0.38f), py(0.42f))
        close()
    }
    val rightCheek = AndroidPath().apply {
        moveTo(px(0.64f), py(0.02f))
        lineTo(px(0.28f), py(0.14f))
        lineTo(px(0f), py(0.66f))
        lineTo(px(0.38f), py(0.42f))
        close()
    }
    fillPaint.color = "#FFF8EE".toColorInt()
    canvas.drawPath(leftCheek, fillPaint)
    fillPaint.color = "#F4E6D3".toColorInt()
    canvas.drawPath(rightCheek, fillPaint)

    // Eyes
    fillPaint.color = "#14191F".toColorInt()
    canvas.drawCircle(px(-0.22f), py(0.04f), r * 0.09f, fillPaint)
    canvas.drawCircle(px(0.22f), py(0.04f), r * 0.09f, fillPaint)

    // Nose
    val nose = AndroidPath().apply {
        moveTo(px(-0.15f), py(0.40f))
        lineTo(px(0.15f), py(0.40f))
        lineTo(px(0f), py(0.60f))
        close()
    }
    canvas.drawPath(nose, fillPaint)

    return bitmap
}

/**
 * Draws the matching small geometric fox icon directly on a Compose [DrawScope]
 * for Elevation and Heart Rate chart scrubbing.
 */
fun DrawScope.drawSmallFoxIcon(
    center: Offset,
    radiusPx: Float,
) {
    val cx = center.x
    val cy = center.y
    val r = radiusPx

    fun px(nx: Float): Float = cx + nx * r
    fun py(ny: Float): Float = cy + ny * r

    // Subtle dark drop shadow
    drawCircle(
        color = Color.Black.copy(alpha = 0.35f),
        radius = r * 1.12f,
        center = Offset(cx, cy + r * 0.08f),
    )

    // Dark badge circle + crisp white border
    drawCircle(
        color = Color(0xFF141F27),
        radius = r,
        center = center,
    )
    drawCircle(
        color = Color.White,
        radius = r * 0.94f,
        center = center,
        style = Stroke(width = (r * 0.14f).coerceAtLeast(1.5f)),
    )

    // Left & right ears
    val leftEar = Path().apply {
        moveTo(px(-0.56f), py(-0.04f))
        lineTo(px(-0.62f), py(-0.68f))
        lineTo(px(-0.14f), py(-0.34f))
        close()
    }
    drawPath(leftEar, color = Color(0xFFFF7E00))

    val rightEar = Path().apply {
        moveTo(px(0.56f), py(-0.04f))
        lineTo(px(0.62f), py(-0.68f))
        lineTo(px(0.14f), py(-0.34f))
        close()
    }
    drawPath(rightEar, color = Color(0xFFEB6B00))

    // Ear tips
    val leftTip = Path().apply {
        moveTo(px(-0.62f), py(-0.68f))
        lineTo(px(-0.58f), py(-0.42f))
        lineTo(px(-0.36f), py(-0.48f))
        close()
    }
    val rightTip = Path().apply {
        moveTo(px(0.62f), py(-0.68f))
        lineTo(px(0.58f), py(-0.42f))
        lineTo(px(0.36f), py(-0.48f))
        close()
    }
    drawPath(leftTip, color = Color(0xFF182026))
    drawPath(rightTip, color = Color(0xFF182026))

    // Fox head
    val head = Path().apply {
        moveTo(px(-0.64f), py(0.02f))
        lineTo(px(-0.38f), py(-0.34f))
        lineTo(px(0f), py(-0.42f))
        lineTo(px(0.38f), py(-0.34f))
        lineTo(px(0.64f), py(0.02f))
        lineTo(px(0.38f), py(0.42f))
        lineTo(px(0f), py(0.66f))
        lineTo(px(-0.38f), py(0.42f))
        close()
    }
    drawPath(head, color = Color(0xFFFF8400))

    // Cream cheek tufts
    val leftCheek = Path().apply {
        moveTo(px(-0.64f), py(0.02f))
        lineTo(px(-0.28f), py(0.14f))
        lineTo(px(0f), py(0.66f))
        lineTo(px(-0.38f), py(0.42f))
        close()
    }
    val rightCheek = Path().apply {
        moveTo(px(0.64f), py(0.02f))
        lineTo(px(0.28f), py(0.14f))
        lineTo(px(0f), py(0.66f))
        lineTo(px(0.38f), py(0.42f))
        close()
    }
    drawPath(leftCheek, color = Color(0xFFFFF8EE))
    drawPath(rightCheek, color = Color(0xFFF4E6D3))

    // Eyes
    drawCircle(color = Color(0xFF14191F), radius = r * 0.09f, center = Offset(px(-0.22f), py(0.04f)))
    drawCircle(color = Color(0xFF14191F), radius = r * 0.09f, center = Offset(px(0.22f), py(0.04f)))

    // Nose
    val nose = Path().apply {
        moveTo(px(-0.15f), py(0.40f))
        lineTo(px(0.15f), py(0.40f))
        lineTo(px(0f), py(0.60f))
        close()
    }
    drawPath(nose, color = Color(0xFF14191F))
}
