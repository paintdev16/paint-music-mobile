package com.example.paintmusic.feature.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.paintmusic.core.bridge.CatalogGateway
import com.example.paintmusic.core.model.AppSettingsUiState
import com.example.paintmusic.core.model.AuthStatusUi
import com.example.paintmusic.core.model.AuthUiState
import com.example.paintmusic.core.model.DownloadQualityUi
import com.example.paintmusic.core.model.DownloadsUiState
import com.example.paintmusic.core.model.OfflineStorageUiState
import com.example.paintmusic.core.model.PlaybackUiState
import com.example.paintmusic.core.model.ThemeModeUi
import com.example.paintmusic.core.model.UserSourcesUiState
import com.example.paintmusic.core.model.formatByteSize
import com.example.paintmusic.core.ui.PaintIcons

@Composable
fun SettingsScreen(
    catalog: CatalogGateway,
    playbackState: PlaybackUiState,
    authState: AuthUiState,
    appSettings: AppSettingsUiState,
    bottomContentPadding: Dp,
    onSignIn: (() -> Unit)?,
    onSignOut: (() -> Unit)?,
    onSelectThemeMode: (ThemeModeUi) -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onClearOfflineCache: () -> Unit,
    onRefreshStorage: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleUserSourcesEnabled: (Boolean) -> Unit = {},
    onAddUserSource: (String) -> Unit = {},
    onToggleUserSource: (String, Boolean) -> Unit = { _, _ -> },
    onRemoveUserSource: (String) -> Unit = {},
    onClearUserSourceError: () -> Unit = {},
    onToggleSponsorBlock: (Boolean) -> Unit = {},
    onCheckForUpdates: () -> Unit = {},
    onDownloadOrInstallUpdate: () -> Unit = {},
    onOpenInstallPermissionSettings: () -> Unit = {},
    onOpenUpdateReleasePage: () -> Unit = {},
    onOpenSearch: (() -> Unit)? = null,
    downloadsState: DownloadsUiState = DownloadsUiState(),
    onSelectDownloadQuality: (DownloadQualityUi) -> Unit = {},
    onToggleDownloadWifiOnly: (Boolean) -> Unit = {},
) {
    LaunchedEffect(Unit) { onRefreshStorage() }
    val listState = rememberLazyListState()
    var showAddSourceDialog by remember { mutableStateOf(false) }

    Box(modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottomContentPadding + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "settings_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Ajustes",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    if (onOpenSearch != null) {
                        IconButton(onClick = onOpenSearch) {
                            Icon(
                                imageVector = PaintIcons.Search,
                                contentDescription = "Buscar música",
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
            if (authState.isSupported && onSignIn != null && onSignOut != null) {
                item(key = "account") { AccountRow(authState, onSignIn, onSignOut) }
            }
            item(key = "theme") {
                SectionTitle("Apariencia")
                ThemePicker(appSettings.themeMode, onSelectThemeMode)
            }
            item(key = "device") {
                SectionTitle("En este dispositivo", busy = appSettings.offline.isBusy)
                DeviceSettings(
                    offline = appSettings.offline,
                    downloads = downloadsState,
                    onToggleOffline = onToggleOfflineMode,
                    onClearCache = onClearOfflineCache,
                    onSelectDownloadQuality = onSelectDownloadQuality,
                    onToggleDownloadWifiOnly = onToggleDownloadWifiOnly,
                )
            }
            item(key = "playback") {
                SectionTitle("Reproducción")
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(20.dp)) {
                    DeviceRow(
                        icon = PaintIcons.SkipNext,
                        title = "Saltar intros (SponsorBlock)",
                        subtitle = "Omite intros, pausas y promos en videos musicales",
                        modifier = Modifier.toggleable(
                            value = appSettings.sponsorBlockEnabled,
                            role = Role.Switch,
                            onValueChange = onToggleSponsorBlock,
                        ),
                    ) {
                        Switch(checked = appSettings.sponsorBlockEnabled, onCheckedChange = null)
                    }
                }
            }
            if (appSettings.userSources.isSupported) {
                item(key = "user_sources") {
                    SectionTitle("Fuentes externas", busy = appSettings.userSources.isBusy)
                    UserSourcesSection(
                        state = appSettings.userSources,
                        onToggleEnabled = onToggleUserSourcesEnabled,
                        onAddClick = {
                            onClearUserSourceError()
                            showAddSourceDialog = true
                        },
                        onToggleSource = onToggleUserSource,
                        onRemoveSource = onRemoveUserSource,
                    )
                }
            }
            if (appSettings.appUpdate.isSupported) {
                item(key = "updates") {
                    SectionTitle("Actualizaciones")
                    AppUpdateCard(
                        state = appSettings.appUpdate,
                        onCheck = onCheckForUpdates,
                        onDownloadOrInstall = onDownloadOrInstallUpdate,
                        onOpenPermissionSettings = onOpenInstallPermissionSettings,
                        onOpenReleasePage = onOpenUpdateReleasePage,
                    )
                }
            }
            item(key = "activity") {
                ListeningActivity(catalog, playbackState) {
                    listState.requestScrollToItem(listState.layoutInfo.totalItemsCount - 1)
                }
            }
        }
    }

    if (showAddSourceDialog) {
        AddUserSourceDialog(
            onDismiss = { showAddSourceDialog = false },
            onConfirm = { url ->
                showAddSourceDialog = false
                onAddUserSource(url)
            },
        )
    }
}

@Composable
private fun SectionTitle(title: String, busy: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun AccountRow(auth: AuthUiState, onSignIn: () -> Unit, onSignOut: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val description = when (auth.status) {
        AuthStatusUi.ANONYMOUS -> "Sincroniza tus playlists y favoritos"
        AuthStatusUi.AUTHENTICATING -> "Completa el acceso en Google"
        AuthStatusUi.EXPIRED -> "Tu sesión ha caducado"
        AuthStatusUi.AUTHENTICATED -> auth.accountLabel
            ?.takeIf { it.isNotBlank() && it != "Cuenta de YouTube Music" } ?: "Sesión activa"
    }
    val action: @Composable () -> Unit = {
        when (auth.status) {
            AuthStatusUi.AUTHENTICATING -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            AuthStatusUi.AUTHENTICATED -> TextButton(onClick = onSignOut) { Text("Salir") }
            else -> FilledTonalButton(onClick = onSignIn, contentPadding = PaddingValues(horizontal = 16.dp)) {
                Text(if (auth.status == AuthStatusUi.EXPIRED) "Reconectar" else "Acceder")
            }
        }
    }
    Surface(color = colors.surfaceContainer, shape = RoundedCornerShape(22.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
            val stacked = maxWidth < 282.dp * LocalDensity.current.fontScale
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Canvas(Modifier.size(46.dp)) {
                    val radius = size.width / 2f
                    drawCircle(Brush.linearGradient(listOf(colors.primary, colors.secondary)))
                    for (i in 1..3) {
                        drawCircle(
                            colors.onPrimary.copy(alpha = 0.28f),
                            radius = radius * (0.47f + i * 0.13f),
                            style = Stroke(1.dp.toPx()),
                        )
                    }
                    drawCircle(colors.surfaceContainer, radius * 0.39f)
                    drawCircle(colors.primary, radius * 0.12f)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("YouTube Music", style = MaterialTheme.typography.titleMedium)
                    Text(description, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    if (stacked) action()
                }
                if (!stacked) action()
            }
        }
    }
}

@Composable
private fun DeviceSettings(
    offline: OfflineStorageUiState,
    downloads: DownloadsUiState,
    onToggleOffline: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onSelectDownloadQuality: (DownloadQualityUi) -> Unit,
    onToggleDownloadWifiOnly: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val enabled = offline.isSupported && !offline.isBusy
    var qualityMenuExpanded by remember { mutableStateOf(false) }
    val offlineHint = when {
        !offline.isSupported -> "No disponible en este dispositivo"
        offline.offlineModeEnabled -> "Desactívalo para abrir archivos locales"
        else -> "Reproduce solo tus descargas"
    }
    val audioSubtitle = downloads.availableBytes?.let { free ->
        "Descargas y archivos locales · ${formatByteSize(free)} libres"
    } ?: "Descargas y archivos locales"

    Surface(color = colors.surfaceContainerLow, shape = RoundedCornerShape(20.dp)) {
        Column {
            DeviceRow(
                icon = PaintIcons.Download,
                title = "Modo sin conexión",
                subtitle = offlineHint,
                modifier = Modifier.toggleable(
                    value = offline.offlineModeEnabled,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onToggleOffline,
                ),
            ) {
                Switch(checked = offline.offlineModeEnabled, onCheckedChange = null, enabled = enabled)
            }
            if (downloads.isSupported) {
                DeviceDivider()
                DeviceRow(
                    icon = PaintIcons.Download,
                    title = "Calidad de descarga",
                    subtitle = "Preferida para nuevas descargas",
                ) {
                    Box {
                        TextButton(onClick = { qualityMenuExpanded = true }) {
                            Text(downloads.quality.label)
                        }
                        DropdownMenu(
                            expanded = qualityMenuExpanded,
                            onDismissRequest = { qualityMenuExpanded = false },
                        ) {
                            DownloadQualityUi.entries.forEach { quality ->
                                DropdownMenuItem(
                                    text = { Text(quality.label) },
                                    onClick = {
                                        qualityMenuExpanded = false
                                        onSelectDownloadQuality(quality)
                                    },
                                )
                            }
                        }
                    }
                }
                DeviceDivider()
                DeviceRow(
                    icon = PaintIcons.Infinity,
                    title = "Descargar solo con Wi-Fi",
                    subtitle = "Pausa las descargas al usar datos móviles",
                    modifier = Modifier.toggleable(
                        value = downloads.wifiOnly,
                        role = Role.Switch,
                        onValueChange = onToggleDownloadWifiOnly,
                    ),
                ) {
                    Switch(checked = downloads.wifiOnly, onCheckedChange = null)
                }
            }
            DeviceDivider()
            DeviceRow(
                icon = PaintIcons.MusicNote,
                title = "Audio",
                subtitle = audioSubtitle,
            ) {
                Text(formatByteSize(offline.audioBytes), style = MaterialTheme.typography.labelLarge)
            }
            DeviceDivider()
            DeviceRow(
                icon = PaintIcons.Trash,
                title = "Caché de imágenes",
                subtitle = formatByteSize(offline.imageCacheBytes),
            ) {
                TextButton(
                    onClick = onClearCache,
                    enabled = offline.canClearImageCache,
                    modifier = Modifier.semantics { contentDescription = "Limpiar caché de imágenes" },
                ) {
                    Text("Limpiar")
                }
            }
        }
    }
}

@Composable
private fun DeviceDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 50.dp, end = 14.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
    )
}

@Composable
private fun DeviceRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stacked = maxWidth < 264.dp * LocalDensity.current.fontScale
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = colors.onSurfaceVariant)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                if (stacked) trailing()
            }
            if (!stacked) trailing()
        }
    }
}

@Composable
private fun UserSourcesSection(
    state: UserSourcesUiState,
    onToggleEnabled: (Boolean) -> Unit,
    onAddClick: () -> Unit,
    onToggleSource: (String, Boolean) -> Unit,
    onRemoveSource: (String) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surfaceContainerLow, shape = RoundedCornerShape(20.dp)) {
        Column {
            DeviceRow(
                icon = PaintIcons.Library,
                title = "Usar fuentes propias",
                subtitle = if (state.sources.isEmpty()) {
                    "Opcional · añade un servidor compatible"
                } else {
                    "Se consultan antes que YouTube"
                },
                modifier = Modifier.toggleable(
                    value = state.enabled,
                    enabled = !state.isBusy && state.sources.isNotEmpty(),
                    role = Role.Switch,
                    onValueChange = onToggleEnabled,
                ),
            ) {
                Switch(
                    checked = state.enabled,
                    onCheckedChange = null,
                    enabled = !state.isBusy && state.sources.isNotEmpty(),
                )
            }
            state.sources.forEach { source ->
                DeviceDivider()
                DeviceRow(
                    icon = PaintIcons.MusicNote,
                    title = source.name,
                    subtitle = source.host.ifBlank { source.id },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(
                            checked = source.enabled,
                            onCheckedChange = { onToggleSource(source.id, it) },
                            enabled = !state.isBusy,
                        )
                        IconButton(
                            onClick = { onRemoveSource(source.id) },
                            enabled = !state.isBusy,
                            modifier = Modifier.semantics {
                                contentDescription = "Eliminar fuente ${source.name}"
                            },
                        ) {
                            Icon(
                                PaintIcons.Trash,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
            state.errorMessage?.let { error ->
                DeviceDivider()
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            DeviceDivider()
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                FilledTonalButton(
                    onClick = onAddClick,
                    enabled = !state.isBusy,
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) {
                    Icon(PaintIcons.Plus, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Añadir fuente", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun AddUserSourceDialog(
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Añadir fuente externa") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Introduce la URL base (HTTPS o red local). Se validará /manifest.json y se guardará cifrada.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL de la fuente") },
                    placeholder = { Text("https://ejemplo.com/addon") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            FilledTonalButton(
                onClick = { onConfirm(url.trim()) },
                enabled = url.trim().isNotEmpty(),
            ) {
                Text("Validar y añadir")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
