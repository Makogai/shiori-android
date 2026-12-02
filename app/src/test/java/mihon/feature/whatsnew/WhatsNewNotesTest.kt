package mihon.feature.whatsnew

import eu.kanade.tachiyomi.BuildConfig
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

/**
 * Every release needs a What's new entry: add one to `notesByVersion` (WhatsNewSheet.kt) for the release's
 * versionCode, or the update shows nothing. The newest entry may be ahead of the current versionCode (it is written
 * before the release bumps it) but never behind.
 */
class WhatsNewNotesTest {

    private val versions = notesByVersion.map { it.first }

    @Test
    fun `the current release has a What's new entry`() {
        versions.max() shouldBeGreaterThanOrEqual BuildConfig.VERSION_CODE
    }

    @Test
    fun `entries are unique, oldest first and never empty`() {
        versions shouldBe versions.distinct().sorted()
        notesByVersion.all { it.second.isNotEmpty() } shouldBe true
    }

    @Test
    fun `an update from 64 opens with the accounts showcase`() {
        whatsNewVersions(sinceVersion = 64, all = listOf(63, ACCOUNTS_SHOWCASE_VERSION)) shouldBe
            listOf(ACCOUNTS_SHOWCASE_VERSION)
        (ACCOUNTS_SHOWCASE_VERSION in versions) shouldBe true
    }

    @Test
    fun `an update from before accounts shows the TV release too`() {
        whatsNewVersions(sinceVersion = 62, all = listOf(58, 63, ACCOUNTS_SHOWCASE_VERSION)) shouldBe
            listOf(ACCOUNTS_SHOWCASE_VERSION, 63)
        shouldShowWhatsNew(seenVersion = 64, currentVersion = 65, onboarded = true) shouldBe true
    }
}
