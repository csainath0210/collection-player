package dev.sai.collectionplayer.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dev.sai.collectionplayer.App
import dev.sai.collectionplayer.instagram.Collection
import dev.sai.collectionplayer.instagram.InstagramException
import dev.sai.collectionplayer.instagram.Page
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * What Android Auto browses: collections, then their tracks. Loaded only when the car asks, and
 * kept while the service lives so that going back and forth doesn't repeat requests.
 */
@OptIn(UnstableApi::class)
class LibraryCallback(
    private val app: App,
    private val scope: CoroutineScope,
) : MediaLibrarySession.Callback {
    private var collections: List<MediaItem>? = null
    private val tracks = mutableMapOf<String, Loaded>()

    private class Loaded(val items: List<MediaItem>, val next: String?)

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        Futures.immediateFuture(LibraryResult.ofItem(folder(ROOT, "Library", null), params))

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val result = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        scope.launch {
            try {
                val all = if (parentId == ROOT) {
                    loadCollections()
                } else {
                    loadTracks(parentId.removePrefix(FOLDER)).items
                }
                result.set(LibraryResult.ofItemList(all.drop(page * pageSize).take(pageSize), params))
            } catch (e: InstagramException) {
                app.reportAccessProblem(e)
                result.set(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
            } catch (_: IOException) {
                result.set(LibraryResult.ofError(SessionError.ERROR_IO))
            }
        }
        return result
    }

    // The default rejects items without a URI, but ours only need their id.
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
    ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(mediaItems)

    /** The car sends just the id of the tapped track; queue its whole collection from there. */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: MutableList<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val tapped = mediaItems.singleOrNull()?.takeIf { it.mediaMetadata.title == null }
        for ((collectionId, loaded) in tracks) {
            val index = loaded.items.indexOfFirst { it.mediaId == tapped?.mediaId }
            if (index >= 0) {
                app.queueTail = QueueTail(collectionId, loaded.next)
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(loaded.items, index, C.TIME_UNSET),
                )
            }
        }
        return Futures.immediateFuture(
            MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs),
        )
    }

    private suspend fun loadCollections(): List<MediaItem> {
        collections?.let { return it }
        val found = mutableListOf<Collection>()
        var next: String? = null
        for (request in 1..COLLECTION_PAGES) {
            val page: Page<Collection> = app.repository.collections(next)
            found += page.items
            next = page.next ?: break
        }
        // The same choices as in the app's own library.
        val prefs = app.getSharedPreferences("library", Context.MODE_PRIVATE)
        val pinned = prefs.getStringSet("pinned", null).orEmpty()
        val hidden = prefs.getStringSet("hidden", null).orEmpty()
        return found
            .filter { it.id !in hidden }
            .sortedByDescending { it.id in pinned }
            .map { folder(FOLDER + it.id, it.name, it.coverUrl) }
            .also { collections = it }
    }

    private suspend fun loadTracks(collectionId: String): Loaded = tracks[collectionId] ?: run {
        val page = app.repository.tracks(collectionId)
        Loaded(page.items.filter { it.playable }.map { it.toMediaItem() }, page.next)
            .also { tracks[collectionId] = it }
    }

    private fun folder(id: String, title: String, artworkUrl: String?): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtworkUri(artworkUrl?.let(Uri::parse))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .build(),
        )
        .build()

    private companion object {
        const val ROOT = "root"
        const val FOLDER = "collection:"
        const val COLLECTION_PAGES = 3
    }
}
