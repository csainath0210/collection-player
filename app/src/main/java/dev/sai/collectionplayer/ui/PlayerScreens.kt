package dev.sai.collectionplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private val MediaItem.title get() = mediaMetadata.title?.toString().orEmpty()
private val MediaItem.artist get() = mediaMetadata.artist?.toString().orEmpty()

@Composable
fun MiniPlayer(model: PlayerViewModel, onExpand: () -> Unit) {
    val state = model.state
    val item = state.item ?: return
    Surface(tonalElevation = 6.dp) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Only the song slides; the buttons stay put.
            Row(
                Modifier.weight(1f).clipToBounds().swipeToSkip(model, state),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(item.mediaMetadata.artworkUri, Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
                TitleAndArtist(item.title, statusOr(item.artist, state), Modifier.weight(1f))
            }
            IconButton(onClick = model::togglePlay) { PlayPauseIcon(state) }
            IconButton(onClick = model::next) { Icon(PlayerIcons.Next, "Next") }
        }
    }
}

/** Drag left for the next song, right for the previous one. The content follows the finger. */
@Composable
private fun Modifier.swipeToSkip(model: PlayerViewModel, state: PlayerState): Modifier {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    // The gesture handler outlives recompositions, so it has to read the newest state.
    val latest by rememberUpdatedState(state)
    return pointerInput(Unit) {
        detectHorizontalDragGestures(
            onDragCancel = { scope.launch { offset.animateTo(0f) } },
            onDragEnd = {
                scope.launch {
                    val width = size.width.toFloat()
                    val forward = offset.value < 0
                    val possible = if (forward) latest.hasNext else latest.hasPrevious
                    if (possible && abs(offset.value) > width / 4) {
                        offset.animateTo(if (forward) -width else width)
                        if (forward) model.skipToNext() else model.skipToPrevious()
                        // The new song comes in from the other side.
                        offset.snapTo(if (forward) width else -width)
                    }
                    offset.animateTo(0f)
                }
            },
            onHorizontalDrag = { change, amount ->
                change.consume()
                scope.launch { offset.snapTo(offset.value + amount) }
            },
        )
    }.graphicsLayer { translationX = offset.value }
}

@Composable
fun NowPlayingScreen(model: PlayerViewModel, onClose: () -> Unit) {
    val state = model.state
    val item = state.item
    BackHandler(onBack = onClose)
    if (item == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    var showQueue by remember { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize()) {
        // Before Android 12 there's no blur; the dark layer still keeps the text readable.
        Artwork(item.mediaMetadata.artworkUri, Modifier.fillMaxSize().blur(48.dp))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                IconButton(onClick = onClose) { Icon(PlayerIcons.Down, "Close") }
                IconButton(onClick = { showQueue = true }) { Icon(PlayerIcons.Queue, "Queue") }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().swipeToSkip(model, state),
                contentAlignment = Alignment.Center,
            ) {
                Artwork(
                    item.mediaMetadata.artworkUri,
                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(16.dp)),
                )
            }
            Spacer(Modifier.height(24.dp))
            TitleAndArtist(item.title, statusOr(item.artist, state), Modifier.fillMaxWidth())
            SeekBar(model, state, item)
            Controls(model, state)
            Spacer(Modifier.height(32.dp))
        }
    }
    if (showQueue) QueueSheet(model, state, onDismiss = { showQueue = false })
}

@Composable
private fun SeekBar(model: PlayerViewModel, state: PlayerState, item: MediaItem) {
    var position by remember(item.mediaId) { mutableLongStateOf(model.positionMs) }
    var dragging by remember(item.mediaId) { mutableStateOf(false) }
    var dragPosition by remember(item.mediaId) { mutableFloatStateOf(0f) }
    LaunchedEffect(item.mediaId) {
        while (true) {
            position = model.positionMs
            delay(300)
        }
    }
    val duration = state.durationMs.coerceAtLeast(1).toFloat()
    val shown = if (dragging) dragPosition else position.toFloat()
    Slider(
        value = shown.coerceIn(0f, duration),
        onValueChange = {
            dragging = true
            dragPosition = it
        },
        onValueChangeFinished = {
            model.seekTo(dragPosition.toLong())
            position = dragPosition.toLong()
            dragging = false
        },
        valueRange = 0f..duration,
        enabled = state.durationMs > 0,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        SecondaryText(formatTime(shown.toLong()))
        SecondaryText(formatTime(state.durationMs))
    }
}

@Composable
private fun Controls(model: PlayerViewModel, state: PlayerState) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Toggle(PlayerIcons.Shuffle, "Shuffle", state.shuffle, model::toggleShuffle)
        IconButton(onClick = model::previous) { Icon(PlayerIcons.Previous, "Previous", Modifier.size(36.dp)) }
        FilledIconButton(onClick = model::togglePlay, Modifier.size(72.dp)) {
            PlayPauseIcon(state, Modifier.size(40.dp))
        }
        IconButton(onClick = model::next) { Icon(PlayerIcons.Next, "Next", Modifier.size(36.dp)) }
        val one = state.repeatMode == Player.REPEAT_MODE_ONE
        Toggle(
            if (one) PlayerIcons.RepeatOne else PlayerIcons.Repeat,
            if (one) "Repeat one" else "Repeat",
            state.repeatMode != Player.REPEAT_MODE_OFF,
            model::cycleRepeat,
        )
    }
}

@Composable
private fun Toggle(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        val colors = MaterialTheme.colorScheme
        Icon(icon, label, tint = if (on) colors.primary else colors.onSurfaceVariant)
    }
}

@Composable
private fun PlayPauseIcon(state: PlayerState, modifier: Modifier = Modifier) = when {
    state.buffering -> CircularProgressIndicator(modifier.size(24.dp), strokeWidth = 2.dp)
    state.playing -> Icon(PlayerIcons.Pause, "Pause", modifier)
    else -> Icon(PlayerIcons.Play, "Play", modifier)
}

private fun statusOr(artist: String, state: PlayerState) =
    if (state.failed) "Couldn't play. Tap play to retry." else artist

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(model: PlayerViewModel, state: PlayerState, onDismiss: () -> Unit) {
    val current = state.queue.indexOfFirst { it.index == state.index }.coerceAtLeast(0)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text("Queue", Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(state = rememberLazyListState(initialFirstVisibleItemIndex = current)) {
            itemsIndexed(state.queue) { position, entry ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { model.jumpTo(entry) }
                        .padding(start = 16.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(
                        entry.item.mediaMetadata.artworkUri,
                        Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)),
                    )
                    TitleAndArtist(
                        entry.item.title,
                        entry.item.artist,
                        Modifier.weight(1f),
                        highlighted = entry.index == state.index,
                    )
                    OverflowMenu(
                        buildList {
                            if (entry.index != state.index) add("Play next" to { model.moveNext(entry) })
                            if (position > 0) add("Move up" to { model.moveBy(entry, -1) })
                            if (position < state.queue.lastIndex) add("Move down" to { model.moveBy(entry, 1) })
                            add("Remove from queue" to { model.remove(entry) })
                        },
                    )
                }
            }
        }
    }
}
