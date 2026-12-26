@file:OptIn(ExperimentalMaterial3Api::class)

package com.radmusicplayer

/*
 * The Settings screen: skip lengths, playing automatically, the back button and the music folders.
 * AutoPlaySection.kt draws the part about playing automatically. The last row opens AboutScreen.kt.
 */

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first

/** Skip lengths, and the folders that hold the user's music. */
@Composable
fun SettingsScreen(
    allFolders: List<FolderNode>?,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    skipTimes: SkipTimes,
    onSkipTimes: (SkipTimes) -> Unit,
    autoPlay: AutoPlaySettings,
    onAutoPlay: (AutoPlaySettings) -> Unit,
    backClosesFolders: Boolean,
    onBackClosesFolders: (Boolean) -> Unit,
    startAtFolders: Boolean,
    onBack: () -> Unit,
) {
    // Storage volumes start open so the first folders are visible right away.
    var closedRoots by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var expanded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // The first item holds the other settings, and the folders start at the second. This is kept
    // out here so that coming back from the About screen returns to the same spot.
    val listState = rememberLazyListState(if (startAtFolders) 1 else 0)
    var showAbout by rememberSaveable { mutableStateOf(false) }
    if (showAbout) {
        BackHandler { showAbout = false }
        AboutScreen(onBack = { showAbout = false })
        return
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            when {
                allFolders == null -> LoadingScreen()
                allFolders.isEmpty() -> MessageScreen(stringResource(R.string.no_audio_found))
                else -> {
                    val rows = remember(allFolders, expanded, closedRoots) {
                        val openRoots = allFolders.map { it.path } - closedRoots.toSet()
                        visibleRows(allFolders, expanded.toSet() + openRoots, includeSongs = false)
                    }
                    ScrollingList(listState) {
                        item {
                            SectionTitle(stringResource(R.string.skip_buttons))
                            SkipSetting(
                                stringResource(R.string.short_skip),
                                skipTimes.short,
                                SHORT_SKIP_CHOICES,
                            ) { onSkipTimes(skipTimes.copy(short = it)) }
                            SkipSetting(
                                stringResource(R.string.long_skip),
                                skipTimes.long,
                                LONG_SKIP_CHOICES,
                            ) { onSkipTimes(skipTimes.copy(long = it)) }
                            AutoPlaySection(autoPlay, onAutoPlay)
                            SectionTitle(stringResource(R.string.back_button))
                            ChoiceRow(
                                label = stringResource(R.string.back_closes_folders),
                                isOn = backClosesFolders,
                                onChange = onBackClosesFolders,
                            ) { Switch(checked = backClosesFolders, onCheckedChange = null) }
                        }
                        item {
                            SectionTitle(stringResource(R.string.music_folders))
                            Text(
                                stringResource(R.string.folder_help),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                        items(rows, key = ::rowKey) { row ->
                            if (row !is TreeRow.Folder) return@items
                            val path = row.node.path
                            val inherited = isInsideSelected(path, selected)
                            FolderRow(
                                row = row,
                                // The real name, because this is where real folders are picked.
                                name = LocalResources.current.realFolderName(path),
                                canExpand = row.node.folders.isNotEmpty(),
                                onExpand = {
                                    if (row.depth == 0) closedRoots = closedRoots.toggled(path)
                                    else expanded = expanded.toggled(path)
                                },
                                trailing = {
                                    FolderCheckbox(
                                        isTicked = inherited || path in selected,
                                        hasTickedInside = remember(row.node, selected) {
                                            row.node.containsSelected(selected)
                                        },
                                        canChange = !inherited,
                                        onToggle = { onToggle(path) },
                                    )
                                },
                            )
                            RowLine()
                        }
                        item { AboutRow(onClick = { showAbout = true }) }
                    }
                }
            }
        }
    }
}

/** The last row, which opens the About screen. */
@Composable
private fun AboutRow(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 24.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.about),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Icon(
            painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * A folder's box in Settings: ticked, empty, or dim with a small arrow pointing down if only
 * folders inside it are ticked.
 */
@Composable
private fun FolderCheckbox(
    isTicked: Boolean,
    hasTickedInside: Boolean,
    canChange: Boolean,
    onToggle: () -> Unit,
) {
    if (isTicked || !hasTickedInside) {
        Checkbox(checked = isTicked, enabled = canChange, onCheckedChange = { onToggle() })
        return
    }
    val dim = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
    Box(contentAlignment = Alignment.Center) {
        // An empty box, with the arrow drawn on top. Screen readers are told it is partly ticked;
        // "indeterminate" is Android's word for that.
        Checkbox(
            checked = false,
            enabled = canChange,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(uncheckedColor = dim),
            modifier = Modifier.semantics { toggleableState = ToggleableState.Indeterminate },
        )
        Canvas(Modifier.size(width = 9.dp, height = 4.5.dp)) {
            val arrow = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width / 2, size.height)
                lineTo(size.width, 0f)
            }
            drawPath(arrow, dim, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** One skip length, with a menu of [choices] in seconds. */
@Composable
private fun SkipSetting(
    label: String,
    current: Int,
    choices: List<Int>,
    onChoose: (Int) -> Unit,
) {
    val resources = LocalResources.current
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Box {
            TextButton(onClick = { menuOpen = true }) { Text(resources.skipName(current)) }
            PopupMenu(isOpen = menuOpen, onClose = { menuOpen = false }) {
                choices.forEach { seconds ->
                    DropdownMenuItem(
                        text = { Text(resources.skipName(seconds)) },
                        leadingIcon = { RadioButton(selected = seconds == current, onClick = null) },
                        onClick = {
                            menuOpen = false
                            onChoose(seconds)
                        },
                    )
                }
            }
        }
    }
}
