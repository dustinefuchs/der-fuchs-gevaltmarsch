package com.example.derfuchsgevaltmarsch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.example.derfuchsgevaltmarsch.ui.theme.LocalNightMode
import kotlin.math.roundToInt

/**
 * Continuous heart-rate profile graph plotted along the workout's elapsed-time axis,
 * colored with the same speed heatmap as the route map and elevation profile,
 * with a synchronized small fox scrubber icon moving along the HR curve.
 */
@Composable
fun HeartRateProfileChart(
    samples: List<RuckSample>,
    selectedSampleIndex: Int = 0,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(112.dp),
    minSpeedMpsOverride: Double? = null,
    maxSpeedMpsOverride: Double? = null,
) {
    val validHrs = remember(samples) { samples.map { it.heartRate }.filter { it > 0 } }
    if (samples.isEmpty() || validHrs.isEmpty()) return

    // Build a continuous HR series (interpolating any occasional 0-bpm dropouts so the line never drops to zero)
    val continuousHrs = remember(samples) { buildContinuousHeartRateSeries(samples) }
    val (computedMinSpeed, computedMaxSpeed) = remember(samples) {
        SpeedHeatmapPalette.computeSpeedBounds(samples)
    }
    val minSpeedMps = minSpeedMpsOverride ?: computedMinSpeed
    val maxSpeedMps = maxSpeedMpsOverride ?: computedMaxSpeed
    val smoothedSpeeds = remember(samples) {
        SpeedHeatmapPalette.smoothSpeeds(samples)
    }

    val rawMinHr = validHrs.minOrNull() ?: 60
    val rawMaxHr = validHrs.maxOrNull() ?: 180
    val minHr = (rawMinHr - 6).coerceAtLeast(40).toDouble()
    val maxHr = (rawMaxHr + 6).toDouble()
    val rangeHr = (maxHr - minHr).coerceAtLeast(10.0)

    val startTs = samples.first().timestampEpochMillis
    val endTs = samples.last().timestampEpochMillis
    val durationMs = (endTs - startTs).coerceAtLeast(1L)

    val safeSelectedIndex = selectedSampleIndex.coerceIn(0, samples.lastIndex)
    val selectedHr = continuousHrs[safeSelectedIndex].roundToInt()
    val activeSpeedColor = SpeedHeatmapPalette.speedToComposeColor(
        speedMps = smoothedSpeeds[safeSelectedIndex],
        minSpeedMps = minSpeedMps,
        maxSpeedMps = maxSpeedMps,
    )

    val isRedNv = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    val crosshairColor = if (isRedNv) Color(0xFFFF3B30) else Color(0xFFFF9800)

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "HEART RATE (BPM)",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = "Max $rawMaxHr • Min $rawMinHr",
                        fontSize = 9.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.5.dp)
                            .clip(CircleShape)
                            .background(activeSpeedColor),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "$selectedHr bpm",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 2.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val padX = 10.dp.toPx()
                    val padTop = 8.dp.toPx()
                    val padBottom = 7.dp.toPx()
                    val chartW = (size.width - padX * 2f).coerceAtLeast(1f)
                    val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)

                    // Subtle horizontal guide lines
                    val guideColor = Color.Gray.copy(alpha = 0.22f)
                    for (g in 0..2) {
                        val gy = padTop + chartH * (g / 2f)
                        drawLine(
                            color = guideColor,
                            start = Offset(padX, gy),
                            end = Offset(padX + chartW, gy),
                            strokeWidth = 1.dp.toPx(),
                        )
                    }

                    fun fractionForIndex(i: Int): Float {
                        return if (endTs > startTs) {
                            ((samples[i].timestampEpochMillis - startTs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        } else if (samples.size > 1) {
                            (i.toFloat() / samples.lastIndex.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0.5f
                        }
                    }

                    fun xForIndex(i: Int): Float = padX + fractionForIndex(i) * chartW

                    fun yForHr(hr: Double): Float {
                        val normalized = ((hr - minHr) / rangeHr).toFloat().coerceIn(0f, 1f)
                        return padTop + chartH * (1f - normalized)
                    }

                    val fillPath = Path()
                    val curvePath = Path()
                    val baselineY = padTop + chartH
                    val fractions = FloatArray(continuousHrs.size)

                    continuousHrs.forEachIndexed { i, hr ->
                        val frac = fractionForIndex(i)
                        fractions[i] = frac
                        val x = padX + frac * chartW
                        val y = yForHr(hr)

                        if (i == 0) {
                            fillPath.moveTo(x, baselineY)
                            fillPath.lineTo(x, y)
                            curvePath.moveTo(x, y)
                        } else {
                            fillPath.lineTo(x, y)
                            curvePath.lineTo(x, y)
                        }
                        if (i == continuousHrs.lastIndex) {
                            fillPath.lineTo(x, baselineY)
                            fillPath.close()
                        }
                    }

                    val fillStops = SpeedHeatmapPalette.buildChartGradientStops(
                        fractions = fractions,
                        smoothedSpeeds = smoothedSpeeds,
                        minSpeedMps = minSpeedMps,
                        maxSpeedMps = maxSpeedMps,
                        alpha = 0.24f,
                    )
                    val glowStops = SpeedHeatmapPalette.buildChartGradientStops(
                        fractions = fractions,
                        smoothedSpeeds = smoothedSpeeds,
                        minSpeedMps = minSpeedMps,
                        maxSpeedMps = maxSpeedMps,
                        alpha = 0.28f,
                    )
                    val coreStops = SpeedHeatmapPalette.buildChartGradientStops(
                        fractions = fractions,
                        smoothedSpeeds = smoothedSpeeds,
                        minSpeedMps = minSpeedMps,
                        maxSpeedMps = maxSpeedMps,
                        alpha = 1f,
                    )

                    // Seam-free horizontal speed-heatmap translucent area fill
                    if (fillStops.size >= 2) {
                        drawPath(
                            path = fillPath,
                            brush = Brush.horizontalGradient(
                                colorStops = fillStops,
                                startX = padX,
                                endX = padX + chartW,
                            ),
                        )
                    }

                    // Continuous single-path speed-heatmap glow aura + crisp core curve
                    if (coreStops.size >= 2) {
                        val glowWidth = 5.2.dp.toPx()
                        val coreWidth = 2.5.dp.toPx()
                        drawPath(
                            path = curvePath,
                            brush = Brush.horizontalGradient(
                                colorStops = glowStops,
                                startX = padX,
                                endX = padX + chartW,
                            ),
                            style = Stroke(
                                width = glowWidth,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                        drawPath(
                            path = curvePath,
                            brush = Brush.horizontalGradient(
                                colorStops = coreStops,
                                startX = padX,
                                endX = padX + chartW,
                            ),
                            style = Stroke(
                                width = coreWidth,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }

                    // Vertical crosshair + Small Fox scrubber icon at active timestamp
                    val activeX = xForIndex(safeSelectedIndex)
                    val activeY = yForHr(continuousHrs[safeSelectedIndex])

                    drawLine(
                        color = crosshairColor.copy(alpha = 0.7f),
                        start = Offset(activeX, padTop * 0.35f),
                        end = Offset(activeX, baselineY),
                        strokeWidth = 1.3.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f)),
                    )

                    drawSmallFoxIcon(
                        center = Offset(activeX, activeY),
                        radiusPx = 9.dp.toPx(),
                    )
                }
            }
        }
    }
}

internal fun buildContinuousHeartRateSeries(samples: List<RuckSample>): List<Double> {
    if (samples.isEmpty()) return emptyList()
    val validIndices = samples.indices.filter { samples[it].heartRate > 0 }
    if (validIndices.isEmpty()) return List(samples.size) { 0.0 }

    val result = DoubleArray(samples.size)
    val firstValid = validIndices.first()
    val lastValid = validIndices.last()

    for (i in 0 until firstValid) {
        result[i] = samples[firstValid].heartRate.toDouble()
    }
    for (i in (lastValid + 1) until samples.size) {
        result[i] = samples[lastValid].heartRate.toDouble()
    }

    for (v in 0 until validIndices.size) {
        val idx = validIndices[v]
        result[idx] = samples[idx].heartRate.toDouble()
        if (v + 1 < validIndices.size) {
            val nextIdx = validIndices[v + 1]
            if (nextIdx > idx + 1) {
                val startHr = samples[idx].heartRate.toDouble()
                val endHr = samples[nextIdx].heartRate.toDouble()
                val span = (nextIdx - idx).toDouble()
                for (k in (idx + 1) until nextIdx) {
                    val frac = (k - idx) / span
                    result[k] = startHr + (endHr - startHr) * frac
                }
            }
        }
    }
    return result.toList()
}
