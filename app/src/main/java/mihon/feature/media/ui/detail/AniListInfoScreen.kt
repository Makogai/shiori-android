package mihon.feature.media.ui.detail

import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactoryKey
import dev.zacsweers.metrox.viewmodel.assistedMetroViewModel
import eu.kanade.presentation.util.Screen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import mihon.feature.media.core.AniListShowClient
import mihon.feature.media.core.ShowRelation
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Public
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@AssistedInject
class AniListInfoViewModel(
    @Assisted private val anilistId: Long,
    private val showInfo: MediaShowInfo,
    private val relationFinder: RelationFinder,
) : ViewModel() {

    @AssistedFactory
    @ManualViewModelAssistedFactoryKey
    @ContributesIntoMap(AppScope::class)
    interface Factory : ManualViewModelAssistedFactory {
        fun create(anilistId: Long): AniListInfoViewModel
    }

    private val _info = MutableStateFlow<ShowInfo?>(null)
    val info: StateFlow<ShowInfo?> = _info.asStateFlow()

    init {
        viewModelScope.launch { _info.value = showInfo.anime(anilistId) }
    }

    suspend fun find(relation: ShowRelation): RelationFinder.Match? = relationFinder.find(relation, null)
}

/** A title none of the installed sources has: AniList's page in the show page's look, without episodes. */
class AniListInfoScreen(
    private val anilistId: Long,
    private val title: String,
    private val cover: String?,
) : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val viewModel = assistedMetroViewModel<AniListInfoViewModel, AniListInfoViewModel.Factory> {
            create(anilistId)
        }
        val info by viewModel.info.collectAsStateWithLifecycle()
        val show = info?.anilist
        var resolving by remember { mutableStateOf<Long?>(null) }
        val relations = remember(show) { AniListShowClient.watchable(show?.relations.orEmpty()) }
        val tabs = buildList {
            if (show?.characters.orEmpty().isNotEmpty()) add(ShowTab.CAST)
            if (relations.isNotEmpty()) add(ShowTab.RELATIONS)
            add(ShowTab.DETAILS)
        }
        var selectedName by rememberSaveable { mutableStateOf(ShowTab.DETAILS.name) }
        val selected = ShowTab.valueOf(selectedName).takeIf { it in tabs } ?: tabs.first()
        var castExpanded by rememberSaveable { mutableStateOf(false) }
        val shownCover = show?.cover ?: cover
        val web = show?.siteUrl ?: "https://anilist.co/anime/$anilistId"

        ShowScaffold(
            title = show?.englishTitle ?: show?.title ?: title,
            sampleArt = shownCover,
            backdrop = show?.banner ?: shownCover,
            fallbackHex = show?.color,
            onBack = navigator::pop,
        ) { scope2 ->
            item(key = "header") {
                val meta = listOfNotNull(
                    show?.seasonYear?.toString(),
                    AniListShowClient.humanize(show?.format),
                    AniListShowClient.humanize(show?.status),
                    show?.studios?.firstOrNull(),
                ).joinToString(" · ")
                ShowHeader(title = show?.title ?: title, cover = shownCover, meta = meta, rating = info?.rating)
            }
            item(key = "actions") {
                ShowActions(
                    inLibrary = false,
                    onLibrary = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, web.toUri())) } },
                    primaryLabel = stringResource(MR.strings.media_open_anilist),
                    primaryIcon = MaterialSymbols.Rounded.Public,
                    secondary = emptyList(),
                    onSecondary = {},
                )
            }
            item(key = "notOnSources") {
                Text(
                    stringResource(MR.strings.media_not_on_sources),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
                )
            }
            show?.description?.let { item(key = "description") { ShowDescription(it) } }
            item(key = "tabsGap") { Box(Modifier.height(16.dp)) }
            showTabs(scope2, tabs, selected) { selectedName = it.name }
            when (selected) {
                ShowTab.CAST -> castItems(show?.characters.orEmpty(), emptyList(), castExpanded) { castExpanded = true }
                ShowTab.RELATIONS -> relationItems(relations, resolving) { relation ->
                    scope.launch {
                        resolving = relation.anilistId
                        val match = runCatching { viewModel.find(relation) }.getOrNull()
                        resolving = null
                        navigator.push(
                            if (match != null) {
                                MediaDetailScreen(match.sourceId, match.item.url, match.item.title, match.item.cover)
                            } else {
                                AniListInfoScreen(relation.anilistId, relation.title, relation.cover)
                            },
                        )
                    }
                }
                else -> detailItems(null, info, null)
            }
        }
    }
}
