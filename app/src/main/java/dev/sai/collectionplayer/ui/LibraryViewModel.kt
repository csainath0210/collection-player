package dev.sai.collectionplayer.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.sai.collectionplayer.App
import dev.sai.collectionplayer.instagram.Collection
import dev.sai.collectionplayer.instagram.InstagramException
import dev.sai.collectionplayer.instagram.Page
import dev.sai.collectionplayer.instagram.Track
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

/** The collections, and the tracks of the open one. Pages load as the user scrolls. */
class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as App

    var collections by mutableStateOf(Page<Collection>(emptyList(), null))
        private set
    var openCollection by mutableStateOf<Collection?>(null)
        private set
    var tracks by mutableStateOf(Page<Track>(emptyList(), null))
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            app.session.loggedIn.collect { loggedIn -> if (!loggedIn) reset() }
        }
    }

    fun loadCollections() {
        if (loading) return
        load { collections = collections + app.repository.collections(collections.next) }
    }

    fun open(collection: Collection) {
        openCollection = collection
        tracks = Page(emptyList(), null)
        loadJob?.cancel()
        loadTracksOf(collection)
    }

    fun loadMoreTracks() {
        if (loading) return
        openCollection?.let { loadTracksOf(it) }
    }

    fun closeCollection() {
        loadJob?.cancel()
        loading = false
        error = null
        openCollection = null
    }

    private fun loadTracksOf(collection: Collection) =
        load { tracks = tracks + app.repository.tracks(collection.id, tracks.next) }

    private fun load(block: suspend () -> Unit) {
        loading = true
        error = null
        lateinit var job: Job
        job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } catch (e: InstagramException) {
                error = e.message
                app.reportAccessProblem(e)
            } catch (_: IOException) {
                error = "No connection"
            } finally {
                // A cancelled load must not clear the flag of the one that replaced it.
                if (loadJob === job) loading = false
            }
        }
        loadJob = job
        job.start()
    }

    private fun reset() {
        closeCollection()
        collections = Page(emptyList(), null)
        tracks = Page(emptyList(), null)
    }

    private operator fun <T> Page<T>.plus(more: Page<T>) = Page(items + more.items, more.next)
}
