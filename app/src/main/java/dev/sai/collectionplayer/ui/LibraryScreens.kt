package dev.sai.collectionplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
            Text("Library", style = MaterialTheme.typography.headlineMedium)
            TextButton(onClick = onLogout) { Text("Log out") }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(model.collections.items, key = { it.id }) { collection ->
                CollectionCard(collection, onClick = { model.open(collection) })
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                PageFooter(model.loading, model.error, model.collections.next, model::loadCollections)
            }
        }
    }
}

@Composable
private fun CollectionCard(collection: Collection, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)) {
        Artwork(collection.coverUrl, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp)))
        Text(
            collection.name,
            Modifier.padding(top = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
        )
        collection.itemCount?.let { SecondaryText("$it reels") }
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
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = model::closeCollection) { Icon(PlayerIcons.Back, "Back") }
            Text(
                collection.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineSmall,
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
            OutlinedButton(onClick = { onPlay(null, true) }, Modifier.weight(1f), enabled = canPlay) {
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
        Artwork(track.thumbnailUrl, Modifier.size(52.dp).clip(RoundedCornerShape(6.dp)))
        TitleAndArtist(track.title, track.author, Modifier.weight(1f), highlighted = current)
        SecondaryText(track.unplayableReason ?: track.durationMs?.let(::formatTime).orEmpty())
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
