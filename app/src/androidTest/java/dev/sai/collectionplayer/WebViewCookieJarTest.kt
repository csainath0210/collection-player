package dev.sai.collectionplayer

import android.webkit.CookieManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.sai.collectionplayer.session.WebViewCookieJar
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebViewCookieJarTest {
    private val server = MockWebServer()
    private val cookies = CookieManager.getInstance()
    private val client = OkHttpClient.Builder().cookieJar(WebViewCookieJar()).build()

    @Before fun setUp() = server.start()

    @After fun tearDown() {
        // Expire only this test's cookies: the device may hold a real session.
        listOf("a", "b", "fromServer").forEach {
            cookies.setCookie(server.url("/").toString(), "$it=; Max-Age=0")
        }
        server.close()
    }

    @Test fun webViewCookiesAreSentByOkHttp() {
        val url = server.url("/")
        cookies.setCookie(url.toString(), "a=1; HttpOnly")
        cookies.setCookie(url.toString(), "b=\"x=y\"")
        server.enqueue(MockResponse())

        client.newCall(Request.Builder().url(url).build()).execute().close()

        val sent = server.takeRequest().headers["Cookie"].orEmpty().split("; ").toSet()
        assertEquals(setOf("a=1", "b=\"x=y\""), sent)
    }

    @Test fun okHttpCookiesReachTheWebView() {
        val url = server.url("/")
        server.enqueue(MockResponse(headers = okhttp3.Headers.headersOf("Set-Cookie", "fromServer=2; Path=/")))

        client.newCall(Request.Builder().url(url).build()).execute().close()

        assertEquals("fromServer=2", cookies.getCookie(url.toString()))
    }
}
