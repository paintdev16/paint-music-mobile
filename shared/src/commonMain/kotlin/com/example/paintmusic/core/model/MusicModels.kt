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
    val params: String? = null,
    val selected: Boolean = false,
    val isOfficial: Boolean = false,
)

data class HomeFeedUi(
    val tracks: List<TrackUi> = emptyList(),
    val playlists: List<PlaylistUi> = emptyList(),
    val albums: List<AlbumUi> = emptyList(),
    val sections: List<HomeSectionUi> = emptyList(),
    val source: HomeFeedSource = HomeFeedSource.GENERATED_LOCAL,
    val hasMore: Boolean = false,
    val chips: List<HomeChipUi> = emptyList(),
    val continuation: String? = null,
    val stale: Boolean = false,
) {
    val isEmpty: Boolean
        get() = sections.isEmpty() && tracks.isEmpty() && playlists.isEmpty() && albums.isEmpty()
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

data class AccountChannelUi(
    val name: String,
    val handle: String? = null,
    val hasChannel: Boolean = true,
    val pageId: String? = null,
    val photoUrl: String? = null,
)

data class AuthUiState(
    val status: AuthStatusUi = AuthStatusUi.ANONYMOUS,
    val accountLabel: String? = null,
    val errorMessage: String? = null,
    val isSupported: Boolean = false,
    val avatarUrl: String? = null,
    val userId: String? = null,
    val currentPageId: String? = null,
    val accountHandle: String? = null,
    val accountEmail: String? = null,
    val channels: List<AccountChannelUi> = emptyList(),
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

enum class AppUpdateStatusUi {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    AVAILABLE,
    DOWNLOADING,
    READY_TO_INSTALL,
    NEEDS_INSTALL_PERMISSION,
    ERROR,
}

data class AppUpdateUiState(
    val isSupported: Boolean = false,
    val currentVersion: String = "",
    val latestVersion: String? = null,
    val releaseTitle: String? = null,
    val releaseNotes: String? = null,
    val releaseUrl: String? = null,
    val downloadUrl: String? = null,
    val assetName: String? = null,
    val assetSizeBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val status: AppUpdateStatusUi = AppUpdateStatusUi.IDLE,
    val errorMessage: String? = null,
    val bannerDismissedForVersion: String? = null,
) {
    val hasUpdate: Boolean
        get() = latestVersion != null && status in setOf(
            AppUpdateStatusUi.AVAILABLE,
            AppUpdateStatusUi.DOWNLOADING,
            AppUpdateStatusUi.READY_TO_INSTALL,
            AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION,
        )

    val showBanner: Boolean
        get() = hasUpdate && latestVersion != bannerDismissedForVersion

    val downloadProgress: Float?
        get() = if (status == AppUpdateStatusUi.DOWNLOADING && assetSizeBytes > 0L) {
            (downloadedBytes.toFloat() / assetSizeBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

private data class ParsedReleaseVersion(
    val core: List<Int>,
    val preRelease: List<String>,
)

private fun parseReleaseVersion(raw: String): ParsedReleaseVersion? {
    val cleaned = raw.trim().removePrefix("v").removePrefix("V")
    if (cleaned.isEmpty()) return null
    val withoutBuild = cleaned.substringBefore('+')
    val corePart = withoutBuild.substringBefore('-')
    val prePart = withoutBuild.substringAfter('-', missingDelimiterValue = "")
    val numbers = corePart.split('.')
    if (numbers.isEmpty() || numbers.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
    val parsedCore = numbers.map { it.toIntOrNull() ?: return null }
    val preTokens = if (prePart.isEmpty()) emptyList() else prePart.split('.').filter { it.isNotEmpty() }
    return ParsedReleaseVersion(core = parsedCore, preRelease = preTokens)
}

/**
 * Compara dos versiones tipo semver (`v0.1.0`, `1.0`, `0.2.0-beta.1`).
 * Devuelve `< 0` si [candidate] es más nueva que [current], `0` si son iguales,
 * o `> 0` si [current] es mayor.
 */
fun compareReleaseVersions(current: String, candidate: String): Int {
    val left = parseReleaseVersion(current) ?: return 0
    val right = parseReleaseVersion(candidate) ?: return 0
    val maxParts = maxOf(left.core.size, right.core.size)
    for (index in 0 until maxParts) {
        val l = left.core.getOrElse(index) { 0 }
        val r = right.core.getOrElse(index) { 0 }
        if (l != r) return l.compareTo(r)
    }
    if (left.preRelease.isEmpty() && right.preRelease.isEmpty()) return 0
    if (left.preRelease.isEmpty()) return 1
    if (right.preRelease.isEmpty()) return -1
    val maxPre = maxOf(left.preRelease.size, right.preRelease.size)
    for (index in 0 until maxPre) {
        val l = left.preRelease.getOrNull(index) ?: return -1
        val r = right.preRelease.getOrNull(index) ?: return 1
        val lNum = l.toIntOrNull()
        val rNum = r.toIntOrNull()
        val cmp = when {
            lNum != null && rNum != null -> lNum.compareTo(rNum)
            lNum != null -> -1
            rNum != null -> 1
            else -> l.compareTo(r)
        }
        if (cmp != 0) return cmp
    }
    return 0
}

data class AppSettingsUiState(
    val themeMode: ThemeModeUi = ThemeModeUi.SYSTEM,
    val offline: OfflineStorageUiState = OfflineStorageUiState(),
    val userSources: UserSourcesUiState = UserSourcesUiState(),
    val sponsorBlockEnabled: Boolean = true,
    val appUpdate: AppUpdateUiState = AppUpdateUiState(),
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
