package mihon.feature.media.core

class MediaHttpResponse(
    val status: Int,
    val body: String,
)

/**
 * The one HTTP call MediaCore clients make, injectable so tests use stubs and the app can route through its own
 * client (proxy, user agent, rate limits).
 */
fun interface MediaHttp {
    suspend fun get(url: String, headers: Map<String, String>): MediaHttpResponse
}
