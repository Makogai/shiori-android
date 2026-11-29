package mihon.feature.media.tracking.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.tachiyomi.data.track.anime.AnimeSearchResult
import eu.kanade.tachiyomi.data.track.anime.AnimeStatus
import eu.kanade.tachiyomi.data.track.anime.AnimeTrackers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import mihon.feature.media.tracking.SyncState
import mihon.feature.media.tracking.TrackBadge
import mihon.feature.media.tracking.TrackRow
import mihon.feature.media.tracking.TrackingTexts
import mihon.feature.media.tracking.TvEpisodeCode
import shiori.domain.media.model.MediaKind
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.GroupedDivider
import tachiyomi.presentation.core.components.GroupedRow
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.GroupedSection
import tachiyomi.presentation.core.theme.card
import tachiyomi.presentation.core.theme.readableAccent
import java.text.DateFormat
import java.util.Date

private val FailedRed = Color(0xFFFF3B30)

/** A status colour per list status, for chips and poster dots. */
fun statusColor(status: AnimeStatus?): Color = when (status) {
    AnimeStatus.WATCHING, null -> Color(0xFF34C759)
    AnimeStatus.REWATCHING -> Color(0xFF30B0C7)
    AnimeStatus.COMPLETED -> Color(0xFF0A84FF)
    AnimeStatus.ON_HOLD -> Color(0xFFFF9F0A)
    AnimeStatus.DROPPED -> Color(0xFF8E8E93)
    AnimeStatus.PLAN_TO_WATCH -> Color(0xFFAF52DE)
}

/** The poster's status dot with the tracker initial, and a red ring when the last sync failed. */
@Composable
fun BoxScope.TrackBadgeDot(badge: TrackBadge?) {
    if (badge == null || !badge.visible) return
    if (badge.failed) {
        Box(
            Modifier
                .matchParentSize()
                .border(2.dp, FailedRed, RoundedCornerShape(8.dp)),
        )
    }
    Row(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(5.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (badge.failed) FailedRed else statusColor(badge.status)),
        )
        Spacer(Modifier.width(3.dp))
        Text(badge.initial, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

/** "[AL] Watching · 5/28 · ★8 ✓" per tracker, and "+ Track" when a logged-in tracker isn't linked. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrackingChips(
    rows: List<TrackRow>,
    showAdd: Boolean,
    onOpen: () -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty() && !showAdd) return
    FlowRow(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rows.forEach { row -> TrackChip(row, onOpen) }
        if (showAdd) {
            Text(
                text = "+ " + stringResource(MR.strings.media_track_add),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.card)
                    .clickable(role = Role.Button, onClick = onAdd)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun TrackChip(row: TrackRow, onClick: () -> Unit) {
    val failed = row.meta.state == SyncState.FAILED
    val track = row.track
    val progress = when (row.kind) {
        // "[TR] Watching · S1E5 ✓"; a movie's status says it all.
        MediaKind.TV -> TvEpisodeCode.label(track.lastEpisodeSeen.toInt())
        MediaKind.MOVIE -> null
        else -> if (track.totalEpisodes > 0) {
            "${track.lastEpisodeSeen.toInt()}/${track.totalEpisodes}"
        } else {
            track.lastEpisodeSeen.toInt().toString()
        }
    }
    val parts = listOfNotNull(
        stringResource(TrackingTexts.status(row.status)),
        progress,
        track.score.takeIf { it > 0 }?.let { "★" + formatScore(it) },
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.card)
            .then(if (failed) Modifier.border(1.dp, FailedRed, CircleShape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 6.dp, end = 10.dp, top = 5.dp, bottom = 5.dp),
    ) {
        Text(
            text = AnimeTrackers.initial(track.trackerId),
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(statusColor(row.status))
                .padding(horizontal = 5.dp, vertical = 1.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(parts.joinToString(" · "), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.width(6.dp))
        SyncGlyph(row.meta.state)
    }
}

@Composable
private fun SyncGlyph(state: SyncState) {
    when (state) {
        SyncState.SYNCED -> Text("✓", color = Color(0xFF34C759), fontSize = 12.sp)
        SyncState.SYNCING -> CircularProgressIndicator(Modifier.size(11.dp), strokeWidth = 1.5.dp)
        SyncState.QUEUED -> Text("⏱", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SyncState.FAILED -> Text("!", color = FailedRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

private fun formatScore(score: Double): String =
    if (score % 1.0 == 0.0) score.toInt().toString() else "%.1f".format(score)

private val Statuses = listOf(
    AnimeStatus.WATCHING,
    AnimeStatus.PLAN_TO_WATCH,
    AnimeStatus.COMPLETED,
    AnimeStatus.REWATCHING,
    AnimeStatus.ON_HOLD,
    AnimeStatus.DROPPED,
)

/** Everything about the entry's trackers, in episode wording. */
@Composable
fun TrackingSheet(
    rows: List<TrackRow>,
    personalScore: Int?,
    trackerNames: List<String>,
    onStatus: (TrackRow, AnimeStatus) -> Unit,
    onProgress: (TrackRow, Int) -> Unit,
    onScore: (Int?) -> Unit,
    onRetry: (TrackRow) -> Unit,
    onLogIn: () -> Unit,
    onOpen: (TrackRow) -> Unit,
    onRemove: (TrackRow, Boolean) -> Unit,
    onAdd: (() -> Unit)?,
    onDismissRequest: () -> Unit,
) {
    var removing by remember { mutableStateOf<TrackRow?>(null) }
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(
                text = stringResource(MR.strings.media_track_tracking),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp),
            )
            Text(
                text = stringResource(MR.strings.media_track_with, trackerNames.joinToString(" · ")),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 2.dp, bottom = 12.dp),
            )
            if (rows.isNotEmpty()) {
                GroupedSection(header = stringResource(MR.strings.media_track_score)) {
                    ScorePicker(personalScore, onScore, Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
                }
            } else if (onAdd == null) {
                val names = trackerNames.joinToString(" / ")
                GroupedSection(footer = stringResource(MR.strings.media_track_log_in_hint, names)) {
                    GroupedRow(
                        title = stringResource(MR.strings.media_track_log_in),
                        titleColor = MaterialTheme.colorScheme.readableAccent(),
                        onClick = onLogIn,
                    )
                }
            }
            rows.forEach { row ->
                TrackerSection(
                    row = row,
                    onStatus = { onStatus(row, it) },
                    onProgress = { onProgress(row, it) },
                    onRetry = { onRetry(row) },
                    onLogIn = onLogIn,
                    onOpen = { onOpen(row) },
                    onRemove = { removing = row },
                )
            }
            if (onAdd != null) {
                GroupedSection(modifier = Modifier.padding(top = 18.dp)) {
                    GroupedRow(
                        title = "+ " + stringResource(MR.strings.media_track_add),
                        titleColor = MaterialTheme.colorScheme.primary,
                        chevron = false,
                        onClick = onAdd,
                    )
                }
            }
        }
    }
    removing?.let { row ->
        var alsoRemote by remember { mutableStateOf(false) }
        val name = row.api?.name ?: AnimeTrackers.initial(row.track.trackerId)
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(MR.strings.media_track_remove)) },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { alsoRemote = !alsoRemote },
                ) {
                    Checkbox(checked = alsoRemote, onCheckedChange = { alsoRemote = it })
                    Text(stringResource(MR.strings.media_track_remove_remote, name))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemove(row, alsoRemote)
                        removing = null
                    },
                ) { Text(stringResource(MR.strings.media_track_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { removing = null }) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
    }
}

@Composable
private fun TrackerSection(
    row: TrackRow,
    onStatus: (AnimeStatus) -> Unit,
    onProgress: (Int) -> Unit,
    onRetry: () -> Unit,
    onLogIn: () -> Unit,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
) {
    val name = row.api?.name ?: AnimeTrackers.initial(row.track.trackerId)
    val stateText = stringResource(
        when (row.meta.state) {
            SyncState.SYNCED -> MR.strings.media_track_state_synced
            SyncState.SYNCING -> MR.strings.media_track_state_syncing
            SyncState.QUEUED -> MR.strings.media_track_state_queued
            SyncState.FAILED -> MR.strings.media_track_state_failed
        },
    )
    GroupedSection(header = "$name · $stateText") {
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Statuses.forEach { status ->
                Pill(
                    text = stringResource(TrackingTexts.status(status)),
                    selected = row.status == status,
                    onClick = { onStatus(status) },
                )
            }
        }
        GroupedDivider(startInset = 16.dp)
        ProgressRow(row, onProgress)
        val dates = listOfNotNull(
            row.track.startDate.takeIf {
                it > 0
            }?.let { stringResource(MR.strings.media_track_started) + " " + date(it) },
            row.track.finishDate.takeIf { it > 0 }?.let {
                stringResource(MR.strings.media_track_finished) + " " +
                    date(it)
            },
        )
        if (dates.isNotEmpty()) {
            GroupedDivider(startInset = 16.dp)
            Text(
                text = dates.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        if (row.meta.state == SyncState.FAILED || row.meta.state == SyncState.QUEUED) {
            GroupedDivider(startInset = 16.dp)
            if (row.meta.authError) {
                GroupedRow(
                    title = stringResource(MR.strings.media_track_log_in),
                    titleColor = FailedRed,
                    onClick = onLogIn,
                )
            } else {
                GroupedRow(
                    title = stringResource(MR.strings.media_track_retry),
                    titleColor = MaterialTheme.colorScheme.primary,
                    chevron = false,
                    onClick = onRetry,
                )
            }
        }
        GroupedDivider(startInset = 16.dp)
        GroupedRow(title = stringResource(MR.strings.media_track_open, name), onClick = onOpen)
        GroupedDivider(startInset = 16.dp)
        GroupedRow(
            title = stringResource(MR.strings.media_track_remove),
            titleColor = FailedRed,
            chevron = false,
            onClick = onRemove,
        )
    }
}

/** The episode stepper: "Episode 5 of 28", "S1E5" (steps within the season) or a movie's Watched / Not watched. */
@Composable
private fun ProgressRow(row: TrackRow, onProgress: (Int) -> Unit) {
    val episode = row.track.lastEpisodeSeen.toInt()
    val total = row.track.totalEpisodes.toInt()
    val text = when (row.kind) {
        MediaKind.MOVIE -> stringResource(
            if (episode >= 1) MR.strings.tv_track_watched else MR.strings.tv_track_not_watched,
        )
        MediaKind.TV -> TvEpisodeCode.label(episode) ?: stringResource(MR.strings.media_track_episode_n, 0)
        else -> if (total > 0) {
            stringResource(MR.strings.media_track_episode_of, episode, total)
        } else {
            stringResource(MR.strings.media_track_episode_n, episode)
        }
    }
    val (minus, plus) = when (row.kind) {
        MediaKind.MOVIE -> (if (episode >= 1) 0 else null) to (if (episode < 1) 1 else null)
        MediaKind.TV -> {
            val season = TvEpisodeCode.season(episode).coerceAtLeast(1)
            val number = TvEpisodeCode.episode(episode)
            val down = if (number > 1) {
                TvEpisodeCode.encode(season, number - 1)
            } else if (episode > 0) {
                0
            } else {
                null
            }
            val up = if (total == 0 || episode < total) TvEpisodeCode.encode(season, number + 1) else null
            down to up
        }
        else -> (if (episode > 0) episode - 1 else null) to (if (total == 0 || episode < total) episode + 1 else null)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        StepButton("−", enabled = minus != null) { minus?.let(onProgress) }
        Spacer(Modifier.width(8.dp))
        StepButton("+", enabled = plus != null) { plus?.let(onProgress) }
    }
}

@Composable
private fun ScorePicker(score: Int?, onScore: (Int?) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        (1..10).forEach { value ->
            Pill(
                text = "★$value",
                selected = score == value,
                onClick = { onScore(if (score == value) null else value) },
            )
        }
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = if (selected) colors.onPrimary else colors.onSurface,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) colors.primary else colors.surfaceContainerHighest)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun StepButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHighest)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) colors.onSurface else colors.outline,
        )
    }
}

private fun date(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

/** Picks the tracker entry by hand when the source gave no MAL / AniList id. */
@Composable
fun TrackSearchDialog(
    trackerName: String,
    initialQuery: String,
    search: suspend (String) -> List<AnimeSearchResult>,
    onPick: (AnimeSearchResult) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var query by remember { mutableStateOf(initialQuery) }
    var results by remember { mutableStateOf<List<AnimeSearchResult>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query) {
        if (query.isBlank()) return@LaunchedEffect
        delay(350)
        results = null
        error = null
        results = try {
            search(query)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
            emptyList()
        }
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(MR.strings.media_track_search_title, trackerName)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.size(8.dp))
                val list = results
                when {
                    list == null -> Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(24.dp))
                    }
                    list.isEmpty() -> Text(
                        error ?: stringResource(MR.strings.media_track_no_results),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                    else -> LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(list, key = { it.remoteId }) { result ->
                            SearchRow(result) { onPick(result) }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}

@Composable
private fun SearchRow(result: AnimeSearchResult, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
    ) {
        AsyncImage(
            model = result.cover,
            contentDescription = null,
            modifier = Modifier.size(width = 40.dp, height = 56.dp).clip(RoundedCornerShape(4.dp)),
        )
        Column(Modifier.padding(start = 10.dp).weight(1f)) {
            Text(
                result.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                result.year?.toString(),
                result.format?.replace('_', ' '),
                result.totalEpisodes.takeIf { it > 0 }?.let { "$it ep" },
            ).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** "Track on AniList?" before the first play of an entry nothing tracks yet. */
@Composable
fun TrackPromptDialog(trackerNames: List<String>, onTrack: () -> Unit, onNotNow: () -> Unit) {
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text(stringResource(MR.strings.media_track_prompt_title, trackerNames.joinToString(", "))) },
        text = { Text(stringResource(MR.strings.media_track_prompt_message)) },
        confirmButton = {
            TextButton(onClick = onTrack) { Text(stringResource(MR.strings.media_track_prompt_confirm)) }
        },
        dismissButton = { TextButton(onClick = onNotNow) { Text(stringResource(MR.strings.media_track_not_now)) } },
    )
}
