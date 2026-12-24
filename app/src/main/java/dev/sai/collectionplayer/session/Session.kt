package dev.sai.collectionplayer.session

import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val INSTAGRAM_URL = "https://www.instagram.com/"

/**
 * Whether a session cookie exists. That's only a hint that the user is logged in: Instagram can
 * have revoked it, which only an API call can tell. If one does, call [expire].
 */
class Session(
    private val cookieManager: CookieManager = CookieManager.getInstance(),
) {
    private val _loggedIn = MutableStateFlow(hasSessionCookie())
    val loggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()

    /** Re-reads the cookie store; call when the login WebView navigates. */
    fun refresh() {
        val loggedIn = hasSessionCookie()
        if (loggedIn && !_loggedIn.value) cookieManager.flush()
        _loggedIn.value = loggedIn
    }

    /** Writes cookies to disk so the session survives the process being killed. */
    fun persist() = cookieManager.flush()

    /** Drops a session Instagram rejected, so the login page doesn't mistake it for a new one. */
    fun expire() {
        val expired = "sessionid=; Domain=.instagram.com; Path=/; Max-Age=0; Secure"
        cookieManager.setCookie(INSTAGRAM_URL, expired) {
            cookieManager.flush()
            refresh()
        }
    }

    fun logout() {
        cookieManager.removeAllCookies {
            cookieManager.flush()
            WebStorage.getInstance().deleteAllData()
            refresh()
        }
    }

    fun cookie(name: String): String? =
        cookieManager.getCookie(INSTAGRAM_URL)
            ?.split(";")
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')

    private fun hasSessionCookie(): Boolean = !cookie("sessionid").isNullOrBlank()
}
