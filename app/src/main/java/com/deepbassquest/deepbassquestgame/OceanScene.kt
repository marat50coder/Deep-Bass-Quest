package com.deepbassquest.deepbassquestgame

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val SkyHigh = Color(0xFF2E9BD8)
internal val SkyLow = Color(0xFFBFEEFF)
internal val SeaFar = Color(0xFF0E6E9C)

private const val TAU = 2f * PI.toFloat()

/** Shared clock so the sky, waves and boat all breathe at the same pace. */
@Composable
internal fun rememberWavePhase(): Float {
    val transition = rememberInfiniteTransition(label = "ocean")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    return phase
}

/** Bright sky above the horizon, with a low sun and a few soft clouds. */
internal fun DrawScope.drawSky(waterY: Float, phase: Float) {
    drawRect(
        brush = Brush.verticalGradient(listOf(SkyHigh, SkyLow), endY = waterY),
        size = Size(size.width, waterY)
    )
    val sun = Offset(size.width * .82f, waterY * .22f)
    glow(sun, waterY * .34f, Color(0x40FFF3B0))
    glow(sun, waterY * .1f, Color(0xE6FFF9DC))

    listOf(.16f to .3f, .58f to .15f).forEach { (start, height) ->
        val x = ((start + phase * .1f) % 1.4f) * size.width - size.width * .2f
        val y = waterY * height
        val radius = waterY * .1f
        glow(Offset(x, y), radius, Color(0x4DFFFFFF))
        glow(Offset(x + radius * .9f, y + radius * .22f), radius * .8f, Color(0x47FFFFFF))
        glow(Offset(x - radius * .95f, y + radius * .26f), radius * .72f, Color(0x47FFFFFF))
    }
    val strip = waterY * .12f
    drawRect(
        brush = Brush.verticalGradient(listOf(SeaFar, Color(0xFF15A8CB)), startY = waterY - strip, endY = waterY),
        topLeft = Offset(0f, waterY - strip),
        size = Size(size.width, strip)
    )
}

/** Wave bands are drawn over the hull, which is what makes the boat sit in the water. */
internal fun DrawScope.drawWaves(waterY: Float, phase: Float) {
    waveBand(waterY - 5.dp.toPx(), phase * TAU, 4.dp.toPx(), Color(0xFF1B93C4), 14.dp.toPx(), 2.2f)
    waveBand(waterY + 2.dp.toPx(), phase * TAU + 1.7f, 5.dp.toPx(), Color(0xFF2FBEE4), 16.dp.toPx(), 1.7f)
    waveBand(waterY + 9.dp.toPx(), phase * TAU + 3.4f, 4.dp.toPx(), Color(0xFF5FDCF2), 18.dp.toPx(), 1.3f)
    // Melt the flat crest colour into the underwater art below.
    val blend = 90.dp.toPx()
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF5FDCF2), Color(0x8039C8E8), Color(0x00179BC4)),
            startY = waterY + 16.dp.toPx(),
            endY = waterY + blend
        ),
        topLeft = Offset(0f, waterY + 16.dp.toPx()),
        size = Size(size.width, blend)
    )
    var x = 0f
    while (x < size.width) {
        val y = waterY + 9.dp.toPx() + sin(x / size.width * 1.3f * TAU + phase * TAU + 3.4f) * 4.dp.toPx()
        drawCircle(Color(0x99FFFFFF), 2.dp.toPx(), Offset(x, y - 2.dp.toPx()))
        x += size.width / 14f
    }
}

/** Soft edged blob: keeps the sun and clouds from reading as flat cut-out circles. */
private fun DrawScope.glow(center: Offset, radius: Float, color: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colorStops = arrayOf(0f to color, .55f to color.copy(alpha = color.alpha * .55f), 1f to Color.Transparent),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

private fun DrawScope.waveBand(
    topY: Float, phase: Float, amplitude: Float, color: Color, depth: Float, cycles: Float
) {
    val path = Path().apply {
        moveTo(0f, topY)
        var x = 0f
        while (x <= size.width) {
            lineTo(x, topY + sin(x / size.width * cycles * TAU + phase) * amplitude)
            x += size.width / 40f
        }
        lineTo(size.width, topY + depth)
        lineTo(0f, topY + depth)
        close()
    }
    drawPath(path, color)
}

/**
 * A tapered rod drawn from the reel seat to the tip. [bend] loads the blade towards
 * the line, so the rod visibly works while a fish is fighting.
 */
internal fun DrawScope.drawRod(pivot: Offset, tip: Offset, bend: Float) {
    val control = Offset(
        (pivot.x + tip.x) / 2f + (tip.y - pivot.y) * .18f + bend * 16.dp.toPx(),
        (pivot.y + tip.y) / 2f - (tip.x - pivot.x) * .18f + bend * 46.dp.toPx()
    )
    var previous = pivot
    val steps = 26
    for (step in 1..steps) {
        val t = step / steps.toFloat()
        val point = quadratic(pivot, control, tip, t)
        drawLine(
            color = lerp(Color(0xFF2B2F72), Color(0xFF7A6BE0), t),
            start = previous,
            end = point,
            strokeWidth = androidx.compose.ui.util.lerp(9.dp.toPx(), 2.2f.dp.toPx(), t),
            cap = StrokeCap.Round
        )
        previous = point
    }
    listOf(.34f, .58f, .8f, .96f).forEach { t ->
        val point = quadratic(pivot, control, tip, t)
        drawCircle(Color(0xFFFFC43D), androidx.compose.ui.util.lerp(4.5f.dp.toPx(), 2.6f.dp.toPx(), t), point)
        drawCircle(Color(0xFF123A5A), androidx.compose.ui.util.lerp(2.6f.dp.toPx(), 1.4f.dp.toPx(), t), point)
    }
    val gripEnd = Offset(pivot.x - (tip.x - pivot.x) * .22f, pivot.y - (tip.y - pivot.y) * .22f)
    drawLine(Color(0xFF31353A), pivot, gripEnd, 13.dp.toPx(), StrokeCap.Round)
    drawLine(Color(0xFF1E8BC9), pivot, gripEnd, 5.dp.toPx(), StrokeCap.Round)
    val reel = Offset(pivot.x + 2.dp.toPx(), pivot.y + 11.dp.toPx())
    drawCircle(Color(0xFF16628F), 12.dp.toPx(), reel)
    drawCircle(Color(0xFFFFC43D), 7.dp.toPx(), reel)
    drawCircle(Color(0xFF16628F), 3.dp.toPx(), reel)
}

/** Fishing line with a little slack, plus the hook at the wet end. */
internal fun DrawScope.drawFishingLine(tip: Offset, hook: Offset, slack: Float) {
    val control = Offset((tip.x + hook.x) / 2f + slack * 26.dp.toPx(), (tip.y + hook.y) / 2f)
    var previous = tip
    for (step in 1..18) {
        val point = quadratic(tip, control, hook, step / 18f)
        drawLine(Color(0xCCEAFBFF), previous, point, 1.6f.dp.toPx())
        previous = point
    }
}

internal fun DrawScope.drawHook(center: Offset) {
    drawArc(
        color = Color(0xFFDCE9F5),
        startAngle = 200f,
        sweepAngle = 230f,
        useCenter = false,
        topLeft = Offset(center.x - 7.dp.toPx(), center.y - 7.dp.toPx()),
        size = Size(14.dp.toPx(), 14.dp.toPx()),
        style = Stroke(2.4f.dp.toPx(), cap = StrokeCap.Round)
    )
    drawCircle(Color(0xFFFF7A45), 4.5f.dp.toPx(), Offset(center.x, center.y - 8.dp.toPx()))
}

private fun quadratic(start: Offset, control: Offset, end: Offset, t: Float): Offset {
    val inverse = 1 - t
    return Offset(
        inverse * inverse * start.x + 2 * inverse * t * control.x + t * t * end.x,
        inverse * inverse * start.y + 2 * inverse * t * control.y + t * t * end.y
    )
}

internal fun bobOffset(phase: Float, amplitude: Float): Float = sin(phase * TAU) * amplitude

internal fun rollAngle(phase: Float, amplitude: Float): Float = cos(phase * TAU + .6f) * amplitude
