package com.example.paintmusic.feature.search

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.SearchCatalogResultUi
import com.example.paintmusic.core.model.SearchCategory
import com.example.paintmusic.core.model.SearchHitUi
import com.example.paintmusic.core.model.SearchRowUi
import com.example.paintmusic.core.model.SearchSuggestionsUi
import com.example.paintmusic.core.model.TrackUi
import com.example.paintmusic.core.ui.PaintIcons
import com.example.paintmusic.core.ui.SectionHeader
import com.example.paintmusic.core.ui.SkeletonBox
import com.example.paintmusic.core.ui.TrackRowSkeleton
import com.example.paintmusic.core.ui.rememberSkeletonPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val ExploreTerms = listOf("Electrónica", "Pop nocturno", "Entrenamiento", "Lo-fi para estudiar")
private val SearchMaxWidth = 640.dp
private const val SearchHint = "Buscar música"
private data class SearchRequest(val query: String, val category: SearchCategory?)

private sealed interface SearchResponse {
    data class Suggestions(val value: SearchSuggestionsUi) : SearchResponse
    data class Results(val page: SearchCatalogResultUi) : SearchResponse
    data object Failed : SearchResponse
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaintMusicSearchBar(
    catalog: CatalogGateway,
    playbackState: PlaybackUiState,
    bottomContentPadding: Dp,
    isInteractive: Boolean,
    onPlayTrack: (TrackUi) -> Unit,
    onPlayNext: (TrackUi) -> Unit,
    onEnqueue: (TrackUi) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    profileButton: (@Composable () -> Unit)? = null,
) {
    val textFieldState = rememberTextFieldState()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val recentSearches by catalog.recentSearches.collectAsState()
    val searchState = rememberSearchBarState(initialValue = SearchBarValue.Expanded)
    var submittedQuery by rememberSaveable { mutableStateOf("") }
    var savedCategory by rememberSaveable { mutableStateOf(SearchCategory.ALL) }
    val availableCategories = catalog.searchCategories
    val selectedCategory = when {
        savedCategory in availableCategories -> savedCategory
        savedCategory == SearchCategory.VIDEOS -> SearchCategory.SONGS
        else -> SearchCategory.ALL
    }
    var retry by remember { mutableIntStateOf(0) }

    val query = textFieldState.text.toString().trim()
    val showingResults = query.isNotEmpty() && query == submittedQuery
    val request = if (query.isNotEmpty()) {
        SearchRequest(query, selectedCategory.takeIf { showingResults })
    } else {
        null
    }
    val response = rememberSearchResponse(catalog, request, retry)

    LaunchedEffect(query) {
        if (query.isEmpty()) submittedQuery = ""
    }

    fun dismissInput() {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    fun playResult(track: TrackUi) {
        dismissInput()
        onPlayTrack(track)
    }

    fun submit(term: String) {
        val clean = term.trim()
        if (clean.isEmpty()) return
        if (submittedQuery != clean) savedCategory = SearchCategory.ALL
        if (response == SearchResponse.Failed && showingResults && query == clean) retry++
        textFieldState.setTextAndPlaceCursorAtEnd(clean)
        submittedQuery = clean
        catalog.recordSearch(clean)
        dismissInput()
    }

    fun clearQuery() {
        textFieldState.clearText()
        submittedQuery = ""
        savedCategory = SearchCategory.ALL
    }

    fun closeSearch() {
        dismissInput()
        onClose()
    }

    fun openAlbum(id: String) {
        closeSearch()
        onOpenAlbum(id)
    }

    fun openPlaylist(id: String) {
        closeSearch()
        onOpenPlaylist(id)
    }

    fun openArtist(id: String) {
        closeSearch()
        onOpenArtist(id)
    }

    SearchBackHandler(enabled = isInteractive, onBack = ::closeSearch)

    Column(modifier = modifier.fillMaxSize()) {
        LaunchedEffect(Unit) {
            // Una búsqueda restaurada o cubierta por el reproductor no debe abrir el teclado.
            if (isInteractive && query.isEmpty()) {
                focusRequester.requestFocus()
                keyboard?.show()
            }
        }
        // Keep one editable field and one keyboard session as the content below changes.
        Surface(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = SearchMaxWidth)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = SearchBarDefaults.inputFieldShape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            SearchBarDefaults.InputField(
                textFieldState = textFieldState,
                searchBarState = searchState,
                onSearch = ::submit,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusProperties { canFocus = isInteractive }
                    .focusRequester(focusRequester),
                placeholder = { Text(SearchHint, maxLines = 1) },
                leadingIcon = {
                    IconButton(onClick = ::closeSearch) {
                        Icon(PaintIcons.ArrowBack, contentDescription = "Cerrar búsqueda")
                    }
                },
                trailingIcon = {
                    if (textFieldState.text.isNotEmpty()) {
                        IconButton(onClick = {
                            clearQuery()
                            focusRequester.requestFocus()
                            keyboard?.show()
                        }) {
                            Icon(PaintIcons.Close, contentDescription = "Borrar consulta")
                        }
                    } else {
                        profileButton?.invoke()
                    }
                },
            )
        }

        val loading = request != null && response == null
        var showLoading by remember(loading) { mutableStateOf(false) }
        LaunchedEffect(loading) {
            if (loading) {
                delay(350L)
                showLoading = true
            }
        }
        val listState = rememberLazyListState()
        LaunchedEffect(request) { listState.requestScrollToItem(0) }

        if (showingResults) {
            LazyRow(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = SearchMaxWidth)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(availableCategories, key = { it.name }) { category ->
                    FilterChip(
                        selected = category == selectedCategory,
                        onClick = { savedCategory = category },
                        label = { Text(category.label) },
                    )
                }
            }
        }

        val openHit: @Composable (SearchHitUi) -> Unit = { hit ->
            SearchHitRow(
                hit = hit,
                playbackState = playbackState,
                onPlayTrack = ::playResult,
                onPlayNext = onPlayNext,
                onEnqueue = onEnqueue,
                onOpenAlbum = ::openAlbum,
                onOpenPlaylist = ::openPlaylist,
                onOpenArtist = ::openArtist,
            )
        }

        val openSearchRow: @Composable (SearchRowUi) -> Unit = { row ->
            SearchResultItemRow(
                row = row,
                playbackState = playbackState,
                onPlayTrack = ::playResult,
                onPlayNext = onPlayNext,
                onEnqueue = onEnqueue,
                onOpenAlbum = ::openAlbum,
                onOpenPlaylist = ::openPlaylist,
                onOpenArtist = ::openArtist,
            )
        }

        val bottomInsets = WindowInsets(bottom = bottomContentPadding).union(WindowInsets.ime)
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = SearchMaxWidth)
                .fillMaxWidth()
                .weight(1f)
                .windowInsetsPadding(bottomInsets),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                when (val current = response) {
                    is SearchResponse.Suggestions -> {
                        items(current.value.terms, key = { "term_$it" }) { term ->
                            SearchTermRow(term, onClick = { submit(term) })
                        }
                        if (current.value.hits.isNotEmpty()) {
                            item { SectionHeader(title = "Coincidencias rápidas") }
                            itemsIndexed(
                                items = current.value.hits,
                                key = { index, hit -> "sug_${index}_${searchHitKey(hit)}" },
                            ) { _, hit -> openHit(hit) }
                        }
                    }

                    is SearchResponse.Results -> {
                        val page = current.page
                        val hasStructured = page.featured != null || page.sections.isNotEmpty()
                        if (!hasStructured && page.hits.isEmpty()) {
                            item { SearchNotice("Sin resultados para «$query». Prueba otro término o filtro.") }
                        } else if (hasStructured) {
                            page.featured?.let { featured ->
                                item(key = "featured_${searchHitKey(featured.result.hit)}") {
                                    FeaturedSearchCard(
                                        featured = featured,
                                        playbackState = playbackState,
                                        onPlayTrack = ::playResult,
                                        onPlayNext = onPlayNext,
                                        onEnqueue = onEnqueue,
                                        onOpenAlbum = ::openAlbum,
                                        onOpenPlaylist = ::openPlaylist,
                                        onOpenArtist = ::openArtist,
                                    )
                                }
                            }
                            page.sections.forEachIndexed { sectionIndex, section ->
                                section.title?.takeIf { it.isNotBlank() }?.let { title ->
                                    item(key = "sec_title_${sectionIndex}_$title") {
                                        SectionHeader(
                                            title = title,
                                            modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                                        )
                                    }
                                }
                                itemsIndexed(
                                    items = section.rows,
                                    key = { index, row -> "sec_${sectionIndex}_${index}_${searchHitKey(row.hit)}" },
                                ) { _, row -> openSearchRow(row) }
                            }
                        } else {
                            itemsIndexed(
                                items = page.hits,
                                key = { index, hit -> "res_${index}_${searchHitKey(hit)}" },
                            ) { _, hit -> openHit(hit) }
                        }
                    }

                    SearchResponse.Failed -> item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                if (showingResults) "No se pudieron cargar los resultados"
                                else "No se pudieron cargar las sugerencias",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                            TextButton(onClick = { retry++ }) { Text("Reintentar") }
                        }
                    }

                    null -> if (query.isEmpty()) {
                        if (recentSearches.isNotEmpty()) {
                            item { SectionHeader(title = "Búsquedas recientes") }
                            items(recentSearches.distinct(), key = { "recent_$it" }) { term ->
                                SearchTermRow(
                                    term,
                                    onClick = { submit(term) },
                                    onRemove = { catalog.removeRecentSearch(term) },
                                )
                            }
                        }
                        item { SectionHeader(title = "Explorar") }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(ExploreTerms) { term ->
                                    SuggestionChip(onClick = { submit(term) }, label = { Text(term) })
                                }
                            }
                        }
                    } else if (showLoading) {
                        item(key = "search_skeleton") {
                            SearchLoadingSkeleton(showingResults = showingResults)
                        }
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = showLoading,
                modifier = Modifier.align(Alignment.TopCenter),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun SearchLoadingSkeleton(showingResults: Boolean) {
    val phase = rememberSkeletonPhase()
    val titles = floatArrayOf(0.74f, 0.56f, 0.80f, 0.62f, 0.68f)
    val subtitles = floatArrayOf(0.46f, 0.34f, 0.50f, 0.38f, 0.42f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (showingResults) 6.dp else 12.dp),
    ) {
        if (showingResults) {
            SkeletonBox(
                phase = phase,
                modifier = Modifier.fillMaxWidth().height(92.dp),
                shape = RoundedCornerShape(18.dp),
            )
            repeat(5) { index ->
                TrackRowSkeleton(
                    phase = phase,
                    titleFraction = titles[index],
                    subtitleFraction = subtitles[index],
                )
            }
        } else {
            repeat(4) { index ->
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SkeletonBox(phase = phase, modifier = Modifier.size(22.dp), shape = CircleShape)
                    SkeletonBox(
                        phase = phase,
                        modifier = Modifier.fillMaxWidth(titles[index]).height(14.dp),
                        shape = RoundedCornerShape(6.dp),
                    )
                }
            }
            repeat(2) { index ->
                TrackRowSkeleton(
                    phase = phase,
                    titleFraction = titles[index + 1],
                    subtitleFraction = subtitles[index + 1],
                )
            }
        }
    }
}

@Composable
private fun rememberSearchResponse(
    catalog: CatalogGateway,
    request: SearchRequest?,
    retry: Int,
): SearchResponse? {
    var response by remember(catalog, request, retry) { mutableStateOf<SearchResponse?>(null) }

    LaunchedEffect(catalog, request, retry) {
        if (request == null) return@LaunchedEffect
        response = try {
            val category = request.category
            if (category == null) {
                delay(220L)
                val suggestions = catalog.searchSuggestionsAsync(request.query)
                val seen = mutableSetOf(request.query.suggestionKey())
                val terms = suggestions.terms.filter { it.isNotBlank() && seen.add(it.suggestionKey()) }
                SearchResponse.Suggestions(suggestions.copy(terms = terms))
            } else {
                SearchResponse.Results(catalog.searchCatalogPageAsync(request.query, category))
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            SearchResponse.Failed
        }
    }
    return response
}

private fun searchHitKey(hit: SearchHitUi): String = when (hit) {
    is SearchHitUi.TrackHit -> "t_${hit.track.id}"
    is SearchHitUi.ArtistHit -> "a_${hit.artist.id}"
    is SearchHitUi.AlbumHit -> "al_${hit.album.id}"
    is SearchHitUi.PlaylistHit -> "p_${hit.playlist.id}"
    is SearchHitUi.PodcastHit -> "pod_${hit.podcast.id}"
    is SearchHitUi.EpisodeHit -> "ep_${hit.episode.id}"
}

private fun String.suggestionKey(): String = buildString {
    for (char in this@suggestionKey.trim().lowercase().replace("n\u0303", "ñ")) {
        when (char) {
            'á', 'à', 'â', 'ä', 'ã' -> append('a')
            'é', 'è', 'ê', 'ë' -> append('e')
            'í', 'ì', 'î', 'ï' -> append('i')
            'ó', 'ò', 'ô', 'ö', 'õ' -> append('o')
            'ú', 'ù', 'û', 'ü' -> append('u')
            '\u0300', '\u0301', '\u0302', '\u0303', '\u0308' -> continue
            else -> append(char)
        }
    }
}
