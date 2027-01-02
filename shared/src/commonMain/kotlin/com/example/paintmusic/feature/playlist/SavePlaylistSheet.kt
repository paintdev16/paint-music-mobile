package com.example.paintmusic.feature.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.PlaylistUi
import com.example.paintmusic.core.ui.ArtworkCover
import com.example.paintmusic.core.ui.PaintIcons
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavePlaylistSheet(
    state: PlaylistSaveState,
    catalog: CatalogGateway,
    connected: Boolean,
    onDismiss: () -> Unit,
    onSaved: (PlaylistUi) -> Unit,
) {
    val sheet = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val track = state.tracks.first()
    val remote = connected && !state.localOnly
    val listState = rememberLazyListState()
    var editing by rememberSaveable { mutableStateOf(state.fromQueue) }
    var title by rememberSaveable { mutableStateOf(if (state.fromQueue) "Cola guardada" else "") }
    var description by rememberSaveable { mutableStateOf("") }
    var closing by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    val busy = state.saving || closing

    fun close(saved: PlaylistUi? = null) {
        if (closing) return
        closing = true
        scope.launch {
            try {
                sheet.hide()
            } finally {
                if (saved == null) onDismiss() else onSaved(saved)
            }
        }
    }

    fun save(playlist: PlaylistUi?) {
        if (busy) return
        selectedId = playlist?.id
        scope.launch {
            val saved = if (playlist == null) {
                state.create(catalog, title, if (remote) "" else description)
            } else {
                state.addTo(catalog, playlist)
            }
            if (saved != null) close(saved)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = sheet,
        sheetGesturesEnabled = !busy,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = !busy,
            shouldDismissOnClickOutside = !busy,
        ),
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
        dragHandle = {
            Box(
                Modifier.padding(top = 12.dp, bottom = 10.dp)
                    .size(36.dp, 4.dp).background(colors.outlineVariant, CircleShape),
            )
        },
    ) {
        val focus = LocalFocusManager.current
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (editing && !state.fromQueue) {
                IconButton(
                    enabled = !busy,
                    onClick = {
                        focus.clearFocus()
                        state.leaveEditor()
                        editing = false
                    },
                ) {
                    Icon(PaintIcons.ArrowBack, contentDescription = "Volver a mis playlists")
                }
            } else {
                ArtworkCover(
                    palette = track.palette,
                    title = track.title,
                    thumbnailUrl = track.thumbnailUrl,
                    size = 50.dp,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 4.dp)) {
                Text(
                    text = if (editing) "Nueva playlist" else "Guardar en playlist",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = if (state.fromQueue) {
                        if (state.tracks.size == 1) "1 canción" else "${state.tracks.size} canciones"
                    } else {
                        listOf(track.title, track.artistName).filter { it.isNotBlank() }.joinToString(" · ")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = {
                    focus.clearFocus()
                    close()
                },
                enabled = !busy,
            ) {
                Icon(PaintIcons.Close, contentDescription = "Cerrar", modifier = Modifier.size(21.dp))
            }
        }

        state.error?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.error,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }

        if (editing) {
            PlaylistEditor(
                title = title,
                description = description,
                onTitleChange = { title = it },
                onDescriptionChange = { description = it },
                remote = remote,
                busy = busy,
                created = state.created != null,
                progress = if (state.fromQueue && state.saving) "${state.savedCount} de ${state.tracks.size}" else null,
                onSave = {
                    focus.clearFocus()
                    save(null)
                },
            )
        } else {
            val playlists by catalog.savedPlaylists.collectAsState()
            var loadingOwned by remember(track.id, remote) {
                mutableStateOf(remote && catalog.filtersRemoteOwnedPlaylists)
            }
            var ownedIds by remember(track.id, remote) { mutableStateOf<Set<String>?>(null) }
            var ownedError by remember(track.id, remote) { mutableStateOf<String?>(null) }
            LaunchedEffect(track.id, remote, catalog) {
                if (remote && catalog.filtersRemoteOwnedPlaylists) {
                    loadingOwned = true
                    ownedError = null
                    val fetched = catalog.editablePlaylistIds(track.id)
                    if (fetched == null) {
                        ownedError = "No se pudieron cargar tus playlists de YouTube Music."
                        ownedIds = emptySet()
                    } else {
                        ownedIds = fetched
                    }
                    loadingOwned = false
                }
            }
            val compatible = remember(playlists, track.id, catalog, connected, ownedIds, state.created?.id) {
                playlists.filter { playlist ->
                    if (playlist.id.startsWith("pl_local_")) {
                        catalog.canAppendToPlaylist(playlist, track)
                    } else if (catalog.filtersRemoteOwnedPlaylists) {
                        val cleanId = playlist.id.removePrefix("VL")
                        (ownedIds?.contains(cleanId) == true ||
                            state.created?.id?.removePrefix("VL") == cleanId) &&
                            catalog.canAppendToPlaylist(playlist, track)
                    } else {
                        catalog.canAppendToPlaylist(playlist, track)
                    }
                }
            }
            FilledTonalButton(
                onClick = {
                    state.clearError()
                    editing = true
                },
                enabled = !busy,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp).heightIn(min = 50.dp),
            ) {
                Icon(PaintIcons.Plus, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Nueva playlist", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.titleMedium)
            }
            ownedError?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }
            if (loadingOwned && compatible.isEmpty()) {
                val phase = com.example.paintmusic.core.ui.rememberSkeletonPhase()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    com.example.paintmusic.core.ui.TrackRowSkeleton(
                        phase = phase,
                        artworkShape = RoundedCornerShape(10.dp),
                        titleFraction = 0.62f,
                        subtitleFraction = 0.36f,
                    )
                    com.example.paintmusic.core.ui.TrackRowSkeleton(
                        phase = phase,
                        artworkShape = RoundedCornerShape(10.dp),
                        titleFraction = 0.50f,
                        subtitleFraction = 0.28f,
                    )
                    com.example.paintmusic.core.ui.TrackRowSkeleton(
                        phase = phase,
                        artworkShape = RoundedCornerShape(10.dp),
                        titleFraction = 0.70f,
                        subtitleFraction = 0.40f,
                    )
                }
            } else if (compatible.isEmpty()) {
                Text(
                    text = if (state.localOnly) "Crea una playlist local para guardar este audio."
                    else "Crea tu primera playlist para guardar esta canción.",
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 430.dp).padding(bottom = 8.dp),
                ) {
                    items(compatible, key = { it.id }) { playlist ->
                        PlaylistOption(
                            playlist = playlist,
                            saved = track.id in playlist.trackIds,
                            saving = state.saving && selectedId == playlist.id,
                            enabled = !busy,
                            onClick = { save(playlist) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistOption(
    playlist: PlaylistUi,
    saved: Boolean,
    saving: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled && !saved,
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().semantics {
            if (saved) stateDescription = "Ya guardada"
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ArtworkCover(
                palette = playlist.palette,
                title = playlist.title,
                thumbnailUrl = playlist.thumbnailUrl,
                size = 48.dp,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.clearAndSetSemantics {},
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = playlist.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (playlist.author.isNotBlank()) {
                    Text(
                        text = playlist.author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when {
                saving -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                saved -> Icon(
                    PaintIcons.Check,
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(24.dp).background(colors.primary, CircleShape).padding(5.dp),
                )
                else -> Icon(PaintIcons.Plus, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun PlaylistEditor(
    title: String,
    description: String,
    onTitleChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    remote: Boolean,
    busy: Boolean,
    created: Boolean,
    progress: String?,
    onSave: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val valid = title.isNotBlank() && (!remote || title.trim().length <= 150)
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (remote) "Privada en YouTube Music" else "En este dispositivo",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = title,
            onValueChange = onTitleChange,
            enabled = !busy && !created,
            singleLine = true,
            label = { Text("Nombre") },
            shape = RoundedCornerShape(16.dp),
            isError = remote && title.trim().length > 150,
            supportingText = if (remote && title.trim().length > 150) {
                { Text("Usa un máximo de 150 caracteres.") }
            } else null,
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        )
        if (!remote) {
            OutlinedTextField(
                value = description,
                onValueChange = onDescriptionChange,
                enabled = !busy && !created,
                label = { Text("Descripción (opcional)") },
                maxLines = 2,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Button(
            onClick = onSave,
            enabled = valid && !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            Text(
                text = when {
                    progress != null -> progress
                    busy -> "Guardando…"
                    created -> "Reintentar"
                    else -> "Crear y guardar"
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = if (busy) 10.dp else 0.dp),
            )
        }
    }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
}
