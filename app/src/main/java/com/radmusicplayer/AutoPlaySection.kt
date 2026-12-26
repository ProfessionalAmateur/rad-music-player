package com.radmusicplayer

/*
 * The "Play automatically" part of the Settings screen.
 */

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
fun AutoPlaySection(choices: AutoPlaySettings, onChange: (AutoPlaySettings) -> Unit) {
    val context = LocalContext.current
    var canUseBluetooth by remember {
        mutableStateOf(context.isAllowed(Manifest.permission.BLUETOOTH_CONNECT))
    }
    var wasRefused by remember { mutableStateOf(false) }
    val askForBluetooth =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            canUseBluetooth = granted
            wasRefused = !granted
            if (granted) onChange(choices.copy(onBluetooth = true))
        }
    val bluetoothOn = choices.onBluetooth && canUseBluetooth

    SectionTitle(stringResource(R.string.play_automatically))
    ChoiceRow(
        label = stringResource(R.string.play_on_open),
        isOn = choices.onOpen,
        onChange = { onChange(choices.copy(onOpen = it)) },
    ) { Switch(checked = choices.onOpen, onCheckedChange = null) }
    ChoiceRow(
        label = stringResource(R.string.play_on_car),
        isOn = choices.onCar,
        onChange = { onChange(choices.copy(onCar = it)) },
    ) { Switch(checked = choices.onCar, onCheckedChange = null) }
    ChoiceRow(
        label = stringResource(R.string.play_on_bluetooth),
        isOn = bluetoothOn,
        onChange = {
            if (it && !canUseBluetooth) {
                askForBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                onChange(choices.copy(onBluetooth = it))
            }
        },
    ) { Switch(checked = bluetoothOn, onCheckedChange = null) }
    if (wasRefused) Note(stringResource(R.string.bluetooth_refused))

    if (bluetoothOn) {
        val devices = remember { context.pairedAudioDevices() }
        Note(
            stringResource(
                if (devices.isEmpty()) R.string.no_bluetooth_devices else R.string.bluetooth_devices
            )
        )
        devices.forEach { device ->
            val isOn = device.address !in choices.skippedDevices
            ChoiceRow(
                label = device.name,
                isOn = isOn,
                role = Role.Checkbox,
                indent = 16,
                onChange = {
                    val skipped = choices.skippedDevices
                    onChange(
                        choices.copy(
                            skippedDevices =
                                if (it) skipped - device.address else skipped + device.address
                        )
                    )
                },
            ) { Checkbox(checked = isOn, onCheckedChange = null) }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    )
}

/** A line that can be tapped anywhere to turn it on or off. */
@Composable
fun ChoiceRow(
    label: String,
    isOn: Boolean,
    onChange: (Boolean) -> Unit,
    role: Role = Role.Switch,
    indent: Int = 0,
    control: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = isOn, role = role, onValueChange = onChange)
            .heightIn(min = 52.dp)
            .padding(start = (16 + indent).dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        control()
    }
}
