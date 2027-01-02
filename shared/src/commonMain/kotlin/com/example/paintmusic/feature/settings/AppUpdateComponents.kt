package com.example.paintmusic.feature.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.paintmusic.core.model.AppUpdateStatusUi
import com.example.paintmusic.core.model.AppUpdateUiState
import com.example.paintmusic.core.model.formatByteSize
import com.example.paintmusic.core.ui.PaintIcons

private fun displayVersion(raw: String?): String {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return ""
    return if (clean.startsWith("v", ignoreCase = true)) clean else "v$clean"
}

private fun cleanReleaseNotes(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    return raw
        .lineSequence()
        .map { line ->
            line.trim()
                .removePrefix("### ")
                .removePrefix("## ")
                .removePrefix("# ")
                .replace("**", "")
                .replace("`", "")
                .let { if (it.startsWith("* ")) "• ${it.drop(2)}" else it }
                .let { if (it.startsWith("- ")) "• ${it.drop(2)}" else it }
        }
        .filter { it.isNotBlank() && !it.startsWith("Full Changelog:") }
        .joinToString("\n")
        .take(1200)
}

@Composable
fun AppUpdateCard(
    state: AppUpdateUiState,
    onCheck: () -> Unit,
    onDownloadOrInstall: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onOpenReleasePage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var notesExpanded by remember(state.latestVersion) { mutableStateOf(false) }
    val notes = remember(state.releaseNotes) { cleanReleaseNotes(state.releaseNotes) }
    val animatedProgress by animateFloatAsState(
        targetValue = state.downloadProgress ?: 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "update_progress",
    )

    val containerColor = if (state.hasUpdate) {
        colors.primaryContainer.copy(alpha = 0.42f)
    } else {
        colors.surfaceContainerLow
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = containerColor,
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (state.hasUpdate) {
                                Brush.linearGradient(listOf(colors.primary, colors.secondary))
                            } else {
                                Brush.linearGradient(
                                    listOf(colors.surfaceContainerHighest, colors.surfaceContainerHigh),
                                )
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val icon = when (state.status) {
                        AppUpdateStatusUi.UP_TO_DATE -> PaintIcons.Check
                        AppUpdateStatusUi.CHECKING -> PaintIcons.Refresh
                        else -> PaintIcons.Download
                    }
                    if (state.status == AppUpdateStatusUi.CHECKING) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.2.dp,
                            color = colors.primary,
                        )
                    } else {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (state.hasUpdate) colors.onPrimary else colors.onSurfaceVariant,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = when (state.status) {
                                AppUpdateStatusUi.AVAILABLE -> "Nueva versión ${displayVersion(state.latestVersion)}"
                                AppUpdateStatusUi.DOWNLOADING -> "Descargando ${displayVersion(state.latestVersion)}"
                                AppUpdateStatusUi.READY_TO_INSTALL -> "Lista para instalar"
                                AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION -> "Permiso necesario"
                                AppUpdateStatusUi.CHECKING -> "Buscando actualizaciones…"
                                AppUpdateStatusUi.UP_TO_DATE -> "PaintMusic está al día"
                                AppUpdateStatusUi.ERROR -> "Error al actualizar"
                                AppUpdateStatusUi.IDLE -> "Actualizaciones"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val subtitle = when (state.status) {
                        AppUpdateStatusUi.AVAILABLE -> buildString {
                            append("Instalada: ${displayVersion(state.currentVersion)}")
                            if (state.assetSizeBytes > 0L) append(" · ${formatByteSize(state.assetSizeBytes)}")
                        }
                        AppUpdateStatusUi.DOWNLOADING -> {
                            val pct = ((state.downloadProgress ?: 0f) * 100f).toInt()
                            if (state.assetSizeBytes > 0L) {
                                "${formatByteSize(state.downloadedBytes)} / ${formatByteSize(state.assetSizeBytes)} · $pct%"
                            } else {
                                "Descargando paquete APK…"
                            }
                        }
                        AppUpdateStatusUi.READY_TO_INSTALL ->
                            "${displayVersion(state.latestVersion)} descargada y verificada"
                        AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION ->
                            "Activa \"Instalar apps desconocidas\" para PaintMusic"
                        AppUpdateStatusUi.UP_TO_DATE ->
                            "Versión instalada: ${displayVersion(state.currentVersion)}"
                        AppUpdateStatusUi.ERROR ->
                            state.errorMessage ?: "Intenta nuevamente en unos segundos."
                        AppUpdateStatusUi.CHECKING ->
                            "Buscando la versión más reciente…"
                        AppUpdateStatusUi.IDLE ->
                            "Versión instalada: ${displayVersion(state.currentVersion)}"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.status == AppUpdateStatusUi.ERROR) colors.error else colors.onSurfaceVariant,
                    )
                }

                if (state.status in setOf(
                        AppUpdateStatusUi.IDLE,
                        AppUpdateStatusUi.UP_TO_DATE,
                        AppUpdateStatusUi.ERROR,
                    )
                ) {
                    FilledTonalButton(
                        onClick = onCheck,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(if (state.status == AppUpdateStatusUi.ERROR) "Reintentar" else "Buscar")
                    }
                }
            }

            AnimatedContent(
                targetState = state.status,
                transitionSpec = {
                    (fadeIn(tween(220)) togetherWith fadeOut(tween(140)))
                },
                label = "update_body",
            ) { status ->
                when (status) {
                    AppUpdateStatusUi.DOWNLOADING -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.downloadProgress != null) {
                                LinearProgressIndicator(
                                    progress = { animatedProgress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape),
                                )
                            }
                        }
                    }

                    AppUpdateStatusUi.AVAILABLE,
                    AppUpdateStatusUi.READY_TO_INSTALL,
                    AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION,
                    -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (notes.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { notesExpanded = !notesExpanded }
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = if (notesExpanded) "Ocultar novedades" else "Ver novedades",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.primary,
                                    )
                                    Icon(
                                        imageVector = if (notesExpanded) PaintIcons.ArrowUp else PaintIcons.ChevronDown,
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                AnimatedVisibility(
                                    visible = notesExpanded,
                                    enter = fadeIn(tween(180)) + expandVertically(),
                                    exit = fadeOut(tween(140)) + shrinkVertically(),
                                ) {
                                    Surface(
                                        color = colors.surface.copy(alpha = 0.72f),
                                        shape = RoundedCornerShape(14.dp),
                                    ) {
                                        Text(
                                            text = notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        )
                                    }
                                }
                            }

                            Button(
                                onClick = {
                                    if (status == AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION) {
                                        onOpenPermissionSettings()
                                    } else {
                                        onDownloadOrInstall()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = if (status == AppUpdateStatusUi.READY_TO_INSTALL) {
                                        PaintIcons.Check
                                    } else {
                                        PaintIcons.Download
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = when (status) {
                                        AppUpdateStatusUi.READY_TO_INSTALL -> "Instalar ahora"
                                        AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION -> "Permitir instalación"
                                        else -> "Descargar actualización"
                                    },
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }
    }
}

@Composable
fun UpdateAvailableBanner(
    state: AppUpdateUiState,
    onOpenDetails: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onOpenDetails),
        color = colors.primaryContainer,
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(colors.primary, colors.secondary))),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (state.status == AppUpdateStatusUi.READY_TO_INSTALL) {
                        PaintIcons.Check
                    } else {
                        PaintIcons.Download
                    },
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when (state.status) {
                        AppUpdateStatusUi.DOWNLOADING -> "Descargando ${displayVersion(state.latestVersion)}…"
                        AppUpdateStatusUi.READY_TO_INSTALL -> "Actualización lista para instalar"
                        else -> "PaintMusic ${displayVersion(state.latestVersion)} disponible"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = when (state.status) {
                        AppUpdateStatusUi.DOWNLOADING -> {
                            val pct = ((state.downloadProgress ?: 0f) * 100f).toInt()
                            if (state.assetSizeBytes > 0L) "$pct% completado" else "Toca para ver progreso"
                        }
                        AppUpdateStatusUi.READY_TO_INSTALL -> "Toca para instalar"
                        else -> "Toca para ver novedades y descargar"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = PaintIcons.Close,
                    contentDescription = "Ocultar aviso de actualización",
                    tint = colors.onPrimaryContainer.copy(alpha = 0.78f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun AppUpdateDialog(
    state: AppUpdateUiState,
    onDismiss: () -> Unit,
    onDownloadOrInstall: () -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onOpenReleasePage: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val notes = remember(state.releaseNotes) { cleanReleaseNotes(state.releaseNotes) }
    val animatedProgress by animateFloatAsState(
        targetValue = state.downloadProgress ?: 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "dialog_update_progress",
    )

    val titleText = when (state.status) {
        AppUpdateStatusUi.READY_TO_INSTALL -> "Lista para instalar"
        AppUpdateStatusUi.DOWNLOADING -> "Descargando"
        AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION -> "Permiso necesario"
        AppUpdateStatusUi.ERROR -> "No se pudo actualizar"
        else -> "Nueva versión ${displayVersion(state.latestVersion)}"
    }

    val versionBadgeText = buildString {
        append(displayVersion(state.currentVersion))
        append("  →  ")
        append(displayVersion(state.latestVersion))
        if (state.assetSizeBytes > 0L) {
            append("  ·  ")
            append(formatByteSize(state.assetSizeBytes))
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            shape = RoundedCornerShape(28.dp),
            color = colors.surfaceContainerHigh,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.28f)),
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(listOf(colors.primary, colors.secondary))),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (state.status == AppUpdateStatusUi.READY_TO_INSTALL) {
                            PaintIcons.Check
                        } else {
                            PaintIcons.Download
                        },
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(26.dp),
                    )
                }

                Spacer(Modifier.height(16.dp))

                Text(
                    text = titleText,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(10.dp))

                Surface(
                    color = colors.surfaceContainerHighest.copy(alpha = 0.85f),
                    shape = CircleShape,
                ) {
                    Text(
                        text = versionBadgeText,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                when (state.status) {
                    AppUpdateStatusUi.DOWNLOADING -> {
                        Spacer(Modifier.height(20.dp))
                        if (state.downloadProgress != null) {
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "${formatByteSize(state.downloadedBytes)} / ${formatByteSize(state.assetSizeBytes)} · ${((state.downloadProgress ?: 0f) * 100f).toInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Preparando descarga…",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION -> {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "Habilita la instalación de apps desconocidas para PaintMusic y vuelve aquí.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }

                    AppUpdateStatusUi.ERROR -> {
                        if (!state.errorMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = state.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.error,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    else -> Unit
                }

                if (notes.isNotEmpty() && state.status != AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION) {
                    Spacer(Modifier.height(16.dp))
                    Surface(
                        color = colors.surfaceContainerLow,
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Text(
                            text = notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }

                Spacer(Modifier.height(22.dp))

                if (state.status != AppUpdateStatusUi.DOWNLOADING) {
                    Button(
                        onClick = {
                            if (state.status == AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION) {
                                onOpenPermissionSettings()
                            } else {
                                onDownloadOrInstall()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = CircleShape,
                    ) {
                        Text(
                            text = when (state.status) {
                                AppUpdateStatusUi.READY_TO_INSTALL -> "Instalar ahora"
                                AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION -> "Permitir instalación"
                                AppUpdateStatusUi.ERROR -> "Reintentar"
                                else -> "Descargar"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                ) {
                    Text(
                        text = if (state.status == AppUpdateStatusUi.DOWNLOADING) "Ocultar" else "Más tarde",
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
