package com.bytelog.wear.tile

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.wear.protolayout.DeviceParametersBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.expression.VersionBuilders
import androidx.wear.tiles.renderer.TileRenderer
import com.bytelog.wear.shared.WearTodaySummary
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

/**
 * Builds the Material 3 tile layout and inflates it with the real Tiles renderer on a round
 * 227dp screen. With -Pbytelog.screenshots=/dir it also saves the render as a PNG.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w227dp-h227dp-round-watch-xhdpi")
class NiblTileRenderTest {

    private fun device(): DeviceParametersBuilders.DeviceParameters {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dm = ctx.resources.displayMetrics
        return DeviceParametersBuilders.DeviceParameters.Builder()
            .setScreenWidthDp((dm.widthPixels / dm.density).toInt())
            .setScreenHeightDp((dm.heightPixels / dm.density).toInt())
            .setScreenDensity(dm.density)
            .setScreenShape(DeviceParametersBuilders.SCREEN_SHAPE_ROUND)
            .setDevicePlatform(DeviceParametersBuilders.DEVICE_PLATFORM_WEAR_OS)
            .setRendererSchemaVersion(VersionBuilders.VersionInfo.Builder().setMajor(1).setMinor(500).build())
            .build()
    }

    private fun render(name: String, summary: WearTodaySummary) {
        val controller: ServiceController<NiblTileService> = Robolectric.buildService(NiblTileService::class.java).create()
        val service = controller.get()
        val root = service.buildTileLayout(service, device(), summary)
        assertNotNull(root)

        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dm = ctx.resources.displayMetrics
        val parent = FrameLayout(ctx)
        val renderer = TileRenderer(ctx, Executors.newSingleThreadExecutor()) { }
        val future = renderer.inflateAsync(Layout.Builder().setRoot(root).build(), service.tileResources(), parent)
        repeat(20) { shadowOf(Looper.getMainLooper()).idle(); if (future.isDone) return@repeat; Thread.sleep(50) }
        val view: View = future.get()
        assertNotNull(view)

        val dir = System.getProperty("bytelog.screenshots") ?: return
        val w = dm.widthPixels; val h = dm.heightPixels
        // Robolectric can't run TextView auto-sizing (used by the big Material 3 data-card titles),
        // so pin those to their largest preset for the preview image only.
        fun pinAutoSize(v: View) {
            if (v is android.widget.TextView && !v.textSize.isFinite()) {
                v.setAutoSizeTextTypeWithDefaults(android.widget.TextView.AUTO_SIZE_TEXT_TYPE_NONE)
                v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 30f)
            }
            (v as? android.view.ViewGroup)?.let { g -> for (i in 0 until g.childCount) pinAutoSize(g.getChildAt(i)) }
        }
        pinAutoSize(parent)
        parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).apply { drawColor(Color.BLACK); parent.draw(this) }
        val round = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        Canvas(round).drawCircle(w / 2f, h / 2f, minOf(w, h) / 2f, paint)
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { round.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun tileRendersUnderGoal() = render(
        "wear_tile",
        WearTodaySummary(eaten = 1260, goal = 2100, protein = 92, proteinGoal = 150, waterOz = 40f, waterGoalOz = 100f)
    )

    @Test
    fun tileRendersOverGoal() = render(
        "wear_tile_over",
        WearTodaySummary(eaten = 2350, goal = 2100, protein = 160, proteinGoal = 150, waterOz = 100f, waterGoalOz = 100f)
    )
}
