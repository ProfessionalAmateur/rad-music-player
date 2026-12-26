@file:OptIn(ExperimentalMaterial3Api::class)

package com.radmusicplayer

/*
 * The moon button at the top of the main screen, and the window it opens for setting the sleep
 * timer. SleepTimer.kt does the actual stopping.
 */

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private const val MAX_HOURS = 12
private const val MINUTE_STEP = 5
private const val MAX_SONGS = 50

/** A plain moon when off. When on, it turns orange and shows how much is left. */
@Composable
fun SleepTimerButton() {
    val goal by SleepTimer.goal.collectAsState()
    var isOpen by rememberSaveable { mutableStateOf(false) }
    // The time goes under the moon, because beside it the app's name would not fit on one line.
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button) { isOpen = true }
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_sleep),
            stringResource(R.string.sleep_timer),
            tint =
                if (goal != null) MarkerColor
                else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        goal?.let {
            Text(
                timeOrSongsLeft(it),
                style = MaterialTheme.typography.labelMedium,
                color = MarkerColor,
                maxLines = 1,
                softWrap = false,
                // Otherwise screen readers would keep reading out the countdown.
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
    if (isOpen) SleepTimerDialog(goal, onClose = { isOpen = false })
}

@Composable
private fun timeOrSongsLeft(goal: SleepGoal): String = when (goal) {
    is SleepGoal.AfterSongs -> pluralStringResource(R.plurals.song_count, goal.left, goal.left)
    is SleepGoal.AtTime -> {
        var now by remember(goal) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        // Counts only while the app can be seen. The timer itself is in SleepTimer.kt.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(goal, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    now = SystemClock.elapsedRealtime()
                    delay(1_000)
                }
            }
        }
        sleepLabel(goal.elapsedMs - now)
    }
}

@Composable
private fun SleepTimerDialog(goal: SleepGoal?, onClose: () -> Unit) {
    val settings = LocalContext.current.settingsFile()
    val last = remember { settings.loadSleepChoice() }
    // Separate simple values, because those are kept when the phone is rotated.
    var bySongs by rememberSaveable { mutableStateOf(last.bySongs) }
    var hours by rememberSaveable { mutableIntStateOf(last.hours) }
    var minutes by rememberSaveable { mutableIntStateOf(last.minutes) }
    var songs by rememberSaveable { mutableIntStateOf(last.songs) }
    val choice = SleepChoice(bySongs, hours, minutes, songs)

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.sleep_timer)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (goal != null) {
                    Text(
                        stringResource(R.string.sleep_left, timeOrSongsLeft(goal)),
                        color = MarkerColor,
                    )
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !bySongs,
                        onClick = { bySongs = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    ) { Text(stringResource(R.string.sleep_time)) }
                    SegmentedButton(
                        selected = bySongs,
                        onClick = { bySongs = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    ) { Text(stringResource(R.string.songs)) }
                }
                if (bySongs) {
                    Stepper(R.string.songs, songs, 1..MAX_SONGS) { songs = it }
                } else {
                    Stepper(R.string.hours, hours, 0..MAX_HOURS) { hours = it }
                    Stepper(R.string.minutes, minutes, 0..(60 - MINUTE_STEP), MINUTE_STEP) {
                        minutes = it
                    }
                }
                Text(
                    stringResource(if (bySongs) R.string.sleep_songs_help else R.string.sleep_time_help),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = choice.isValid,
                onClick = {
                    settings.saveSleepChoice(choice)
                    SleepTimer.goal.value = choice.toGoal(SystemClock.elapsedRealtime())
                    onClose()
                },
            ) { Text(stringResource(R.string.start)) }
        },
        dismissButton = {
            if (goal != null) {
                TextButton(
                    onClick = {
                        SleepTimer.goal.value = null
                        onClose()
                    },
                ) { Text(stringResource(R.string.turn_off)) }
            } else {
                TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** A number with a minus and a plus button. */
@Composable
private fun Stepper(
    @StringRes label: Int,
    value: Int,
    range: IntRange,
    step: Int = 1,
    onChange: (Int) -> Unit,
) {
    val name = stringResource(label)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        OutlinedIconButton(
            onClick = { onChange((value - step).coerceIn(range)) },
            enabled = value > range.first,
        ) { Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.less, name)) }
        Text(
            "$value",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 56.dp),
        )
        OutlinedIconButton(
            onClick = { onChange((value + step).coerceIn(range)) },
            enabled = value < range.last,
        ) { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.more, name)) }
    }
}
