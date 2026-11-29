package mihon.feature.media.ui.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import kotlinx.coroutines.CancellationException
import mihon.feature.media.core.MediaStream
import mihon.feature.media.ui.mediaErrorMessage
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.automirroredrounded.ArrowBackIosNew
import mihon.icons.materialsymbols.rounded.Hub
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.GroupedDivider
import tachiyomi.presentation.core.components.GroupedRow
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.GroupedSection

/** Streams grouped by server: the label, else "Server n" in the order the source returned them. */
object StreamGroups {
    data class Server(val name: String, val streams: List<MediaStream>)

    fun group(streams: List<MediaStream>, unnamed: (Int) -> String): List<Server> {
        var unnamedCount = 0
        return streams.groupBy { it.label?.ifBlank { null } }
            .map { (label, list) -> Server(label ?: unnamed(++unnamedCount), list) }
    }

    /** "1080p · HLS · SUB · ja". */
    fun describe(stream: MediaStream): String = listOfNotNull(
        stream.quality,
        stream.container.name,
        stream.kind.raw.uppercase().takeIf { stream.kind != mihon.feature.media.core.StreamKind.UNKNOWN },
        stream.audioLang,
    ).joinToString(" · ")
}

/** "Where to watch E5": pick a server, then a stream of it. */
@Composable
fun StreamPickerSheet(
    episodeTitle: String,
    load: suspend () -> List<MediaStream>,
    onDismissRequest: () -> Unit,
    onPick: (MediaStream) -> Unit,
) {
    val context = LocalContext.current
    var servers by remember { mutableStateOf<List<StreamGroups.Server>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var server by remember { mutableStateOf<StreamGroups.Server?>(null) }

    LaunchedEffect(Unit) {
        try {
            servers = StreamGroups.group(load()) { context.stringResource(MR.strings.media_server_n, it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = mediaErrorMessage(context, e)
        }
    }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) {
            Text(
                text = stringResource(MR.strings.media_where_to_watch, episodeTitle),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
            val list = servers
            when {
                error != null -> Text(
                    error!!,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(20.dp),
                )
                list == null -> Box(
                    Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                list.isEmpty() -> Text(stringResource(MR.strings.media_no_streams), modifier = Modifier.padding(20.dp))
                else -> AnimatedContent(targetState = server, label = "streamPicker") { selected ->
                    if (selected == null) {
                        GroupedSection(header = stringResource(MR.strings.media_servers)) {
                            list.forEachIndexed { index, item ->
                                if (index > 0) GroupedDivider()
                                GroupedRow(
                                    title = item.name,
                                    subtitle = item.streams.mapNotNull { it.quality }.distinct().joinToString(" · ")
                                        .ifBlank { null },
                                    icon = MaterialSymbols.Rounded.Hub,
                                    onClick = {
                                        if (item.streams.size == 1) onPick(item.streams.first()) else server = item
                                    },
                                )
                            }
                        }
                    } else {
                        GroupedSection(header = selected.name) {
                            GroupedRow(
                                title = stringResource(MR.strings.media_all_servers),
                                icon = MaterialSymbols.AutoMirroredRounded.ArrowBackIosNew,
                                chevron = false,
                                onClick = { server = null },
                            )
                            selected.streams.forEach { stream ->
                                GroupedDivider()
                                GroupedRow(
                                    title = stream.quality ?: stringResource(MR.strings.media_auto_quality),
                                    subtitle = StreamGroups.describe(stream),
                                    icon = MaterialSymbols.RoundedFilled.PlayArrow,
                                    chevron = false,
                                    onClick = { onPick(stream) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
