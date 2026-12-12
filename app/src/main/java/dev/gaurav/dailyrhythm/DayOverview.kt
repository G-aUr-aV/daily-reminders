package dev.gaurav.dailyrhythm

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

@Composable
internal fun DayOverview(rows: List<PlannedOccurrence>, past: Boolean, horizontalPadding: Dp = 24.dp) {
    val done = rows.count { it.state == HistoryState.DONE || it.state == HistoryState.LATE }
    val skipped = rows.count { it.state == HistoryState.SKIPPED }
    val fraction = if (rows.isEmpty()) 0f else done.toFloat() / rows.size
    val progress = animateFloatAsState(fraction, tween(360), label = "Day completion")
    val colors = MaterialTheme.colorScheme
    val landscape = if (colors.background.luminance() < .35f) DuskLandscape else DaylightLandscape
    val count = "$done of ${rows.size}"
    val detail = if (skipped > 0) "completed · $skipped skipped" else "completed"
    val summary = when {
        rows.isEmpty() && past -> "No reminders were planned for this day."
        rows.isEmpty() -> "Nothing scheduled"
        else -> "$count $detail"
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = horizontalPadding)
            .clip(RoundedCornerShape(24.dp)).heightIn(min = 122.dp)
    ) {
        val compact = maxWidth < 285.dp || LocalDensity.current.fontScale >= 1.35f
        Canvas(Modifier.matchParentSize()) {
            drawLandscape(landscape, progress.value, compact)
            // Keep room for enlarged text while retaining the progress marker beneath it.
            val coverage = when {
                compact -> .77f
                rows.isEmpty() || skipped > 0 -> .35f
                else -> 0f
            }
            if (coverage > 0f) {
                drawRect(
                    Brush.horizontalGradient(
                        listOf(landscape.sky.copy(alpha = coverage), landscape.sky.copy(alpha = if (compact) .35f else 0f)),
                        endX = size.width * if (compact) 1f else .62f
                    )
                )
            }
        }
        Column(
            Modifier.fillMaxWidth(if (compact) 1f else if (rows.isEmpty() || skipped > 0) .56f else .43f)
                .padding(start = 18.dp, top = 16.dp, end = 12.dp, bottom = 14.dp)
                .clearAndSetSemantics { this[SemanticsProperties.Text] = listOf(AnnotatedString(summary)) }
        ) {
            if (rows.isEmpty()) {
                Text(summary, style = MaterialTheme.typography.titleLarge, color = landscape.ink)
            } else if (compact) {
                Text(summary, style = MaterialTheme.typography.titleMedium, color = landscape.ink)
            } else {
                Text(count, style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-.7).sp), color = landscape.ink)
                Text(detail, style = MaterialTheme.typography.labelLarge, color = landscape.ink)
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
    val sun: Color,
    val ink: Color
)

private val DaylightLandscape = LandscapePalette(
    sky = Color(0xFFE0E3FF), horizon = Color(0xFFFFCCAE), distantHills = Color(0xFFB6AEED),
    middleHills = Color(0xFF938EDD), nearHills = Color(0xFF7373BE), meadow = Color(0xFF514C94),
    trees = Color(0xFF323267), sun = Color(0xFFFFF5D8), ink = Color(0xFF23203F)
)

private val DuskLandscape = LandscapePalette(
    sky = Color(0xFF252654), horizon = Color(0xFFB47288), distantHills = Color(0xFF7A649E),
    middleHills = Color(0xFF574F8C), nearHills = Color(0xFF393A70), meadow = Color(0xFF242647),
    trees = Color(0xFF161A34), sun = Color(0xFFFFE5BB), ink = Color(0xFFFFF9FF)
)

private const val LandscapeWidth = 363f
private const val LandscapeHeight = 122f
private val SkySize = Size(LandscapeWidth, LandscapeHeight)
// Convert the SVG's 22% / 100% gradient from bounding-box to viewport coordinates.
private val GradientDirection = Offset(.22f / LandscapeWidth, 1f / LandscapeHeight)
private val GradientEnd = GradientDirection * ((.22f * .22f + 1f) /
    (GradientDirection.x * GradientDirection.x + GradientDirection.y * GradientDirection.y))

// The paths use the design's 363 × 122 viewport and stay sharp at every device density.
private val Hills by lazy {
    listOf(
        "M0 74 Q40 45 100 69 T213 75 T300 58 T363 60 V122 H0Z",
        "M0 67 Q50 57 142 89 T282 76 T363 74 V122 H0Z",
        "M0 104 Q85 68 181 94 T363 82 V122 H0Z",
        "M0 89 Q65 106 161 108 T363 81 V122 H0Z",
        "M0 110 Q98 99 193 116 T363 100 V122 H0Z"
    ).map { PathParser().parsePathString(it).toPath() }
}

private val Pine by lazy {
    PathParser().parsePathString(
        "M0 -100 L16 -54 L9 -55 L22 -28 L14 -29 L27 -11 Q0 -3 -26 -10 L-14 -30 L-20 -26 L-8 -55 L-16 -51Z M-2 -20 H2 V0 H-2Z"
    ).toPath()
}

private data class Tree(val x: Float, val y: Float, val height: Float)

private val Forest = listOf(
    Tree(15f, 115f, 24f), Tree(23f, 115f, 15f), Tree(44f, 113f, 10f),
    Tree(268f, 109f, 12f), Tree(281f, 108f, 22f), Tree(292f, 106f, 14f), Tree(301f, 106f, 29f),
    Tree(314f, 105f, 18f), Tree(325f, 104f, 39f), Tree(339f, 101f, 29f), Tree(349f, 100f, 44f),
    Tree(360f, 99f, 20f)
)

private fun arc(progress: Float) =
    Offset(156f + 177f * progress, 63f - 36f * sin(Math.PI * progress).toFloat())

private fun DrawScope.drawLandscape(colors: LandscapePalette, progress: Float, compact: Boolean) {
    val horizontalScale = size.width / LandscapeWidth
    val verticalScale = size.height / LandscapeHeight
    scale(horizontalScale, verticalScale, pivot = Offset.Zero) {
        drawRect(
            brush = Brush.linearGradient(0f to colors.sky, .80f to colors.horizon, end = GradientEnd),
            size = SkySize
        )
    }
    val radiusScale = minOf(horizontalScale, verticalScale)
    fun position(progress: Float): Offset {
        val point = arc(progress)
        return Offset(point.x * horizontalScale, (point.y + if (compact) 12f else 0f) * verticalScale)
    }
    for (mark in 0..29) {
        drawCircle(colors.sun.copy(alpha = .55f), radiusScale * if (mark % 5 == 0) 1.6f else 1f, position(mark / 29f))
    }
    val sun = position(progress)
    drawCircle(colors.sun.copy(alpha = .09f), 31f * radiusScale, sun)
    drawCircle(colors.sun.copy(alpha = .09f), 23f * radiusScale, sun)
    drawCircle(colors.sun.copy(alpha = .09f), 16f * radiusScale, sun)
    drawCircle(colors.sun, 11f * radiusScale, sun)
    scale(horizontalScale, verticalScale, pivot = Offset.Zero) {
        drawPath(Hills[0], colors.distantHills)
        drawPath(Hills[1], colors.middleHills)
        drawPath(Hills[2], colors.nearHills)
        drawPath(Hills[3], colors.meadow)
        drawPath(Hills[4], colors.trees)
        Forest.forEach { tree ->
            translate(tree.x, tree.y) {
                scale(tree.height / 100f, pivot = Offset.Zero) { drawPath(Pine, colors.trees) }
            }
        }
    }
}
