package dev.sai.collectionplayer

import android.app.Application
import android.webkit.WebSettings
import android.webkit.WebView
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import dev.sai.collectionplayer.instagram.InstagramApi
import dev.sai.collectionplayer.instagram.InstagramException
import dev.sai.collectionplayer.instagram.InstagramRepository
import dev.sai.collectionplayer.playback.QueueEditor
import dev.sai.collectionplayer.playback.QueueTail
import dev.sai.collectionplayer.session.Session
import dev.sai.collectionplayer.session.WebViewCookieJar
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.CookieJar
import okhttp3.OkHttpClient

class App : Application(), SingletonImageLoader.Factory {
    val session by lazy { Session() }

    /** For Instagram's JSON endpoints: same cookies and User-Agent as the WebView. */
    private val apiClient by lazy {
        val userAgent = WebSettings.getDefaultUserAgent(this)
        OkHttpClient.Builder()
            .cookieJar(WebViewCookieJar())
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
            }
            .build()
    }

    /** For audio and images: their URLs are already signed, so the CDN never gets session cookies. */
    val mediaClient by lazy {
        apiClient.newBuilder().cookieJar(CookieJar.NO_COOKIES).build()
    }

    private val api by lazy { InstagramApi(apiClient, session::cookie) }

    val repository by lazy { InstagramRepository(api) }

    /** Set by the UI when it starts a collection; the playback service loads the rest from it. */
    @Volatile
    var queueTail: QueueTail? = null

    /** Present while the playback service is running. */
    var queueEditor: QueueEditor? = null

    /** A security check Instagram wants the user to complete, if any. */
    val checkpointUrl = MutableStateFlow<String?>(null)

    override fun onCreate() {
        super.onCreate()
        // Debuggable apps can get this turned on by default, which would expose cookies over adb.
        WebView.setWebContentsDebuggingEnabled(false)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { mediaClient })) }
            .build()

    /** Sends the user to the login page or security check if [e] calls for one. */
    fun reportAccessProblem(e: InstagramException) {
        when (e) {
            is InstagramException.LoginRequired -> session.expire()
            is InstagramException.Checkpoint -> checkpointUrl.value = e.url
            else -> Unit
        }
    }

    fun logout() {
        queueTail = null
        api.forgetTokens()
        session.logout()
    }
}
