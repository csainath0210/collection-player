package dev.sai.collectionplayer.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.progressSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private val MediaItem.title get() = mediaMetadata.title?.toString().orEmpty()
private val MediaItem.artist get() = mediaMetadata.artist?.toString().orEmpty()

@Composable
fun MiniPlayer(model: PlayerViewModel, onExpand: () -> Unit) {
    val state = model.state
    val item = state.item ?: return
    Surface(
        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Only the song slides; the buttons stay put.
            Row(
                Modifier.weight(1f).clipToBounds().swipeToSkip(model, state),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(item.mediaMetadata.artworkUri, Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)))
                TitleAndArtist(item.title, statusOr(item.artist, state), Modifier.weight(1f))
            }
            PlayButton(model, state, 44)
            CircleButton(PlayerIcons.Next, "Next", model::next)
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
        Backdrop(item)
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircleButton(PlayerIcons.Down, "Close", onClose)
                Text("Now Playing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                CircleButton(PlayerIcons.Queue, "Queue", { showQueue = true })
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp).swipeToSkip(model, state),
                contentAlignment = Alignment.Center,
            ) {
                Cover(item)
            }
            Text(
                item.title,
                Modifier.fillMaxWidth(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            SecondaryText(statusOr(item.artist, state))
            Spacer(Modifier.height(16.dp))
            SeekBar(model, state, item)
            Controls(model, state)
            Spacer(Modifier.height(32.dp))
        }
    }
    if (showQueue) QueueSheet(model, state, onDismiss = { showQueue = false })
}

/** The artwork's colours, blurred at the top and fading into the background. */
@Composable
private fun Backdrop(item: MediaItem) {
    val background = MaterialTheme.colorScheme.background
    // Before Android 12 there's no blur, so the picture has to be dimmed much more.
    val top = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.25f else 0.8f
    Artwork(item.mediaMetadata.artworkUri, Modifier.fillMaxSize().blur(80.dp))
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to background.copy(alpha = top),
                0.55f to background.copy(alpha = 0.85f),
                0.75f to background,
            ),
        ),
    )
}

/** The artwork in its own shape, so text in the video isn't cropped off. */
@Composable
private fun Cover(item: MediaItem) {
    var ratio by remember(item.mediaId) { mutableFloatStateOf(1f) }
    AsyncImage(
        model = item.mediaMetadata.artworkUri,
        contentDescription = null,
        modifier = Modifier.aspectRatio(ratio).clip(RoundedCornerShape(28.dp)),
        contentScale = ContentScale.Crop,
        onSuccess = {
            val image = it.result.image
            if (image.width > 0 && image.height > 0) ratio = image.width.toFloat() / image.height
        },
    )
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
    val shown = (if (dragging) dragPosition else position.toFloat()).coerceIn(0f, duration)
    val accent = MaterialTheme.colorScheme.primary
    val fraction = shown / duration
    fun positionAt(x: Float, width: Int) = (x / width).coerceIn(0f, 1f) * duration
    fun seek(target: Float) {
        model.seekTo(target.toLong())
        position = target.toLong()
    }
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(32.dp)
            .progressSemantics(fraction)
            .semantics { setProgress { seek(it * duration); true } }
            .pointerInput(item.mediaId, state.durationMs) {
                if (state.durationMs > 0) detectTapGestures { seek(positionAt(it.x, size.width)) }
            }
            .pointerInput(item.mediaId, state.durationMs) {
                if (state.durationMs > 0) detectHorizontalDragGestures(
                    onDragStart = {
                        dragPosition = positionAt(it.x, size.width)
                        dragging = true
                    },
                    onDragEnd = {
                        seek(dragPosition)
                        dragging = false
                    },
                    onDragCancel = { dragging = false },
                ) { change, _ -> dragPosition = positionAt(change.position.x, size.width) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f))) {
            Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(accent))
        }
        Box(Modifier.offset(x = (maxWidth - 12.dp) * fraction).size(12.dp).background(accent, CircleShape))
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        SecondaryText(formatTime(shown.toLong()))
        SecondaryText("-" + formatTime((state.durationMs - shown.toLong()).coerceAtLeast(0)))
    }
}

@Composable
private fun Controls(model: PlayerViewModel, state: PlayerState) {
    Row(
        Modifier.fillMaxWidth().padding(top = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Toggle(PlayerIcons.Shuffle, "Shuffle", state.shuffle, model::toggleShuffle)
        CircleButton(PlayerIcons.Previous, "Previous", model::previous, size = 56.dp)
        PlayButton(model, state, 72)
        CircleButton(PlayerIcons.Next, "Next", model::next, size = 56.dp)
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
private fun PlayButton(model: PlayerViewModel, state: PlayerState, size: Int) {
    FilledIconButton(onClick = model::togglePlay, Modifier.size(size.dp), shape = CircleShape) {
        val icon = Modifier.size((size / 2).dp)
        when {
            state.buffering -> CircularProgressIndicator(
                icon,
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
            )
            state.playing -> Icon(PlayerIcons.Pause, "Pause", icon)
            else -> Icon(PlayerIcons.Play, "Play", icon)
        }
    }
}

@Composable
private fun Toggle(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        val colors = MaterialTheme.colorScheme
        Icon(icon, label, tint = if (on) colors.primary else colors.onSurfaceVariant)
    }
}

private fun statusOr(artist: String, state: PlayerState) =
    if (state.failed) "Couldn't play. Tap play to retry." else artist

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(model: PlayerViewModel, state: PlayerState, onDismiss: () -> Unit) {
    val current = state.queue.indexOfFirst { it.index == state.index }.coerceAtLeast(0)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            "Queue",
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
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
                        Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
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
