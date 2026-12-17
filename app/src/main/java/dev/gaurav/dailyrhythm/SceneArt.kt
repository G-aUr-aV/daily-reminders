package dev.gaurav.dailyrhythm

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Nodpi resources never change with the device configuration. Bound decoded art, not original bytes. */
private object Postcards : LruCache<Int, ImageBitmap>(9 * 1024 * 1024) {
    override fun sizeOf(key: Int, value: ImageBitmap) = value.width * value.height * 4
}

@Composable
private fun postcard(@androidx.annotation.DrawableRes id: Int, small: Boolean): ImageBitmap? {
    val cacheKey = if (small) -id else id
    val resources = LocalContext.current.applicationContext.resources
    return key(cacheKey) {
        // The reader and Settings can reuse the scene already decoded for Today.
        val image by produceState(Postcards.get(id) ?: if (small) Postcards.get(cacheKey) else null) {
            if (value == null) value = withContext(Dispatchers.IO) {
                val options = BitmapFactory.Options().apply { inSampleSize = if (small) 4 else 1 }
                BitmapFactory.decodeResource(resources, id, options)?.asImageBitmap()?.also { Postcards.put(cacheKey, it) }
            }
        }
        image
    }
}

internal const val SCENE_LOADING = "scene-loading"

/** Draw only during an interaction. The static end state is complete with animator scale set to zero. */
@Composable
internal fun SceneArt(
    modifier: Modifier, preview: Edition? = null,
    fraction: Float = 0f, replay: Int = 0, miniature: Boolean = false, protectText: Boolean = false
) {
    val edition = preview ?: LocalEdition.current
    val night = LocalNight.current
    val scene = edition.setting
    val canvas = MaterialTheme.colorScheme.background
    val id = if (night) scene.night else scene.daylight
    val resolved = postcard(id, miniature)
    // Preview the chosen thumbnail immediately while the full image decodes.
    val image = resolved ?: if (miniature) null else Postcards.get(-id)
    val progress = animateFloatAsState(fraction, tween(600), label = "Sky progress")
    val drift = remember { Animatable(1f) }
    var previous by remember { mutableFloatStateOf(fraction) }
    var lastReplay by remember { mutableIntStateOf(replay) }
    LaunchedEffect(fraction, replay) {
        val play = fraction > previous || lastReplay != replay
        previous = fraction
        lastReplay = replay
        if (play && !miniature) {
            drift.snapTo(0f)
            drift.animateTo(1f, tween(1500, easing = LinearEasing))
        } else drift.snapTo(1f)
    }
    val mirror = LocalLayoutDirection.current == LayoutDirection.Rtl
    val art = if (resolved == null) Modifier.testTag(SCENE_LOADING) else Modifier
    // Use a single draw pass so a live theme change replaces the bitmap, overlays and tint together.
    Canvas(modifier.clipToBounds().then(if (mirror) Modifier.graphicsLayer { scaleX = -1f } else Modifier).then(art)) {
        val height = (size.width * 9 / 16).roundToInt()
        if (height == 0) return@Canvas
        // Pin 16:9 art to the bottom for large text, center-crop for shallower thumbnails.
        val extra = size.height - height
        val top = if (extra >= 0f) extra else (extra / 2).roundToInt().toFloat()
        inset(0f, top, 0f, extra - top) {
            if (image != null) {
                drawImage(image, dstSize = IntSize(size.width.roundToInt(), height))
            } else {
                val inks = edition.inks(night)
                drawRect(Brush.verticalGradient(listOf(inks.sky, inks.horizon)))
            }
            sceneDetails(scene, night, progress.value, drift.value, protectText)
            if (!miniature) {
                if (protectText) {
                    drawRect(Brush.horizontalGradient(
                        0f to canvas.copy(alpha = .96f), .68f to canvas.copy(alpha = .80f),
                        .95f to canvas.copy(alpha = 0f)))
                } else {
                    drawRect(Brush.horizontalGradient(
                        0f to canvas.copy(alpha = .50f), .38f to canvas.copy(alpha = .33f),
                        .64f to canvas.copy(alpha = 0f)))
                }
                if (extra > 1.dp.toPx()) drawRect(Brush.verticalGradient(
                    0f to canvas, .32f to canvas.copy(alpha = 0f)))
                drawRect(Brush.verticalGradient(.80f to canvas.copy(alpha = 0f), 1f to canvas))
            }
        }
    }
}

private fun DrawScope.sceneDetails(scene: Scenery, night: Boolean, progress: Float, phase: Float, protectText: Boolean) {
    val gold = Color(0xFFFFDC90)
    val width = size.width
    val height = size.height
    if (scene.motion == Motion.SKY) {
        val radius = height * .117f
        val center = if (protectText) {
            Offset(width * (.69f + .04f * progress), height * (.22f - .04f * progress))
        } else Offset(width * (.55f + .12f * progress), height * (.39f - .21f * progress))
        drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = .52f), gold.copy(alpha = 0f)),
            center, radius * 2.2f), radius * 2.2f, center)
        drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFF8DB), Color(0xFFFFBA82)),
            center.y - radius, center.y + radius), radius, center)
    }
    if (night || scene.motion == Motion.SNOW) scene.lights.forEachIndexed { index, (x, y) ->
        val strength = (progress * scene.lights.size - index).coerceIn(0f, 1f)
        if (strength > 0f) {
            val at = Offset(x * width, y * height)
            val radius = height * if (index == scene.lights.lastIndex) .08f else .048f
            drawCircle(Brush.radialGradient(listOf(gold.copy(alpha = .78f * strength),
                gold.copy(alpha = 0f)), at, radius), radius, at)
            drawCircle(Color.White, height * .006f, at, strength * .8f)
        }
    }
    if (phase >= 1f) return
    val alpha = sin(phase * PI).toFloat()
    repeat(if (scene.motion == Motion.SNOW) 55 else 24) { i ->
        val seed = i * .618034f
        val x = (.38f + (seed % 1f) * .62f + .025f * sin(i + 8f * phase)) * width
        val y = ((i * .2473f + phase * .5f) % 1f) * height
        val r = (.003f + .0017f * (i % 4)) * height
        when (scene.motion) {
            Motion.SNOW -> drawCircle(Color.White, r, Offset(x, y), alpha)
            Motion.PETALS -> {
                val at = Offset(x - phase * width * .1f, y)
                rotate(phase * 300f + i * 37f, at) {
                    drawLine(Color(0xFFFFAACD), at, at + Offset(r * 3, 0f), r * 2, androidx.compose.ui.graphics.StrokeCap.Round, alpha = alpha)
                }
            }
            Motion.SKY, Motion.GLINTS -> {
                val at = Offset(x, if (scene.motion == Motion.SKY) .6f * (height - y) else height * .82f - y * .33f)
                val beam = r * (1.2f + sin(i + phase * 15f))
                val tint = if (scene.motion == Motion.SKY) gold else Color.White
                drawLine(tint, at - Offset(beam, 0f), at + Offset(beam, 0f), r, alpha = alpha)
                drawLine(tint, at - Offset(0f, beam), at + Offset(0f, beam), r, alpha = alpha)
            }
        }
    }
}
