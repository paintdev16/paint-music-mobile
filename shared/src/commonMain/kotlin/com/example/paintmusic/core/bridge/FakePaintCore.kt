package com.example.paintmusic.core.bridge

import androidx.compose.ui.graphics.Color
import com.example.paintmusic.core.model.AlbumUi
import com.example.paintmusic.core.model.ArtistUi
import com.example.paintmusic.core.model.CoverPalette
import com.example.paintmusic.core.model.EqualizerUi
import com.example.paintmusic.core.model.HomeChipUi
import com.example.paintmusic.core.model.PlaybackEntryUi
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.model.RepeatModeUi
import com.example.paintmusic.core.model.SearchCategory
import com.example.paintmusic.core.model.SearchHitUi
import com.example.paintmusic.core.model.SearchSuggestionsUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.TimeSource

private object SamplePalettes {
    val VioletPulse = CoverPalette(
        start = Color(0xFF4C1D95),
        middle = Color(0xFF8B5CF6),
        end = Color(0xFFEC4899),
        accent = Color(0xFF22D3EE),
    )
    val CyanAurora = CoverPalette(
        start = Color(0xFF0E7490),
        middle = Color(0xFF22D3EE),
        end = Color(0xFF6366F1),
        accent = Color(0xFFFDE047),
    )
    val SunsetCoral = CoverPalette(
        start = Color(0xFF9F1239),
        middle = Color(0xFFF43F5E),
        end = Color(0xFFF59E0B),
        accent = Color(0xFFFDE68A),
    )
    val MidnightIndigo = CoverPalette(
        start = Color(0xFF1E1B4B),
        middle = Color(0xFF4338CA),
        end = Color(0xFF06B6D4),
        accent = Color(0xFFF472B6),
    )
    val EmeraldWave = CoverPalette(
        start = Color(0xFF065F46),
        middle = Color(0xFF10B981),
        end = Color(0xFF0EA5E9),
        accent = Color(0xFFA7F3D0),
    )
    val MagentaVelvet = CoverPalette(
        start = Color(0xFF701A75),
        middle = Color(0xFFD946EF),
        end = Color(0xFF8B5CF6),
        accent = Color(0xFF67E8F9),
    )
}

class FakeCatalogGateway : CatalogGateway {
    private val recommendations = mutableMapOf<String, List<String>>()

    override fun recentRecommendationIds(chipId: String) = recommendations[chipId].orEmpty()

    override fun saveRecommendationIds(chipId: String, ids: List<String>) {
        recommendations[chipId] = ids
    }

    override val homeChips: List<HomeChipUi> = listOf(
        HomeChipUi("mood-all", "Todos", "top music hits"),
        HomeChipUi("mood-relaxation", "Relajación", "chill relax acoustic music"),
        HomeChipUi("mood-sleep", "Dormir", "sleep ambient piano peaceful"),
        HomeChipUi("mood-sad", "Tristeza", "sad acoustic ballads heartbreak"),
        HomeChipUi("mood-energy", "Energía", "upbeat pop dance hits"),
        HomeChipUi("mood-feel-good", "Buen rollo", "feel good indie pop hits"),
        HomeChipUi("mood-party", "Fiesta", "party reggaeton latin dance hits"),
        HomeChipUi("mood-commute", "En el camino", "road trip driving indie rock hits"),
        HomeChipUi("mood-romance", "Romance", "romantic love songs latin pop"),
        HomeChipUi("mood-focus", "Concentración", "lofi study focus instrumental beats"),
        HomeChipUi("mood-workout", "Entrenamiento", "workout gym hip hop electronic hits"),
    )

    private val artists = listOf(
        ArtistUi(
            id = "art_nova",
            name = "Nova Synth",
            monthlyListeners = "4.8 M oyentes mensuales",
            bio = "Producción electrónica nocturna que mezcla sintetizadores analógicos con atmósferas de neón.",
            palette = SamplePalettes.VioletPulse,
            topTrackIds = listOf("trk_1", "trk_2", "trk_7"),
            albumIds = listOf("alb_1"),
        ),
        ArtistUi(
            id = "art_luna",
            name = "Luna & Cromo",
            monthlyListeners = "3.2 M oyentes mensuales",
            bio = "Dúo de pop alternativo y R&B futurista con líneas de bajo cálidas y voces etéreas.",
            palette = SamplePalettes.CyanAurora,
            topTrackIds = listOf("trk_3", "trk_4"),
            albumIds = listOf("alb_2"),
        ),
        ArtistUi(
            id = "art_solaris",
            name = "Solaris Beat",
            monthlyListeners = "6.1 M oyentes mensuales",
            bio = "Ritmos urbanos y house melódico diseñados para sesiones en vivo y entrenamiento.",
            palette = SamplePalettes.SunsetCoral,
            topTrackIds = listOf("trk_5", "trk_6", "trk_8"),
            albumIds = listOf("alb_3"),
        ),
        ArtistUi(
            id = "art_kairo",
            name = "Kairo Lo-Fi",
            monthlyListeners = "1.9 M oyentes mensuales",
            bio = "Texturas minimalistas de piano eléctrico, vinilo y percusión suave para concentración profunda.",
            palette = SamplePalettes.EmeraldWave,
            topTrackIds = listOf("trk_9", "trk_10"),
            albumIds = listOf("alb_4"),
        ),
    )

    private val albums = listOf(
        AlbumUi(
            id = "alb_1",
            title = "Horizonte Neón",
            artistName = "Nova Synth",
            artistId = "art_nova",
            year = "2026",
            subtitle = "Álbum · 2026 · 3 canciones",
            palette = SamplePalettes.VioletPulse,
            trackIds = listOf("trk_1", "trk_2", "trk_7"),
        ),
        AlbumUi(
            id = "alb_2",
            title = "Frecuencia Azul",
            artistName = "Luna & Cromo",
            artistId = "art_luna",
            year = "2025",
            subtitle = "EP · 2025 · 2 canciones",
            palette = SamplePalettes.CyanAurora,
            trackIds = listOf("trk_3", "trk_4"),
        ),
        AlbumUi(
            id = "alb_3",
            title = "Pulso Dorado",
            artistName = "Solaris Beat",
            artistId = "art_solaris",
            year = "2026",
            subtitle = "Álbum · 2026 · 3 canciones",
            palette = SamplePalettes.SunsetCoral,
            trackIds = listOf("trk_5", "trk_6", "trk_8"),
        ),
        AlbumUi(
            id = "alb_4",
            title = "Estudio en Calma",
            artistName = "Kairo Lo-Fi",
            artistId = "art_kairo",
            year = "2025",
            subtitle = "Álbum · 2025 · 2 canciones",
            palette = SamplePalettes.EmeraldWave,
            trackIds = listOf("trk_9", "trk_10"),
        ),
    )

    private val baseTracks = listOf(
        TrackUi(
            id = "trk_1",
            title = "Luces de Medianoche",
            artistName = "Nova Synth",
            artistId = "art_nova",
            albumTitle = "Horizonte Neón",
            albumId = "alb_1",
            durationSec = 214,
            playCountText = "48 M reproducciones",
            palette = SamplePalettes.VioletPulse,
            isFavorite = true,
            moodTag = "energy",
        ),
        TrackUi(
            id = "trk_2",
            title = "Eco Ultravioleta",
            artistName = "Nova Synth",
            artistId = "art_nova",
            albumTitle = "Horizonte Neón",
            albumId = "alb_1",
            durationSec = 198,
            playCountText = "22 M reproducciones",
            palette = SamplePalettes.MagentaVelvet,
            moodTag = "energy",
        ),
        TrackUi(
            id = "trk_3",
            title = "Brisa de Cristal",
            artistName = "Luna & Cromo",
            artistId = "art_luna",
            albumTitle = "Frecuencia Azul",
            albumId = "alb_2",
            durationSec = 231,
            playCountText = "31 M reproducciones",
            palette = SamplePalettes.CyanAurora,
            isFavorite = true,
            moodTag = "chill",
        ),
        TrackUi(
            id = "trk_4",
            title = "Órbita Lenta",
            artistName = "Luna & Cromo",
            artistId = "art_luna",
            albumTitle = "Frecuencia Azul",
            albumId = "alb_2",
            durationSec = 206,
            playCountText = "14 M reproducciones",
            palette = SamplePalettes.MidnightIndigo,
            moodTag = "chill",
        ),
        TrackUi(
            id = "trk_5",
            title = "Fuego en la Pista",
            artistName = "Solaris Beat",
            artistId = "art_solaris",
            albumTitle = "Pulso Dorado",
            albumId = "alb_3",
            durationSec = 187,
            playCountText = "92 M reproducciones",
            palette = SamplePalettes.SunsetCoral,
            isExplicit = true,
            isFavorite = true,
            moodTag = "workout",
        ),
        TrackUi(
            id = "trk_6",
            title = "Ritmo Sin Gravedad",
            artistName = "Solaris Beat",
            artistId = "art_solaris",
            albumTitle = "Pulso Dorado",
            albumId = "alb_3",
            durationSec = 202,
            playCountText = "37 M reproducciones",
            palette = SamplePalettes.SunsetCoral,
            moodTag = "workout",
        ),
        TrackUi(
            id = "trk_7",
            title = "Cromática 808",
            artistName = "Nova Synth",
            artistId = "art_nova",
            albumTitle = "Horizonte Neón",
            albumId = "alb_1",
            durationSec = 225,
            playCountText = "19 M reproducciones",
            palette = SamplePalettes.VioletPulse,
            moodTag = "energy",
        ),
        TrackUi(
            id = "trk_8",
            title = "Destello Latino",
            artistName = "Solaris Beat",
            artistId = "art_solaris",
            albumTitle = "Pulso Dorado",
            albumId = "alb_3",
            durationSec = 194,
            playCountText = "64 M reproducciones",
            palette = SamplePalettes.MagentaVelvet,
            moodTag = "workout",
        ),
        TrackUi(
            id = "trk_9",
            title = "Lluvia sobre el Lienzo",
            artistName = "Kairo Lo-Fi",
            artistId = "art_kairo",
            albumTitle = "Estudio en Calma",
            albumId = "alb_4",
            durationSec = 176,
            playCountText = "11 M reproducciones",
            palette = SamplePalettes.EmeraldWave,
            moodTag = "focus",
        ),
        TrackUi(
            id = "trk_10",
            title = "Trazos de Café",
            artistName = "Kairo Lo-Fi",
            artistId = "art_kairo",
            albumTitle = "Estudio en Calma",
            albumId = "alb_4",
            durationSec = 189,
            playCountText = "8.4 M reproducciones",
            palette = SamplePalettes.MidnightIndigo,
            isFavorite = true,
            moodTag = "focus",
        ),
    )

    private val _favoriteTrackIds = MutableStateFlow(
        baseTracks.filter { it.isFavorite }.map { it.id }.toSet(),
    )
    override val favoriteTrackIds: StateFlow<Set<String>> = _favoriteTrackIds.asStateFlow()

    private val _recentSearches = MutableStateFlow(
        listOf("Nova Synth", "Luces de Medianoche", "Lo-Fi enfoque", "Pulso Dorado"),
    )
    override val recentSearches: StateFlow<List<String>> = _recentSearches.asStateFlow()

    private val _savedPlaylists = MutableStateFlow(
        listOf(
            PlaylistUi(
                id = "pl_mix_1",
                title = "Supermix PaintMusic",
                author = "PaintMusic",
                description = "Tu mezcla diaria de electrónica, pop nocturno y ritmos frescos.",
                palette = SamplePalettes.VioletPulse,
                trackIds = listOf("trk_1", "trk_3", "trk_5", "trk_7", "trk_9"),
                isUserSaved = true,
            ),
            PlaylistUi(
                id = "pl_focus",
                title = "Código & Lienzo",
                author = "Curada para ti",
                description = "Beats instrumentales y synth suave para programar sin distracciones.",
                palette = SamplePalettes.EmeraldWave,
                trackIds = listOf("trk_9", "trk_10", "trk_4", "trk_3"),
                isUserSaved = true,
            ),
            PlaylistUi(
                id = "pl_night",
                title = "Noche Neón",
                author = "Comunidad",
                description = "Energía alta para conducir de noche o entrenar.",
                palette = SamplePalettes.SunsetCoral,
                trackIds = listOf("trk_5", "trk_6", "trk_8", "trk_2", "trk_1"),
                isUserSaved = true,
            ),
            PlaylistUi(
                id = "pl_chill",
                title = "Gravedad Cero",
                author = "PaintMusic",
                description = "Sonidos atmosféricos para desconectar al final del día.",
                palette = SamplePalettes.CyanAurora,
                trackIds = listOf("trk_3", "trk_4", "trk_9", "trk_10"),
                isUserSaved = false,
            ),
        ),
    )
    private val playlistWrites = Mutex()
    override val savedPlaylists: StateFlow<List<PlaylistUi>> = _savedPlaylists.asStateFlow()
    override val supportsLocalPlaylistEdits = true

    private fun enrichTrack(track: TrackUi): TrackUi =
        track.copy(isFavorite = track.id in _favoriteTrackIds.value)

    override fun allTracks(): List<TrackUi> = baseTracks.map(::enrichTrack)

    override fun allAlbums(): List<AlbumUi> = albums

    override fun allArtists(): List<ArtistUi> = artists

    override fun allPlaylists(): List<PlaylistUi> = _savedPlaylists.value

    override fun tracksForChip(chipId: String): List<TrackUi> {
        val all = allTracks()
        return if (chipId == "all") all else all.filter { it.moodTag == chipId }.ifEmpty { all }
    }

    override suspend fun mixRadio(seed: String): List<TrackUi> {
        val song = getTrack(seed) ?: return emptyList()
        return allTracks().filter { it.id != seed && it.moodTag == song.moodTag }
    }

    override fun searchSuggestions(query: String): SearchSuggestionsUi {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return SearchSuggestionsUi()
        val q = trimmed.lowercase()

        val terms = buildList {
            allTracks().filter { it.title.lowercase().contains(q) }.forEach { add(it.title) }
            artists.filter { it.name.lowercase().contains(q) }.forEach { add(it.name) }
            albums.filter { it.title.lowercase().contains(q) }.forEach { add(it.title) }
            _savedPlaylists.value.filter { it.title.lowercase().contains(q) }.forEach { add(it.title) }
        }.distinct().take(6)

        val hits = buildList {
            artists.filter { it.name.lowercase().contains(q) }.take(2).forEach { add(SearchHitUi.ArtistHit(it)) }
            allTracks().filter {
                it.title.lowercase().contains(q) || it.artistName.lowercase().contains(q)
            }.take(4).forEach { add(SearchHitUi.TrackHit(it)) }
            albums.filter {
                it.title.lowercase().contains(q) || it.artistName.lowercase().contains(q)
            }.take(2).forEach { add(SearchHitUi.AlbumHit(it)) }
        }

        return SearchSuggestionsUi(terms = terms, hits = hits)
    }

    override fun searchCatalog(query: String, category: SearchCategory): List<SearchHitUi> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()

        val matchingTracks = allTracks().filter {
            it.title.lowercase().contains(q) ||
                it.artistName.lowercase().contains(q) ||
                it.albumTitle.lowercase().contains(q)
        }
        val matchingArtists = artists.filter { it.name.lowercase().contains(q) }
        val matchingAlbums = albums.filter {
            it.title.lowercase().contains(q) || it.artistName.lowercase().contains(q)
        }
        val matchingPlaylists = _savedPlaylists.value.filter {
            it.title.lowercase().contains(q) || it.description.lowercase().contains(q)
        }

        return when (category) {
            SearchCategory.ALL -> buildList {
                matchingTracks.forEach { add(SearchHitUi.TrackHit(it)) }
                matchingArtists.forEach { add(SearchHitUi.ArtistHit(it)) }
                matchingAlbums.forEach { add(SearchHitUi.AlbumHit(it)) }
                matchingPlaylists.forEach { add(SearchHitUi.PlaylistHit(it)) }
            }
            SearchCategory.SONGS, SearchCategory.VIDEOS -> matchingTracks.map { SearchHitUi.TrackHit(it) }
            SearchCategory.ARTISTS -> matchingArtists.map { SearchHitUi.ArtistHit(it) }
            SearchCategory.ALBUMS -> matchingAlbums.map { SearchHitUi.AlbumHit(it) }
            SearchCategory.PLAYLISTS -> matchingPlaylists.map { SearchHitUi.PlaylistHit(it) }
            SearchCategory.PODCASTS, SearchCategory.EPISODES -> emptyList()
        }
    }

    override fun recordSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        _recentSearches.update { list ->
            (listOf(trimmed) + list.filterNot { it.equals(trimmed, ignoreCase = true) }).take(8)
        }
    }

    override fun removeRecentSearch(query: String) {
        _recentSearches.update { list -> list.filterNot { it == query } }
    }

    override fun getTrack(id: String): TrackUi? = baseTracks.find { it.id == id }?.let(::enrichTrack)

    override fun getArtist(id: String): ArtistUi? = artists.find { it.id == id }

    override fun getAlbum(id: String): AlbumUi? = albums.find { it.id == id }

    override fun getPlaylist(id: String): PlaylistUi? = _savedPlaylists.value.find { it.id == id }

    override fun tracksForAlbum(albumId: String): List<TrackUi> {
        val album = getAlbum(albumId) ?: return emptyList()
        return album.trackIds.mapNotNull(::getTrack)
    }

    override fun tracksForPlaylist(playlistId: String): List<TrackUi> {
        val playlist = getPlaylist(playlistId) ?: return emptyList()
        return playlist.trackIds.mapNotNull(::getTrack)
    }

    override fun tracksForArtist(artistId: String): List<TrackUi> {
        val artist = getArtist(artistId) ?: return emptyList()
        return artist.topTrackIds.mapNotNull(::getTrack)
    }

    override fun albumsForArtist(artistId: String): List<AlbumUi> =
        albums.filter { it.artistId == artistId }

    override fun toggleFavorite(trackId: String): Boolean {
        var nowFavorite = false
        _favoriteTrackIds.update { current ->
            if (trackId in current) {
                nowFavorite = false
                current - trackId
            } else {
                nowFavorite = true
                current + trackId
            }
        }
        return nowFavorite
    }

    override suspend fun createPlaylist(
        title: String,
        description: String,
        localOnly: Boolean,
    ): PlaylistUi = playlistWrites.withLock {
        require(title.isNotBlank())
        val created = PlaylistUi(
            id = "pl_user_${_savedPlaylists.value.size + 1}",
            title = title.trim(),
            author = "Tú",
            description = description.trim().ifEmpty { "Playlist creada en PaintMusic" },
            palette = SamplePalettes.MagentaVelvet,
            trackIds = emptyList(),
            isUserSaved = true,
        )
        _savedPlaylists.update { listOf(created) + it }
        created
    }

    override suspend fun appendToPlaylist(playlistId: String, track: TrackUi): Boolean = playlistWrites.withLock {
        val playlist = getPlaylist(playlistId) ?: return@withLock false
        if (track.id in playlist.trackIds) return@withLock false
        val updated = playlist.copy(trackIds = playlist.trackIds + track.id)
        _savedPlaylists.update { items -> items.map { if (it.id == playlistId) updated else it } }
        true
    }
}

private val previewClock = TimeSource.Monotonic.markNow()

class FakePlaybackController(
    private val catalog: CatalogGateway,
    scope: CoroutineScope,
    nowMillis: () -> Long = { previewClock.elapsedNow().inWholeMilliseconds },
) : PlaybackController {

    private var nextEntryId = 1L

    private fun newEntry(track: TrackUi): PlaybackEntryUi =
        PlaybackEntryUi(entryId = nextEntryId++, track = track)

    private val _state = MutableStateFlow(createInitialState())
    override val state: StateFlow<PlaybackUiState> = _state.asStateFlow()
    private val sleepTimer = PlaybackSleepTimer(scope, _state, nowMillis) {
        _state.update { it.copy(isPlaying = false, isLoading = false) }
    }

    private fun createInitialState(): PlaybackUiState {
        val tracks = catalog.allTracks()
        val first = tracks.firstOrNull() ?: return PlaybackUiState()
        val upcoming = tracks.drop(1).take(4).map(::newEntry)
        return PlaybackUiState(
            current = newEntry(first),
            played = emptyList(),
            upNext = upcoming,
            isPlaying = false,
            positionSec = 42,
        )
    }

    override fun playTrack(track: TrackUi, queueAfter: List<TrackUi>) {
        val autoQueue = queueAfter.ifEmpty {
            catalog.allTracks().filter { it.id != track.id }.take(5)
        }
        _state.update { prev ->
            val updatedPlayed = prev.current?.let { (prev.played + it).takeLast(20) } ?: prev.played
            prev.copy(
                current = newEntry(track),
                played = updatedPlayed,
                upNext = autoQueue.map(::newEntry),
                isPlaying = true,
                positionSec = 0,
            )
        }
    }

    override fun playTracks(tracks: List<TrackUi>, startIndex: Int, shuffle: Boolean) {
        if (tracks.isEmpty()) return
        val ordered = if (shuffle) tracks.shuffled() else tracks
        val safeIndex = startIndex.coerceIn(0, ordered.lastIndex)
        val selected = ordered[safeIndex]
        val remaining = ordered.drop(safeIndex + 1)
        _state.update { prev ->
            val updatedPlayed = prev.current?.let { (prev.played + it).takeLast(20) } ?: prev.played
            prev.copy(
                current = newEntry(selected),
                played = updatedPlayed,
                upNext = remaining.map(::newEntry),
                isPlaying = true,
                positionSec = 0,
                shuffleEnabled = shuffle,
            )
        }
    }

    override fun playNext(track: TrackUi) {
        _state.update { prev ->
            if (prev.current == null) {
                prev.copy(current = newEntry(track), isPlaying = true, positionSec = 0)
            } else {
                prev.copy(upNext = listOf(newEntry(track)) + prev.upNext)
            }
        }
    }

    override fun enqueue(track: TrackUi) {
        _state.update { prev ->
            if (prev.current == null) {
                prev.copy(current = newEntry(track), isPlaying = true, positionSec = 0)
            } else {
                prev.copy(upNext = prev.upNext + newEntry(track))
            }
        }
    }

    override fun enqueueAll(tracks: List<TrackUi>) {
        if (tracks.isEmpty()) return
        _state.update { prev ->
            if (prev.current == null) {
                prev.copy(
                    current = newEntry(tracks.first()),
                    upNext = tracks.drop(1).map(::newEntry),
                    isPlaying = true,
                    positionSec = 0,
                )
            } else {
                prev.copy(upNext = prev.upNext + tracks.map(::newEntry))
            }
        }
    }

    override fun togglePlayPause() {
        _state.update { prev ->
            if (prev.current == null) prev else prev.copy(isPlaying = !prev.isPlaying)
        }
    }

    override fun skipNext() {
        _state.update { prev ->
            val current = prev.current ?: return@update prev
            val next = prev.upNext.firstOrNull()
            if (next != null) {
                val updatedQueue = if (prev.repeatMode == RepeatModeUi.QUEUE) {
                    prev.upNext.drop(1) + newEntry(current.track)
                } else {
                    prev.upNext.drop(1)
                }
                prev.copy(
                    current = next,
                    played = (prev.played + current).takeLast(20),
                    upNext = updatedQueue,
                    positionSec = 0,
                )
            } else if (prev.autoplayEnabled) {
                val recommended = catalog.allTracks().firstOrNull { it.id != current.track.id } ?: current.track
                prev.copy(
                    current = newEntry(recommended),
                    played = (prev.played + current).takeLast(20),
                    positionSec = 0,
                )
            } else {
                prev.copy(isPlaying = false, positionSec = 0)
            }
        }
    }

    override fun skipPrevious() {
        _state.update { prev ->
            val current = prev.current ?: return@update prev
            if (prev.positionSec > 3 || prev.played.isEmpty()) {
                prev.copy(positionSec = 0)
            } else {
                val previous = prev.played.last()
                prev.copy(
                    current = previous,
                    played = prev.played.dropLast(1),
                    upNext = listOf(current) + prev.upNext,
                    positionSec = 0,
                )
            }
        }
    }

    override fun seekTo(seconds: Int) {
        _state.update { prev ->
            val maxSec = prev.current?.track?.durationSec ?: 0
            prev.copy(positionSec = seconds.coerceIn(0, maxSec))
        }
    }

    override fun cycleRepeatMode() {
        _state.update { prev ->
            val next = when (prev.repeatMode) {
                RepeatModeUi.OFF -> RepeatModeUi.QUEUE
                RepeatModeUi.QUEUE -> RepeatModeUi.TRACK
                RepeatModeUi.TRACK -> RepeatModeUi.OFF
            }
            prev.copy(repeatMode = next)
        }
    }

    override fun setRepeatMode(mode: RepeatModeUi) {
        _state.update { it.copy(repeatMode = mode) }
    }

    override fun toggleShuffle() {
        _state.update { prev ->
            val enabled = !prev.shuffleEnabled
            prev.copy(
                shuffleEnabled = enabled,
                upNext = if (enabled) prev.upNext.shuffled() else prev.upNext,
            )
        }
    }

    override fun setAutoplay(enabled: Boolean) {
        _state.update { it.copy(autoplayEnabled = enabled) }
    }

    override fun removeFromQueue(entryId: Long) {
        _state.update { prev ->
            prev.copy(upNext = prev.upNext.filterNot { it.entryId == entryId })
        }
    }

    override fun moveQueueItem(entryId: Long, moveUp: Boolean) {
        _state.update { prev ->
            val list = prev.upNext.toMutableList()
            val idx = list.indexOfFirst { it.entryId == entryId }
            if (idx == -1) return@update prev
            val targetIdx = if (moveUp) idx - 1 else idx + 1
            if (targetIdx !in list.indices) return@update prev
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            prev.copy(upNext = list)
        }
    }

    override fun playQueueEntry(entryId: Long) {
        _state.update { prev ->
            val idx = prev.upNext.indexOfFirst { it.entryId == entryId }
            if (idx == -1) return@update prev
            val chosen = prev.upNext[idx]
            val remaining = prev.upNext.drop(idx + 1)
            val updatedPlayed = prev.current?.let { (prev.played + it).takeLast(20) } ?: prev.played
            prev.copy(
                current = chosen,
                played = updatedPlayed,
                upNext = remaining,
                isPlaying = true,
                positionSec = 0,
            )
        }
    }

    override fun updateEqualizer(equalizer: EqualizerUi) {
        _state.update { prev ->
            prev.copy(audioSettings = prev.audioSettings.copy(equalizer = equalizer))
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        _state.update { prev ->
            prev.copy(audioSettings = prev.audioSettings.copy(playbackSpeed = speed.coerceIn(0.5f, 2.0f)))
        }
    }

    override fun setPreservePitch(enabled: Boolean) {
        _state.update { prev ->
            prev.copy(audioSettings = prev.audioSettings.copy(preservePitch = enabled))
        }
    }

    override fun setNormalization(enabled: Boolean) {
        _state.update { prev ->
            prev.copy(audioSettings = prev.audioSettings.copy(normalizationEnabled = enabled))
        }
    }

    override fun setSleepTimer(minutes: Int?) = sleepTimer.set(minutes)

    override fun stop() {
        sleepTimer.set(null)
        _state.update { it.copy(current = null, isPlaying = false, isLoading = false, positionSec = 0) }
    }

    override fun tickOneSecond() {
        val snapshot = _state.value
        if (!snapshot.isPlaying) return
        val current = snapshot.current ?: return
        val nextSec = snapshot.positionSec + 1
        if (nextSec >= current.track.durationSec) {
            if (snapshot.repeatMode == RepeatModeUi.TRACK) {
                _state.update { it.copy(positionSec = 0) }
            } else {
                skipNext()
            }
        } else {
            _state.update { it.copy(positionSec = nextSec) }
        }
    }
}
