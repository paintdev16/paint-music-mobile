package com.example.paintmusic.core.model

import androidx.compose.ui.graphics.Color

data class CoverPalette(
    val start: Color,
    val middle: Color,
    val end: Color,
    val accent: Color,
)

enum class SearchCategory(val label: String) {
    ALL("Todo"),
    SONGS("Canciones"),
    ARTISTS("Artistas"),
    ALBUMS("Álbumes"),
    PLAYLISTS("Playlists"),
    VIDEOS("Videos"),
    PODCASTS("Podcasts"),
    EPISODES("Episodios"),
}

enum class RepeatModeUi(val label: String) {
    OFF("Desactivado"),
    TRACK("Repetir pista"),
    QUEUE("Repetir cola"),
}

data class TrackUi(
    val id: String,
    val title: String,
    val artistName: String,
    val artistId: String,
    val albumTitle: String,
    val albumId: String,
    val durationSec: Int,
    val playCountText: String,
    val palette: CoverPalette,
    val thumbnailUrl: String? = null,
    val isFavorite: Boolean = false,
    val isExplicit: Boolean = false,
    val isVideo: Boolean = false,
    val isWideThumbnail: Boolean = false,
    val moodTag: String = "Para ti",
    val primaryArtistName: String? = null,
)

data class LyricWordUi(
    val text: String,
    val startMillis: Long? = null,
    val endMillis: Long? = null,
)

data class LyricLineUi(
    val text: String,
    val startMillis: Long? = null,
    val words: List<LyricWordUi> = emptyList(),
)

data class ArtistUi(
    val id: String,
    val name: String,
    val monthlyListeners: String,
    val bio: String,
    val palette: CoverPalette,
    val topTrackIds: List<String>,
    val albumIds: List<String>,
    val thumbnailUrl: String? = null,
)

data class AlbumUi(
    val id: String,
    val title: String,
    val artistName: String,
    val artistId: String,
    val year: String,
    val subtitle: String,
    val palette: CoverPalette,
    val trackIds: List<String>,
    val thumbnailUrl: String? = null,
)

data class PlaylistUi(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val palette: CoverPalette,
    val trackIds: List<String>,
    val isUserSaved: Boolean = false,
    val thumbnailUrl: String? = null,
)

data class HomeChipUi(
    val id: String,
    val label: String,
    val catalogQuery: String = "top music hits",
)

data class HomeFeedUi(
    val tracks: List<TrackUi> = emptyList(),
    val playlists: List<PlaylistUi> = emptyList(),
    val albums: List<AlbumUi> = emptyList(),
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() && playlists.isEmpty() && albums.isEmpty()
}

data class PlaybackEntryUi(
    val entryId: Long,
    val track: TrackUi,
    val isLocalSource: Boolean = track.id.startsWith("local-"),
)

data class EqualizerUi(
    val bassDb: Float = 0f,
    val midDb: Float = 0f,
    val trebleDb: Float = 0f,
)

enum class EqualizerPresetUi(val label: String) {
    Flat("Plano"),
    BassBoost("Más graves"),
    TrebleBoost("Más agudos"),
    Vocal("Voces"),
    Rock("Rock"),
    Pop("Pop"),
    Jazz("Jazz"),
    Classical("Clásica"),
    Electronic("Electrónica"),
    Acoustic("Acústica"),
    Custom("Personalizado"),
}

class SleepTimer internal constructor(val minutes: Int, private val nowMillis: () -> Long) {
    private val deadline = nowMillis() + minutes * 60_000L
    internal val remainingMillis: Long get() = (deadline - nowMillis()).coerceAtLeast(0L)
    val remainingSeconds: Int get() = ((remainingMillis + 999L) / 1000L).toInt()
}

data class AudioSettingsUi(
    val equalizer: EqualizerUi = EqualizerUi(),
    val playbackSpeed: Float = 1.0f,
    val preservePitch: Boolean = true,
    val pitchSemitones: Int = 0,
    val sponsorBlockEnabled: Boolean = true,
    val normalizationEnabled: Boolean = true,
    val sleepTimer: SleepTimer? = null,
    val equalizerPreset: EqualizerPresetUi = EqualizerPresetUi.Flat,
    val volume: Float = 1f,
    val crossfadeMillis: Long = 0L,
    val supportsNativeEffects: Boolean = false,
    val supportsVolumeControl: Boolean = false,
)

data class StreamQualityUi(
    val label: String,
    val codec: String,
    val kbps: Int? = null,
    val sampleRate: Int? = null,
    val itag: Int? = null,
    val origin: String = "stream",
)

data class HeatmapUi(
    val points: List<Float>,
    val durationSec: Float,
    val peak: Float? = null,
)

data class RadioChipUi(
    val title: String,
    val mix: String,
    val selected: Boolean = false,
)

data class PlaybackUiState(
    val current: PlaybackEntryUi? = null,
    val played: List<PlaybackEntryUi> = emptyList(),
    val upNext: List<PlaybackEntryUi> = emptyList(),
    val isPlaying: Boolean = false,
    val positionSec: Int = 0,
    val repeatMode: RepeatModeUi = RepeatModeUi.OFF,
    val shuffleEnabled: Boolean = false,
    val autoplayEnabled: Boolean = true,
    val autoplayQueue: List<PlaybackEntryUi> = emptyList(),
    val autoplayLoading: Boolean = false,
    val radioChips: List<RadioChipUi> = emptyList(),
    val activeRadioMix: String? = null,
    val audioSettings: AudioSettingsUi = AudioSettingsUi(),
    val isLoading: Boolean = false,
    val supportsPlaybackSpeed: Boolean = true,
    val pendingSeekPositionSec: Int? = null,
    val activeQuality: StreamQualityUi? = null,
    val heatmap: HeatmapUi? = null,
    val publicLikes: Long? = null,
    val skipSegments: List<Pair<Float, Float>> = emptyList(),
) {
    val queueSize: Int
        get() = played.size + listOfNotNull(current).size + upNext.size + autoplayQueue.size

    val displayedPositionSec: Int
        get() = pendingSeekPositionSec ?: positionSec

    val canGoPrevious: Boolean
        get() = played.isNotEmpty() || positionSec > 3

    val progressFraction: Float
        get() {
            val total = current?.track?.durationSec ?: return 0f
            if (total <= 0) return 0f
            return (displayedPositionSec.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
}

data class PodcastShowUi(
    val id: String,
    val title: String,
    val palette: CoverPalette,
    val thumbnailUrl: String? = null,
)

data class PodcastEpisodeUi(
    val id: String,
    val title: String,
    val palette: CoverPalette,
    val thumbnailUrl: String? = null,
    val durationSec: Int? = null,
)

sealed interface SearchHitUi {
    data class TrackHit(val track: TrackUi) : SearchHitUi
    data class ArtistHit(val artist: ArtistUi) : SearchHitUi
    data class AlbumHit(val album: AlbumUi) : SearchHitUi
    data class PlaylistHit(val playlist: PlaylistUi) : SearchHitUi
    data class PodcastHit(val podcast: PodcastShowUi) : SearchHitUi
    data class EpisodeHit(val episode: PodcastEpisodeUi) : SearchHitUi
}

data class SearchSuggestionsUi(
    val terms: List<String> = emptyList(),
    val hits: List<SearchHitUi> = emptyList(),
)

data class SearchRowUi(
    val hit: SearchHitUi,
    val subtitle: String? = null,
)

data class SearchSectionUi(
    val title: String? = null,
    val rows: List<SearchRowUi> = emptyList(),
)

data class SearchFeaturedUi(
    val result: SearchRowUi,
    val relatedTitle: String? = null,
    val related: List<SearchRowUi> = emptyList(),
)

data class SearchCatalogResultUi(
    val hits: List<SearchHitUi> = emptyList(),
    val featured: SearchFeaturedUi? = null,
    val sections: List<SearchSectionUi> = emptyList(),
)

fun formatDuration(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe / 60 % 60).toString()
    val seconds = (safe % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.padStart(2, '0')}:$seconds" else "$minutes:$seconds"
}

internal fun durationSubtitle(label: String, durationSec: Int?): String {
    if (durationSec == null || durationSec <= 0) return label
    val time = formatDuration(durationSec)
    return if (label.isBlank()) time else "$label · $time"
}

enum class AuthStatusUi {
    ANONYMOUS,
    AUTHENTICATING,
    AUTHENTICATED,
    EXPIRED,
}

data class AuthUiState(
    val status: AuthStatusUi = AuthStatusUi.ANONYMOUS,
    val accountLabel: String? = null,
    val errorMessage: String? = null,
    val isSupported: Boolean = false,
)

enum class ThemeModeUi(val label: String) {
    SYSTEM("Sistema"),
    LIGHT("Claro"),
    DARK("Oscuro"),
}

data class OfflineStorageUiState(
    val pendingDownloadId: String? = null,
    val offlineModeEnabled: Boolean = false,
    val cachedBytes: Long = 0L,
    val offlineTracks: List<TrackUi> = emptyList(),
    val isSupported: Boolean = false,
    val isBusy: Boolean = false,
    val imageCacheBytes: Long = 0L,
) {
    // cachedBytes incluye el audio y las imágenes. Biblioteca muestra ese total.
    val audioBytes: Long get() = (cachedBytes - imageCacheBytes).coerceAtLeast(0L)
    val canClearImageCache: Boolean get() = imageCacheBytes > 0L && !isBusy
}

data class UserSourceUi(
    val id: String,
    val name: String,
    val host: String,
    val enabled: Boolean = true,
)

data class UserSourcesUiState(
    val enabled: Boolean = false,
    val sources: List<UserSourceUi> = emptyList(),
    val isSupported: Boolean = false,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
)

data class AppSettingsUiState(
    val themeMode: ThemeModeUi = ThemeModeUi.SYSTEM,
    val offline: OfflineStorageUiState = OfflineStorageUiState(),
    val userSources: UserSourcesUiState = UserSourcesUiState(),
    val sponsorBlockEnabled: Boolean = true,
)

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${kb.toInt().coerceAtLeast(1)} KB"
    val mb = kb / 1024.0
    if (mb < 1024.0) {
        val tenths = (mb * 10.0).toInt()
        return "${tenths / 10}.${tenths % 10} MB"
    }
    val gb = mb / 1024.0
    val tenths = (gb * 10.0).toInt()
    return "${tenths / 10}.${tenths % 10} GB"
}
