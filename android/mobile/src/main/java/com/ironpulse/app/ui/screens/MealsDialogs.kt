package com.ironpulse.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironpulse.app.data.NutritionEngine
import com.ironpulse.app.ui.theme.BorderSubtle
import com.ironpulse.app.ui.theme.CoralPrimary
import com.ironpulse.app.ui.theme.CyanAccent
import com.ironpulse.app.ui.theme.EmeraldPr
import com.ironpulse.app.ui.theme.GoldPr
import com.ironpulse.app.ui.theme.SurfaceDark
import com.ironpulse.app.ui.theme.SurfaceElevated
import com.ironpulse.app.ui.theme.TextMuted
import com.ironpulse.app.ui.theme.TextPrimary
import com.ironpulse.shared.NutritionLogEntry
import com.ironpulse.shared.RecipeIngredient
import com.ironpulse.shared.ScannedFoodProduct
import com.ironpulse.shared.UserRecipe
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.util.UUID

internal val MEAL_SLOTS = listOf(
    "breakfast" to "🌅 Breakfast",
    "lunch" to "☀️ Lunch",
    "dinner" to "🌙 Dinner",
    "snacks" to "🍎 Snacks",
)

@Composable
internal fun MealSlotChips(selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MEAL_SLOTS.forEach { (slot, label) ->
            FilterChip(
                selected = selected == slot,
                onClick = { onSelect(slot) },
                label = { Text(label, fontSize = 11.sp) },
                modifier = Modifier.testTag("slot_chip_$slot"),
            )
        }
    }
}

/**
 * Asks which meal a one-tap item goes to (the meal for the time of day is preselected). With
 * [portionsLabel] set it also asks how many portions, for recipes.
 */
@Composable
internal fun LogToMealDialog(
    title: String,
    detail: String,
    portionsLabel: String? = null,
    onDismiss: () -> Unit,
    onLog: (slot: String, portions: Double) -> Unit,
) {
    var slot by remember { mutableStateOf(NutritionEngine.mealSlotForHour(LocalTime.now().hour)) }
    var portions by remember { mutableStateOf(1.0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(detail, color = EmeraldPr, fontSize = 12.sp)
                MealSlotChips(slot) { slot = it }
                if (portionsLabel != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { portions = (portions - 0.5).coerceAtLeast(0.5) }) { Text("−") }
                        Text("${NutritionEngine.formatAmount(portions)} $portionsLabel", color = TextPrimary, fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = { portions = (portions + 0.5).coerceAtMost(20.0) }) { Text("+") }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onLog(slot, portions) },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                modifier = Modifier.testTag("log_to_meal_confirm"),
            ) { Text("Log", color = Color.Black, fontWeight = FontWeight.ExtraBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Change how much of a logged food was eaten, move it to another meal, or delete it. */
@Composable
internal fun EditFoodEntryDialog(
    entry: NutritionLogEntry,
    onDismiss: () -> Unit,
    onSave: (amountFactor: Double, slot: String) -> Unit,
    onDelete: () -> Unit,
) {
    val grams = remember(entry.id) { NutritionEngine.entryGrams(entry) }
    val startAmount = grams ?: entry.servings
    var amountText by remember(entry.id) { mutableStateOf(NutritionEngine.formatAmount(startAmount)) }
    var slot by remember(entry.id) { mutableStateOf(entry.mealSlot.lowercase()) }
    val newAmount = amountText.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val factor = if (newAmount != null && startAmount > 0.0) newAmount / startAmount else null
    val preview = factor?.let { NutritionEngine.rescaleEntry(entry, it) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(if (grams != null) "Amount (grams / ml)" else "Servings") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    isError = factor == null,
                    modifier = Modifier.fillMaxWidth().testTag("edit_entry_amount"),
                )
                MealSlotChips(slot) { slot = it }
                val shown = preview ?: entry
                Text(
                    "${shown.calories} kcal • ${shown.proteinGrams.toInt()}g P • ${shown.carbsGrams.toInt()}g C • ${shown.fatGrams.toInt()}g F",
                    color = EmeraldPr,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { factor?.let { onSave(it, slot) } },
                enabled = factor != null,
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                modifier = Modifier.testTag("edit_entry_save"),
            ) { Text("Save", color = Color.Black, fontWeight = FontWeight.ExtraBold) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete, modifier = Modifier.testTag("edit_entry_delete")) { Text("Delete", color = CoralPrimary) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Build a recipe from ingredients found through food search; nutrition is worked out per portion. */
@Composable
internal fun RecipeBuilderDialog(
    initial: UserRecipe?,
    quickPicks: List<ScannedFoodProduct>,
    onSearch: suspend (String) -> Result<List<ScannedFoodProduct>>,
    onDismiss: () -> Unit,
    onSave: (UserRecipe) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var portionsText by remember { mutableStateOf(NutritionEngine.formatAmount(initial?.portions ?: 1.0)) }
    val ingredients = remember { mutableStateListOf<RecipeIngredient>().apply { initial?.ingredients?.let(::addAll) } }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<ScannedFoodProduct>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }

    val portions = portionsText.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.25 }
    val draft = UserRecipe(
        id = initial?.id ?: "",
        name = name,
        portions = portions ?: 1.0,
        ingredients = ingredients.toList(),
        createdAtEpochMs = initial?.createdAtEpochMs ?: 0L,
    )
    val perPortion = NutritionEngine.recipePortionMacros(draft, 1.0)

    fun add(product: ScannedFoodProduct) {
        val grams = product.servingGrams.takeIf { it.isFinite() && it > 0.0 } ?: 100.0
        ingredients.add(RecipeIngredient(product, grams))
        results = emptyList()
        query = ""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New recipe" else "Edit recipe", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("Recipe name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("recipe_name"),
                )
                OutlinedTextField(
                    value = portionsText,
                    onValueChange = { portionsText = it },
                    label = { Text("Makes how many portions?") },
                    singleLine = true,
                    isError = portions == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("recipe_portions"),
                )

                if (ingredients.isEmpty()) {
                    Text("Add the ingredients below. Amounts are for the whole recipe.", color = TextMuted, fontSize = 11.sp)
                }
                ingredients.forEachIndexed { index, ing ->
                    val m = NutritionEngine.scaleProductByGrams(ing.product, ing.grams)
                    androidx.compose.runtime.key(index, ing.product.name, ingredients.size) { Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceElevated, RoundedCornerShape(10.dp))
                            .padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ing.product.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${m.calories} kcal • ${m.proteinGrams.toInt()}g P", color = EmeraldPr, fontSize = 10.sp)
                        }
                        GramsField(ing.grams) { g -> ingredients[index] = ing.copy(grams = g) }
                        IconButton(onClick = { ingredients.removeAt(index) }) {
                            Icon(Icons.Default.Close, contentDescription = "Remove ${ing.product.name}", tint = TextMuted)
                        }
                    } }
                }

                if (ingredients.isNotEmpty()) {
                    Text(
                        "Per portion: ${perPortion.calories} kcal • ${perPortion.proteinGrams.toInt()}g P • ${perPortion.carbsGrams.toInt()}g C • ${perPortion.fatGrams.toInt()}g F",
                        color = GoldPr,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("recipe_per_portion"),
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Find an ingredient") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("recipe_search"),
                    )
                    Button(
                        onClick = {
                            searching = true
                            searchError = null
                            scope.launch {
                                val res = onSearch(query)
                                searching = false
                                res.onSuccess { results = it.take(12) }
                                    .onFailure { searchError = it.message ?: "Search failed" }
                            }
                        },
                        enabled = !searching && query.trim().length >= 2,
                    ) {
                        if (searching) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        else Text("Find")
                    }
                }
                searchError?.let { Text(it, color = CoralPrimary, fontSize = 11.sp) }
                val picks = results.ifEmpty { if (query.isBlank()) quickPicks.take(6) else emptyList() }
                picks.forEach { prod ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceDark, RoundedCornerShape(10.dp))
                            .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                            .clickable { add(prod) }
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prod.name, color = TextPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${prod.brand.ifBlank { prod.sourceDatabase }} • ${prod.caloriesPer100g.toInt()} kcal / 100g",
                                color = TextMuted,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text("+ Add", color = CyanAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(draft.copy(id = draft.id.ifBlank { UUID.randomUUID().toString() })) },
                enabled = name.isNotBlank() && portions != null && ingredients.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPr),
                modifier = Modifier.testTag("recipe_save"),
            ) { Text("Save recipe", color = Color.Black, fontWeight = FontWeight.ExtraBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A grams box that can be emptied while typing; only valid amounts are passed on. */
@Composable
private fun GramsField(grams: Double, onChange: (Double) -> Unit) {
    var text by remember { mutableStateOf(NutritionEngine.formatAmount(grams)) }
    OutlinedTextField(
        value = text,
        onValueChange = { next ->
            text = next
            val g = next.replace(',', '.').toDoubleOrNull()
            if (g != null && g.isFinite() && g > 0.0) onChange(g.coerceAtMost(20_000.0))
        },
        suffix = { Text("g") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.width(96.dp),
    )
}

/** Horizontal strip of the user's recipes with a "new recipe" card at the front. */
@Composable
internal fun RecipesRow(
    recipes: List<UserRecipe>,
    onNew: () -> Unit,
    onLog: (UserRecipe) -> Unit,
    onEdit: (UserRecipe) -> Unit,
    onDelete: (UserRecipe) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("🍲 My Recipes", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(120.dp)
                    .background(SurfaceDark, RoundedCornerShape(12.dp))
                    .border(1.dp, EmeraldPr.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable { onNew() }
                    .padding(10.dp)
                    .testTag("recipe_new"),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("+ New recipe", color = EmeraldPr, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("Build from ingredients", color = TextMuted, fontSize = 10.sp)
            }
            recipes.forEach { recipe ->
                val m = NutritionEngine.recipePortionMacros(recipe, 1.0)
                Column(
                    modifier = Modifier
                        .width(175.dp)
                        .background(SurfaceDark, RoundedCornerShape(12.dp))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                        .clickable { onLog(recipe) }
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(recipe.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Icon(Icons.Default.Edit, contentDescription = "Edit ${recipe.name}", tint = TextMuted, modifier = Modifier.size(15.dp).clickable { onEdit(recipe) })
                        Icon(Icons.Default.Delete, contentDescription = "Delete ${recipe.name}", tint = TextMuted, modifier = Modifier.padding(start = 6.dp).size(15.dp).clickable { onDelete(recipe) })
                    }
                    Text("${m.calories} kcal • ${m.proteinGrams.toInt()}g P per portion", color = EmeraldPr, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Makes ${NutritionEngine.formatAmount(recipe.portions)} • Tap to log", color = GoldPr, fontSize = 10.sp)
                }
            }
        }
    }
}
