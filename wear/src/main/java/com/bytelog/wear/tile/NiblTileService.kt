package com.bytelog.wear.tile

import android.content.Context
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.weight
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.TimelineBuilders.TimelineEntry
import androidx.wear.protolayout.material3.ButtonDefaults.filledTonalButtonColors
import androidx.wear.protolayout.material3.CardColors
import androidx.wear.protolayout.material3.CardDefaults.filledVariantCardColors
import androidx.wear.protolayout.material3.ColorScheme
import androidx.wear.protolayout.material3.ProgressIndicatorColors
import androidx.wear.protolayout.material3.buttonGroup
import androidx.wear.protolayout.material3.circularProgressIndicator
import androidx.wear.protolayout.material3.graphicDataCard
import androidx.wear.protolayout.material3.icon
import androidx.wear.protolayout.material3.iconButton
import androidx.wear.protolayout.material3.iconEdgeButton
import androidx.wear.protolayout.material3.materialScope
import androidx.wear.protolayout.material3.primaryLayout
import androidx.wear.protolayout.material3.text
import androidx.wear.protolayout.material3.textDataCard
import androidx.wear.protolayout.material3.Typography
import androidx.wear.protolayout.modifiers.LayoutModifier
import androidx.wear.protolayout.modifiers.contentDescription
import androidx.wear.protolayout.types.argb
import androidx.wear.protolayout.types.layoutString
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.bytelog.wear.MainActivity
import com.bytelog.wear.R
import com.bytelog.wear.data.WearSummaryStore
import com.bytelog.wear.shared.WearTodaySummary
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlin.math.roundToInt

/**
 * Wear OS Tile for Pixel Watch, built with ProtoLayout Material 3 Expressive. It follows the
 * watch's dynamic color theme on Wear OS 6+ (falling back to Salt's tomato palette) and lays
 * out like the system tiles: a hero data card with the calorie ring, a water card plus a
 * voice "Log food" button beneath it, and an edge-hugging button to ask the assistant.
 */
class NiblTileService : TileService() {

    companion object {
        private const val RESOURCES_VERSION = "3"
        private const val ID_IC_MIC = "ic_mic"
        private const val ID_IC_SPARKLE = "ic_sparkle"

        // Water keeps the same fixed teal as the app's water tile (NiblTones.Water)
        private const val COLOR_WATER_CONTAINER = 0xFF0B5A54.toInt()
        private const val COLOR_WATER_CONTENT = 0xFFDDFFF8.toInt()
        private const val COLOR_WATER_ACCENT = 0xFF8EF1E1.toInt()

        // Mirrors the app's fallback tonal scheme (seeded from Salt tomato)
        private val FallbackTileColorScheme = ColorScheme(
            primary = 0xFFFFB4A1.toInt().argb,
            primaryDim = 0xFFF2876B.toInt().argb,
            primaryContainer = 0xFF8C2A12.toInt().argb,
            onPrimary = 0xFF5C1500.toInt().argb,
            onPrimaryContainer = 0xFFFFDBD1.toInt().argb,
            secondary = 0xFFE7BDB2.toInt().argb,
            secondaryDim = 0xFFC9A197.toInt().argb,
            secondaryContainer = 0xFF5D3F36.toInt().argb,
            onSecondary = 0xFF442A22.toInt().argb,
            onSecondaryContainer = 0xFFFFDBD1.toInt().argb,
            tertiary = 0xFFDDC48C.toInt().argb,
            tertiaryDim = 0xFFC0A870.toInt().argb,
            tertiaryContainer = 0xFF574500.toInt().argb,
            onTertiary = 0xFF3D2F04.toInt().argb,
            onTertiaryContainer = 0xFFFAE0A6.toInt().argb,
            surfaceContainerLow = 0xFF1A1110.toInt().argb,
            surfaceContainer = 0xFF261D1B.toInt().argb,
            surfaceContainerHigh = 0xFF332825.toInt().argb,
            onSurface = 0xFFF1DFDA.toInt().argb,
            onSurfaceVariant = 0xFFD8C2BC.toInt().argb,
            outline = 0xFFA08C87.toInt().argb,
            outlineVariant = 0xFF53433F.toInt().argb,
            background = 0xFF000000.toInt().argb,
            onBackground = 0xFFF1DFDA.toInt().argb,
            error = 0xFFFFB4AB.toInt().argb,
            errorDim = 0xFFFF897D.toInt().argb,
            errorContainer = 0xFF93000A.toInt().argb,
            onError = 0xFF690005.toInt().argb,
            onErrorContainer = 0xFFFFDAD6.toInt().argb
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
    ): ListenableFuture<ResourceBuilders.Resources> = Futures.immediateFuture(tileResources())

    internal fun tileResources(): ResourceBuilders.Resources =
        ResourceBuilders.Resources.Builder()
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
                ID_IC_SPARKLE,
                ResourceBuilders.ImageResource.Builder()
                    .setAndroidResourceByResId(
                        ResourceBuilders.AndroidImageResourceByResId.Builder()
                            .setResourceId(R.drawable.ic_sparkle)
                            .build()
                    )
                    .build()
            )
            .build()

    internal fun buildTileLayout(
        context: Context,
        deviceParams: DeviceParameters,
        s: WearTodaySummary
    ): LayoutElementBuilders.LayoutElement = materialScope(
        context = context,
        deviceConfiguration = deviceParams,
        allowDynamicTheme = true,
        defaultColorScheme = FallbackTileColorScheme
    ) {
        val over = s.over > 0
        val pct = if (s.goal > 0) (s.eaten * 100f / s.goal).roundToInt() else 0

        // Hero: calorie ring + remaining kcal, in the (dynamic) primary container color
        val calorieColors = if (over) {
            CardColors(
                backgroundColor = colorScheme.errorContainer,
                titleColor = colorScheme.onErrorContainer,
                contentColor = colorScheme.onErrorContainer,
                graphicProgressIndicatorColors = ProgressIndicatorColors(
                    indicatorColor = colorScheme.error,
                    trackColor = colorScheme.outlineVariant
                )
            )
        } else {
            filledVariantCardColors()
        }

        // Water keeps its fixed teal so it matches the app's water tile
        val waterColors = CardColors(
            backgroundColor = COLOR_WATER_CONTAINER.argb,
            titleColor = COLOR_WATER_CONTENT.argb,
            contentColor = COLOR_WATER_ACCENT.argb
        )
        val waterOz = s.waterOz.roundToInt()
        val waterGoalOz = s.waterGoalOz.roundToInt()

        primaryLayout(
            titleSlot = { text("Salt · ${pct}%".layoutString) },
            mainSlot = {
                Column.Builder()
                    .setWidth(expand())
                    .setHeight(expand())
                    .addContent(
                        graphicDataCard(
                            onClick = launchClickable(context, "open_home", MainActivity.ACTION_HOME),
                            modifier = LayoutModifier.contentDescription(
                                (if (over) "${s.over} calories over goal" else "${s.left} calories left") + ", ${s.protein} grams protein"
                            ),
                            height = weight(1f),
                            colors = calorieColors,
                            title = { text("%,d".format(if (over) s.over else s.left).layoutString, typography = Typography.NUMERAL_EXTRA_SMALL) },
                            // Protein rides along under the calories, now that the smaller text leaves room for it
                            content = { text(((if (over) "kcal over" else "kcal left") + " · ${s.protein}g P").layoutString, typography = Typography.LABEL_SMALL) },
                            graphic = {
                                circularProgressIndicator(staticProgress = s.calorieProgress)
                            }
                        )
                    )
                    .addContent(Spacer.Builder().setHeight(dp(4f)).build())
                    .addContent(
                        buttonGroup(height = weight(1f)) {
                            buttonGroupItem {
                                textDataCard(
                                    onClick = launchClickable(context, "open_home_water", MainActivity.ACTION_HOME),
                                    modifier = LayoutModifier.contentDescription("$waterOz of $waterGoalOz ounces of water"),
                                    width = expand(),
                                    height = expand(),
                                    colors = waterColors,
                                    // Small enough to read whole: "40/100" over "oz water"
                                    title = { text("$waterOz/$waterGoalOz".layoutString, typography = Typography.LABEL_LARGE) },
                                    content = { text("oz water".layoutString, typography = Typography.LABEL_SMALL) }
                                )
                            }
                            buttonGroupItem {
                                iconButton(
                                    onClick = launchClickable(context, "btn_log_food", MainActivity.ACTION_LOG_FOOD),
                                    modifier = LayoutModifier.contentDescription("Log food by voice"),
                                    width = expand(),
                                    height = expand(),
                                    shape = shapes.large,
                                    colors = filledTonalButtonColors(),
                                    iconContent = { icon(ID_IC_MIC) }
                                )
                            }
                        }
                    )
                    .build()
            },
            bottomSlot = {
                iconEdgeButton(
                    onClick = launchClickable(context, "btn_ask_assistant", MainActivity.ACTION_ASK_ASSISTANT),
                    modifier = LayoutModifier.contentDescription(context.getString(com.bytelog.wear.R.string.ask_assistant)),
                    iconContent = { icon(ID_IC_SPARKLE) }
                )
            }
        )
    }

    internal fun launchClickable(context: Context, id: String, startAction: String): Clickable =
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
