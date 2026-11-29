package mihon.feature.media.ui.detail

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.manga.components.MangaCover
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.BookmarkAdd
import mihon.icons.materialsymbols.roundedfilled.Bookmark
import mihon.icons.materialsymbols.roundedfilled.Star
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.theme.IosColors
import java.util.Locale

/** The show page's tabs, in order. A tab without content is left out. */
enum class ShowTab { EPISODES, CAST, RELATIONS, DETAILS }

/** A translucent fill that lets the page tint through: cards, chips and round buttons. */
val ShowFill: Color @Composable get() = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)

/** Poster on the left; title, meta line and series rating beside it. */
@Composable
fun ShowHeader(
    title: String,
    cover: String?,
    meta: String?,
    rating: Pair<Double, String>?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        MangaCover.Book(
            data = cover,
            contentDescription = title,
            modifier = Modifier
                .width(116.dp)
                .shadow(14.dp, RoundedCornerShape(10.dp)),
            shape = RoundedCornerShape(10.dp),
        )
        Column(Modifier.padding(start = 16.dp, bottom = 2.dp).weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (!meta.isNullOrBlank()) {
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            rating?.let { (value, from) -> RatingLine(value, from, Modifier.padding(top = 8.dp)) }
        }
    }
}

@Composable
private fun RatingLine(value: Double, from: String, modifier: Modifier = Modifier) {
    val description = stringResource(MR.strings.media_rating_from, from) + " " + formatRating(value)
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MaterialSymbols.RoundedFilled.Star, null, tint = IosColors.Yellow, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(formatRating(value), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(6.dp))
        Text(from, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "8.6"; one decimal, the locale's separator. */
fun formatRating(value: Double): String = String.format(Locale.getDefault(), "%.1f", value)

/** One primary capsule (library) and round buttons for the rest; [more] draws the overflow menu's items. */
@Composable
fun ShowActions(
    inLibrary: Boolean,
    onLibrary: (() -> Unit)?,
    secondary: List<Pair<ImageVector, String>>,
    onSecondary: (Int) -> Unit,
    modifier: Modifier = Modifier,
    primaryLabel: String? = null,
    primaryIcon: ImageVector? = null,
    trailing: @Composable () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onLibrary != null) {
            val label =
                primaryLabel
                    ?: stringResource(if (inLibrary) MR.strings.media_in_library else MR.strings.add_to_library)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(if (inLibrary) ShowFill else colors.primary)
                    .clickable(role = Role.Button) {
                        haptic.performHapticFeedback(
                            if (inLibrary) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn,
                        )
                        onLibrary()
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val tint = if (inLibrary) colors.onSurface else colors.onPrimary
                val libraryIcon =
                    if (inLibrary) MaterialSymbols.RoundedFilled.Bookmark else MaterialSymbols.Rounded.BookmarkAdd
                Icon(
                    primaryIcon ?: libraryIcon,
                    null,
                    tint = tint,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1)
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        secondary.forEachIndexed { index, (icon, label) ->
            RoundButton(icon, label) { onSecondary(index) }
        }
        trailing()
    }
}

@Composable
fun RoundButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(ShowFill)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
    }
}

/** Three lines with a quiet "More" that expands in place. */
@Composable
fun ShowDescription(text: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .padding(horizontal = 20.dp)
            .padding(top = 18.dp)
            .animateContentSize()
            .clickable(onClickLabel = stringResource(MR.strings.media_show_more)) { expanded = !expanded },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.86f),
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            stringResource(if (expanded) MR.strings.media_show_less else MR.strings.media_show_more),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Text tabs with a short underline under the selected one; opaque [background] once it sticks to the top. */
@Composable
fun ShowTabBar(tabs: List<ShowTab>, selected: ShowTab, onSelect: (ShowTab) -> Unit, background: Color) {
    val haptic = LocalHapticFeedback.current
    Column(Modifier.fillMaxWidth().background(background)) {
        Row(Modifier.padding(horizontal = 12.dp).padding(top = 6.dp)) {
            tabs.forEach { tab ->
                val isSelected = tab == selected
                val underline by animateDpAsState(if (isSelected) 22.dp else 0.dp, label = "tabUnderline")
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Tab) {
                            if (!isSelected) haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(tab)
                        }
                        .semantics { this.selected = isSelected }
                        .padding(top = 10.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(tab.label),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.run { if (isSelected) onSurface else onSurfaceVariant },
                        maxLines = 1,
                    )
                    Box(
                        Modifier
                            .padding(top = 6.dp)
                            .width(underline)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
    }
}

private val ShowTab.label
    get() = when (this) {
        ShowTab.EPISODES -> MR.strings.media_tab_episodes
        ShowTab.CAST -> MR.strings.media_tab_cast
        ShowTab.RELATIONS -> MR.strings.media_tab_relations
        ShowTab.DETAILS -> MR.strings.media_tab_details
    }

/** A rounded translucent card for grouped rows. */
@Composable
fun ShowCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ShowFill),
        content = content,
    )
}

/** A small section title inside a tab. */
@Composable
fun ShowSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
    )
}
