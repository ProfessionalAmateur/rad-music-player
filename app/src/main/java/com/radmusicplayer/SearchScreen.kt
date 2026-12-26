@file:OptIn(ExperimentalMaterial3Api::class)

package com.radmusicplayer

/*
 * The search screen. Results appear while typing. The searching itself is in CarLibrary.kt,
 * because Android Auto uses the same rules.
 */

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SearchScreen(
    allFolders: List<FolderNode>?,
    choices: LibraryChoices,
    playingId: Long?,
    onPlay: (TreeRow.Track) -> Unit,
    songActions: (Song) -> List<SongAction>,
    onBack: () -> Unit,
    playerPanel: @Composable () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    // null until the first search is done. After that, the old results stay until new ones are in.
    var results by remember { mutableStateOf<List<Song>?>(null) }
    // Searches in the background, so typing never has to wait. Another letter starts it again.
    LaunchedEffect(query, allFolders, choices) {
        results =
            if (query.isBlank()) null
            else withContext(Dispatchers.Default) {
                searchSongs(query, allFolders.orEmpty(), choices)
            }
    }
    val focusManager = LocalFocusManager.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { SearchField(query, onChange = { query = it }) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear))
                        }
                    }
                },
            )
        },
        bottomBar = playerPanel,
    ) { padding ->
        // imePadding keeps the list above the keyboard ("IME" is Android's word for keyboard).
        Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
            val found = results
            when {
                query.isBlank() -> MessageScreen(stringResource(R.string.search_help))
                found == null -> Unit // Only for a moment, so show nothing.
                found.isEmpty() -> MessageScreen(stringResource(R.string.no_results))
                else -> {
                    SectionTitle(pluralStringResource(R.plurals.song_count, found.size, found.size))
                    ScrollingList {
                        items(found, key = { it.id }) { song ->
                            // After this song, the rest of the results play.
                            val row = TreeRow.Track(song, depth = 0, queue = found, folder = null)
                            SongRow(
                                row = row,
                                isPlaying = song.id == playingId,
                                onClick = {
                                    focusManager.clearFocus() // Also hides the keyboard.
                                    onPlay(row)
                                },
                                actions = songActions(song),
                            )
                            RowLine()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    // Open the keyboard right away, but not when coming back to an earlier search.
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(MarkerColor),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
        decorationBox = { field ->
            Box {
                if (query.isEmpty()) {
                    Text(
                        stringResource(R.string.search_hint),
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
                field()
            }
        },
    )
}
