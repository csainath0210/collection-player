package dev.sai.collectionplayer.instagram

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** Made-up data in the shape of Instagram's responses. */
class ParsingTest {

    @Test fun collectionsSkipTheGeneratedOnes() {
        val page = parseCollections(
            json(
                """{"viewer":{"collections_unified_with_auto_collections":{"edges":[
                {"node":{"__typename":"IGAllMediaAutoCollection","collection_id":"ALL","collection_name":"All posts","collection_media_count":null,"cover_media":null}},
                {"node":{"__typename":"MediaCollection","collection_id":"7","collection_name":"Songs","collection_media_count":42,
                 "cover_media":{"image_versions2":{"candidates":[{"url":"https://example.com/c.jpg"}]}},"cover_media_list":null}}
                ],"page_info":{"end_cursor":"11","has_next_page":true}}}}""",
            ),
        )
        assertEquals(listOf(Collection("7", "Songs", "https://example.com/c.jpg", 42)), page.items)
        assertEquals("11", page.next)
    }

    @Test fun onlyVideosArePlayable() {
        val page = parseTracks(
            json(
                """{"fetch__MediaCollection":{"media":{"edges":[
                {"node":{"pk":"1","code":"a","media_type":2,"video_duration":31.5,"user":{"username":"singer"},"caption":{"text":"hi"},"unused":1}},
                {"node":{"pk":"2","code":"b","media_type":1,"video_duration":null,"user":null,"caption":null}},
                {"node":{"pk":"3","code":"c","media_type":8}}
                ],"page_info":{"end_cursor":"x","has_next_page":false}}}}""",
            ),
            collectionId = "7",
        )
        assertEquals(listOf(null, "photo", "carousel"), page.items.map { it.unplayableReason })
        assertEquals(Track("1", "7", "a", "singer", "hi", null, 31_500, null), page.items.first())
        assertNull(page.next)
    }

    @Test fun mediaUrlsAreRead() {
        val media = parseMediaUrls(
            json(
                """{"xdt_api__v1__media__shortcode__web_info":{"items":[{"has_audio":true,
                "video_dash_manifest":"<MPD/>","video_versions":[{"url":"https://example.com/v.mp4","type":101}]}]}}""",
            ),
        )
        assertEquals("<MPD/>", media.dashManifest)
        assertEquals("https://example.com/v.mp4", media.progressiveUrl)
    }

    @Test fun missingAndSilentPostsAreUnplayable() {
        listOf(
            """{"xdt_api__v1__media__shortcode__web_info":null}""",
            """{"xdt_api__v1__media__shortcode__web_info":{"items":[]}}""",
            """{"xdt_api__v1__media__shortcode__web_info":{"items":[{"has_audio":false,"video_versions":null}]}}""",
        ).forEach {
            assertThrows(InstagramException.Unplayable::class.java) { parseMediaUrls(json(it)) }
        }
    }

    @Test fun tokensAreFoundInThePage() {
        val tokens = PageTokens.fromHtml(
            """<script>[["DTSGInitialData",[],{"token":"ab:1"},258],["LSD",[],{"token":"xyz"},323]]</script>""",
        )!!
        assertEquals("ab:1", tokens.dtsg)
        assertEquals("xyz", tokens.lsd)
        // 2, then the sum of the character codes: 97 + 98 + 58 + 49.
        assertEquals("2302", tokens.jazoest)
        assertNull(PageTokens.fromHtml("<html></html>"))
    }

    private fun json(text: String) = Json.parseToJsonElement(text).jsonObject
}
