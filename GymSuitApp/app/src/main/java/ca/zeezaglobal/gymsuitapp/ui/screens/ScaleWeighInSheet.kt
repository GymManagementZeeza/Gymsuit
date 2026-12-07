package ca.zeezaglobal.gymsuitapp.ui.screens

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ca.zeezaglobal.gymsuitapp.data.scale.QnScaleClient
import ca.zeezaglobal.gymsuitapp.data.scale.ScaleState
import java.util.Locale

// Material motion "fade through" with emphasized-decelerate easing.
private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

/** Bottom sheet that reads one weigh-in from the Bluetooth scale. */
@SuppressLint("MissingPermission")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScaleWeighInSheet(onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val context = LocalContext.current
    val client = remember { QnScaleClient(context.applicationContext) }
    var state by remember { mutableStateOf<ScaleState>(ScaleState.Searching) }
    var attempt by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }

    fun hasPermissions() = QnScaleClient.requiredPermissions.all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    val enableBluetooth = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (client.isBluetoothOn) ready = true
        else state = ScaleState.Failed("Turn on Bluetooth to use the scale.")
    }

    fun start() {
        state = ScaleState.Searching
        if (client.isBluetoothOn) {
            ready = true
            attempt++
        } else {
            enableBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
        }
    }

    val requestPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasPermissions()) start()
        else state = ScaleState.Failed(
            "Allow Nearby devices (or Location on older Android) to find the scale."
        )
    }

    fun connect() {
        if (hasPermissions()) start() else requestPermissions.launch(QnScaleClient.requiredPermissions)
    }

    LaunchedEffect(Unit) { connect() }
    LaunchedEffect(ready, attempt) {
        if (ready) client.weighIn().collect { state = it }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text("Weigh with scale", style = MaterialTheme.typography.headlineSmall)

            AnimatedContent(
                targetState = state,
                contentKey = { it::class },
                transitionSpec = {
                    (fadeIn(tween(210, delayMillis = 90, easing = EmphasizedDecelerate)) +
                        scaleIn(tween(210, delayMillis = 90, easing = EmphasizedDecelerate), initialScale = 0.92f))
                        .togetherWith(fadeOut(tween(90)))
                },
                label = "scaleState"
            ) { current ->
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                ) {
                    when (current) {
                        ScaleState.Searching -> Waiting("Looking for your scale. Step on it to wake it.")
                        ScaleState.Connecting -> Waiting("Connecting…")
                        ScaleState.StepOn -> Waiting("Step on the scale barefoot and stand still.")
                        is ScaleState.Measuring -> {
                            WeightValue(current.kg)
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                        is ScaleState.Done -> {
                            WeightValue(current.kg)
                            BodyCompositionCard(kg = current.kg)
                        }
                        is ScaleState.Failed -> Text(
                            current.message,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                when (val current = state) {
                    is ScaleState.Done -> {
                        TextButton(onClick = ::connect) { Text("Weigh again") }
                        Button(onClick = { onSave(current.kg) }) { Text("Save") }
                    }
                    is ScaleState.Failed -> Button(onClick = ::connect) { Text("Try again") }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun Waiting(message: String) {
    LinearProgressIndicator(Modifier.fillMaxWidth())
    Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
}

@Composable
private fun WeightValue(kg: Double) {
    Text(
        String.format(Locale.US, "%.1f kg", kg),
        style = MaterialTheme.typography.displayLarge
    )
}
