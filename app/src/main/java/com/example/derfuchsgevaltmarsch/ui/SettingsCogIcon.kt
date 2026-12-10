package com.example.derfuchsgevaltmarsch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Crisp geometric 8-tooth settings gear vector drawn on Canvas,
 * matching the Wear OS start-screen Settings Cog across all themes
 * (System, Light, Dark, and Red Night Vision).
 */
@Composable
fun SettingsCogIcon(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    tint: Color = LocalContentColor.current,
    contentDescriptionText: String = "Settings",
) {
    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = contentDescriptionText },
    ) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val outerR = this.size.minDimension * 0.44f
        val baseR = this.size.minDimension * 0.30f
        val innerR = this.size.minDimension * 0.14f
        val strokeWidth = this.size.minDimension * 0.11f

        val teeth = 8
        for (i in 0 until teeth) {
            val angle = (i * (2.0 * PI / teeth)).toFloat()
            val start = Offset(
                x = center.x + cos(angle) * baseR,
                y = center.y + sin(angle) * baseR,
            )
            val end = Offset(
                x = center.x + cos(angle) * outerR,
                y = center.y + sin(angle) * outerR,
            )
            drawLine(
                color = tint,
                start = start,
                end = end,
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }

        drawCircle(
            color = tint,
            radius = baseR,
            center = center,
            style = Stroke(width = strokeWidth),
        )
        drawCircle(
            color = tint.copy(alpha = 0.25f),
            radius = innerR,
            center = center,
        )
    }
}
