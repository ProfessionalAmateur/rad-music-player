package com.radmusicplayer

/*
 * The window for typing a name, shared by folders and playlists.
 */

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

private const val MAX_NAME_LENGTH = 60

/** What was typed, without spaces around it, and cut off if it is very long. */
fun cleanName(typed: String): String = typed.trim().take(MAX_NAME_LENGTH)

/**
 * Asks for a name, starting with [current]. Save stays off while nothing is typed, unless
 * [canBeEmpty]. [help] goes above the text field and [extra] below it.
 */
@Composable
fun NameDialog(
    title: String,
    label: String,
    current: String = "",
    help: String? = null,
    canBeEmpty: Boolean = false,
    onCancel: () -> Unit,
    onSave: (String) -> Unit,
    extra: @Composable () -> Unit = {},
) {
    // Starts with the whole name selected, so typing replaces it.
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(current, TextRange(0, current.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val name = cleanName(text.text)
    val canSave = canBeEmpty || name.isNotEmpty()
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (help != null) Text(help)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(onDone = { if (canSave) onSave(name) }),
                    modifier = Modifier.focusRequester(focus),
                )
                extra()
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name) }, enabled = canSave) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}
