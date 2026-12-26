@file:OptIn(ExperimentalMaterial3Api::class)

package com.radmusicplayer

/*
 * The About screen: the logo, a quote, which version is installed, the copyright and license, and
 * a button that shows what changed in each version. It opens from the last row in Settings.
 */

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

private val LogoSize = 88.dp

/** What Android knows about the installed app. */
private class BuildInfo(
    val version: String,
    val number: Long,
    val isDebug: Boolean,
    val updated: String,
)

private fun Context.buildInfo(): BuildInfo {
    // Asking Android, instead of writing the version here, means it can never be out of date.
    val app = packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
    return BuildInfo(
        version = app.versionName.orEmpty(),
        number = app.longVersionCode,
        isDebug = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
        // Written the way the phone's language and region write dates.
        updated = DateFormat.getDateInstance(DateFormat.LONG).format(Date(app.lastUpdateTime)),
    )
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val build = remember(context) { context.buildInfo() }
    var showChanges by rememberSaveable { mutableStateOf(false) }
    if (showChanges) ChangeLogDialog(onClose = { showChanges = false })
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.about)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { room ->
        Column(
            Modifier.fillMaxSize().padding(room).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Logo()
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.about_quote),
                style = MaterialTheme.typography.titleMedium,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Detail(stringResource(R.string.about_version), build.version)
                Detail(stringResource(R.string.about_build), build.number.toString())
                Detail(
                    stringResource(R.string.about_type),
                    stringResource(if (build.isDebug) R.string.about_debug else R.string.about_release),
                )
                Detail(stringResource(R.string.about_updated), build.updated)
                Detail(stringResource(R.string.about_android), Build.VERSION.RELEASE)
            }
            Notice(stringResource(R.string.about_privacy))
            Notice(stringResource(R.string.about_copyright))
            Notice(stringResource(R.string.about_license))
            Notice(stringResource(R.string.about_libraries))
            OutlinedButton(onClick = { showChanges = true }) {
                Text(stringResource(R.string.about_changes))
            }
        }
    }
}

/** The app's icon. It is put together here because Android's own version has no fixed shape. */
@Composable
private fun Logo() {
    Box(
        Modifier.size(LogoSize).clip(RoundedCornerShape(percent = 24)),
        contentAlignment = Alignment.Center,
    ) {
        // Phones cut off the outer edge of an icon, leaving the middle two thirds. Do the same.
        val whole = Modifier.requiredSize(LogoSize * 1.5f)
        Image(painterResource(R.drawable.ic_launcher_orange), contentDescription = null, whole)
        Image(painterResource(R.drawable.ic_launcher_letters), contentDescription = null, whole)
    }
}

/** A line with a name on the left and its value on the right. Screen readers read it as one. */
@Composable
private fun Detail(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

/** What each version changed, from ChangeLog.kt. The list scrolls if it does not fit. */
@Composable
private fun ChangeLogDialog(onClose: () -> Unit) {
    val scroll = rememberScrollState()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.about_changes)) },
        text = {
            Column(
                // The space at the end keeps the text clear of the scroll bar.
                Modifier.scrollBar(scroll).verticalScroll(scroll).padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (release in changeLog) {
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Text(
                            release.version,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(release.changes, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
        },
    )
}

/**
 * Draws a thin, dim bar at the right edge, showing how far down the list is. It stays visible, and
 * is only there to look at. Must come before verticalScroll, or it would scroll away with the text.
 */
@Composable
private fun Modifier.scrollBar(scroll: ScrollState): Modifier {
    val color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    return drawWithContent {
        drawContent()
        // Everything fits, so there is nothing to scroll.
        if (scroll.maxValue == 0) return@drawWithContent
        val width = 3.dp.toPx()
        val height = size.height * size.height / (size.height + scroll.maxValue)
        val top = (size.height - height) * scroll.value / scroll.maxValue
        drawRoundRect(
            color,
            topLeft = Offset(size.width - width, top),
            size = Size(width, height),
            cornerRadius = CornerRadius(width / 2),
        )
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}
