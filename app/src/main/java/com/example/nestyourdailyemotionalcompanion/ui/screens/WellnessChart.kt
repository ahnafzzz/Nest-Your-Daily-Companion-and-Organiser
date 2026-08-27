package com.example.nestyourdailyemotionalcompanion.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun WellnessLineChart(
    data: List<Int>,
    label: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 10.sp
    )
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val pointCenterColor = MaterialTheme.colorScheme.onPrimary

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))
        
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .padding(horizontal = 8.dp)
        ) {
            val width = size.width
            val height = size.height
            val paddingLeft = 40f
            val paddingBottom = 40f
            val chartWidth = width - paddingLeft
            val chartHeight = height - paddingBottom
            
            val maxVal = 10f
            val stepX = if (data.size > 1) chartWidth / (data.size - 1) else chartWidth

            // 1. Draw Grid Lines & Y-Axis Labels
            val gridLines = 5
            for (i in 0..gridLines) {
                val y = chartHeight - (i * (chartHeight / gridLines))
                val value = (i * (maxVal / gridLines)).toInt().toString()
                
                // Grid Line
                drawLine(
                    color = gridColor,
                    start = Offset(paddingLeft, y),
                    end = Offset(width, y),
                    strokeWidth = 1.dp.toPx()
                )
                
                // Label
                drawText(
                    textMeasurer = textMeasurer,
                    text = value,
                    style = labelStyle,
                    topLeft = Offset(10f, y - 15f)
                )
            }

            if (data.isEmpty()) return@Canvas

            // 2. Prepare Path
            val points = data.mapIndexed { index, value ->
                Offset(
                    x = paddingLeft + (index * stepX),
                    y = chartHeight - (value / maxVal * chartHeight)
                )
            }

            val strokePath = Path().apply {
                if (points.size > 1) {
                    moveTo(points[0].x, points[0].y)
                    for (i in 0 until points.size - 1) {
                        val p1 = points[i]
                        val p2 = points[i + 1]
                        val controlPoint1 = Offset(p1.x + (p2.x - p1.x) / 2f, p1.y)
                        val controlPoint2 = Offset(p1.x + (p2.x - p1.x) / 2f, p2.y)
                        cubicTo(
                            controlPoint1.x, controlPoint1.y,
                            controlPoint2.x, controlPoint2.y,
                            p2.x, p2.y
                        )
                    }
                } else if (points.isNotEmpty()) {
                    drawCircle(color, 4.dp.toPx(), points[0])
                }
            }

            // 3. Draw Fill Gradient
            if (points.size > 1) {
                val fillPath = Path().apply {
                    addPath(strokePath)
                    lineTo(points.last().x, chartHeight)
                    lineTo(points.first().x, chartHeight)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = 0.3f), Color.Transparent),
                        startY = points.minOf { it.y },
                        endY = chartHeight
                    )
                )
            }

            // 4. Draw Smooth Line
            drawPath(
                path = strokePath,
                color = color,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // 5. Draw Data Points
            points.forEach { point ->
                drawCircle(
                    color = pointCenterColor,
                    radius = 5.dp.toPx(),
                    center = point
                )
                drawCircle(
                    color = color,
                    radius = 3.dp.toPx(),
                    center = point
                )
            }
        }
    }
}
