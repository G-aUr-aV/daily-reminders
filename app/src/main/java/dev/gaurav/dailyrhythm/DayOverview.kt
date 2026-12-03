package dev.gaurav.dailyrhythm

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DayOverview(rows: List<PlannedOccurrence>, past: Boolean, onCreate: (() -> Unit)?, onSamples: () -> Unit) {
    val done = rows.count { it.state == HistoryState.DONE || it.state == HistoryState.LATE }
    val open = rows.count { it.state == HistoryState.UNLOGGED }
    val skipped = rows.count { it.state == HistoryState.SKIPPED }
    val empty = rows.isEmpty()
    val progress = animateFloatAsState(if (empty) 0f else done.toFloat() / rows.size, tween(320), label = "Day completion")
    val title = when {
        empty -> "Nothing scheduled"
        open == 0 && skipped == 0 -> "All done"
        open == 0 -> "Day recorded"
        open == 1 -> "1 reminder left"
        else -> "$open reminders left"
    }
    val summary = if (empty && past) "No reminders were planned for this day."
    else if (empty) "Add a reminder for this day." else buildString {
        append("$done of ${rows.size} completed")
        if (skipped > 0) append(" · $skipped skipped")
    }
    val compact = LocalDensity.current.fontScale >= 1.5f
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .35f
    val landscape = if (dark) DuskLandscape else DaylightLandscape
    val landscapeHeight = when {
        compact && empty -> 84.dp
        compact -> 64.dp
        empty -> 128.dp
        else -> 98.dp
    }

    Surface(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        shape = RoundedCornerShape(26.dp),
        color = landscape.sky,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .72f))
    ) {
        Column {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 17.dp, bottom = if (empty) 0.dp else 8.dp)) {
                Text(title, Modifier.semantics { heading() },
                    style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium)
                Text(summary, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant)
                if (empty) {
                    if (onCreate != null) {
                        FlowRow(Modifier.fillMaxWidth().padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Button(onClick = onCreate, modifier = Modifier.heightIn(min = 48.dp)
                                .semantics { contentDescription = "Add reminder" }) {
                                ReminderIcon(ReminderGlyph.ADD, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Add reminder")
                            }
                            TextButton(onClick = onSamples, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Sample routines")
                            }
                        }
                    } else TextButton(onClick = onSamples, contentPadding = PaddingValues(end = 8.dp)) {
                        Text("Sample routines")
                    }
                }
            }
            Canvas(Modifier.fillMaxWidth().height(landscapeHeight)) {
                drawDayLandscape(landscape, progress.value)
            }
        }
    }
}

private data class LandscapePalette(
    val sky: Color,
    val horizon: Color,
    val distantHills: Color,
    val middleHills: Color,
    val nearHills: Color,
    val meadow: Color,
    val trees: Color,
    val contour: Color,
    val arc: Color,
    val sun: Color,
    val sunGlow: Color
)

private val DaylightLandscape = LandscapePalette(
    sky = Color(0xFFF4F0FF), horizon = Color(0xFFFFDAC5), distantHills = Color(0xFFD2C6EE),
    middleHills = Color(0xFFA9B4EC), nearHills = Color(0xFF7988D7), meadow = Color(0xFF5C62AD),
    trees = Color(0xFF393369), contour = Color(0xFFF1E8FF), arc = Color(0xFF7C5D91),
    sun = Color(0xFFE5865A), sunGlow = Color(0xFFFFAE7B)
)

private val DuskLandscape = LandscapePalette(
    sky = Color(0xFF202038), horizon = Color(0xFF68465F), distantHills = Color(0xFF676584),
    middleHills = Color(0xFF535793), nearHills = Color(0xFF41467A), meadow = Color(0xFF302E60),
    trees = Color(0xFF191634), contour = Color(0xFFB4A9E3), arc = Color(0xFFE6B5AE),
    sun = Color(0xFFFFD099), sunGlow = Color(0xFFFFAC78)
)

private fun DrawScope.drawDayLandscape(colors: LandscapePalette, progress: Float) {
    val width = size.width
    val height = size.height
    fun point(x: Float, y: Float) = Offset(width * x, height * y)
    fun skyArc(fraction: Float) = point(.11f + .78f * fraction, .49f - .29f * sin(Math.PI * fraction).toFloat())

    drawRect(Brush.verticalGradient(0f to colors.sky, .7f to colors.horizon))
    val wisp = lerp(colors.sky, colors.arc, .16f)
    drawLine(wisp, point(.14f, .29f), point(.27f, .29f), .8.dp.toPx(), StrokeCap.Round)
    drawLine(wisp, point(.19f, .36f), point(.30f, .36f), .65.dp.toPx(), StrokeCap.Round)
    drawLine(wisp, point(.66f, .46f), point(.82f, .46f), .8.dp.toPx(), StrokeCap.Round)
    drawLine(wisp, point(.73f, .51f), point(.81f, .51f), .65.dp.toPx(), StrokeCap.Round)

    for (mark in 0..24) {
        val fraction = mark / 24f
        val passed = fraction <= progress
        drawCircle(colors.arc.copy(alpha = if (passed) .86f else .4f),
            radius = if (mark % 6 == 0) 1.75.dp.toPx() else 1.2.dp.toPx(), center = skyArc(fraction))
    }
    val sun = skyArc(progress)
    val sunRadius = (height * .095f).coerceIn(6.dp.toPx(), 13.dp.toPx())
    val haloRadius = sunRadius * 2.45f
    drawCircle(Brush.radialGradient(listOf(colors.sunGlow.copy(alpha = .62f), colors.sunGlow.copy(alpha = 0f)), sun,
        haloRadius), radius = haloRadius, center = sun)
    drawCircle(lerp(colors.sun, colors.sky, .13f), radius = sunRadius, center = sun)
    drawCircle(colors.sun, radius = sunRadius - 1.dp.toPx(), center = sun)

    // Three overlapping ridgelines create depth while the sky arc stays clear.
    drawPath(Path().apply {
        moveTo(0f, height * .7f)
        cubicTo(width * .15f, height * .65f, width * .20f, height * .5f, width * .34f, height * .55f)
        cubicTo(width * .44f, height * .59f, width * .51f, height * .72f, width * .64f, height * .63f)
        cubicTo(width * .77f, height * .53f, width * .89f, height * .58f, width, height * .66f)
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }, colors.distantHills)
    drawPath(Path().apply {
        moveTo(0f, height * .77f)
        cubicTo(width * .18f, height * .57f, width * .27f, height * .68f, width * .42f, height * .78f)
        cubicTo(width * .59f, height * .86f, width * .70f, height * .56f, width * .86f, height * .65f)
        quadraticTo(width * .94f, height * .68f, width, height * .73f)
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }, colors.middleHills)
    drawPath(Path().apply {
        moveTo(0f, height * .88f)
        cubicTo(width * .16f, height * .94f, width * .24f, height * .71f, width * .41f, height * .74f)
        cubicTo(width * .64f, height * .78f, width * .7f, height * .99f, width, height * .82f)
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }, colors.nearHills)
    drawPath(Path().apply {
        moveTo(0f, height * .91f)
        cubicTo(width * .21f, height * .81f, width * .34f, height * .96f, width * .55f, height * .94f)
        cubicTo(width * .74f, height * .91f, width * .85f, height * .73f, width, height * .76f)
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }, colors.meadow)
    drawPath(Path().apply {
        moveTo(width * .16f, height * .89f)
        cubicTo(width * .27f, height * .84f, width * .34f, height * .79f, width * .43f, height * .82f)
        moveTo(width * .32f, height * .93f)
        cubicTo(width * .39f, height * .88f, width * .47f, height * .88f, width * .54f, height * .91f)
        moveTo(width * .64f, height * .94f)
        cubicTo(width * .76f, height * .93f, width * .82f, height * .84f, width * .93f, height * .82f)
    }, colors.contour.copy(alpha = .38f), style = Stroke(.8.dp.toPx(), cap = StrokeCap.Round))

    // The foreground grove is offset so it never overlaps the start or end of the arc.
    val treeHeight = (height * .22f).coerceAtMost(width * .095f)
    drawPine(colors.trees.copy(alpha = .71f), point(.825f, .855f), treeHeight * .63f)
    drawPine(colors.trees, point(.858f, .84f), treeHeight * .89f)
    drawPine(colors.trees, point(.905f, .826f), treeHeight)
    drawPine(colors.trees.copy(alpha = .77f), point(.94f, .815f), treeHeight * .71f)
    drawPine(colors.trees.copy(alpha = .62f), point(.971f, .813f), treeHeight * .51f)
    drawPine(colors.trees.copy(alpha = .77f), point(.107f, .929f), treeHeight * .56f)
    drawPine(colors.trees, point(.142f, .92f), treeHeight * .76f)
    drawPine(colors.trees.copy(alpha = .69f), point(.17f, .922f), treeHeight * .5f)
}

private fun DrawScope.drawPine(color: Color, root: Offset, height: Float) {
    val trunk = root.x
    val tip = root.y - height
    drawPath(Path().apply {
        moveTo(trunk, tip)
        lineTo(trunk + height * .16f, tip + height * .46f)
        lineTo(trunk + height * .09f, tip + height * .45f)
        lineTo(trunk + height * .22f, tip + height * .72f)
        lineTo(trunk + height * .14f, tip + height * .71f)
        lineTo(trunk + height * .27f, tip + height * .89f)
        quadraticTo(trunk, tip + height * .97f, trunk - height * .26f, tip + height * .9f)
        lineTo(trunk - height * .14f, tip + height * .7f)
        lineTo(trunk - height * .2f, tip + height * .74f)
        lineTo(trunk - height * .085f, tip + height * .45f)
        lineTo(trunk - height * .16f, tip + height * .49f)
        close()
    }, color)
    drawLine(color, Offset(trunk, tip + height * .8f), root, strokeWidth = 1.dp.toPx(), cap = StrokeCap.Round)
}
