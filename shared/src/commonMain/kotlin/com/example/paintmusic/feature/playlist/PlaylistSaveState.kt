package com.example.paintmusic.feature.playlist

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CancellationException

/** Keep the selected tracks fixed even when playback advances while the sheet is open. */
internal class PlaylistSaveState(tracks: List<TrackUi>, val fromQueue: Boolean = false) {
    val tracks = tracks.distinctBy { it.id }.also { require(it.isNotEmpty()) }
    val localOnly = this.tracks.any { it.id.startsWith("local-") }
    var saving by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var created by mutableStateOf<PlaylistUi?>(null)
        private set
    var savedCount by mutableStateOf(0)
        private set

    fun clearError() {
        error = null
    }

    fun leaveEditor() {
        if (saving) return
        created = null
        error = null
    }

    suspend fun addTo(catalog: CatalogGateway, playlist: PlaylistUi): PlaylistUi? {
        if (tracks.any { it.id in playlist.trackIds || !catalog.canAppendToPlaylist(playlist, it) }) return null
        return save(catalog) { playlist }
    }

    suspend fun create(catalog: CatalogGateway, title: String, description: String): PlaylistUi? {
        val name = title.trim()
        if (name.isEmpty()) return null
        return save(catalog) {
            created ?: catalog.createPlaylist(name, description.trim(), localOnly).also { created = it }
        }
    }

    private suspend fun save(catalog: CatalogGateway, destination: suspend () -> PlaylistUi): PlaylistUi? {
        if (saving || savedCount == tracks.size) return null
        saving = true
        error = null
        return try {
            val playlist = destination()
            // Keep the real ID and resume a partially saved queue without adding the same songs twice.
            while (savedCount < tracks.size) {
                val track = tracks[savedCount]
                if (!catalog.appendToPlaylist(playlist.id, track)) {
                    error = "No se pudo añadir la canción a «${playlist.title}»."
                    return null
                }
                savedCount++
            }
            playlist
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = when {
                created != null -> "La playlist se creó. Reintenta para terminar de guardar."
                fromQueue -> "No se pudo crear la playlist. Vuelve a intentarlo."
                else -> "No se pudo guardar. Comprueba tu conexión y los permisos de la playlist."
            }
            null
        } finally {
            saving = false
        }
    }
}
