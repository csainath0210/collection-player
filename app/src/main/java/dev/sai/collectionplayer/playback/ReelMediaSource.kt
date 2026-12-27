package dev.sai.collectionplayer.playback

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import dev.sai.collectionplayer.instagram.InstagramException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Where to stream one post from. Signed and short-lived: keep in memory only, never store. */
class MediaUrls(val dashManifest: String?, val progressiveUrl: String?, val song: Song? = null)

/** The licensed song a reel uses, when Instagram names one. */
data class Song(val title: String, val artist: String?)

/** Instagram wouldn't give us the media; [reason] says why. */
class ReelException(val reason: InstagramException) : IOException(reason.message, reason)

/**
 * Creates sources for media items whose id is a post's shortcode. The links are only looked up when
 * the player gets to the track, because they expire.
 */
@OptIn(UnstableApi::class)
class ReelMediaSourceFactory(
    mediaClient: OkHttpClient,
    private val lookUp: suspend (shortcode: String) -> MediaUrls,
) : MediaSource.Factory {
    private val dataSourceFactory = OkHttpDataSource.Factory(mediaClient)

    /** Shortcodes whose DASH stream failed, so the plain video file is used instead. */
    val preferProgressive: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        ReelMediaSource(mediaItem) { open(mediaItem) }

    override fun getSupportedTypes(): IntArray = intArrayOf()
    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider) = this
    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy) = this

    private suspend fun open(item: MediaItem): MediaSource {
        val urls = try {
            lookUp(item.mediaId)
        } catch (e: InstagramException) {
            throw ReelException(e)
        }
        val dash = urls.dashManifest
            ?.takeUnless { item.mediaId in preferProgressive && urls.progressiveUrl != null }
            ?.let(::dashSource)
        return dash
            ?: urls.progressiveUrl?.let {
                ProgressiveMediaSource.Factory(dataSourceFactory).createMediaSource(MediaItem.fromUri(it))
            }
            ?: throw ReelException(InstagramException.Unplayable("no stream"))
    }

    private fun dashSource(manifestXml: String): MediaSource? = try {
        val manifest = DashManifestParser().parse(Uri.EMPTY, manifestXml.byteInputStream())
        DashMediaSource.Factory(dataSourceFactory).createMediaSource(manifest)
    } catch (_: IOException) {
        null
    }
}

/** Opens the real source when prepared. The player prepares each queued source only when needed. */
@OptIn(UnstableApi::class)
private class ReelMediaSource(
    @Volatile private var item: MediaItem,
    private val open: suspend () -> MediaSource,
) : CompositeMediaSource<Unit>() {
    private var timeline: Timeline? = null
    private var scope: CoroutineScope? = null
    private var source: MediaSource? = null
    private var error: IOException? = null

    override fun getMediaItem(): MediaItem = item

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        error = null
        // Sources may only be touched on the playback thread, which is the one calling this.
        val playbackThread = Handler(checkNotNull(Looper.myLooper())).asCoroutineDispatcher()
        scope = CoroutineScope(playbackThread).also {
            it.launch {
                try {
                    val opened = open()
                    source = opened
                    prepareChildSource(Unit, opened)
                } catch (e: IOException) {
                    error = e
                }
            }
        }
    }

    override fun maybeThrowSourceInfoRefreshError() {
        error?.let { throw it }
        super.maybeThrowSourceInfoRefreshError()
    }

    override fun onChildSourceInfoRefreshed(
        childSourceId: Unit,
        mediaSource: MediaSource,
        newTimeline: Timeline,
    ) {
        timeline = newTimeline
        refreshSourceInfo(ItemTimeline(newTimeline, item))
    }

    // Lets the title change without reloading the audio.
    override fun canUpdateMediaItem(mediaItem: MediaItem) = mediaItem.mediaId == item.mediaId

    override fun updateMediaItem(mediaItem: MediaItem) {
        item = mediaItem
        timeline?.let { refreshSourceInfo(ItemTimeline(it, mediaItem)) }
    }

    override fun createPeriod(
        id: MediaSource.MediaPeriodId,
        allocator: Allocator,
        startPositionUs: Long,
    ): MediaPeriod = checkNotNull(source).createPeriod(id, allocator, startPositionUs)

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        source?.releasePeriod(mediaPeriod)
    }

    override fun releaseSourceInternal() {
        scope?.cancel()
        scope = null
        super.releaseSourceInternal()
        source = null
        timeline = null
    }
}

/** Keeps our own item (title, artwork) visible, rather than one holding a signed URL. */
@OptIn(UnstableApi::class)
private class ItemTimeline(timeline: Timeline, private val item: MediaItem) : ForwardingTimeline(timeline) {
    override fun getWindow(
        windowIndex: Int,
        window: Timeline.Window,
        defaultPositionProjectionUs: Long,
    ): Timeline.Window {
        super.getWindow(windowIndex, window, defaultPositionProjectionUs)
        window.mediaItem = item
        return window
    }
}
