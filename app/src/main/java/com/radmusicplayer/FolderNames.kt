package com.radmusicplayer

/*
 * Lets the user give folders their own names, such as "Podcasts" for a folder called "media".
 *
 * Only the name shown by this app changes. The real folder on the phone is never renamed, so
 * other apps that use it keep working.
 */

import android.content.res.Resources
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource

/** The name to save, or null to go back to the folder's real name. */
fun customNameFor(typed: String, realName: String): String? =
    cleanName(typed).takeUnless { it.isEmpty() || it == realName }

/** The folder's real name. Android calls the built-in storage "external_primary". */
fun Resources.realFolderName(path: String): String = when {
    '/' in path -> path.substringAfterLast('/')
    path == "external_primary" -> getString(R.string.phone_storage)
    else -> getString(R.string.sd_card)
}

/** The name to show: the user's own if there is one in [names], otherwise the real one. */
fun Resources.folderName(path: String, names: Map<String, String>): String =
    names[path] ?: realFolderName(path)

/**
 * Returns a function that asks for a new name for a folder, given its path.
 * [onRename] gets the path and the name, or null to use the real name again.
 */
@Composable
fun rememberFolderRenamer(
    names: Map<String, String>,
    onRename: (path: String, name: String?) -> Unit,
): (String) -> Unit {
    var asking by rememberSaveable { mutableStateOf<String?>(null) }
    asking?.let { path ->
        RenameDialog(
            realName = LocalResources.current.realFolderName(path),
            customName = names[path],
            onSave = {
                asking = null
                onRename(path, it)
            },
            onCancel = { asking = null },
        )
    }
    return { asking = it }
}

@Composable
private fun RenameDialog(
    realName: String,
    customName: String?,
    onSave: (String?) -> Unit,
    onCancel: () -> Unit,
) {
    NameDialog(
        title = stringResource(R.string.rename_folder),
        label = stringResource(R.string.display_name),
        current = customName ?: realName,
        help = stringResource(R.string.rename_help, realName),
        canBeEmpty = true, // An empty name goes back to the real one.
        onCancel = onCancel,
        onSave = { onSave(customNameFor(it, realName)) },
    ) {
        if (customName != null) {
            TextButton(onClick = { onSave(null) }) {
                Text(stringResource(R.string.use_real_name, realName))
            }
        }
    }
}
