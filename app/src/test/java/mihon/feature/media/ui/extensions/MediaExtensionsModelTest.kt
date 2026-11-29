package mihon.feature.media.ui.extensions

import io.kotest.matchers.shouldBe
import mihon.feature.media.runtime.MediaRepoEntry
import mihon.feature.media.runtime.MediaRepoFormat
import mihon.feature.media.runtime.MediaSourceManager
import org.junit.jupiter.api.Test
import shiori.domain.media.model.MediaSourceRepo

class MediaExtensionsModelTest {

    private val ours = MediaSourceManager.DEFAULT_REPOSITORY
    private val theirs = "https://example.org/zangetsu/index.json"

    private fun entry(
        key: String,
        version: String = "1.0.0",
        repo: String = ours,
        lang: String = "en",
        code: Int? = 1,
        name: String = key,
    ) = MediaRepoEntry(
        repoUrl = repo,
        key = key,
        name = name,
        lang = lang,
        type = listOf("anime"),
        version = version,
        versionCode = if (repo == ours) code else null,
        scriptUrl = "$repo/$key.js",
        sha256 = if (repo == ours) "x" else null,
        format = if (repo == ours) MediaRepoFormat.SHIORI else MediaRepoFormat.ZANGETSU,
    )

    @Test
    fun `sections split updates, installed and available by language`() {
        val hianime1 = entry("hianime", "1.0.0", code = 1, name = "HiAnime")
        val hianime2 = entry("hianime", "1.1.0", code = 2, name = "HiAnime")
        val anikoto = entry("anikoto", name = "AniKoto")
        val cube = entry("animecube", lang = "pl", name = "AnimeCube")
        val multi = entry("mix", lang = "multi", repo = theirs, name = "Mix")

        val sections = MediaExtensionSections.build(
            available = listOf(hianime1, hianime2, anikoto, cube, multi),
            installed = mapOf(hianime1.sourceId to hianime1, anikoto.sourceId to anikoto),
        )

        sections.updates shouldBe listOf(hianime2)
        sections.installed shouldBe listOf(anikoto)
        sections.available.map { it.first } shouldBe listOf("multi", "pl")
        sections.available.flatMap { it.second } shouldBe listOf(multi, cube)
    }

    @Test
    fun `the search filters every section by name`() {
        val a = entry("a", name = "HiAnime")
        val b = entry("b", name = "AnimeCube")
        val sections = MediaExtensionSections.build(listOf(a, b), mapOf(a.sourceId to a), query = "cube")
        sections.installed shouldBe emptyList()
        sections.available.flatMap { it.second } shouldBe listOf(b)
    }

    @Test
    fun `installed sources group ours first, then each repository by name`() {
        val repos = listOf(
            MediaSourceRepo(ours, "Shiori", "shiori", null),
            MediaSourceRepo(theirs, "Spyou's providers", "zangetsu", null),
        )
        val items =
            listOf(
                entry("z", repo = theirs),
                entry("b"),
                entry("a"),
                entry("q", repo = "https://other.net/repo/media.json"),
            )
        val groups = MediaSourceGroups.group(items, repos, "Our sources", { it })
        groups.map { it.title } shouldBe listOf("Our sources", "other.net/repo", "Spyou's providers")
        groups.first().sources.map { it.key } shouldBe listOf("a", "b")
    }

    @Test
    fun `repository urls are normalised and checked`() {
        MediaRepoInput.normalize("example.com/media.json") shouldBe "https://example.com/media.json"
        MediaRepoInput.normalize(" https://raw.githubusercontent.com/a/b/repo/media.json ") shouldBe
            "https://raw.githubusercontent.com/a/b/repo/media.json"
        MediaRepoInput.normalize("https://github.com/Spyou/zangetsu-providers/blob/main/index.json") shouldBe
            "https://raw.githubusercontent.com/Spyou/zangetsu-providers/main/index.json"
        MediaRepoInput.normalize("not a url") shouldBe null
        MediaRepoInput.normalize("localhost") shouldBe null
        MediaRepoInput.normalize("") shouldBe null
    }

    @Test
    fun `adding an existing or invalid repository is refused`() {
        val existing = listOf("https://example.com/media.json")
        MediaRepoInput.check("example.com/media.json/", existing) shouldBe MediaRepoInput.Result.Duplicate
        MediaRepoInput.check("ftp://x", existing) shouldBe MediaRepoInput.Result.Invalid
        MediaRepoInput.check("https://new.org/index.json", existing) shouldBe
            MediaRepoInput.Result.Valid("https://new.org/index.json")
    }

    @Test
    fun `the format label follows the repository kind`() {
        MediaExtensionsViewModel.formatLabel(MediaRepoFormat.ZANGETSU) shouldBe
            tachiyomi.i18n.MR.strings.media_repo_format_zangetsu
        MediaExtensionsViewModel.formatLabel(null) shouldBe tachiyomi.i18n.MR.strings.media_repo_format_shiori
    }
}
