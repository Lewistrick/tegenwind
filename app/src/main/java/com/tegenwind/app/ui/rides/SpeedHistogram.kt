package com.tegenwind.app.ui.rides

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tegenwind.app.ui.stats.niceStep
import com.tegenwind.app.ui.theme.AxisInk
import com.tegenwind.app.ui.theme.Line
import com.tegenwind.app.ui.theme.SpeedColor
import kotlin.math.ceil

/**
 * The time a ride spent at each speed, one bar per whole km/h: bars rise with the minutes spent at
 * that speed, and the speed at the edge of a bar is written under it, at every 1, 2 or 5 km/h, as
 * far apart as the width allows. Only this ride: nothing is compared with other rides.
 */
@Composable
fun SpeedHistogram(bins: SpeedBins, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = AxisInk, fontSize = 10.sp)
    Canvas(modifier.fillMaxWidth().height(150.dp)) {
        val minutes = bins.ms.map { it / 60_000.0 }
        val top = minutes.max().coerceAtLeast(0.1)
        val step = niceStep(top, targetTicks = 4.0).coerceAtLeast(0.5)
        val hi = ceil(top / step) * step

        val labelH = measurer.measure("0", labelStyle).size.height.toFloat()
        val padL = 24.dp.toPx()
        val padR = 10.dp.toPx()
        val padT = 6.dp.toPx()
        val padB = labelH + 4.dp.toPx()
        val plotW = size.width - padL - padR
        val plotH = size.height - padT - padB

        var v = 0.0
        while (v <= hi + 0.001) {
            val y = padT + (1 - (v / hi)).toFloat() * plotH
            drawLine(Line, Offset(padL, y), Offset(size.width - padR, y), strokeWidth = 1f)
            val text = measurer.measure(if (step < 1) "%.1f".format(v) else v.toInt().toString(), labelStyle)
            drawText(text, topLeft = Offset(padL - 4.dp.toPx() - text.size.width, y - text.size.height / 2))
            v += step
        }

        val slot = plotW / bins.ms.size
        val gap = if (slot > 8.dp.toPx()) 2.dp.toPx() else 1.dp.toPx()
        for (i in minutes.indices) {
            if (minutes[i] <= 0) continue
            val h = (minutes[i] / hi).toFloat() * plotH
            drawRoundRect(
                SpeedColor.copy(alpha = 0.75f),
                topLeft = Offset(padL + i * slot + gap / 2, padT + plotH - h),
                size = Size((slot - gap).coerceAtLeast(1f), h),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }

        // The speed at each bar's edge, at a step that keeps the labels apart.
        val labelW = measurer.measure("${bins.lastKmh}", labelStyle).size.width + 8.dp.toPx()
        val every = listOf(1, 2, 5, 10).first { it * slot >= labelW }
        var kmh = ceil(bins.firstKmh.toDouble() / every).toInt() * every
        while (kmh <= bins.lastKmh) {
            val text = measurer.measure(kmh.toString(), labelStyle)
            val x = padL + (kmh - bins.firstKmh) * slot
            drawText(text, topLeft = Offset(x - text.size.width / 2, size.height - text.size.height))
            kmh += every
        }
    }
}
