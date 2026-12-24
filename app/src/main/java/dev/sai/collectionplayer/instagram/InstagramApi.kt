package dev.sai.collectionplayer.instagram

import dev.sai.collectionplayer.session.INSTAGRAM_URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Messages are safe to show and log: they never contain tokens, cookies or media URLs. */
sealed class InstagramException(message: String) : Exception(message) {
    class LoginRequired : InstagramException("login required")
    class Checkpoint(val url: String) : InstagramException("checkpoint required")
    class Unplayable(reason: String) : InstagramException(reason)
    class Unexpected(reason: String) : InstagramException(reason)
}

/** Sends the same GraphQL requests as Instagram's web app. */
class InstagramApi(
    private val client: OkHttpClient,
    private val cookie: (name: String) -> String?,
) {
    private val tokenLock = Mutex()
    private var tokens: PageTokens? = null
    private var requestCount = 0

    /** Call on logout: the tokens belong to the logged-in account. */
    fun forgetTokens() {
        tokens = null
    }

    /** Runs a stored query and returns its `data` object. */
    suspend fun query(name: String, docId: String, variables: JsonObject): JsonObject =
        withContext(Dispatchers.IO) {
            val request = buildRequest(name, docId, variables, pageTokens())
            try {
                client.newCall(request).execute().use { readData(name, it) }
            } catch (e: InstagramException) {
                // They may have expired, so let the next attempt start with new ones.
                forgetTokens()
                throw e
            }
        }

    private suspend fun pageTokens(): PageTokens = tokenLock.withLock {
        val request = Request.Builder()
            .url(INSTAGRAM_URL)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("Sec-Fetch-Dest", "document")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Site", "none")
            .build()
        tokens ?: client.newCall(request).execute().use { response ->
            checkAccess(response)
            if (!response.isSuccessful) {
                throw InstagramException.Unexpected("home page returned HTTP ${response.code}")
            }
            PageTokens.fromHtml(response.body.string())
                ?: throw InstagramException.Unexpected("request tokens not found in the home page")
        }.also { tokens = it }
    }

    private fun buildRequest(name: String, docId: String, variables: JsonObject, tokens: PageTokens): Request {
        val form = FormBody.Builder()
            .apply { tokens.pageDetails.forEach { (key, value) -> add(key, value) } }
            .add("__d", "www")
            .add("__user", "0")
            .add("__a", "1")
            .add("__req", (++requestCount).toString(36))
            .add("dpr", "1")
            .add("__ccg", "EXCELLENT")
            .add("__comet_req", "7")
            .add("fb_dtsg", tokens.dtsg)
            .add("jazoest", tokens.jazoest)
            .add("lsd", tokens.lsd)
            .add("fb_api_caller_class", "RelayModern")
            .add("fb_api_req_friendly_name", name)
            .add("server_timestamps", "true")
            .add("variables", variables.toString())
            .add("doc_id", docId)
            .build()
        return Request.Builder()
            .url("${INSTAGRAM_URL}api/graphql")
            .header("Accept", "*/*")
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("Sec-Fetch-Dest", "empty")
            .header("Sec-Fetch-Mode", "cors")
            .header("Sec-Fetch-Site", "same-origin")
            .header("Origin", INSTAGRAM_URL.removeSuffix("/"))
            .header("Referer", INSTAGRAM_URL)
            .header("X-ASBD-ID", "359341")
            .header("X-CSRFToken", cookie("csrftoken").orEmpty())
            .header("X-FB-Friendly-Name", name)
            .header("X-FB-LSD", tokens.lsd)
            .header("X-IG-App-ID", "936619743392459")
            .post(form)
            .build()
    }

    private fun readData(name: String, response: Response): JsonObject {
        checkAccess(response)
        val status = "$name, HTTP ${response.code}"
        val body = response.body.string().removePrefix("for (;;);")
        val json = try {
            Json.parseToJsonElement(body) as? JsonObject
        } catch (_: SerializationException) {
            null
        } ?: throw InstagramException.Unexpected("response wasn't JSON ($status)")

        when (val message = json.string("message")) {
            null -> Unit
            "login_required" -> throw InstagramException.LoginRequired()
            "checkpoint_required" -> throw InstagramException.Checkpoint(checkpointUrl(json.string("checkpoint_url")))
            else -> throw InstagramException.Unexpected("$message ($status)")
        }
        return json["data"] as? JsonObject ?: run {
            val error = (json["errors"] as? JsonArray)?.firstOrNull() as? JsonObject ?: json
            val reason = listOfNotNull(
                error.string("message"),
                error.string("errorSummary"),
                error.string("errorDescription"),
                (error.string("error") ?: error.string("code"))?.let { "code $it" },
            ).joinToString(". ").ifEmpty { "no data" }
            throw InstagramException.Unexpected("$reason ($status)")
        }
    }

    /** Instagram can also refuse by redirecting to a page instead of returning an error. */
    private fun checkAccess(response: Response) {
        val path = response.request.url.encodedPath
        when {
            response.code == 401 || path.startsWith("/accounts/login") ->
                throw InstagramException.LoginRequired()
            path.startsWith("/challenge") || path.startsWith("/checkpoint") ->
                throw InstagramException.Checkpoint(response.request.url.toString())
        }
    }

    private fun checkpointUrl(link: String?): String {
        val url = link?.let { INSTAGRAM_URL.toHttpUrl().resolve(it) }
        val trusted = url != null && url.isHttps &&
            (url.host == "instagram.com" || url.host.endsWith(".instagram.com"))
        return if (trusted) url.toString() else INSTAGRAM_URL
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private companion object {
        const val ACCEPT_LANGUAGE = "en-US,en;q=0.9"
    }
}

/** Tokens the web app embeds in its pages and sends with every request. As secret as cookies. */
class PageTokens(
    val dtsg: String,
    val lsd: String,
    /** Request fields naming the account and site version the page was made for, where found. */
    val pageDetails: Map<String, String> = emptyMap(),
) {
    /** A checksum the web app derives from the main token. */
    val jazoest: String get() = "2" + dtsg.sumOf { it.code }

    companion object {
        private val DTSG = Regex(""""DTSGInitialData"\s*,\s*\[\]\s*,\s*\{\s*"token"\s*:\s*("[^"]+")""")
        private val LSD = Regex(""""LSD"\s*,\s*\[\]\s*,\s*\{\s*"token"\s*:\s*("[^"]+")""")

        fun fromHtml(html: String): PageTokens? {
            val dtsg = DTSG.token(html) ?: return null
            val lsd = LSD.token(html) ?: return null
            val details = PAGE_DETAILS.mapNotNull { (field, pattern) ->
                pattern.find(html)?.let { field to it.groupValues[1] }
            }
            return PageTokens(dtsg, lsd, details.toMap())
        }

        private val PAGE_DETAILS = mapOf(
            "av" to Regex(""""actorID"\s*:\s*"(\d+)""""),
            "__hs" to Regex(""""haste_session"\s*:\s*"([^"]+)""""),
            "__hsi" to Regex(""""hsi"\s*:\s*"(\d+)""""),
            "__rev" to Regex(""""client_revision"\s*:\s*(\d+)"""),
            "__spin_r" to Regex(""""__spin_r"\s*:\s*(\d+)"""),
            "__spin_b" to Regex(""""__spin_b"\s*:\s*"(\w+)""""),
            "__spin_t" to Regex(""""__spin_t"\s*:\s*(\d+)"""),
        )

        private fun Regex.token(html: String): String? =
            find(html)?.let { Json.decodeFromString<String>(it.groupValues[1]) }
    }
}
