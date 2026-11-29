package mihon.feature.media.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Add
import mihon.icons.materialsymbols.rounded.BookmarkRemove
import mihon.icons.materialsymbols.rounded.DoneAll
import mihon.icons.materialsymbols.rounded.Info
import mihon.icons.materialsymbols.rounded.RemoveDone
import mihon.icons.materialsymbols.roundedfilled.PlayArrow
import shiori.domain.media.model.MediaCategory
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.GroupedDivider
import tachiyomi.presentation.core.components.GroupedRow
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.GroupedSection
import tachiyomi.presentation.core.theme.IosColors

/** Long-press actions for a library entry: play, categories, watched, remove. */
@Composable
fun MediaEntrySheet(
    entry: MediaLibraryEntry,
    categories: List<MediaCategory>,
    onDismissRequest: () -> Unit,
    onOpen: () -> Unit,
    onPlay: () -> Unit,
    onSetCategories: (List<Long>) -> Unit,
    onAddCategory: (String) -> Unit,
    onMarkWatched: (Boolean) -> Unit,
    onRemove: () -> Unit,
) {
    var selected by remember(entry) { mutableStateOf(entry.categoryIds.toSet()) }
    var adding by remember { mutableStateOf(false) }
    val close = {
        if (selected != entry.categoryIds.toSet()) onSetCategories(selected.toList())
        onDismissRequest()
    }
    AdaptiveSheet(onDismissRequest = close) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(vertical = 16.dp),
        ) {
            Text(
                text = entry.media.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            )
            GroupedSection {
                if (entry.total > 0) {
                    GroupedRow(
                        title = stringResource(MR.strings.media_play),
                        icon = MaterialSymbols.RoundedFilled.PlayArrow,
                        iconColor = IosColors.Pink,
                        chevron = false,
                        onClick = {
                            close()
                            onPlay()
                        },
                    )
                    GroupedDivider()
                }
                GroupedRow(
                    title = stringResource(MR.strings.media_open_details),
                    icon = MaterialSymbols.Rounded.Info,
                    onClick = {
                        close()
                        onOpen()
                    },
                )
            }
            GroupedSection(header = stringResource(MR.strings.action_move_category)) {
                categories.sortedBy { it.order }.forEachIndexed { index, category ->
                    if (index > 0) GroupedDivider()
                    val checked = category.id in selected
                    GroupedRow(
                        title = category.name,
                        chevron = false,
                        trailing = {
                            Checkbox(checked = checked, onCheckedChange = null)
                        },
                        onClick = { selected = if (checked) selected - category.id else selected + category.id },
                    )
                }
                if (categories.isNotEmpty()) GroupedDivider()
                GroupedRow(
                    title = stringResource(MR.strings.media_new_category),
                    icon = MaterialSymbols.Rounded.Add,
                    chevron = false,
                    onClick = { adding = true },
                )
            }
            GroupedSection {
                val allSeen = entry.total > 0 && entry.seen >= entry.total
                GroupedRow(
                    title = stringResource(
                        if (allSeen) MR.strings.media_mark_all_unwatched else MR.strings.media_mark_all_watched,
                    ),
                    icon = if (allSeen) MaterialSymbols.Rounded.RemoveDone else MaterialSymbols.Rounded.DoneAll,
                    iconColor = IosColors.Green,
                    chevron = false,
                    onClick = {
                        onMarkWatched(!allSeen)
                        close()
                    },
                )
                GroupedDivider()
                GroupedRow(
                    title = stringResource(MR.strings.media_remove_from_library),
                    icon = MaterialSymbols.Rounded.BookmarkRemove,
                    iconColor = IosColors.Red,
                    titleColor = IosColors.Red,
                    chevron = false,
                    onClick = {
                        onRemove()
                        onDismissRequest()
                    },
                )
            }
        }
    }
    if (adding) {
        TextInputDialog(
            title = stringResource(MR.strings.media_new_category),
            onDismissRequest = { adding = false },
            onConfirm = {
                onAddCategory(it)
                adding = false
            },
        )
    }
}

/** A one-field dialog. */
@Composable
fun TextInputDialog(
    title: String,
    onDismissRequest: () -> Unit,
    onConfirm: (String) -> Unit,
    placeholder: String? = null,
    initial: String = "",
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = placeholder?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onConfirm(text.trim()) }) {
                Text(stringResource(MR.strings.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) { Text(stringResource(MR.strings.action_cancel)) }
        },
    )
}
