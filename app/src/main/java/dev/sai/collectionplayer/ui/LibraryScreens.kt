package dev.sai.collectionplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.sai.collectionplayer.instagram.Collection
import dev.sai.collectionplayer.instagram.Track

@Composable
fun LibraryScreen(model: LibraryViewModel, onLogout: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(Unit) {
        if (model.collections.items.isEmpty()) model.loadCollections()
    }
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, end = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Library", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            OverflowMenu(listOf("Log out" to onLogout))
        }
        var showHidden by rememberSaveable { mutableStateOf(false) }
        val loaded = model.collections.items
        val hiddenCount = loaded.count { it.id in model.hidden }
        // Pinned ones first; otherwise Instagram's order is kept.
        val shown = loaded
            .filter { showHidden || it.id !in model.hidden }
            .sortedByDescending { it.id in model.pinned }
        val gridState = rememberLazyGridState()
        val scope = rememberCoroutineScope()
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(shown, key = { it.id }) { collection ->
                val pinned = collection.id in model.pinned
                val hidden = collection.id in model.hidden
                CollectionCard(
                    collection,
                    pinned = pinned,
                    hidden = hidden,
                    onClick = { model.open(collection) },
                    menu = listOfNotNull(
                        ((if (pinned) "Unpin" else "Pin") to {
                            model.togglePin(collection.id)
                            // Otherwise a newly pinned card lands above what's on screen.
                            if (!pinned) scope.launch { gridState.animateScrollToItem(0) }
                            Unit
                        }).takeIf { !hidden },
                        (if (hidden) "Unhide" else "Hide") to { model.toggleHidden(collection.id) },
                    ),
                )
            }
            if (hiddenCount > 0) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    TextButton(onClick = { showHidden = !showHidden }) {
                        Text(if (showHidden) "Done showing hidden" else "Show hidden ($hiddenCount)")
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                PageFooter(model.loading, model.error, model.collections.next, model::loadCollections)
            }
        }
    }
}

@Composable
private fun CollectionCard(
    collection: Collection,
    pinned: Boolean,
    hidden: Boolean,
    onClick: () -> Unit,
    menu: List<Pair<String, () -> Unit>>,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true })
                .alpha(if (hidden) 0.4f else 1f),
        ) {
            Artwork(collection.coverUrl, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)))
            Text(
                collection.name,
                Modifier.padding(top = 8.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
            SecondaryText(
                listOfNotNull(
                    "Pinned".takeIf { pinned },
                    "Hidden".takeIf { hidden },
                    collection.itemCount?.let { "$it reels" },
                ).joinToString(" · "),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            menu.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        menuOpen = false
                        action()
                    },
                )
            }
        }
    }
}

@Composable
fun CollectionScreen(
    model: LibraryViewModel,
    collection: Collection,
    currentShortcode: String?,
    onPlay: (start: Track?, shuffle: Boolean) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = model::closeCollection)
    val tracks = model.tracks
    val canPlay = tracks.items.any { it.playable }
    Column(modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            CircleButton(PlayerIcons.Back, "Back", model::closeCollection)
            Text(
                collection.name,
                Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(onClick = { onPlay(null, false) }, Modifier.weight(1f), enabled = canPlay) {
                Icon(PlayerIcons.Play, null)
                Text("Play all")
            }
            FilledTonalButton(onClick = { onPlay(null, true) }, Modifier.weight(1f), enabled = canPlay) {
                Icon(PlayerIcons.Shuffle, null, Modifier.padding(end = 6.dp))
                Text("Shuffle")
            }
        }
        LazyColumn {
            items(tracks.items) { track ->
                TrackRow(
                    track,
                    current = track.shortcode == currentShortcode,
                    onClick = { onPlay(track, false) },
                    menu = listOf(
                        "Play next" to { onPlayNext(track) },
                        "Add to queue" to { onAddToQueue(track) },
                    ),
                )
            }
            item { PageFooter(model.loading, model.error, tracks.next, model::loadMoreTracks) }
        }
    }
}

@Composable
private fun TrackRow(track: Track, current: Boolean, onClick: () -> Unit, menu: List<Pair<String, () -> Unit>>) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = track.playable, onClick = onClick)
            .alpha(if (track.playable) 1f else 0.4f)
            .padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(track.thumbnailUrl, Modifier.size(60.dp).clip(RoundedCornerShape(14.dp)))
        val detail = track.unplayableReason ?: track.durationMs?.let(::formatTime)
        TitleAndArtist(
            track.title,
            listOfNotNull(track.author, detail).joinToString("  •  "),
            Modifier.weight(1f),
            highlighted = current,
        )
        if (track.playable) OverflowMenu(menu)
    }
}

/** A three-dot button opening a list of labelled actions. */
@Composable
fun OverflowMenu(options: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(PlayerIcons.More, "More options") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(label) },
                    onClick = {
                        open = false
                        action()
                    },
                )
            }
        }
    }
}

/** Loads the next page once the user scrolls this far, or offers a retry after an error. */
@Composable
private fun PageFooter(loading: Boolean, error: String?, next: String?, onLoad: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        when {
            error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error)
                TextButton(onClick = onLoad) { Text("Retry") }
            }
            loading -> CircularProgressIndicator()
            next != null -> {
                CircularProgressIndicator()
                LaunchedEffect(next) { onLoad() }
            }
        }
    }
}

@Composable
fun TitleAndArtist(title: String, artist: String, modifier: Modifier = Modifier, highlighted: Boolean = false) {
    Column(modifier) {
        Text(
            title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        SecondaryText(artist)
    }
}

@Composable
fun SecondaryText(text: String) {
    Text(
        text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
fun Artwork(url: Any?, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentScale = ContentScale.Crop,
    )
}

fun formatTime(ms: Long): String = "%d:%02d".format(ms / 60_000, ms / 1000 % 60)
