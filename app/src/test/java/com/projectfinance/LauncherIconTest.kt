package com.projectfinance

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.projectfinance.ui.MainActivity
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconTest {
    @Test fun launcherLoadsAdaptiveArtworkAndThemedLayerWhereSupported() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawable = context.packageManager.getActivityIcon(ComponentName(context, MainActivity::class.java))
        assertTrue("Launcher must load the adaptive icon, not the old flat drawable", drawable is AdaptiveIconDrawable)
        val icon = drawable as AdaptiveIconDrawable
        if (Build.VERSION.SDK_INT >= 33) assertNotNull("Themed icon layer must resolve on Android 13+", icon.monochrome)

        val sheet = Bitmap.createBitmap(720, 540, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet)
        canvas.drawColor(Color.rgb(240, 245, 243))
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(28, 59, 52)
            textSize = 16f
            textAlign = Paint.Align.CENTER
        }
        val titles = listOf("Android launcher", "Circle", "Squircle", "Rounded square", "Themed light", "Themed dark")
        titles.forEachIndexed { index, title ->
            val left = (index % 3) * 240f + 24f
            val top = (index / 3) * 270f + 20f
            val save = canvas.save()
            canvas.translate(left, top)
            if (index == 0) {
                icon.setBounds(0, 0, 192, 192)
                icon.draw(canvas)
            } else {
                canvas.clipPath(mask(index))
                if (index < 4) {
                    drawLayer(canvas, icon.background)
                    drawLayer(canvas, icon.foreground)
                } else {
                    val dark = index == 5
                    canvas.drawColor(Color.parseColor(if (dark) "#263C34" else "#D5EADD"))
                    val monochrome = (if (Build.VERSION.SDK_INT >= 33) icon.monochrome
                        else context.getDrawable(R.drawable.ic_launcher_monochrome))!!.mutate()
                    monochrome.setTint(Color.parseColor(if (dark) "#B5E5D2" else "#0B5B54"))
                    drawLayer(canvas, monochrome)
                }
            }
            canvas.restoreToCount(save)
            canvas.drawText(title, left + 96f, top + 224f, text)
        }
        val directory = File("build/reports/ui")
        directory.mkdirs()
        val output = File(directory, "launcher-icons-api${Build.VERSION.SDK_INT}.png")
        output.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
        sheet.recycle()
    }

    private fun drawLayer(canvas: Canvas, layer: Drawable) {
        // Adaptive layers extend 25% beyond each edge for launcher masking and motion.
        layer.setBounds(-48, -48, 240, 240)
        layer.draw(canvas)
    }

    private fun mask(index: Int) = Path().apply {
        when (index) {
            1, 4, 5 -> addCircle(96f, 96f, 96f, Path.Direction.CW)
            2 -> {
                moveTo(96f, 0f)
                cubicTo(178f, 0f, 192f, 14f, 192f, 96f)
                cubicTo(192f, 178f, 178f, 192f, 96f, 192f)
                cubicTo(14f, 192f, 0f, 178f, 0f, 96f)
                cubicTo(0f, 14f, 14f, 0f, 96f, 0f)
                close()
            }
            else -> addRoundRect(RectF(0f, 0f, 192f, 192f), 38f, 38f, Path.Direction.CW)
        }
    }
}
