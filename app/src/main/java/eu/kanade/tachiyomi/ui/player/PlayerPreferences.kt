package eu.kanade.tachiyomi.ui.player

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import mihon.feature.media.core.SkipToggles
import mihon.feature.media.core.WatchProgressPolicy
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore
import tachiyomi.core.common.preference.getEnum

enum class ResumeBehaviour {
    /** Resume and show "Resumed at … · Start over". */
    RESUME_WITH_PILL,

    /** Resume without the pill. */
    RESUME,

    /** Always start from the beginning. */
    START_OVER,
}

enum class SubtitleBackground { NONE, SHADOW, BOX }

@Inject
@SingleIn(AppScope::class)
class PlayerPreferences(
    preferenceStore: PreferenceStore,
) {
    /** Seconds per double tap: 5, 10, 15 or 30. */
    val doubleTapSeconds: Preference<Int> = preferenceStore.getInt("pref_player_double_tap_seconds", 10)

    val autoplay: Preference<Boolean> = preferenceStore.getBoolean("pref_player_autoplay", true)

    val skipFiller: Preference<Boolean> = preferenceStore.getBoolean("pref_player_skip_filler", false)

    val autoSkipOpening: Preference<Boolean> = preferenceStore.getBoolean("pref_player_auto_skip_op", false)

    val autoSkipEnding: Preference<Boolean> = preferenceStore.getBoolean("pref_player_auto_skip_ed", false)

    val autoSkipRecap: Preference<Boolean> = preferenceStore.getBoolean("pref_player_auto_skip_recap", false)

    val resumeBehaviour: Preference<ResumeBehaviour> =
        preferenceStore.getEnum("pref_player_resume", ResumeBehaviour.RESUME_WITH_PILL)

    /** Preferred height in pixels, 0 for Auto. */
    val defaultQuality: Preference<Int> = preferenceStore.getInt("pref_player_default_quality", 0)

    /** Percent of the default size (50–200). */
    val subtitleSize: Preference<Int> = preferenceStore.getInt("pref_player_subtitle_size", 100)

    val subtitleBackground: Preference<SubtitleBackground> =
        preferenceStore.getEnum("pref_player_subtitle_background", SubtitleBackground.SHADOW)

    /** Watched threshold in percent: 75, 85 or 90. */
    val watchedPercent: Preference<Int> =
        preferenceStore.getInt(
            "pref_player_watched_percent",
            (WatchProgressPolicy.DEFAULT_WATCHED_THRESHOLD * 100).toInt(),
        )

    /** Allow the volume gesture past 100% through a loudness boost. */
    val volumeBoost: Preference<Boolean> = preferenceStore.getBoolean("pref_player_volume_boost", true)

    val defaultFit: Preference<PlayerFit> = preferenceStore.getEnum("pref_player_fit", PlayerFit.FIT)

    fun snapshot() = PlayerSettings(
        doubleTapSeconds = doubleTapSeconds.get(),
        autoplay = autoplay.get(),
        skipFiller = skipFiller.get(),
        skipToggles = SkipToggles(op = autoSkipOpening.get(), ed = autoSkipEnding.get(), recap = autoSkipRecap.get()),
        resumeBehaviour = resumeBehaviour.get(),
        defaultQuality = defaultQuality.get().takeIf { it > 0 },
        watchedThreshold = watchedPercent.get() / 100.0,
        defaultFit = defaultFit.get(),
    )
}

/** The settings the view model reads, as plain values so tests can build them. */
data class PlayerSettings(
    val doubleTapSeconds: Int = 10,
    val autoplay: Boolean = true,
    val skipFiller: Boolean = false,
    val skipToggles: SkipToggles = SkipToggles(),
    val resumeBehaviour: ResumeBehaviour = ResumeBehaviour.RESUME_WITH_PILL,
    val defaultQuality: Int? = null,
    val watchedThreshold: Double = WatchProgressPolicy.DEFAULT_WATCHED_THRESHOLD,
    val defaultFit: PlayerFit = PlayerFit.FIT,
)
