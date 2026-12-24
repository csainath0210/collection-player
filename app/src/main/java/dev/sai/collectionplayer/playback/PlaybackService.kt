package dev.sai.collectionplayer.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.sai.collectionplayer.App
import dev.sai.collectionplayer.MainActivity
import dev.sai.collectionplayer.instagram.InstagramException
import dev.sai.collectionplayer.instagram.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.IOException

/** The part of a collection that isn't in the queue yet. */
data class QueueTail(val collectionId: String, val next: String?)

fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(shortcode)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(author)
            .setArtworkUri(thumbnailUrl?.let(Uri::parse))
            .build(),
    )
    .build()

/** Owns the player, so audio continues without the app on screen. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope = MainScope()
    private val app get() = application as App
    private lateinit var sources: ReelMediaSourceFactory
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private var topUpJob: Job? = null

    /** Failed attempts at the current track, and tracks given up on in a row. */
    private var attempts = 0
    private var skipped = 0

    override fun onCreate() {
        super.onCreate()
        sources = ReelMediaSourceFactory(app.mediaClient, app.repository::mediaUrls)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(sources)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()
        player.addListener(PlayerListener())
        app.queueEditor = QueueEditor(player)

        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(SessionCallback())
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        app.queueEditor = null
        scope.cancel()
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    private class SessionCallback : MediaSession.Callback {
        // The default rejects items without a URI, but ours only need their id.
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(mediaItems)
    }

    private inner class PlayerListener : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            attempts = 0
            topUpQueue()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = topUpQueue()

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) skipped = 0
        }

        override fun onTracksChanged(tracks: Tracks) {
            if (!tracks.isEmpty && !tracks.containsType(C.TRACK_TYPE_AUDIO)) skip("no audio track")
        }

        override fun onPlayerError(error: PlaybackException) = recover(error)
    }

    private fun recover(error: PlaybackException) {
        val reason = generateSequence<Throwable>(error) { it.cause }
            .filterIsInstance<ReelException>().firstOrNull()?.reason
        when (reason) {
            is InstagramException.LoginRequired, is InstagramException.Checkpoint -> {
                app.reportAccessProblem(reason)
                return
            }
            is InstagramException.Unplayable -> {
                skip(reason.message.orEmpty())
                return
            }
            else -> Unit
        }
        when (++attempts) {
            // Usually an expired link: preparing again looks up a new one.
            1 -> player.prepare()
            2 -> {
                player.currentMediaItem?.let { sources.preferProgressive += it.mediaId }
                player.prepare()
            }
            // Without a connection every track would fail, so wait for the user to press play.
            else -> if (reason == null && isOffline(error)) attempts = 0 else skip(reason?.message ?: error.errorCodeName)
        }
    }

    private fun isOffline(error: PlaybackException) =
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED

    /** Moves on, but not forever: a long run of failures means something else is wrong. */
    private fun skip(reason: String) {
        Log.i("Playback", "${player.currentMediaItem?.mediaId} skipped: $reason")
        attempts = 0
        if (++skipped <= MAX_SKIPS && player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.prepare()
        } else {
            skipped = 0
            player.stop()
        }
    }

    /** Fetches the collection's next page only once the queue is about to run out. */
    private fun topUpQueue() {
        if (topUpJob?.isActive == true) return
        topUpJob = scope.launch {
            while (player.mediaItemCount > 0 && !hasTracksAhead()) {
                val tail = app.queueTail ?: break
                val next = tail.next ?: break
                val page = try {
                    app.repository.tracks(tail.collectionId, next)
                } catch (_: InstagramException) {
                    break
                } catch (_: IOException) {
                    break
                }
                // The user may have started another collection in the meantime.
                if (app.queueTail != tail) continue
                app.queueTail = tail.copy(next = page.next)
                player.addMediaItems(page.items.filter { it.playable }.map { it.toMediaItem() })
            }
        }
    }

    private fun hasTracksAhead(): Boolean {
        var index = player.currentMediaItemIndex
        repeat(TOP_UP_BELOW) {
            index = player.currentTimeline
                .getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET) return false
        }
        return true
    }

    private companion object {
        const val TOP_UP_BELOW = 3
        const val MAX_SKIPS = 5
    }
}
