package dev.gaurav.dailyrhythm

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 33], qualifiers = "en-rUS-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconTest {
    @Test fun installedIconHasVisibleArtworkAndSupportsThemedLaunchers() {
        val app: Application = RuntimeEnvironment.getApplication()
        // Resolve the merged manifest so a rename cannot leave a working but unused drawable.
        val icon = app.getDrawable(app.applicationInfo.icon) as AdaptiveIconDrawable
        assertNotNull(icon.background)
        assertNotNull(icon.foreground)
        val sdk = Build.VERSION.SDK_INT
        val colors = render(icon, "launcher-$sdk")
        assertTrue("The mark should stand out from its background", colors.count { Color.alpha(it) == 255 } > 1)
        if (sdk >= 33) {
            val mask = render(requireNotNull(icon.monochrome), "launcher-mask-$sdk")
            assertTrue("The launcher mask needs ink and transparent areas",
                mask.any { Color.alpha(it) == 255 } && mask.any { Color.alpha(it) == 0 })
        }
    }

    private fun render(drawable: Drawable, name: String): Set<Int> {
        val size = 216
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        try {
            drawable.setBounds(0, 0, size, size)
            drawable.draw(Canvas(bitmap))
            val file = File("build/reports/quiet-native/$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val pixels = IntArray(size * size)
            bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
            return pixels.toSet()
        } finally {
            bitmap.recycle()
        }
    }
}
