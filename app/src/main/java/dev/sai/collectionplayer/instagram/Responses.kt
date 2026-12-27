package dev.sai.collectionplayer.instagram

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Only the fields the app uses. A null list counts as an empty one. */
internal val responseJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

@Serializable
internal class CollectionsData(val viewer: Viewer) {
    @Serializable
    class Viewer(
        @SerialName("collections_unified_with_auto_collections")
        val collections: Connection<CollectionNode>,
    )
}

@Serializable
internal class CollectionNode(
    @SerialName("__typename") val typename: String,
    @SerialName("collection_id") val id: String,
    @SerialName("collection_name") val name: String,
    @SerialName("collection_media_count") val count: Int? = null,
    @SerialName("cover_media") val cover: Cover? = null,
    @SerialName("cover_media_list") val covers: List<Cover> = emptyList(),
) {
    @Serializable
    class Cover(@SerialName("image_versions2") val images: Images? = null)
}

@Serializable
internal class TracksData(
    @SerialName("fetch__MediaCollection") val collection: MediaCollection? = null,
) {
    @Serializable
    class MediaCollection(val media: Connection<PostNode>? = null)
}

@Serializable
internal class PostNode(
    val pk: String,
    val code: String,
    @SerialName("media_type") val mediaType: Int,
    @SerialName("image_versions2") val images: Images? = null,
    @SerialName("video_duration") val durationSeconds: Double? = null,
    val user: User? = null,
    val caption: Caption? = null,
) {
    @Serializable
    class User(val username: String)

    @Serializable
    class Caption(val text: String? = null)
}

@Serializable
internal class MediaData(
    @SerialName("xdt_api__v1__media__shortcode__web_info") val info: Info? = null,
) {
    @Serializable
    class Info(val items: List<Post> = emptyList())

    @Serializable
    class Post(
        @SerialName("has_audio") val hasAudio: Boolean? = null,
        @SerialName("video_dash_manifest") val dashManifest: String? = null,
        @SerialName("video_versions") val videoVersions: List<Link> = emptyList(),
        @SerialName("clips_metadata") val clips: Clips? = null,
    )

    /** Present on reels made with a licensed song. */
    @Serializable
    class Clips(@SerialName("music_info") val music: Music? = null)

    @Serializable
    class Music(@SerialName("music_asset_info") val asset: Asset? = null)

    @Serializable
    class Asset(val title: String? = null, @SerialName("display_artist") val artist: String? = null)
}

@Serializable
internal class Connection<T>(
    val edges: List<Edge<T>> = emptyList(),
    @SerialName("page_info") val pageInfo: PageInfo,
)

@Serializable
internal class Edge<T>(val node: T)

@Serializable
internal class PageInfo(
    @SerialName("end_cursor") private val endCursor: String? = null,
    @SerialName("has_next_page") private val hasNextPage: Boolean = false,
) {
    val next: String? get() = endCursor.takeIf { hasNextPage }
}

@Serializable
internal class Images(val candidates: List<Link> = emptyList())

@Serializable
internal class Link(val url: String)
