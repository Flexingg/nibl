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
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.types.argb as m3Argb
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
 * Wear OS Tile ("widget") for Pixel Watch: automatically adapts to the watch's Material 3
 * dynamic Color theme / watch face on Wear OS 6+ (falling back to Nibl's tomato palette),
 * showing today's calorie ring, remaining calories, P/C/F macros, and one-tap buttons
 * to Ask Sparky by voice, Log Food by voice, or open Nibl.
 */
class NiblTileService : TileService() {

    companion object {
        private const val RESOURCES_VERSION = "2"
        private const val ID_IC_MIC = "ic_mic"
        private const val ID_IC_SEARCH = "ic_search"

        // Semantic macro colors stay recognizable across any watch theme
        private const val COLOR_PROTEIN = 0xFF8CCDFF.toInt()
        private const val COLOR_CARBS = 0xFFF5C46B.toInt()
        private const val COLOR_FAT = 0xFFFFB1C1.toInt()

        private val FallbackTileColorScheme = ColorScheme(
            primary = 0xFFF2542D.toInt().m3Argb,
            primaryDim = 0xFFFFB4A1.toInt().m3Argb,
            primaryContainer = 0xFF862200.toInt().m3Argb,
            onPrimary = 0xFFFFFFFF.toInt().m3Argb,
            onPrimaryContainer = 0xFFFFDBD1.toInt().m3Argb,
            secondary = 0xFF8CCDFF.toInt().m3Argb,
            secondaryDim = 0xFF5FA8E0.toInt().m3Argb,
            secondaryContainer = 0xFF004B70.toInt().m3Argb,
            onSecondary = 0xFF001D32.toInt().m3Argb,
            onSecondaryContainer = 0xFFCDE5FF.toInt().m3Argb,
            tertiary = 0xFFF5C46B.toInt().m3Argb,
            tertiaryDim = 0xFFD8A850.toInt().m3Argb,
            tertiaryContainer = 0xFF534619.toInt().m3Argb,
            onTertiary = 0xFF261900.toInt().m3Argb,
            onTertiaryContainer = 0xFFF5E1A7.toInt().m3Argb,
            surfaceContainerLow = 0xFF171110.toInt().m3Argb,
            surfaceContainer = 0xFF1F1715.toInt().m3Argb,
            surfaceContainerHigh = 0xFF2D221F.toInt().m3Argb,
            onSurface = 0xFFF1DFDA.toInt().m3Argb,
            onSurfaceVariant = 0xFFC5B1AB.toInt().m3Argb,
            outline = 0xFFA08C87.toInt().m3Argb,
            outlineVariant = 0xFF53433F.toInt().m3Argb,
            background = 0xFF000000.toInt().m3Argb,
            onBackground = 0xFFF1DFDA.toInt().m3Argb,
            error = 0xFFFF897D.toInt().m3Argb,
            errorDim = 0xFFFFB4AB.toInt().m3Argb,
            errorContainer = 0xFF93000A.toInt().m3Argb,
            onError = 0xFF690005.toInt().m3Argb,
            onErrorContainer = 0xFFFFDAD6.toInt().m3Argb
        )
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
    ): LayoutElementBuilders.LayoutElement = materialScope(
        context = context,
        deviceConfiguration = deviceParams,
        allowDynamicTheme = true,
        defaultColorScheme = FallbackTileColorScheme
    ) {
        val primary = colorScheme.primary.prop
        val primaryDim = colorScheme.primaryDim.prop
        val onPrimary = colorScheme.onPrimary.prop
        val surfaceHigh = colorScheme.surfaceContainerHigh.prop
        val onSurface = colorScheme.onSurface.prop
        val onSurfaceVariant = colorScheme.onSurfaceVariant.prop
        val errorColor = colorScheme.error.prop

        val heroText = if (s.over > 0) "+${s.over} over" else "${s.left} left"
        val subText = "${s.eaten} / ${s.goal} kcal"

        val progressRing = CircularProgressIndicator.Builder()
            .setProgress(s.calorieProgress)
            .setStartAngle(-145f)
            .setEndAngle(145f)
            .setStrokeWidth(dp(5f))
            .setCircularProgressIndicatorColors(
                ProgressIndicatorColors(
                    if (s.over > 0) errorColor else primary,
                    surfaceHigh
                )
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
                            .setColor(primaryDim)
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
                            .setColor(if (s.over > 0) errorColor else onSurface)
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
                            .setColor(onSurfaceVariant)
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
                    bgColor = primary,
                    fgColor = onPrimary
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
                    bgColor = surfaceHigh,
                    fgColor = onSurface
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

        EdgeContentLayout.Builder(deviceParams)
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
        bgColor: androidx.wear.protolayout.ColorBuilders.ColorProp,
        fgColor: androidx.wear.protolayout.ColorBuilders.ColorProp
    ): LayoutElementBuilders.LayoutElement =
        Box.Builder()
            .setModifiers(
                Modifiers.Builder()
                    .setClickable(launchClickable(context, id, action))
                    .setBackground(
                        Background.Builder()
                            .setColor(bgColor)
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
                            .setColorFilter(
                                LayoutElementBuilders.ColorFilter.Builder()
                                    .setTint(fgColor)
                                    .build()
                            )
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
                                    .setColor(fgColor)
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
