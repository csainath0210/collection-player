package dev.sai.collectionplayer

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dev.sai.collectionplayer.session.INSTAGRAM_URL
import dev.sai.collectionplayer.ui.CollectionScreen
import dev.sai.collectionplayer.ui.LibraryScreen
import dev.sai.collectionplayer.ui.LibraryViewModel
import dev.sai.collectionplayer.ui.LoginScreen
import dev.sai.collectionplayer.ui.MiniPlayer
import dev.sai.collectionplayer.ui.NowPlayingScreen
import dev.sai.collectionplayer.ui.PlayerViewModel

class MainActivity : ComponentActivity() {
    private val app get() = application as App
    private val library: LibraryViewModel by viewModels()
    private val player: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    val loggedIn by app.session.loggedIn.collectAsState()
                    val checkpointUrl by app.checkpointUrl.collectAsState()
                    val checkpoint = checkpointUrl
                    val content = Modifier.safeDrawingPadding()
                    when {
                        !loggedIn -> LoginScreen(
                            startUrl = "${INSTAGRAM_URL}accounts/login/",
                            onNavigated = app.session::refresh,
                            modifier = content,
                        )
                        // Instagram wants the user to confirm something. Only they can finish it.
                        checkpoint != null -> Column(content) {
                            Button(onClick = { app.checkpointUrl.value = null }) {
                                Text("I've finished this check")
                            }
                            LoginScreen(startUrl = checkpoint, onNavigated = app.session::refresh)
                        }
                        else -> Main(content)
                    }
                }
            }
        }
    }

    @Composable
    private fun Main(modifier: Modifier) {
        var showNowPlaying by rememberSaveable { mutableStateOf(false) }
        val collection = library.openCollection
        Column(modifier.fillMaxSize()) {
            if (collection == null) {
                LibraryScreen(library, onLogout = ::logout, Modifier.weight(1f))
            } else {
                CollectionScreen(
                    model = library,
                    collection = collection,
                    currentShortcode = player.state.item?.mediaId,
                    onPlay = { start, shuffle -> player.play(collection, library.tracks, start, shuffle) },
                    onPlayNext = {
                        player.playNext(it)
                        toast("Playing next")
                    },
                    onAddToQueue = {
                        player.addToQueue(it)
                        toast("Added to queue")
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            MiniPlayer(player, onExpand = { showNowPlaying = true })
        }
        AnimatedVisibility(
            visible = showNowPlaying,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            NowPlayingScreen(player, onClose = { showNowPlaying = false })
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun logout() {
        player.clear()
        app.logout()
    }

    override fun onPause() {
        super.onPause()
        app.session.persist()
    }
}
