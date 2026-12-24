package dev.sai.collectionplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder

/**
 * Edits the queue in playing order. Works on the service's player directly, because only that can
 * say where an item goes while shuffle is on. Main thread only.
 */
@OptIn(UnstableApi::class)
class QueueEditor(private val player: ExoPlayer) {

    fun playNext(item: MediaItem) = add(item) { order -> order.indexOf(player.currentMediaItemIndex) + 1 }

    fun addToQueue(item: MediaItem) = add(item) { order -> order.size }

    /** [index] is the item's place in the player's list. */
    fun moveNext(index: Int) {
        if (index == player.currentMediaItemIndex) return
        val current = player.currentMediaItemIndex
        move(index) { rest, _ -> rest.indexOf(current) + 1 }
    }

    fun moveBy(index: Int, steps: Int) = move(index) { _, from -> from + steps }

    fun remove(index: Int) {
        if (index in 0 until player.mediaItemCount) player.removeMediaItem(index)
    }

    private fun add(item: MediaItem, position: (order: List<Int>) -> Int) {
        if (player.mediaItemCount == 0) {
            player.setMediaItem(item)
            player.prepare()
            player.play()
            return
        }
        val order = playOrder()
        val at = position(order)
        if (player.shuffleModeEnabled) {
            val added = player.mediaItemCount
            player.addMediaItem(item)
            setOrder(order.toMutableList().apply { add(at, added) })
        } else {
            player.addMediaItem(at, item)
        }
    }

    /** [target] gets the playing order without the item, and the place the item was in. */
    private fun move(index: Int, target: (rest: List<Int>, from: Int) -> Int) {
        val order = playOrder().toMutableList()
        val from = order.indexOf(index)
        if (from < 0) return
        order.removeAt(from)
        val to = target(order, from).coerceIn(0, order.size)
        if (player.shuffleModeEnabled) {
            order.add(to, index)
            setOrder(order)
        } else {
            player.moveMediaItem(index, to)
        }
    }

    private fun playOrder(): List<Int> {
        val timeline = player.currentTimeline
        val shuffle = player.shuffleModeEnabled
        return generateSequence(timeline.getFirstWindowIndex(shuffle)) {
            timeline.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, shuffle)
        }.takeWhile { it != C.INDEX_UNSET }.toList()
    }

    private fun setOrder(order: List<Int>) {
        player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), System.nanoTime()))
    }
}
