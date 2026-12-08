package com.bytelog.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.discipline.PreLogOverage
import kotlin.math.roundToInt

/**
 * Shown before committing a food log that would push today's calories above the user's daily goal,
 * translating the calorie overage into theorized weight gain (3,500 kcal ≈ 1 lb / 7,700 kcal ≈ 1 kg).
 */
@Composable
fun PreLogOverageDialog(
    foodLabel: String,
    overage: PreLogOverage,
    weightUnit: String,
    onConfirmLog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = cs.error) },
        title = { Text("Over today's calorie goal", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Logging $foodLabel puts you at ${overage.newTotalCalories.roundToInt()} / ${overage.dailyGoal.roundToInt()} kcal (+${overage.overCalories.roundToInt()} kcal over).",
                    fontSize = 14.sp
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(cs.errorContainer.copy(alpha = 0.65f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "THEORIZED WEIGHT GAIN",
                        color = cs.onErrorContainer,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Text(
                        overage.formattedGain(weightUnit),
                        color = cs.onErrorContainer,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Based on 3,500 kcal ≈ 1 lb (7,700 kcal ≈ 1 kg) surplus",
                        color = cs.onErrorContainer.copy(alpha = 0.8f),
                        fontSize = 11.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmLog,
                colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError)
            ) {
                Text("Log anyway", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Skip it", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
