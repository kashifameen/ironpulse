package com.ironpulse.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.testTag
import com.ironpulse.app.data.PlateMath
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.data.ProgressiveOverloadEngine
import com.ironpulse.app.ui.theme.AmberSecondary
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.ElectricBlue
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary

private data class PlateSpec(val weight: Double, val color: Color, val heightFraction: Float)

@Composable
fun PlateCalculatorDialog(
    initialWeight: Double,
    weightUnit: String,
    defaultBarWeight: Double,
    onDismiss: () -> Unit,
    platesOwned: List<Double> = emptyList(),
    onPlatesOwnedChange: ((List<Double>) -> Unit)? = null,
) {
    val isLb = weightUnit.equals("lb", ignoreCase = true)
    val defaultBar = if (isLb) 45.0 else defaultBarWeight
    var barWeight by remember { mutableDoubleStateOf(defaultBar) }
    var targetText by remember {
        mutableStateOf(ProgressiveOverloadEngine.formatWeight(initialWeight.coerceAtLeast(defaultBar)))
    }

    val target = targetText.toDoubleOrNull() ?: defaultBar
    val standardPlates = if (isLb) {
        listOf(
            PlateSpec(45.0, ElectricBlue, 1.0f),
            PlateSpec(35.0, AmberSecondary, 0.90f),
            PlateSpec(25.0, EmeraldPr, 0.80f),
            PlateSpec(10.0, Color(0xFFE2E8F0), 0.65f),
            PlateSpec(5.0, CoralPrimary, 0.52f),
            PlateSpec(2.5, Color(0xFF94A3B8), 0.42f),
        )
    } else {
        listOf(
            PlateSpec(25.0, CoralPrimary, 1.0f),
            PlateSpec(20.0, ElectricBlue, 0.96f),
            PlateSpec(15.0, AmberSecondary, 0.86f),
            PlateSpec(10.0, EmeraldPr, 0.76f),
            PlateSpec(5.0, Color(0xFFE2E8F0), 0.62f),
            PlateSpec(2.5, Color(0xFF64748B), 0.50f),
            PlateSpec(1.25, Color(0xFF94A3B8), 0.40f),
        )
    }
    // Only the plates this gym has; nothing ticked (or a leftover list in the other unit) means all.
    val usable = PlateMath.usablePlates(isLb, platesOwned)
    val load = remember(target, barWeight, usable) { PlateMath.load(target, barWeight, usable) }
    val perSidePlates = load.perSide.map { w -> standardPlates.first { kotlin.math.abs(it.weight - w) < 1e-6 } }
    val loadedTotal = load.total

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Barbell Plate Calculator", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = targetText,
                    onValueChange = { targetText = it },
                    label = { Text("Target Total Weight ($weightUnit)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val barOptions = if (isLb) listOf(45.0, 35.0, 15.0) else listOf(20.0, 15.0, 10.0)
                    barOptions.forEach { b ->
                        FilterChip(
                            selected = barWeight == b,
                            onClick = { barWeight = b },
                            label = { Text("Bar ${b.toInt()}$weightUnit", fontSize = 11.sp) },
                        )
                    }
                }

                // Visual Barbell Drawing
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .background(SurfaceElevated, RoundedCornerShape(12.dp))
                        .padding(10.dp)
                ) {
                    val cy = size.height / 2f
                    // Steel bar shaft
                    drawRoundRect(
                        color = Color(0xFFCBD5E1),
                        topLeft = Offset(0f, cy - 6f),
                        size = Size(size.width, 12f),
                        cornerRadius = CornerRadius(4f, 4f),
                    )
                    // Inner collars
                    val leftCollarX = size.width * 0.34f
                    val rightCollarX = size.width * 0.66f
                    drawRect(Color(0xFF94A3B8), Offset(leftCollarX, cy - 16f), Size(8f, 32f))
                    drawRect(Color(0xFF94A3B8), Offset(rightCollarX - 8f, cy - 16f), Size(8f, 32f))

                    // Draw plates outward from collars
                    val plateW = 14f
                    val gap = 3f
                    perSidePlates.forEachIndexed { idx, plate ->
                        val h = size.height * 0.85f * plate.heightFraction
                        val top = cy - h / 2f
                        val rX = rightCollarX + 4f + idx * (plateW + gap)
                        val lX = leftCollarX - 4f - plateW - idx * (plateW + gap)
                        drawRoundRect(plate.color, Offset(rX, top), Size(plateW, h), CornerRadius(3f, 3f))
                        drawRoundRect(plate.color, Offset(lX, top), Size(plateW, h), CornerRadius(3f, 3f))
                    }
                }

                val summary = if (perSidePlates.isEmpty()) {
                    "Empty bar (${ProgressiveOverloadEngine.formatWeight(barWeight)} $weightUnit)"
                } else {
                    val grouped = perSidePlates.groupingBy { it.weight }.eachCount()
                        .entries.joinToString(" + ") { (w, count) ->
                            "${count}×${ProgressiveOverloadEngine.formatWeight(w)}"
                        }
                    "Load PER SIDE: $grouped $weightUnit"
                }

                Text(summary, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "Total loaded: ${ProgressiveOverloadEngine.formatWeight(loadedTotal)} $weightUnit",
                    color = TextMuted,
                    fontSize = 12.sp,
                )

                if (!load.exact && target > barWeight) {
                    Text(
                        "${ProgressiveOverloadEngine.formatWeight(target)} $weightUnit can't be made with these plates. Nearest:",
                        color = AmberSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("plates_cannot_make"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOfNotNull(load.nearestBelow, load.nearestAbove).distinct().forEach { near ->
                            FilterChip(
                                selected = false,
                                onClick = { targetText = ProgressiveOverloadEngine.formatWeight(near) },
                                label = { Text("${ProgressiveOverloadEngine.formatWeight(near)} $weightUnit", fontSize = 12.sp) },
                                modifier = Modifier.testTag("plates_nearest"),
                            )
                        }
                    }
                }

                if (onPlatesOwnedChange != null) {
                    Text("Plates at your gym", color = TextMuted, fontSize = 11.sp)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        standardPlates.forEach { plate ->
                            val has = usable.any { kotlin.math.abs(it - plate.weight) < 1e-6 }
                            FilterChip(
                                selected = has,
                                onClick = {
                                    val next = if (has) usable.filterNot { kotlin.math.abs(it - plate.weight) < 1e-6 } else usable + plate.weight
                                    // Unticking the last plate would mean "all plates" again, so keep at least one.
                                    if (next.isNotEmpty()) onPlatesOwnedChange(next)
                                },
                                label = { Text(ProgressiveOverloadEngine.formatWeight(plate.weight), fontSize = 11.sp) },
                                modifier = Modifier.testTag("plate_toggle_${ProgressiveOverloadEngine.formatWeight(plate.weight)}"),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}
