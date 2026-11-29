package eu.kanade.presentation.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.presentation.components.Glass
import eu.kanade.tachiyomi.ui.player.PlayerEpisode
import eu.kanade.tachiyomi.ui.player.PlayerPreferences
import eu.kanade.tachiyomi.ui.player.PlayerState
import eu.kanade.tachiyomi.ui.player.ResumeBehaviour
import eu.kanade.tachiyomi.ui.player.SubtitleBackground
import mihon.feature.media.core.StreamKind
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Check
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import kotlin.math.roundToInt
import kotlin.math.roundToLong

val PlayerSpeeds = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)

/** Everything a sheet can do, in one place so the screen passes a single object. */
class PlayerSheetActions(
    val setRate: (Float) -> Unit,
    val selectQuality: (Int?) -> Unit,
    val selectStream: (Int) -> Unit,
    val switchKind: (StreamKind) -> Unit,
    val selectAudio: (String?) -> Unit,
    val selectSubtitle: (Int) -> Unit,
    val setSubtitleDelay: (Long) -> Unit,
    val playEpisode: (PlayerEpisode) -> Unit,
    val enterPip: (() -> Unit)?,
    val close: () -> Unit,
)

@Composable
fun PlayerSheetContent(
    sheet: PlayerSheet,
    state: PlayerState,
    preferences: PlayerPreferences,
    actions: PlayerSheetActions,
) {
    val listState = rememberLazyListState()
    if (sheet == PlayerSheet.EPISODES) {
        val index = state.episodes.indexOfFirst { it.id == state.episode?.id }
        LaunchedEffect(Unit) { if (index > 0) listState.scrollToItem(index) }
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
        when (sheet) {
            PlayerSheet.SPEED -> speedItems(state, actions)
            PlayerSheet.QUALITY -> qualityItems(state, actions)
            PlayerSheet.SOURCES -> sourceItems(state, actions)
            PlayerSheet.AUDIO_SUBS -> audioSubItems(state, preferences, actions)
            PlayerSheet.EPISODES -> episodeItems(state.episodes, state.episode?.id) {
                actions.playEpisode(it)
                actions.close()
            }
            PlayerSheet.MORE -> moreItems(preferences, actions)
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun LazyListScope.header(text: @Composable () -> String) = item {
    Text(
        text = text(),
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = Glass.Secondary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
    )
}

private fun LazyListScope.note(text: @Composable () -> String) = item {
    Text(
        text = text(),
        fontSize = 13.sp,
        color = Glass.Secondary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )
}

@Composable
private fun CheckRow(
    title: String,
    selected: Boolean,
    subtitle: String? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (enabled) Color.White else Glass.Secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) Text(subtitle, fontSize = 12.sp, color = Glass.Secondary, maxLines = 1)
        }
        if (selected) Icon(MaterialSymbols.Rounded.Check, contentDescription = null, tint = Color(0xFF0A84FF))
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF34C759), checkedThumbColor = Color.White),
        )
    }
}

/** A row of segment buttons. */
@Composable
private fun <T> Segments(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Glass.Surface)
            .padding(2.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                color = if (on) Color.Black else Color.White,
                maxLines = 1,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (on) Color.White else Color.Transparent)
                    .clickable { onSelect(value) }
                    .padding(vertical = 8.dp),
            )
        }
    }
}

private fun LazyListScope.speedItems(state: PlayerState, actions: PlayerSheetActions) {
    header { stringResource(MR.strings.player_speed) }
    PlayerSpeeds.forEach { speed ->
        item {
            CheckRow(
                title = if (speed == 1f) stringResource(MR.strings.player_normal_speed) else "${formatRate(speed)}×",
                selected = state.rate == speed,
            ) {
                actions.setRate(speed)
                actions.close()
            }
        }
    }
}

private fun LazyListScope.qualityItems(state: PlayerState, actions: PlayerSheetActions) {
    header { stringResource(MR.strings.player_quality) }
    item {
        CheckRow(
            title = state.playingHeight?.takeIf { state.selectedQuality == null }
                ?.let { stringResource(MR.strings.player_auto_playing, "${it}p") }
                ?: stringResource(MR.strings.player_auto),
            selected = state.selectedQuality == null,
        ) {
            actions.selectQuality(null)
            actions.close()
        }
    }
    state.qualities.forEach { option ->
        item {
            CheckRow(
                title = option.label,
                subtitle = option.bitrate.takeIf { it > 0 }?.let { "%.1f Mbps".format(it / 1_000_000f) },
                selected = state.selectedQuality == option.height,
            ) {
                actions.selectQuality(option.height)
                actions.close()
            }
        }
    }
    if (state.qualities.size <= 1) note { stringResource(MR.strings.player_no_qualities) }
}

@Composable
private fun kindLabel(kind: StreamKind): String = when (kind) {
    StreamKind.SUB -> stringResource(MR.strings.player_sub)
    StreamKind.DUB -> stringResource(MR.strings.player_dub)
    StreamKind.RAW -> stringResource(MR.strings.player_raw)
    StreamKind.UNKNOWN -> "?"
}

private fun LazyListScope.sourceItems(state: PlayerState, actions: PlayerSheetActions) {
    if (state.availableKinds.size > 1) {
        header { stringResource(MR.strings.player_version) }
        item {
            Segments(
                options = state.availableKinds.map { it to kindLabel(it) },
                selected = state.kind ?: state.availableKinds.first(),
            ) {
                actions.switchKind(it)
                actions.close()
            }
        }
    }
    header { stringResource(MR.strings.player_sources) }
    itemsIndexed(state.streams) { index, stream ->
        val active = stream.url == state.activeStream?.url
        val failed = !active && stream.url in state.triedStreams
        val details = listOfNotNull(
            stream.quality,
            stream.kind.takeIf { it != StreamKind.UNKNOWN }?.let { kindLabel(it) },
            stream.container.raw.uppercase(),
            if (failed) stringResource(MR.strings.player_failed_stream) else null,
        ).joinToString(" · ")
        CheckRow(
            title = stream.label ?: stream.quality ?: "#${index + 1}",
            subtitle = details,
            selected = active,
        ) {
            actions.selectStream(index)
            actions.close()
        }
    }
}

private fun LazyListScope.audioSubItems(
    state: PlayerState,
    preferences: PlayerPreferences,
    actions: PlayerSheetActions,
) {
    header { stringResource(MR.strings.player_audio) }
    if (state.audioTracks.size <= 1) {
        note { stringResource(MR.strings.player_no_audio) }
    } else {
        state.audioTracks.forEach { track ->
            item { CheckRow(track.label, selected = track.id == state.selectedAudio) { actions.selectAudio(track.id) } }
        }
    }
    header { stringResource(MR.strings.player_subtitles) }
    if (state.subtitles.isEmpty()) {
        note { stringResource(MR.strings.player_no_subtitles) }
    } else {
        item {
            CheckRow(stringResource(MR.strings.player_subtitles_off), selected = state.selectedSubtitle < 0) {
                actions.selectSubtitle(-1)
            }
        }
        state.subtitles.forEachIndexed { index, option ->
            item {
                CheckRow(option.label, selected = index == state.selectedSubtitle) { actions.selectSubtitle(index) }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val seconds = state.subtitleDelayMs / 1000f
                    Text(
                        stringResource(MR.strings.player_subtitle_delay, "%+.1f s".format(seconds)),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(MR.strings.player_reset),
                        color = Color(0xFF0A84FF),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { actions.setSubtitleDelay(0) }
                            .padding(8.dp),
                    )
                }
                Slider(
                    value = state.subtitleDelayMs.toFloat(),
                    onValueChange = { actions.setSubtitleDelay((it / 100f).roundToLong() * 100) },
                    valueRange = -10_000f..10_000f,
                    colors = glassSlider(),
                )
            }
        }
    }
    item {
        val size by preferences.subtitleSize.collectAsState()
        Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            Text("${stringResource(MR.strings.player_subtitle_size)} $size%")
            Slider(
                value = size.toFloat(),
                onValueChange = { preferences.subtitleSize.set((it / 10).roundToInt() * 10) },
                valueRange = 50f..200f,
                colors = glassSlider(),
            )
        }
    }
    header { stringResource(MR.strings.player_subtitle_background) }
    item {
        val background by preferences.subtitleBackground.collectAsState()
        Segments(
            options = listOf(
                SubtitleBackground.NONE to stringResource(MR.strings.player_subtitle_bg_none),
                SubtitleBackground.SHADOW to stringResource(MR.strings.player_subtitle_bg_shadow),
                SubtitleBackground.BOX to stringResource(MR.strings.player_subtitle_bg_box),
            ),
            selected = background,
            onSelect = preferences.subtitleBackground::set,
        )
    }
}

@Composable
private fun glassSlider() = SliderDefaults.colors(
    thumbColor = Color.White,
    activeTrackColor = Color.White,
    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
)

fun LazyListScope.episodeItems(
    episodes: List<PlayerEpisode>,
    currentId: String?,
    onClick: (PlayerEpisode) -> Unit,
) {
    itemsIndexed(episodes, key = { _, it -> it.id }) { _, episode ->
        EpisodeRow(episode, current = episode.id == currentId, onClick = { onClick(episode) })
    }
}

@Composable
fun EpisodeRow(episode: PlayerEpisode, current: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (current) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(120.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Glass.Surface),
            contentAlignment = Alignment.Center,
        ) {
            if (episode.still != null) {
                AsyncImage(
                    model = episode.still,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            } else {
                Text(formatNumber(episode.number), fontWeight = FontWeight.SemiBold, color = Glass.Secondary)
            }
            if (episode.durationMs > 0 && episode.positionMs > 0 && !episode.seen) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth((episode.positionMs.toFloat() / episode.durationMs).coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(Color(0xFFFF453A)),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = episodeLine(episode),
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontSize = 14.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (episode.filler) Badge(stringResource(MR.strings.player_filler), Color(0xFFFF9F0A))
                if (current) Badge(stringResource(MR.strings.player_playing), Color(0xFF0A84FF))
            }
        }
        if (episode.seen) {
            Icon(
                MaterialSymbols.Rounded.Check,
                contentDescription = stringResource(MR.strings.player_watched),
                tint = Glass.Secondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

private fun LazyListScope.moreItems(preferences: PlayerPreferences, actions: PlayerSheetActions) {
    actions.enterPip?.let { enter ->
        item {
            CheckRow(stringResource(MR.strings.player_pip), selected = false) {
                actions.close()
                enter()
            }
        }
    }
    header { stringResource(MR.strings.player_double_tap_step) }
    item {
        val step by preferences.doubleTapSeconds.collectAsState()
        Segments(
            options = listOf(5, 10, 15, 30).map { it to stringResource(MR.strings.player_seconds, it) },
            selected = step,
            onSelect = preferences.doubleTapSeconds::set,
        )
    }
    item { Spacer(Modifier.height(8.dp)) }
    item {
        val value by preferences.autoplay.collectAsState()
        SwitchRow(stringResource(MR.strings.player_autoplay), value, preferences.autoplay::set)
    }
    item {
        val value by preferences.skipFiller.collectAsState()
        SwitchRow(stringResource(MR.strings.player_skip_filler), value, preferences.skipFiller::set)
    }
    item {
        val value by preferences.autoSkipOpening.collectAsState()
        SwitchRow(stringResource(MR.strings.player_auto_skip_op), value, preferences.autoSkipOpening::set)
    }
    item {
        val value by preferences.autoSkipEnding.collectAsState()
        SwitchRow(stringResource(MR.strings.player_auto_skip_ed), value, preferences.autoSkipEnding::set)
    }
    item {
        val value by preferences.autoSkipRecap.collectAsState()
        SwitchRow(stringResource(MR.strings.player_auto_skip_recap), value, preferences.autoSkipRecap::set)
    }
    item {
        val value by preferences.volumeBoost.collectAsState()
        SwitchRow(stringResource(MR.strings.player_volume_boost), value, preferences.volumeBoost::set)
    }
    header { stringResource(MR.strings.player_resume) }
    listOf(
        ResumeBehaviour.RESUME_WITH_PILL to MR.strings.player_resume_pill,
        ResumeBehaviour.RESUME to MR.strings.player_resume_silent,
        ResumeBehaviour.START_OVER to MR.strings.player_resume_start_over,
    ).forEach { (behaviour, label) ->
        item {
            val value by preferences.resumeBehaviour.collectAsState()
            CheckRow(stringResource(label), selected = value == behaviour) {
                preferences.resumeBehaviour.set(behaviour)
            }
        }
    }
    header { stringResource(MR.strings.player_default_quality) }
    item {
        val value by preferences.defaultQuality.collectAsState()
        Segments(
            options = listOf(0, 480, 720, 1080).map {
                it to
                    if (it == 0) stringResource(MR.strings.player_auto) else "${it}p"
            },
            selected = value,
            onSelect = preferences.defaultQuality::set,
        )
    }
}
