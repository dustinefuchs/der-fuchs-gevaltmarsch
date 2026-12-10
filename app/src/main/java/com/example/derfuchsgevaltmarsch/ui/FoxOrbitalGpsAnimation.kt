package com.example.derfuchsgevaltmarsch.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import com.example.derfuchsgevaltmarsch.core.calculations.EarthGlobeProjection
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private data class OrbitalPalette(
    val starColor: Color,
    val orbitRing: Color,
    val oceanLight: Color,
    val oceanDark: Color,
    val landColor: Color,
    val landBorder: Color,
    val iceColor: Color,
    val atmosphereGlow: Color,
    val beamColor: Color,
    val satBody: Color,
    val satPanel: Color,
    val satPanelGrid: Color,
    val foxFur: Color,
    val foxDark: Color,
    val foxWhite: Color,
    val foxTrail: Color,
    val packColor: Color,
)

private fun orbitalPalette(isRedNightVision: Boolean): OrbitalPalette =
    if (isRedNightVision) {
        OrbitalPalette(
            starColor = Color(0xFFFF6E66),
            orbitRing = Color(0xFF7A1C1C),
            oceanLight = Color(0xFF330606),
            oceanDark = Color(0xFF140202),
            landColor = Color(0xFFC62828),
            landBorder = Color(0xFFFF5252),
            iceColor = Color(0xFFFF8A80),
            atmosphereGlow = Color(0xFFFF3B30),
            beamColor = Color(0xFFFF5252),
            satBody = Color(0xFFFF8A80),
            satPanel = Color(0xFF8E1414),
            satPanelGrid = Color(0xFFFF5C5C),
            foxFur = Color(0xFFFF3B30),
            foxDark = Color(0xFF2B0404),
            foxWhite = Color(0xFFFFB2AE),
            foxTrail = Color(0xFFFF3B30),
            packColor = Color(0xFF5C0D0D),
        )
    } else {
        OrbitalPalette(
            starColor = Color(0xFFE3F2FD),
            orbitRing = Color(0xFF456488),
            oceanLight = Color(0xFF1976D2),
            oceanDark = Color(0xFF0A2E57),
            landColor = Color(0xFF4CAF50),
            landBorder = Color(0xFF81C784),
            iceColor = Color(0xFFE1F5FE),
            atmosphereGlow = Color(0xFF4FC3F7),
            beamColor = Color(0xFF26C6DA),
            satBody = Color(0xFFFFCA28),
            satPanel = Color(0xFF1565C0),
            satPanelGrid = Color(0xFF81D4FA),
            foxFur = Color(0xFFFF6D00),
            foxDark = Color(0xFF261409),
            foxWhite = Color(0xFFFFF8E1),
            foxTrail = Color(0xFFFF9100),
            packColor = Color(0xFF556B2F),
        )
    }

/**
 * Live animated GPS lock visual:
 * - Recognizable Earth revolving smoothly at the center (west-to-east orthographic globe)
 * - Geosynchronous satellite orbiting with a pulsing radio downlink beam aimed at Earth
 * - Sprinting Der Fuchs fox (with mini ruck pack & animated running stride) chasing the satellite
 *   and closing the gap as GPS signal lock tightens.
 */
@Composable
fun FoxChasingSatelliteAnimation(
    modifier: Modifier = Modifier,
    lockProgress: Float = 0f,
    isRedNightVision: Boolean = false,
    centerOffsetYFraction: Float = 0f,
    orbitRadiusFraction: Float = 0.39f,
) {
    val transition = rememberInfiniteTransition(label = "fox_orbital_gps")

    // Earth revolves west-to-east smoothly through all 360 degrees
    val earthSpinDeg by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "earth_spin",
    )

    // Geosynchronous satellite orbits smoothly around Earth
    val orbitAngleDeg by transition.animateFloat(
        initialValue = -90f,
        targetValue = 270f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sat_orbit",
    )

    // Pulsing radio waves descending from satellite to Earth
    val pulseFraction by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "radio_pulse",
    )

    // Lively fox running stride cycle
    val stridePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "fox_stride",
    )

    // As GPS signal improves, the fox closes the angular gap on the satellite
    val targetLagDeg = 64f - (lockProgress.coerceIn(0f, 1f) * 32f)
    val smoothLagDeg by animateFloatAsState(
        targetValue = targetLagDeg,
        animationSpec = tween(durationMillis = 650),
        label = "fox_chase_gap",
    )

    val colors = orbitalPalette(isRedNightVision)
    val viewLatDeg = 18f
    // Decreasing centerLon moves continents left -> right (realistic eastward Earth rotation)
    val earthCenterLonDeg = -82f - earthSpinDeg

    Canvas(modifier = modifier) {
        val minDim = size.minDimension
        val cx = size.width / 2f
        val cy = size.height / 2f + minDim * centerOffsetYFraction
        val earthRadius = minDim * (orbitRadiusFraction * 0.61f)
        val orbitRadius = minDim * orbitRadiusFraction

        // Starfield
        val stars = listOf(
            Offset(0.13f, 0.17f) to 1.8f,
            Offset(0.86f, 0.15f) to 2.0f,
            Offset(0.91f, 0.45f) to 1.4f,
            Offset(0.08f, 0.52f) to 1.5f,
            Offset(0.18f, 0.83f) to 1.9f,
            Offset(0.82f, 0.81f) to 1.6f,
            Offset(0.54f, 0.09f) to 1.3f,
            Offset(0.42f, 0.91f) to 1.5f,
        )
        stars.forEach { (norm, r) ->
            drawCircle(
                color = colors.starColor.copy(alpha = 0.55f),
                radius = r * (minDim / 220f),
                center = Offset(size.width * norm.x, size.height * norm.y),
            )
        }

        // Dashed orbital track
        drawCircle(
            color = colors.orbitRing.copy(alpha = 0.65f),
            radius = orbitRadius,
            center = Offset(cx, cy),
            style = Stroke(
                width = (minDim * 0.0085f).coerceAtLeast(1.3f),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f),
            ),
        )

        // Subtle bounding surge in the fox's chase angle
        val strideSin = sin(stridePhase.toDouble()).toFloat()
        val foxAngleDeg = orbitAngleDeg - (smoothLagDeg + strideSin * 2.5f)

        // Smooth tapering speed trail directly behind the fox
        val trailTotalDeg = 54f
        val segments = 14
        val stepDeg = trailTotalDeg / segments
        for (i in 0 until segments) {
            val t = (i + 1).toFloat() / segments.toFloat()
            val segStart = foxAngleDeg - trailTotalDeg + i * stepDeg
            drawArc(
                color = colors.foxTrail.copy(alpha = (t * t) * 0.82f),
                startAngle = segStart,
                sweepAngle = stepDeg + 1.2f,
                useCenter = false,
                topLeft = Offset(cx - orbitRadius, cy - orbitRadius),
                size = Size(orbitRadius * 2f, orbitRadius * 2f),
                style = Stroke(
                    width = ((minDim * 0.006f) + t * (minDim * 0.020f)).coerceAtLeast(1.4f),
                    cap = StrokeCap.Round,
                ),
            )
        }

        // Satellite position & sub-satellite surface beacon on Earth
        val satRad = orbitAngleDeg * (PI / 180.0)
        val satCenter = Offset(
            x = cx + (orbitRadius * cos(satRad)).toFloat(),
            y = cy + (orbitRadius * sin(satRad)).toFloat(),
        )
        val surfaceAnchor = Offset(
            x = cx + (earthRadius * 0.94f * cos(satRad)).toFloat(),
            y = cy + (earthRadius * 0.94f * sin(satRad)).toFloat(),
        )

        // Revolving recognizable Earth
        drawRecognizableEarth(
            center = Offset(cx, cy),
            radius = earthRadius,
            centerLonDeg = earthCenterLonDeg,
            viewLatDeg = viewLatDeg,
            colors = colors,
        )

        // Downlink signal beam locked from satellite straight to Earth's surface
        drawLine(
            color = colors.beamColor.copy(alpha = 0.68f),
            start = satCenter,
            end = surfaceAnchor,
            strokeWidth = (minDim * 0.011f).coerceAtLeast(1.5f),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f), phase = -pulseFraction * 20f),
        )

        // Pulsing radio waves traveling from satellite toward Earth
        val beamAngleDeg = (atan2(
            (surfaceAnchor.y - satCenter.y).toDouble(),
            (surfaceAnchor.x - satCenter.x).toDouble(),
        ) * 180.0 / PI).toFloat()
        for (i in 0..1) {
            val waveT = (pulseFraction + i * 0.5f) % 1f
            val wavePos = Offset(
                x = satCenter.x + (surfaceAnchor.x - satCenter.x) * (0.18f + waveT * 0.60f),
                y = satCenter.y + (surfaceAnchor.y - satCenter.y) * (0.18f + waveT * 0.60f),
            )
            val waveRadius = (minDim * 0.024f) + waveT * (minDim * 0.030f)
            drawArc(
                color = colors.beamColor.copy(alpha = (1f - waveT) * 0.85f),
                startAngle = beamAngleDeg - 34f,
                sweepAngle = 68f,
                useCenter = false,
                topLeft = Offset(wavePos.x - waveRadius, wavePos.y - waveRadius),
                size = Size(waveRadius * 2f, waveRadius * 2f),
                style = Stroke(width = (minDim * 0.01f).coerceAtLeast(1.4f), cap = StrokeCap.Round),
            )
        }

        // Glowing ground beacon dot under the satellite
        drawCircle(
            color = colors.beamColor.copy(alpha = 0.40f),
            radius = earthRadius * 0.16f,
            center = surfaceAnchor,
        )
        drawCircle(
            color = colors.beamColor,
            radius = earthRadius * 0.075f,
            center = surfaceAnchor,
        )

        // Geosynchronous satellite oriented toward Earth
        drawGeosyncSatellite(
            center = satCenter,
            aimAngleDeg = beamAngleDeg - 90f,
            scale = minDim * (orbitRadiusFraction * 0.21f),
            colors = colors,
        )

        // Sprinting fox chasing the satellite clockwise around the orbit
        val foxRad = foxAngleDeg * (PI / 180.0)
        val foxRadialBob = strideSin * (minDim * 0.008f)
        val foxCenter = Offset(
            x = cx + ((orbitRadius + foxRadialBob) * cos(foxRad)).toFloat(),
            y = cy + ((orbitRadius + foxRadialBob) * sin(foxRad)).toFloat(),
        )
        drawChasingFox(
            center = foxCenter,
            tangentAngleDeg = foxAngleDeg + 90f,
            scale = minDim * (orbitRadiusFraction * 0.26f),
            strideSin = strideSin,
            colors = colors,
        )
    }
}

private fun DrawScope.drawProjectedContinent(
    lonLatPoly: List<Pair<Float, Float>>,
    center: Offset,
    radius: Float,
    centerLonDeg: Float,
    viewLatDeg: Float,
    fillColor: Color,
    borderColor: Color,
) {
    val projected = lonLatPoly.map { (lon, lat) ->
        EarthGlobeProjection.projectLonLat(lon, lat, centerLonDeg, viewLatDeg)
    }
    val clipped = EarthGlobeProjection.clipPolygonToFrontHemisphere(projected)
    if (clipped.size < 3) return

    val path = Path()
    for (i in clipped.indices) {
        val curr = clipped[i]
        val sx = center.x + curr.x * radius
        val sy = center.y - curr.y * radius
        if (i == 0) {
            path.moveTo(sx, sy)
        } else {
            val prev = clipped[i - 1]
            if (prev.z == 0f && curr.z == 0f) {
                val a0 = atan2(-prev.y.toDouble(), prev.x.toDouble())
                val a1 = atan2(-curr.y.toDouble(), curr.x.toDouble())
                var diff = a1 - a0
                while (diff > PI) diff -= 2 * PI
                while (diff < -PI) diff += 2 * PI
                val steps = 6
                for (s in 1..steps) {
                    val ang = a0 + diff * (s.toDouble() / steps)
                    path.lineTo(
                        center.x + (cos(ang) * radius).toFloat(),
                        center.y + (sin(ang) * radius).toFloat(),
                    )
                }
            } else {
                path.lineTo(sx, sy)
            }
        }
    }
    path.close()
    drawPath(path, color = fillColor)
    drawPath(path, color = borderColor.copy(alpha = 0.45f), style = Stroke(width = 0.9f))
}

private fun DrawScope.drawRecognizableEarth(
    center: Offset,
    radius: Float,
    centerLonDeg: Float,
    viewLatDeg: Float,
    colors: OrbitalPalette,
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                colors.atmosphereGlow.copy(alpha = 0.45f),
                colors.atmosphereGlow.copy(alpha = 0.12f),
                Color.Transparent,
            ),
            center = center,
            radius = radius * 1.36f,
        ),
        radius = radius * 1.36f,
        center = center,
    )

    val earthClip = Path().apply {
        addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
    }

    clipPath(earthClip) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(colors.oceanLight, colors.oceanDark),
                center = Offset(center.x - radius * 0.30f, center.y - radius * 0.30f),
                radius = radius * 1.48f,
            ),
            radius = radius,
            center = center,
        )

        // Subtle rotating longitude meridians
        for (lon in -180 until 180 step 30) {
            val meridianPath = Path()
            var started = false
            for (lat in -80..80 step 10) {
                val p = EarthGlobeProjection.projectLonLat(lon.toFloat(), lat.toFloat(), centerLonDeg, viewLatDeg)
                if (p.z >= 0f) {
                    val sx = center.x + p.x * radius
                    val sy = center.y - p.y * radius
                    if (!started) {
                        meridianPath.moveTo(sx, sy)
                        started = true
                    } else {
                        meridianPath.lineTo(sx, sy)
                    }
                } else {
                    started = false
                }
            }
            drawPath(
                meridianPath,
                color = colors.atmosphereGlow.copy(alpha = 0.14f),
                style = Stroke(width = 0.9f),
            )
        }

        // Equator & tropic latitude lines
        for (lat in listOf(-30f, 0f, 30f)) {
            val latPath = Path()
            var started = false
            for (lonStep in -180..180 step 8) {
                val p = EarthGlobeProjection.projectLonLat(lonStep.toFloat(), lat, centerLonDeg, viewLatDeg)
                if (p.z >= 0f) {
                    val sx = center.x + p.x * radius
                    val sy = center.y - p.y * radius
                    if (!started) {
                        latPath.moveTo(sx, sy)
                        started = true
                    } else {
                        latPath.lineTo(sx, sy)
                    }
                } else {
                    started = false
                }
            }
            drawPath(
                latPath,
                color = colors.atmosphereGlow.copy(alpha = if (lat == 0f) 0.24f else 0.13f),
                style = Stroke(width = if (lat == 0f) 1.1f else 0.85f),
            )
        }

        EarthGlobeProjection.landPolygons.forEach { poly ->
            drawProjectedContinent(
                lonLatPoly = poly,
                center = center,
                radius = radius,
                centerLonDeg = centerLonDeg,
                viewLatDeg = viewLatDeg,
                fillColor = colors.landColor,
                borderColor = colors.landBorder,
            )
        }

        EarthGlobeProjection.iceCapPolygons.forEach { poly ->
            drawProjectedContinent(
                lonLatPoly = poly,
                center = center,
                radius = radius,
                centerLonDeg = centerLonDeg,
                viewLatDeg = viewLatDeg,
                fillColor = colors.iceColor.copy(alpha = 0.88f),
                borderColor = colors.atmosphereGlow,
            )
        }

        // Soft 3D spherical lighting & limb terminator
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.42f)),
                center = Offset(center.x - radius * 0.36f, center.y - radius * 0.34f),
                radius = radius * 1.48f,
            ),
            radius = radius,
            center = center,
        )
    }

    drawCircle(
        color = colors.atmosphereGlow.copy(alpha = 0.78f),
        radius = radius,
        center = center,
        style = Stroke(width = (radius * 0.042f).coerceAtLeast(1.4f)),
    )
}

private fun DrawScope.drawGeosyncSatellite(
    center: Offset,
    aimAngleDeg: Float,
    scale: Float,
    colors: OrbitalPalette,
) {
    rotate(degrees = aimAngleDeg, pivot = center) {
        translate(left = center.x, top = center.y) {
            val wingW = scale * 0.94f
            val wingH = scale * 0.44f
            val wingGap = scale * 0.35f
            listOf(-wingGap - wingW, wingGap).forEach { xLeft ->
                drawRoundRect(
                    color = colors.satPanel,
                    topLeft = Offset(xLeft, -wingH / 2f),
                    size = Size(wingW, wingH),
                    cornerRadius = CornerRadius(scale * 0.08f, scale * 0.08f),
                )
                drawRoundRect(
                    color = colors.satPanelGrid,
                    topLeft = Offset(xLeft, -wingH / 2f),
                    size = Size(wingW, wingH),
                    cornerRadius = CornerRadius(scale * 0.08f, scale * 0.08f),
                    style = Stroke(width = (scale * 0.07f).coerceAtLeast(1.1f)),
                )
                drawLine(
                    color = colors.satPanelGrid.copy(alpha = 0.72f),
                    start = Offset(xLeft + wingW / 2f, -wingH / 2f),
                    end = Offset(xLeft + wingW / 2f, wingH / 2f),
                    strokeWidth = (scale * 0.05f).coerceAtLeast(1f),
                )
                drawLine(
                    color = colors.satPanelGrid.copy(alpha = 0.72f),
                    start = Offset(xLeft, 0f),
                    end = Offset(xLeft + wingW, 0f),
                    strokeWidth = (scale * 0.05f).coerceAtLeast(1f),
                )
            }

            drawLine(
                color = colors.satBody,
                start = Offset(-wingGap, 0f),
                end = Offset(wingGap, 0f),
                strokeWidth = (scale * 0.15f).coerceAtLeast(2f),
            )

            val bodySize = scale * 0.62f
            drawRoundRect(
                color = colors.satBody,
                topLeft = Offset(-bodySize / 2f, -bodySize / 2f),
                size = Size(bodySize, bodySize),
                cornerRadius = CornerRadius(scale * 0.12f, scale * 0.12f),
            )

            val dishY = bodySize * 0.56f
            drawArc(
                color = colors.beamColor,
                startAngle = 15f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(-scale * 0.34f, dishY - scale * 0.28f),
                size = Size(scale * 0.68f, scale * 0.46f),
                style = Stroke(width = (scale * 0.11f).coerceAtLeast(1.8f), cap = StrokeCap.Round),
            )
            drawCircle(
                color = colors.beamColor,
                radius = scale * 0.10f,
                center = Offset(0f, dishY + scale * 0.18f),
            )
        }
    }
}

private fun DrawScope.drawChasingFox(
    center: Offset,
    tangentAngleDeg: Float,
    scale: Float,
    strideSin: Float,
    colors: OrbitalPalette,
) {
    rotate(degrees = tangentAngleDeg, pivot = center) {
        translate(left = center.x, top = center.y) {
            val tailWaveY = strideSin * scale * 0.09f
            val tailPath = Path().apply {
                moveTo(-scale * 0.40f, -scale * 0.06f)
                cubicTo(
                    -scale * 0.98f, -scale * 0.46f + tailWaveY,
                    -scale * 1.54f, -scale * 0.12f + tailWaveY,
                    -scale * 1.30f, scale * 0.26f + tailWaveY,
                )
                cubicTo(
                    -scale * 1.00f, scale * 0.36f + tailWaveY * 0.6f,
                    -scale * 0.66f, scale * 0.16f,
                    -scale * 0.38f, scale * 0.12f,
                )
                close()
            }
            drawPath(tailPath, color = colors.foxFur)

            val tailTip = Path().apply {
                moveTo(-scale * 1.04f, -scale * 0.14f + tailWaveY)
                cubicTo(
                    -scale * 1.42f, -scale * 0.14f + tailWaveY,
                    -scale * 1.48f, scale * 0.14f + tailWaveY,
                    -scale * 1.28f, scale * 0.26f + tailWaveY,
                )
                cubicTo(
                    -scale * 1.10f, scale * 0.28f + tailWaveY,
                    -scale * 0.96f, scale * 0.12f + tailWaveY,
                    -scale * 1.04f, -scale * 0.14f + tailWaveY,
                )
                close()
            }
            drawPath(tailTip, color = colors.foxWhite)

            // Animated bounding legs
            val legStroke = (scale * 0.17f).coerceAtLeast(2.2f)
            val strideReach = strideSin * scale * 0.24f
            drawLine(
                color = colors.foxDark,
                start = Offset(-scale * 0.34f, scale * 0.14f),
                end = Offset(-scale * 0.58f - strideReach, scale * 0.56f),
                strokeWidth = legStroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = colors.foxDark,
                start = Offset(scale * 0.30f, scale * 0.12f),
                end = Offset(scale * 0.60f + strideReach, scale * 0.48f),
                strokeWidth = legStroke,
                cap = StrokeCap.Round,
            )

            // Leaping torso
            val bodyPath = Path().apply {
                moveTo(-scale * 0.50f, scale * 0.04f)
                cubicTo(
                    -scale * 0.32f, -scale * 0.32f,
                    scale * 0.24f, -scale * 0.36f,
                    scale * 0.52f, -scale * 0.12f,
                )
                cubicTo(
                    scale * 0.54f, scale * 0.12f,
                    scale * 0.20f, scale * 0.26f,
                    -scale * 0.12f, scale * 0.22f,
                )
                cubicTo(
                    -scale * 0.34f, scale * 0.22f,
                    -scale * 0.48f, scale * 0.16f,
                    -scale * 0.50f, scale * 0.04f,
                )
                close()
            }
            drawPath(bodyPath, color = colors.foxFur)

            // Mini olive tactical ruck pack
            drawRoundRect(
                color = colors.packColor,
                topLeft = Offset(-scale * 0.24f, -scale * 0.42f),
                size = Size(scale * 0.44f, scale * 0.28f),
                cornerRadius = CornerRadius(scale * 0.08f, scale * 0.08f),
            )

            // Pointed head & snout
            val headPath = Path().apply {
                moveTo(scale * 0.34f, -scale * 0.30f)
                lineTo(scale * 1.02f, -scale * 0.08f)
                lineTo(scale * 0.46f, scale * 0.16f)
                close()
            }
            drawPath(headPath, color = colors.foxFur)

            val cheekPath = Path().apply {
                moveTo(scale * 0.46f, -scale * 0.02f)
                lineTo(scale * 0.90f, -scale * 0.06f)
                lineTo(scale * 0.48f, scale * 0.15f)
                close()
            }
            drawPath(cheekPath, color = colors.foxWhite)

            // Ears
            val backEar = Path().apply {
                moveTo(scale * 0.24f, -scale * 0.24f)
                lineTo(scale * 0.30f, -scale * 0.58f)
                lineTo(scale * 0.44f, -scale * 0.24f)
                close()
            }
            drawPath(backEar, color = colors.foxFur.copy(alpha = 0.85f))

            val frontEar = Path().apply {
                moveTo(scale * 0.36f, -scale * 0.24f)
                lineTo(scale * 0.44f, -scale * 0.66f)
                lineTo(scale * 0.60f, -scale * 0.22f)
                close()
            }
            drawPath(frontEar, color = colors.foxFur)
            val earTip = Path().apply {
                moveTo(scale * 0.40f, -scale * 0.46f)
                lineTo(scale * 0.44f, -scale * 0.66f)
                lineTo(scale * 0.52f, -scale * 0.42f)
                close()
            }
            drawPath(earTip, color = colors.foxDark)

            // Nose & eye
            drawCircle(
                color = colors.foxDark,
                radius = scale * 0.08f,
                center = Offset(scale * 1.00f, -scale * 0.08f),
            )
            drawCircle(
                color = colors.foxWhite,
                radius = scale * 0.06f,
                center = Offset(scale * 0.60f, -scale * 0.12f),
            )
        }
    }
}
