package ca.zeezaglobal.gymsuitapp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ca.zeezaglobal.gymsuitapp.data.BodyComposition
import ca.zeezaglobal.gymsuitapp.data.BodyProfile
import ca.zeezaglobal.gymsuitapp.data.BodyProfileStore
import ca.zeezaglobal.gymsuitapp.data.Sex
import java.time.Year
import java.util.Locale
import kotlin.math.roundToInt

/** Estimated body metrics for [kg]. Asks for height, birth year and sex first. */
@Composable
fun BodyCompositionCard(kg: Double, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { BodyProfileStore(context) }
    var profile by remember { mutableStateOf(store.load()) }
    var editing by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Body composition", style = MaterialTheme.typography.titleLarge)
            val current = profile
            if (current == null) {
                Text(
                    "Add your height, birth year and sex to see body fat, lean mass, body water and BMR.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilledTonalButton(onClick = { editing = true }) { Text("Set up profile") }
            } else {
                val c = remember(kg, current) { BodyComposition.estimate(kg, current) }
                Text(
                    "Estimated from your weight, height, age and sex. Your scale only measures weight.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Metric("BMI", one(c.bmi), c.bmiCategory)
                Metric("Body fat", "${one(c.bodyFatPercent)} %", "${one(c.fatMassKg)} kg of fat")
                Metric("Lean mass", "${one(c.leanMassKg)} kg", "Muscle, bone, organs and water")
                Metric("Body water", "${one(c.bodyWaterPercent)} %", null)
                Metric("BMR", "${c.bmrKcal} kcal", "Calories burned at rest per day")
                Metric(
                    "Healthy weight",
                    "${c.healthyWeightKg.start.roundToInt()}–${c.healthyWeightKg.endInclusive.roundToInt()} kg",
                    "BMI 18.5–24.9 for your height"
                )
                Metric("Visceral fat", "Not measured", "Needs a body-fat reading this scale doesn't send")
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${current.heightCm.roundToInt()} cm · ${current.age} yrs · " +
                            current.sex.name.lowercase().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { editing = true }) { Text("Edit") }
                }
            }
        }
    }

    if (editing) {
        ProfileDialog(
            store = store,
            onDismiss = { editing = false },
            onSave = {
                store.save(it)
                profile = it
                editing = false
            }
        )
    }
}

@Composable
private fun Metric(label: String, value: String, supporting: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) {
                Text(
                    supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileDialog(store: BodyProfileStore, onDismiss: () -> Unit, onSave: (BodyProfile) -> Unit) {
    val draft = remember { store.draft() }
    var height by remember { mutableStateOf(draft.first.roundToInt().toString()) }
    var year by remember { mutableStateOf(draft.second.toString()) }
    var sex by remember { mutableStateOf(draft.third) }

    val heightCm = height.toDoubleOrNull()?.takeIf { it in 100.0..250.0 }
    val thisYear = Year.now().value
    val birthYear = year.toIntOrNull()?.takeIf { it in thisYear - 100..thisYear - 18 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Your profile") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                OutlinedTextField(
                    value = height,
                    onValueChange = { v -> height = v.filter(Char::isDigit).take(3) },
                    label = { Text("Height (cm)") },
                    isError = heightCm == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = year,
                    onValueChange = { v -> year = v.filter(Char::isDigit).take(4) },
                    label = { Text("Birth year") },
                    supportingText = { Text("Estimates are for adults (18+)") },
                    isError = birthYear == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Sex.entries.forEachIndexed { i, option ->
                        SegmentedButton(
                            selected = sex == option,
                            onClick = { sex = option },
                            shape = SegmentedButtonDefaults.itemShape(i, Sex.entries.size)
                        ) { Text(if (option == Sex.MALE) "Male" else "Female") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(BodyProfile(heightCm!!, birthYear!!, sex!!)) },
                enabled = heightCm != null && birthYear != null && sex != null
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun one(v: Double) = String.format(Locale.US, "%.1f", v)
