package mihon.feature.media.tracking.tv

import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.network.await
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import shiori.domain.media.model.MediaKind

/** TMDB recommendations and IMDb ids, with the optional build-time read token (never logged). */
class TmdbClient(private val token: String, private val client: OkHttpClient) {

    val enabled: Boolean get() = token.isNotBlank()

    suspend fun recommendations(kind: MediaKind, tmdbId: Long): List<TvRec> =
        TmdbParser.recommendations(get("$API/${type(kind)}/$tmdbId/recommendations"), kind)

    /** The IMDb id of a TMDB entry, to open it through Cinemeta. */
    suspend fun imdbId(kind: MediaKind, tmdbId: Long): String? =
        TmdbParser.imdbId(get("$API/${type(kind)}/$tmdbId/external_ids"))

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
        client.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw HttpException(response.code)
            response.body.string()
        }
    }

    companion object {
        const val API = "https://api.themoviedb.org/3"

        fun type(kind: MediaKind) = if (kind == MediaKind.MOVIE) "movie" else "tv"
    }
}

object TmdbParser {
    private const val IMAGES = "https://image.tmdb.org/t/p/w342"

    fun recommendations(body: String, kind: MediaKind): List<TvRec> {
        val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return emptyList()
        return (root["results"] as? JsonArray).orEmpty().mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val id = (row["id"] as? JsonPrimitive)?.longOrNull ?: return@mapNotNull null
            val title = row.text("title") ?: row.text("name") ?: return@mapNotNull null
            val date = row.text("release_date") ?: row.text("first_air_date")
            TvRec(
                kind = kind,
                title = title,
                year = date?.take(4)?.toIntOrNull(),
                imdbId = null,
                tmdbId = id,
                traktId = null,
                poster = row.text("poster_path")?.let { IMAGES + it },
            )
        }
    }

    fun imdbId(body: String): String? = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        ?.text("imdb_id")?.takeIf { it.startsWith("tt") }

    private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}
