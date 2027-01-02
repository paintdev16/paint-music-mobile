package com.example.paintmusic.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.paintmusic.core.ui.RemoteArtworkImage

private val SettingsCardShape = RoundedCornerShape(22.dp)

@Composable
fun SettingsScreen(
    catalog: CatalogGateway,
    playbackState: PlaybackUiState,
    authState: AuthUiState,
    appSettings: AppSettingsUiState,
    bottomContentPadding: Dp,
    onSignIn: (() -> Unit)?,
    onSignOut: (() -> Unit)?,
    onSelectChannel: ((String?) -> Unit)? = null,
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
    val colors = MaterialTheme.colorScheme

    Box(modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            state = listState,
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 14.dp,
                bottom = bottomContentPadding + 20.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(key = "settings_header") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Ajustes",
                        style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold),
                        color = colors.onBackground,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    if (onOpenSearch != null) {
                        Surface(
                            shape = CircleShape,
                            color = colors.surfaceContainerHigh,
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.28f)),
                        ) {
                            IconButton(
                                onClick = onOpenSearch,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = PaintIcons.Search,
                                    contentDescription = "Buscar música",
                                    tint = colors.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (authState.isSupported && onSignIn != null && onSignOut != null) {
                item(key = "account") {
                    AccountHeroCard(authState, onSignIn, onSignOut, onSelectChannel)
                }
            }

            item(key = "theme") {
                Column {
                    SectionLabel("Apariencia")
                    ThemePicker(appSettings.themeMode, onSelectThemeMode)
                }
            }

            item(key = "device") {
                Column {
                    SectionLabel("Descargas y almacenamiento", busy = appSettings.offline.isBusy)
                    DeviceSettings(
                        offline = appSettings.offline,
                        downloads = downloadsState,
                        onToggleOffline = onToggleOfflineMode,
                        onClearCache = onClearOfflineCache,
                        onSelectDownloadQuality = onSelectDownloadQuality,
                        onToggleDownloadWifiOnly = onToggleDownloadWifiOnly,
                    )
                }
            }

            item(key = "playback") {
                Column {
                    SectionLabel("Reproducción")
                    SettingsGroupCard {
                        SettingsRow(
                            icon = PaintIcons.SkipNext,
                            iconContainer = colors.secondaryContainer,
                            iconTint = colors.onSecondaryContainer,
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
            }

            if (appSettings.userSources.isSupported) {
                item(key = "user_sources") {
                    Column {
                        SectionLabel("Fuentes externas", busy = appSettings.userSources.isBusy)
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
            }

            if (appSettings.appUpdate.isSupported) {
                item(key = "updates") {
                    Column {
                        SectionLabel("Actualizaciones")
                        AppUpdateCard(
                            state = appSettings.appUpdate,
                            onCheck = onCheckForUpdates,
                            onDownloadOrInstall = onDownloadOrInstallUpdate,
                            onOpenPermissionSettings = onOpenInstallPermissionSettings,
                            onOpenReleasePage = onOpenUpdateReleasePage,
                        )
                    }
                }
            }

            item(key = "activity") {
                Column {
                    SectionLabel("Actividad")
                    ListeningActivity(catalog, playbackState) {
                        val last = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                        listState.requestScrollToItem(last)
                    }
                }
            }

            if (appSettings.appUpdate.currentVersion.isNotBlank()) {
                item(key = "version_footer") {
                    val v = appSettings.appUpdate.currentVersion.trim().let {
                        if (it.startsWith("v", ignoreCase = true)) it else "v$it"
                    }
                    Text(
                        text = "PaintMusic $v",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp),
                    )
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
private fun SectionLabel(title: String, busy: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            ),
            color = colors.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.8.dp,
                color = colors.primary,
            )
        }
    }
}

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = SettingsCardShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            content()
        }
    }
}

@Composable
private fun SettingsIconBadge(
    icon: ImageVector,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
private fun AccountHeroCard(
    auth: AuthUiState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSelectChannel: ((String?) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val isAuthenticated = auth.status == AuthStatusUi.AUTHENTICATED
    val displayTitle = if (isAuthenticated) {
        auth.accountLabel?.takeIf { it.isNotBlank() && it != "Cuenta de YouTube Music" } ?: "YouTube Music"
    } else {
        "YouTube Music"
    }
    val description = when (auth.status) {
        AuthStatusUi.ANONYMOUS -> "Sincroniza tus playlists, favoritos e historial"
        AuthStatusUi.AUTHENTICATING -> "Completa el acceso en Google"
        AuthStatusUi.EXPIRED -> "Tu sesión caducó · reconecta tu cuenta"
        AuthStatusUi.AUTHENTICATED -> listOfNotNull(
            auth.accountHandle?.takeIf { it.isNotBlank() },
            auth.accountEmail?.takeIf { it.isNotBlank() },
        ).joinToString(" · ").ifBlank { "Cuenta conectada" }
    }
    val statusBadge: Pair<String, Pair<Color, Color>>? = when (auth.status) {
        AuthStatusUi.AUTHENTICATED -> "Activa" to (colors.primaryContainer to colors.onPrimaryContainer)
        AuthStatusUi.EXPIRED -> "Caducada" to (colors.errorContainer to colors.onErrorContainer)
        else -> null
    }
    val action: @Composable () -> Unit = {
        when (auth.status) {
            AuthStatusUi.AUTHENTICATING -> CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                strokeWidth = 2.dp,
            )
            AuthStatusUi.AUTHENTICATED -> OutlinedButton(
                onClick = onSignOut,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
            ) {
                Text("Salir", style = MaterialTheme.typography.labelLarge)
            }
            else -> FilledTonalButton(
                onClick = onSignIn,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Text(if (auth.status == AuthStatusUi.EXPIRED) "Reconectar" else "Acceder")
            }
        }
    }

    val heroBrush = if (isAuthenticated) {
        Brush.linearGradient(
            listOf(
                colors.primaryContainer.copy(alpha = 0.34f),
                colors.surfaceContainer,
            ),
        )
    } else {
        Brush.linearGradient(listOf(colors.surfaceContainer, colors.surfaceContainer))
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = BorderStroke(
            1.dp,
            if (isAuthenticated) colors.primary.copy(alpha = 0.24f)
            else colors.outlineVariant.copy(alpha = 0.3f),
        ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroBrush)
                .padding(16.dp),
        ) {
            val stacked = maxWidth < 292.dp * LocalDensity.current.fontScale
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (isAuthenticated && !auth.avatarUrl.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .border(2.dp, colors.primary.copy(alpha = 0.55f), CircleShape)
                                .padding(2.dp)
                                .clip(CircleShape)
                                .background(colors.primaryContainer),
                        ) {
                            RemoteArtworkImage(
                                url = auth.avatarUrl,
                                contentDescription = null,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    } else {
                        Canvas(Modifier.size(52.dp)) {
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
                    }

                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = displayTitle,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            statusBadge?.let { (label, pair) ->
                                Surface(shape = CircleShape, color = pair.first) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = pair.second,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (stacked) {
                            Spacer(Modifier.height(4.dp))
                            action()
                        }
                    }
                    if (!stacked) action()
                }

                if (isAuthenticated && auth.channels.size > 1 && onSelectChannel != null) {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.28f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        auth.channels.forEach { channel ->
                            FilterChip(
                                selected = channel.pageId == auth.currentPageId,
                                onClick = { onSelectChannel(channel.pageId) },
                                leadingIcon = if (!channel.photoUrl.isNullOrBlank()) {
                                    {
                                        Box(
                                            modifier = Modifier
                                                .size(20.dp)
                                                .clip(CircleShape)
                                                .background(colors.surfaceContainerHigh),
                                        ) {
                                            RemoteArtworkImage(
                                                url = channel.photoUrl,
                                                contentDescription = null,
                                                modifier = Modifier.matchParentSize(),
                                            )
                                        }
                                    }
                                } else null,
                                label = {
                                    Text(
                                        text = channel.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.primaryContainer,
                                    selectedLabelColor = colors.onPrimaryContainer,
                                ),
                            )
                        }
                    }
                }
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
    val totalUsed = (offline.audioBytes + offline.imageCacheBytes).coerceAtLeast(0L)
    val availableBytes = downloads.availableBytes

    SettingsGroupCard {
        SettingsRow(
            icon = PaintIcons.Offline,
            iconContainer = if (offline.offlineModeEnabled) colors.primaryContainer else colors.surfaceContainerHigh,
            iconTint = if (offline.offlineModeEnabled) colors.onPrimaryContainer else colors.onSurfaceVariant,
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
            SettingsDivider()
            SettingsRow(
                icon = PaintIcons.Equalizer,
                title = "Calidad de descarga",
                subtitle = "Preferida para nuevas descargas",
            ) {
                Box {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = colors.surfaceContainerHigh,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable(role = Role.DropdownList) { qualityMenuExpanded = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = downloads.quality.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurface,
                                maxLines = 1,
                            )
                            Icon(
                                imageVector = PaintIcons.ChevronDown,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = qualityMenuExpanded,
                        onDismissRequest = { qualityMenuExpanded = false },
                    ) {
                        DownloadQualityUi.entries.forEach { quality ->
                            DropdownMenuItem(
                                text = { Text(quality.label) },
                                trailingIcon = if (quality == downloads.quality) {
                                    {
                                        Icon(
                                            PaintIcons.Check,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                } else null,
                                onClick = {
                                    qualityMenuExpanded = false
                                    onSelectDownloadQuality(quality)
                                },
                            )
                        }
                    }
                }
            }
            SettingsDivider()
            SettingsRow(
                icon = PaintIcons.Wifi,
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
        SettingsDivider()
        StorageSummaryBar(
            audioBytes = offline.audioBytes,
            imageCacheBytes = offline.imageCacheBytes,
            totalUsedBytes = totalUsed,
            availableBytes = availableBytes,
        )
        SettingsRow(
            icon = PaintIcons.MusicNote,
            iconContainer = colors.primaryContainer.copy(alpha = 0.65f),
            iconTint = colors.onPrimaryContainer,
            title = "Audio guardado",
            subtitle = "Descargas y archivos locales",
        ) {
            Text(
                text = formatByteSize(offline.audioBytes),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
            )
        }
        SettingsDivider()
        SettingsRow(
            icon = PaintIcons.Trash,
            iconContainer = colors.tertiaryContainer.copy(alpha = 0.65f),
            iconTint = colors.onTertiaryContainer,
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

@Composable
private fun StorageSummaryBar(
    audioBytes: Long,
    imageCacheBytes: Long,
    totalUsedBytes: Long,
    availableBytes: Long?,
) {
    val colors = MaterialTheme.colorScheme
    val capacity = (totalUsedBytes + (availableBytes ?: 0L)).coerceAtLeast(totalUsedBytes).coerceAtLeast(1L)
    val audioFraction = (audioBytes.toFloat() / capacity.toFloat()).coerceIn(0f, 1f)
    val cacheFraction = (imageCacheBytes.toFloat() / capacity.toFloat()).coerceIn(0f, 1f - audioFraction)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Usado: ${formatByteSize(totalUsedBytes)}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
            )
            if (availableBytes != null) {
                Text(
                    text = "${formatByteSize(availableBytes)} libres",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainerHighest),
        ) {
            if (audioFraction > 0f) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .weight(audioFraction.coerceAtLeast(0.02f))
                        .background(colors.primary),
                )
            }
            if (cacheFraction > 0f) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .weight(cacheFraction.coerceAtLeast(0.02f))
                        .background(colors.tertiary),
                )
            }
            val remainder = (1f - audioFraction - cacheFraction).coerceAtLeast(0f)
            if (remainder > 0f) {
                Spacer(Modifier.weight(remainder.coerceAtLeast(0.01f)))
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 66.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f),
    )
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    iconContainer: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stacked = maxWidth < 268.dp * LocalDensity.current.fontScale
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SettingsIconBadge(
                icon = icon,
                containerColor = iconContainer,
                tint = iconTint,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = colors.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
                if (stacked) {
                    Spacer(Modifier.height(4.dp))
                    trailing()
                }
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
    SettingsGroupCard {
        SettingsRow(
            icon = PaintIcons.Library,
            iconContainer = if (state.enabled) colors.primaryContainer else colors.surfaceContainerHigh,
            iconTint = if (state.enabled) colors.onPrimaryContainer else colors.onSurfaceVariant,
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
            SettingsDivider()
            SettingsRow(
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
            SettingsDivider()
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = colors.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        SettingsDivider()
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            FilledTonalButton(
                onClick = onAddClick,
                enabled = !state.isBusy,
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                Icon(PaintIcons.Plus, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Añadir fuente")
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
