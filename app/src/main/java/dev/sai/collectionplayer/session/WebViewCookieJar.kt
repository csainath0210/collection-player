package dev.sai.collectionplayer.session

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/** Makes OkHttp read and write the WebView's cookie store, so both share one session. */
class WebViewCookieJar(
    private val cookieManager: CookieManager = CookieManager.getInstance(),
) : CookieJar {

    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        cookieManager.getCookie(url.toString())
            ?.split(";")
            ?.mapNotNull { pair -> parsePair(url, pair) }
            .orEmpty()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { cookieManager.setCookie(url.toString(), it.toString()) }
    }

    private fun parsePair(url: HttpUrl, pair: String): Cookie? {
        val name = pair.substringBefore('=').trim()
        if (name.isEmpty() || '=' !in pair) return null
        return Cookie.Builder()
            .name(name)
            .value(pair.substringAfter('=').trim())
            .hostOnlyDomain(url.host)
            .build()
    }
}
