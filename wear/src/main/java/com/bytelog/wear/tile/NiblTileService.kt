package com.bytelog.wear.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.Image
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_CENTER
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ModifiersBuilders.Background
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ModifiersBuilders.Corner
import androidx.wear.protolayout.ModifiersBuilders.Modifiers
import androidx.wear.protolayout.ModifiersBuilders.Padding
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.TimelineBuilders.TimelineEntry
import androidx.wear.protolayout.material.CircularProgressIndicator
import androidx.wear.protolayout.material.ProgressIndicatorColors
import androidx.wear.protolayout.material.layouts.EdgeContentLayout
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.bytelog.wear.MainActivity
import com.bytelog.wear.R
import com.bytelog.wear.data.WearSummaryStore
import com.bytelog.wear.shared.WearTodaySummary
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Wear OS Tile ("widget") for Pixel Watch: shows today's calorie ring, remaining calories,
 * P/C/F macros at a glance, and one-tap buttons to Ask Sparky by voice, Log Food by voice,
 * or open the Nibl watch app.
 */
class NiblTileService : TileService() {

    companion object {
        private const val RESOURCES_VERSION = "1"
        private const val ID_IC_MIC = "ic_mic"
        private const val ID_IC_SEARCH = "ic_search"

        private const val COLOR_TOMATO = 0xFFF2542D.toInt()
        private const val COLOR_TOMATO_SOFT = 0xFFFFB4A1.toInt()
        private const val COLOR_SURFACE = 0xFF271D1B.toInt()
        private const val COLOR_TRACK = 0xFF332623.toInt()
        private const val COLOR_CREAM = 0xFFF1DFDA.toInt()
        private const val COLOR_MUTED = 0xFFC5B1AB.toInt()
        private const val COLOR_PROTEIN = 0xFF8CCDFF.toInt()
        private const val COLOR_CARBS = 0xFFF5C46B.toInt()
        private const val COLOR_FAT = 0xFFFFB1C1.toInt()
        private const val COLOR_WHITE = 0xFFFFFFFF.toInt()
    }

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val summary = WearSummaryStore.load(applicationContext)
        val layout = buildTileLayout(applicationContext, requestParams.deviceConfiguration, summary)

        val tile = TileBuilders.Tile.Builder()
            .setResourcesVersion(RESOURCES_VERSION)
            .setFreshnessIntervalMillis(15 * 60_000L)
            .setTileTimeline(
                Timeline.Builder()
                    .addTimelineEntry(
                        TimelineEntry.Builder()
                            .setLayout(Layout.Builder().setRoot(layout).build())
                            .build()
                    )
                    .build()
            )
            .build()

        return Futures.immediateFuture(tile)
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> {
        val resources = ResourceBuilders.Resources.Builder()
            .setVersion(RESOURCES_VERSION)
            .addIdToImageMapping(
                ID_IC_MIC,
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(
                        ResourceBuilders.AndroidImageResourceByResId.Builder()
                            .setResourceId(R.drawable.ic_mic)
                            .build()
                    )
                    .build()
            )
            .addIdToImageMapping(
                ID_IC_SEARCH,
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(
                        ResourceBuilders.AndroidImageResourceByResId.Builder()
                            .setResourceId(R.drawable.ic_search)
                            .build()
                    )
                    .build()
            )
            .build()
        return Futures.immediateFuture(resources)
    }

    private fun buildTileLayout(
        context: Context,
        deviceParams: DeviceParameters,
        s: WearTodaySummary
    ): LayoutElementBuilders.LayoutElement {
        val heroText = if (s.over > 0) "+${s.over} over" else "${s.left} left"
        val subText = "${s.eaten} / ${s.goal} kcal"

        val progressRing = CircularProgressIndicator.Builder()
            .setProgress(s.calorieProgress)
            .setStartAngle(-145f)
            .setEndAngle(145f)
            .setStrokeWidth(dp(5f))
            .setCircularProgressIndicatorColors(
                ProgressIndicatorColors(argb(COLOR_TOMATO), argb(COLOR_TRACK))
            )
            .build()

        val summaryBlock = Column.Builder()
            .setWidth(wrap())
            .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
            .setModifiers(
                Modifiers.Builder()
                    .setClickable(launchClickable(context, "open_home", MainActivity.ACTION_HOME))
                    .setPadding(Padding.Builder().setTop(dp(4f)).setBottom(dp(6f)).build())
                    .build()
            )
            .addContent(
                Text.Builder()
                    .setText("NIBL")
                    .setFontStyle(
                        FontStyle.Builder()
                            .setSize(sp(11f))
                            .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                            .setColor(argb(COLOR_TOMATO_SOFT))
                            .build()
                    )
                    .build()
            )
            .addContent(Spacer.Builder().setHeight(dp(2f)).build())
            .addContent(
                Text.Builder()
                    .setText(heroText)
                    .setFontStyle(
                        FontStyle.Builder()
                            .setSize(sp(24f))
                            .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                            .setColor(argb(COLOR_CREAM))
                            .build()
                    )
                    .build()
            )
            .addContent(
                Text.Builder()
                    .setText(subText)
                    .setFontStyle(
                        FontStyle.Builder()
                            .setSize(sp(12f))
                            .setColor(argb(COLOR_MUTED))
                            .build()
                    )
                    .build()
            )
            .addContent(Spacer.Builder().setHeight(dp(6f)).build())
            .addContent(
                Row.Builder()
                    .setVerticalAlignment(VERTICAL_ALIGN_CENTER)
                    .addContent(macroLabel("P ${s.protein}g", COLOR_PROTEIN))
                    .addContent(Spacer.Builder().setWidth(dp(8f)).build())
                    .addContent(macroLabel("C ${s.carbs}g", COLOR_CARBS))
                    .addContent(Spacer.Builder().setWidth(dp(8f)).build())
                    .addContent(macroLabel("F ${s.fat}g", COLOR_FAT))
                    .build()
            )
            .build()

        val buttonsRow = Row.Builder()
            .setWidth(wrap())
            .setVerticalAlignment(VERTICAL_ALIGN_CENTER)
            .addContent(
                tilePillButton(
                    context = context,
                    id = "btn_ask_sparky",
                    action = MainActivity.ACTION_ASK_SPARKY,
                    iconId = ID_IC_MIC,
                    label = "Sparky",
                    bgColor = COLOR_TOMATO,
                    fgColor = COLOR_WHITE
                )
            )
            .addContent(Spacer.Builder().setWidth(dp(8f)).build())
            .addContent(
                tilePillButton(
                    context = context,
                    id = "btn_log_food",
                    action = MainActivity.ACTION_LOG_FOOD,
                    iconId = ID_IC_SEARCH,
                    label = "Log",
                    bgColor = COLOR_SURFACE,
                    fgColor = COLOR_CREAM
                )
            )
            .build()

        val body = Column.Builder()
            .setWidth(expand())
            .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
            .addContent(summaryBlock)
            .addContent(Spacer.Builder().setHeight(dp(6f)).build())
            .addContent(buttonsRow)
            .build()

        return EdgeContentLayout.Builder(deviceParams)
            .setResponsiveContentInsetEnabled(true)
            .setEdgeContent(progressRing)
            .setContent(body)
            .build()
    }

    private fun macroLabel(text: String, color: Int): LayoutElementBuilders.LayoutElement =
        Text.Builder()
            .setText(text)
            .setFontStyle(
                FontStyle.Builder()
                    .setSize(sp(12f))
                    .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                    .setColor(argb(color))
                    .build()
            )
            .build()

    private fun tilePillButton(
        context: Context,
        id: String,
        action: String,
        iconId: String,
        label: String,
        bgColor: Int,
        fgColor: Int
    ): LayoutElementBuilders.LayoutElement =
        Box.Builder()
            .setModifiers(
                Modifiers.Builder()
                    .setClickable(launchClickable(context, id, action))
                    .setBackground(
                        Background.Builder()
                            .setColor(argb(bgColor))
                            .setCorner(Corner.Builder().setRadius(dp(18f)).build())
                            .build()
                    )
                    .setPadding(
                        Padding.Builder()
                            .setStart(dp(10f))
                            .setEnd(dp(12f))
                            .setTop(dp(8f))
                            .setBottom(dp(8f))
                            .build()
                    )
                    .build()
            )
            .addContent(
                Row.Builder()
                    .setVerticalAlignment(VERTICAL_ALIGN_CENTER)
                    .addContent(
                        Image.Builder()
                            .setResourceId(iconId)
                            .setWidth(dp(15f))
                            .setHeight(dp(15f))
                            .build()
                    )
                    .addContent(Spacer.Builder().setWidth(dp(4f)).build())
                    .addContent(
                        Text.Builder()
                            .setText(label)
                            .setFontStyle(
                                FontStyle.Builder()
                                    .setSize(sp(12f))
                                    .setWeight(LayoutElementBuilders.FONT_WEIGHT_BOLD)
                                    .setColor(argb(fgColor))
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .build()

    private fun launchClickable(context: Context, id: String, startAction: String): Clickable =
        Clickable.Builder()
            .setId(id)
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(context.packageName)
                            .setClassName(MainActivity::class.java.name)
                            .addKeyToExtraMapping(
                                MainActivity.EXTRA_START_ACTION,
                                ActionBuilders.AndroidStringExtra.Builder()
                                    .setValue(startAction)
                                    .build()
                            )
                            .build()
                    )
                    .build()
            )
            .build()
}
