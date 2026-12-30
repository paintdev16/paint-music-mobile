package com.example.paintmusic.feature.home

import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.SearchCategory
import com.example.paintmusic.core.model.SearchHitUi
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.CancellationException
import kotlin.random.Random

private const val MixSize = 20

internal data class SongMix(val tracks: List<TrackUi>, val loading: Boolean = false)

private fun TrackUi.artist(): String =
    (primaryArtistName?.takeIf(String::isNotBlank) ?: artistName).trim()

private fun CatalogGateway.personalSongs(): Sequence<TrackUi> =
    listeningHistory?.value.orEmpty().asSequence() +
        favoriteTrackIds.value.asSequence().mapNotNull(::getTrack) +
        librarySongs.value.asSequence()

internal fun TrackUi.canSeedMix(): Boolean =
    id.isNotBlank() && title.isNotBlank() && !id.startsWith("local-")

private fun List<TrackUi>.avoiding(track: TrackUi?): List<TrackUi> {
    if (track == null) return this
    val key = track.songKey()
    return filterNot { it.id == track.id || it.songKey() == key }.ifEmpty { this }
}

private fun List<TrackUi>.coverChoices(current: TrackUi?, previous: TrackUi?): List<TrackUi> {
    val choices = avoiding(current).avoiding(previous)
    return choices.filterNot { it.thumbnailUrl.isNullOrBlank() }.ifEmpty { choices }
}

internal fun List<TrackUi>.personalMixSeed(current: TrackUi?, previous: TrackUi?): TrackUi? =
    filter { it.canSeedMix() }.coverChoices(current, previous).distinctBy { it.songKey() }.randomOrNull()

// La radio ya viene de una escucha real. Podemos abrir con un descubrimiento
// de esa misma selección sin pedir otra radio ni mezclar recomendaciones de Inicio.
internal fun List<TrackUi>.personalMixOrder(
    history: List<TrackUi>,
    current: TrackUi?,
    previous: TrackUi?,
): List<TrackUi> {
    if (isEmpty()) return this
    val options = coverChoices(current, previous)
    val heardIds = history.mapTo(mutableSetOf()) { it.id }
    val heardSongs = history.mapTo(mutableSetOf()) { it.songKey() }
    val (familiar, newSongs) = options.partition { it.id in heardIds || it.songKey() in heardSongs }
    val lead = when {
        newSongs.isEmpty() -> familiar.first()
        familiar.isEmpty() || Random.nextBoolean() -> newSongs.random()
        else -> familiar.first()
    }
    return if (lead == first()) this else buildSongMix(lead, this)
}

// La primera pista es siempre la portada. Se mantiene la prioridad de la radio y se
// alternan artistas consecutivos cuando hay otro intérprete disponible.
internal fun buildSongMix(seed: TrackUi, candidates: List<TrackUi>): List<TrackUi> {
    val ids = mutableSetOf(seed.id)
    val songs = mutableSetOf(seed.songKey())
    val remaining = candidates.filterTo(mutableListOf()) {
        it.id.isNotBlank() && it.title.isNotBlank() && ids.add(it.id) && songs.add(it.songKey())
    }
    val mix = mutableListOf(seed)
    while (remaining.isNotEmpty() && mix.size < MixSize) {
        val previous = mix.last().artist()
        val next = remaining.indexOfFirst { !it.artist().equals(previous, ignoreCase = true) }
        mix.add(remaining.removeAt(next.coerceAtLeast(0)))
    }
    return mix.takeIf { it.size >= 2 }.orEmpty()
}

internal suspend fun CatalogGateway.loadSongMix(seed: TrackUi): List<TrackUi> {
    val radio = optionalTracks { mixRadio(seed.id) }
    val mix = buildSongMix(seed, radio)
    if (mix.isNotEmpty()) return mix

    // Sin radio, solo se admiten coincidencias del artista de la portada.
    val name = seed.artist()
    if (name.isBlank() || name.equals("YouTube Music", ignoreCase = true)) return emptyList()
    fun matches(track: TrackUi) = track.artist().equals(name, ignoreCase = true)
    val saved = personalSongs().filter(::matches).toList()
    val fromLibrary = buildSongMix(seed, saved)
    if (fromLibrary.isNotEmpty()) return fromLibrary
    val byArtist = optionalTracks {
        searchCatalogAsync(name, SearchCategory.SONGS)
            .filterIsInstance<SearchHitUi.TrackHit>()
            .map { it.track }
            .filter(::matches)
    }
    return buildSongMix(seed, byArtist)
}

private suspend fun optionalTracks(load: suspend () -> List<TrackUi>): List<TrackUi> =
    try {
        load()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptyList()
    }
