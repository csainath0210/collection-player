package dev.sai.collectionplayer.ui

import android.app.Application
import android.content.ComponentName
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dev.sai.collectionplayer.App
import dev.sai.collectionplayer.instagram.Collection
import dev.sai.collectionplayer.instagram.Page
import dev.sai.collectionplayer.instagram.Track
import dev.sai.collectionplayer.playback.PlaybackService
import dev.sai.collectionplayer.playback.QueueTail
import dev.sai.collectionplayer.playback.toMediaItem

/** [index] is the item's place in the player's list, which shuffling doesn't change. */
data class QueueEntry(val index: Int, val item: MediaItem)

data class PlayerState(
    val item: MediaItem? = null,
    val index: Int = 0,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val failed: Boolean = false,
    val durationMs: Long = 0,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    /** In playing order. */
    val queue: List<QueueEntry> = emptyList(),
)

/** Remote control for [PlaybackService]. */
class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App

    var state by mutableStateOf(PlayerState())
        private set

    private var controller: MediaController? = null
    private val connection = MediaController.Builder(
        application,
        SessionToken(application, ComponentName(application, PlaybackService::class.java)),
    ).buildAsync()

    val positionMs: Long get() = controller?.currentPosition ?: 0

    init {
        connection.addListener(
            {
                controller = runCatching { connection.get() }.getOrNull()?.also { connected ->
                    connected.addListener(object : Player.Listener {
                        override fun onEvents(player: Player, events: Player.Events) = update(player)
                    })
                    update(connected)
                }
            },
            ContextCompat.getMainExecutor(application),
        )
    }

    /** Plays a collection from [start], or from the beginning of the (possibly shuffled) order. */
    fun play(collection: Collection, tracks: Page<Track>, start: Track? = null, shuffle: Boolean = false) {
        val player = controller ?: return
        val playable = tracks.items.filter { it.playable }
        if (playable.isEmpty()) return
        val items = playable.map { it.toMediaItem() }
        app.queueTail = QueueTail(collection.id, tracks.next)
        player.shuffleModeEnabled = shuffle
        if (start == null) {
            player.setMediaItems(items)
        } else {
            player.setMediaItems(items, playable.indexOf(start).coerceAtLeast(0), C.TIME_UNSET)
        }
        player.prepare()
        player.play()
    }

    fun togglePlay() {
        val player = controller ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            // After an error or the end of the queue, play alone does nothing.
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
            player.play()
        }
    }

    fun next() {
        controller?.seekToNext()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    /** For swipes: unlike [previous], never just restarts the current track. */
    fun skipToPrevious() {
        controller?.run {
            seekToPreviousMediaItem()
            if (playbackState == Player.STATE_IDLE) prepare()
        }
    }

    fun skipToNext() {
        controller?.run {
            seekToNextMediaItem()
            if (playbackState == Player.STATE_IDLE) prepare()
        }
    }

    fun playNext(track: Track) {
        app.queueEditor?.playNext(track.toMediaItem())
    }

    fun addToQueue(track: Track) {
        app.queueEditor?.addToQueue(track.toMediaItem())
    }

    fun moveNext(entry: QueueEntry) {
        app.queueEditor?.moveNext(entry.index)
    }

    fun moveBy(entry: QueueEntry, steps: Int) {
        app.queueEditor?.moveBy(entry.index, steps)
    }

    fun remove(entry: QueueEntry) {
        app.queueEditor?.remove(entry.index)
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    fun jumpTo(entry: QueueEntry) {
        val player = controller ?: return
        player.seekToDefaultPosition(entry.index)
        player.prepare()
        player.play()
    }

    fun toggleShuffle() {
        controller?.run { shuffleModeEnabled = !shuffleModeEnabled }
    }

    fun cycleRepeat() {
        controller?.run {
            repeatMode = when (repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    fun clear() {
        controller?.run {
            stop()
            clearMediaItems()
        }
    }

    override fun onCleared() = MediaController.releaseFuture(connection)

    private fun update(player: Player) {
        state = PlayerState(
            item = player.currentMediaItem,
            index = player.currentMediaItemIndex,
            playing = player.isPlaying,
            buffering = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
            failed = player.playerError != null,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET } ?: 0,
            hasNext = player.hasNextMediaItem(),
            hasPrevious = player.hasPreviousMediaItem(),
            shuffle = player.shuffleModeEnabled,
            repeatMode = player.repeatMode,
            queue = queueOf(player),
        )
    }

    private fun queueOf(player: Player): List<QueueEntry> {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val shuffle = player.shuffleModeEnabled
        return generateSequence(timeline.getFirstWindowIndex(shuffle)) {
            timeline.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, shuffle)
        }
            .takeWhile { it != C.INDEX_UNSET }
            .map { QueueEntry(it, player.getMediaItemAt(it)) }
            .toList()
    }
}
