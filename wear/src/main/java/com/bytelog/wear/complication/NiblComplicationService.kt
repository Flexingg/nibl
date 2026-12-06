package com.bytelog.wear.complication

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.bytelog.wear.MainActivity
import com.bytelog.wear.R
import com.bytelog.wear.data.WearSummaryStore
import com.bytelog.wear.shared.WearTodaySummary

/**
 * Watch face complication for Salt: displays today's calorie progress arc / remaining calories
 * right on the Pixel Watch face, and taps open directly into the Salt Wear app.
 */
class NiblComplicationService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? {
        val sample = WearTodaySummary(eaten = 1280, goal = 2000, protein = 112, carbs = 124, fat = 38)
        return buildData(type, sample, tapAction = null)
    }

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        val summary = WearSummaryStore.load(applicationContext)
        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_START_ACTION, MainActivity.ACTION_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val tapAction = PendingIntent.getActivity(
            applicationContext,
            request.complicationInstanceId,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return buildData(request.complicationType, summary, tapAction)
    }

    private fun buildData(
        type: ComplicationType,
        summary: WearTodaySummary,
        tapAction: PendingIntent?
    ): ComplicationData? {
        val icon = MonochromaticImage.Builder(
            Icon.createWithResource(this, R.drawable.ic_complication_salt)
        ).build()
        val label = if (summary.over > 0) "+${summary.over}" else "${summary.left}"
        val contentDesc = PlainComplicationText.Builder(
            "Salt: ${summary.eaten} of ${summary.goal} calories, ${summary.left} left"
        ).build()

        return when (type) {
            ComplicationType.RANGED_VALUE -> {
                val max = summary.goal.coerceAtLeast(1).toFloat()
                val value = summary.eaten.toFloat().coerceIn(0f, max)
                RangedValueComplicationData.Builder(
                    value = value,
                    min = 0f,
                    max = max,
                    contentDescription = contentDesc
                )
                    .setText(PlainComplicationText.Builder(label).build())
                    .setTitle(PlainComplicationText.Builder("kcal").build())
                    .setMonochromaticImage(icon)
                    .setTapAction(tapAction)
                    .build()
            }
            ComplicationType.SHORT_TEXT -> {
                ShortTextComplicationData.Builder(
                    text = PlainComplicationText.Builder(label).build(),
                    contentDescription = contentDesc
                )
                    .setTitle(PlainComplicationText.Builder("left").build())
                    .setMonochromaticImage(icon)
                    .setTapAction(tapAction)
                    .build()
            }
            else -> null
        }
    }
}
