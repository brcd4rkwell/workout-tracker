package com.d4rkwell.workouttracker.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** One point on a [LineChart]: a plain label (shown under the x-axis) and a value. */
data class ChartPoint(val label: String, val value: Double)

/**
 * A simple line chart with filled area under the curve, drawn with Canvas
 * — no external charting library, to avoid adding a new dependency this
 * project's CI build would need to fetch. Good for small point counts
 * (bodyweight entries, per-exercise top-set history); not built for
 * hundreds of points or interactivity (zoom/pan/tooltips).
 */
@Composable
fun LineChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier,
    valueFormatter: (Double) -> String = { it.toString() },
    lineColor: Color = MaterialTheme.colorScheme.primary,
    height: androidx.compose.ui.unit.Dp = 180.dp
) {
    if (points.size < 2) {
        // A single point (or none) can't draw a meaningful line — show it
        // as plain text instead of an empty/misleading chart.
        Box(
            modifier = modifier.fillMaxWidth().height(height),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (points.size == 1) "${valueFormatter(points.first().value)} — log one more to see a trend"
                else "No data yet",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val minValue = points.minOf { it.value }
    val maxValue = points.maxOf { it.value }
    // Pad the range a bit so the line never touches the very top/bottom edge,
    // and guard against a flat line (minValue == maxValue) dividing by zero.
    val range = (maxValue - minValue).let { if (it < 0.0001) 1.0 else it }
    val paddedMin = minValue - range * 0.1
    val paddedMax = maxValue + range * 0.1
    val paddedRange = paddedMax - paddedMin

    Box(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .padding(top = 8.dp, bottom = 20.dp, start = 4.dp, end = 4.dp)
        ) {
            val stepX = size.width / (points.size - 1)

            fun yFor(value: Double): Float {
                val fraction = ((value - paddedMin) / paddedRange).toFloat()
                return size.height * (1f - fraction)
            }

            val linePath = Path()
            val fillPath = Path()
            points.forEachIndexed { index, point ->
                val x = stepX * index
                val y = yFor(point.value)
                if (index == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, size.height)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(size.width, size.height)
            fillPath.close()

            drawPath(path = fillPath, color = lineColor.copy(alpha = 0.15f))
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )

            points.forEachIndexed { index, point ->
                val x = stepX * index
                val y = yFor(point.value)
                drawCircle(color = lineColor, radius = 5.dp.toPx(), center = Offset(x, y))
                drawCircle(
                    color = Color.White,
                    radius = 2.dp.toPx(),
                    center = Offset(x, y)
                )
            }
        }

        // X-axis labels: just the first and last point's labels, which is
        // simple, always correctly aligned (Row + SpaceBetween naturally
        // puts them at the far left/right, matching the line's start/end),
        // and enough context for a quick glance at date range without the
        // complexity/risk of positioning a label under every point.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                points.first().label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                points.last().label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
