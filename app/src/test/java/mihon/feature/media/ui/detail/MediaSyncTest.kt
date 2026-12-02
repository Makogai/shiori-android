package mihon.feature.media.ui.detail

import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import mihon.feature.media.core.MediaStream
import mihon.feature.media.runtime.MediaSourceInfo
import org.junit.jupiter.api.Test
import shiori.domain.media.model.MediaEpisode
import shiori.domain.media.model.MediaKind
import mihon.feature.media.runtime.MediaEpisode as RemoteEpisode

class MediaSyncTest {

    private fun remote(number: Int, raw: Map<String, Any> = emptyMap()) = RemoteEpisode(
        id = "$number",
        number = number.toDouble(),
        title = "Episode $number",
        url = "/ep/$number",
        thumbnail = "thumb$number",
        raw = JsonObject(
            raw.mapValues { (_, v) ->
                when (v) {
                    is Boolean -> JsonPrimitive(v)
                    is Number -> JsonPrimitive(v)
                    else -> JsonPrimitive(v.toString())
                }
            },
        ),
    )

    @Test
    fun `new episodes are inserted and known ones keep their progress`() {
        val stored = listOf(
            MediaEpisode.create(
                "/ep/1",
                "Old title",
            ).copy(id = 5, mediaId = 9, episodeNumber = 1.0, seen = true, positionMs = 100),
        )
        val diff = MediaSync.diff(
            9,
            stored,
            listOf(
                remote(1),
                remote(
                    2,
                    mapOf(
                        "filler" to true,
                        "season" to 2,
                        "duration" to 1440,
                    ),
                ),
            ),
            77,
        )

        diff.inserts.single().let {
            it.url shouldBe "/ep/2"
            it.mediaId shouldBe 9
            it.filler shouldBe true
            it.seasonNumber shouldBe 2.0
            it.durationMs shouldBe 1_440_000
            it.sourceOrder shouldBe 1
            it.dateFetch shouldBe 77
        }
        diff.updates.single().let {
            it.id shouldBe 5
            it.name shouldBe "Episode 1"
            it.seen shouldBe true
            it.positionMs shouldBe 100
            it.previewUrl shouldBe "thumb1"
        }
    }

    @Test
    fun `an unchanged episode is not rewritten`() {
        val fresh = MediaSync.fromRemote(9, remote(1), 0, 1).copy(id = 3)
        MediaSync.diff(9, listOf(fresh), listOf(remote(1)), 1).updates shouldBe emptyList()
    }

    @Test
    fun `anime sources make anime, others shows or movies`() {
        fun info(
            vararg type: String,
        ) = MediaSourceInfo("S", "en", null, null, type.toList(), null, JsonObject(emptyMap()))
        MediaSync.kindOf(info("anime"), "TV") shouldBe MediaKind.ANIME
        MediaSync.kindOf(null, null) shouldBe MediaKind.ANIME
        MediaSync.kindOf(info("movie", "tv"), "Movie") shouldBe MediaKind.MOVIE
        MediaSync.kindOf(info("tv"), "series") shouldBe MediaKind.TV
    }

    @Test
    fun `streams group by server label`() {
        val streams = listOf(
            MediaStream("u1", quality = "1080p", label = "HD-1"),
            MediaStream("u2", quality = "720p", label = "HD-1"),
            MediaStream("u3", label = null),
            MediaStream("u4", label = "Vidstream"),
        )
        val groups = StreamGroups.group(streams) { "Server $it" }
        groups.map { it.name to it.streams.size } shouldBe listOf("HD-1" to 2, "Server 1" to 1, "Vidstream" to 1)
    }

    @Test
    fun `a dub address of a stored sub episode is the same episode, and stored duplicates are merged`() {
        val sub = MediaEpisode.create(
            "anikoto://sub/874/1",
            "E1",
        ).copy(id = 1, mediaId = 9, episodeNumber = 1.0, seen = true)
        val dupe = MediaEpisode.create("anikoto://dub/874/1", "E1").copy(id = 2, mediaId = 9, episodeNumber = 1.0)
        val dubRemote = remote(1).copy(url = "anikoto://dub/874/1")
        val diff = MediaSync.diff(9, listOf(sub, dupe), listOf(dubRemote), 77)
        diff.inserts shouldBe emptyList()
        diff.deletes shouldBe listOf(2L)
        val fresh = MediaSync.diff(9, listOf(sub), listOf(dubRemote), 77)
        fresh.inserts shouldBe emptyList()
        fresh.deletes shouldBe emptyList()
    }
}
