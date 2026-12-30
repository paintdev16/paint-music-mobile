package com.example.paintmusic.bridge

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.example.paintmusic.core.model.AppUpdateStatusUi
import com.example.paintmusic.core.model.AppUpdateUiState
import com.example.paintmusic.core.model.compareReleaseVersions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Consulta la última versión pública publicada en GitHub Releases para
 * `paintdev16/paint-music-mobile`, descarga el APK verificado en `cacheDir/updates`
 * y abre el instalador del sistema usando [FileProvider].
 */
internal class AndroidAppUpdateManager(
    context: Context,
    private val scope: CoroutineScope,
    private val onMessage: (String) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val updatesDir = File(appContext.cacheDir, "updates")
    private val currentVersion: String = readCurrentVersion(appContext)
    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var downloadedApkFile: File? = null

    private val _state = MutableStateFlow(
        AppUpdateUiState(
            isSupported = true,
            currentVersion = currentVersion,
            status = AppUpdateStatusUi.IDLE,
        ),
    )
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    fun checkForUpdates(manual: Boolean = true) {
        if (checkJob?.isActive == true || downloadJob?.isActive == true) return
        val previous = _state.value
        if (manual || previous.status == AppUpdateStatusUi.IDLE) {
            _state.update {
                it.copy(
                    status = AppUpdateStatusUi.CHECKING,
                    errorMessage = null,
                )
            }
        }
        checkJob = scope.launch {
            try {
                val release = withContext(Dispatchers.IO) { fetchLatestRelease() }
                if (release == null) {
                    _state.update {
                        it.copy(
                            status = AppUpdateStatusUi.UP_TO_DATE,
                            errorMessage = null,
                        )
                    }
                    if (manual) onMessage("Ya tienes la última versión disponible.")
                    return@launch
                }

                val isNewer = compareReleaseVersions(currentVersion, release.tagName) < 0
                if (!isNewer) {
                    downloadedApkFile = null
                    _state.update {
                        it.copy(
                            latestVersion = release.tagName,
                            releaseTitle = release.title,
                            releaseNotes = release.notes,
                            releaseUrl = release.htmlUrl,
                            downloadUrl = null,
                            assetName = null,
                            assetSizeBytes = 0L,
                            downloadedBytes = 0L,
                            status = AppUpdateStatusUi.UP_TO_DATE,
                            errorMessage = null,
                        )
                    }
                    if (manual) onMessage("PaintMusic está actualizado ($currentVersion).")
                    return@launch
                }

                val existingApk = release.assetName?.let { File(updatesDir, sanitizeFileName(it)) }
                val alreadyDownloaded = existingApk != null &&
                    existingApk.isFile &&
                    isValidApkFile(existingApk) &&
                    (release.assetSizeBytes <= 0L || existingApk.length() == release.assetSizeBytes)

                downloadedApkFile = if (alreadyDownloaded) existingApk else null
                val nextStatus = if (alreadyDownloaded) {
                    if (canInstallPackages()) {
                        AppUpdateStatusUi.READY_TO_INSTALL
                    } else {
                        AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION
                    }
                } else {
                    AppUpdateStatusUi.AVAILABLE
                }

                _state.update { prev ->
                    prev.copy(
                        latestVersion = release.tagName,
                        releaseTitle = release.title,
                        releaseNotes = release.notes,
                        releaseUrl = release.htmlUrl,
                        downloadUrl = release.downloadUrl,
                        assetName = release.assetName,
                        assetSizeBytes = release.assetSizeBytes,
                        downloadedBytes = if (alreadyDownloaded) existingApk!!.length() else 0L,
                        status = nextStatus,
                        errorMessage = null,
                        bannerDismissedForVersion = if (manual) null else prev.bannerDismissedForVersion,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Error consultando actualizaciones en GitHub", error)
                if (manual) {
                    _state.update {
                        it.copy(
                            status = AppUpdateStatusUi.ERROR,
                            errorMessage = "No se pudo comprobar si hay actualizaciones. Verifica tu conexión.",
                        )
                    }
                } else {
                    _state.update { prev ->
                        if (prev.status == AppUpdateStatusUi.CHECKING) {
                            prev.copy(status = AppUpdateStatusUi.IDLE, errorMessage = null)
                        } else {
                            prev
                        }
                    }
                }
            }
        }
    }

    fun downloadAndInstall() {
        val current = _state.value
        val readyFile = downloadedApkFile
        if (readyFile != null && readyFile.isFile && isValidApkFile(readyFile) &&
            (current.status == AppUpdateStatusUi.READY_TO_INSTALL ||
                current.status == AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION)
        ) {
            launchInstallerOrPermission(readyFile)
            return
        }

        val downloadUrl = current.downloadUrl
        val assetName = current.assetName
        if (downloadUrl.isNullOrBlank() || assetName.isNullOrBlank()) {
            openReleasePage()
            return
        }
        if (!isTrustedGithubUrl(downloadUrl, allowAssetsHost = true)) {
            _state.update {
                it.copy(
                    status = AppUpdateStatusUi.ERROR,
                    errorMessage = "El enlace de descarga no pertenece a GitHub.",
                )
            }
            return
        }
        if (downloadJob?.isActive == true) return

        _state.update {
            it.copy(
                status = AppUpdateStatusUi.DOWNLOADING,
                downloadedBytes = 0L,
                errorMessage = null,
            )
        }

        downloadJob = scope.launch {
            try {
                val apkFile = withContext(Dispatchers.IO) {
                    downloadApk(downloadUrl, assetName, current.assetSizeBytes)
                }
                downloadedApkFile = apkFile
                _state.update {
                    it.copy(
                        downloadedBytes = apkFile.length(),
                        assetSizeBytes = if (it.assetSizeBytes > 0L) it.assetSizeBytes else apkFile.length(),
                        errorMessage = null,
                    )
                }
                launchInstallerOrPermission(apkFile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w(TAG, "Error descargando actualización APK", error)
                _state.update {
                    it.copy(
                        status = AppUpdateStatusUi.ERROR,
                        errorMessage = error.message
                            ?.takeIf { msg -> msg.isNotBlank() && msg.length < 120 }
                            ?: "No se pudo descargar la actualización.",
                    )
                }
            }
        }
    }

    fun onAppResumed() {
        val current = _state.value
        if (current.status == AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION && canInstallPackages()) {
            _state.update { it.copy(status = AppUpdateStatusUi.READY_TO_INSTALL, errorMessage = null) }
        }
    }

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
            .onFailure { onMessage("Abre Ajustes y permite instalar apps desconocidas para PaintMusic.") }
    }

    fun openReleasePage() {
        val url = _state.value.releaseUrl
            ?.takeIf { isTrustedGithubUrl(it, allowAssetsHost = false) }
            ?: RELEASES_WEB_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { appContext.startActivity(intent) }
            .onFailure { onMessage("No se pudo abrir la página del release.") }
    }

    fun dismissBanner() {
        val version = _state.value.latestVersion ?: return
        _state.update { it.copy(bannerDismissedForVersion = version) }
    }

    private fun launchInstallerOrPermission(apkFile: File) {
        if (!canInstallPackages()) {
            _state.update {
                it.copy(
                    status = AppUpdateStatusUi.NEEDS_INSTALL_PERMISSION,
                    errorMessage = null,
                )
            }
            return
        }
        _state.update { it.copy(status = AppUpdateStatusUi.READY_TO_INSTALL, errorMessage = null) }
        try {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        } catch (error: Exception) {
            Log.w(TAG, "No se pudo abrir el instalador de paquetes", error)
            _state.update {
                it.copy(
                    status = AppUpdateStatusUi.ERROR,
                    errorMessage = "Android no pudo abrir el instalador. Prueba descargando desde GitHub.",
                )
            }
        }
    }

    private fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || appContext.packageManager.canRequestPackageInstalls()

    private fun fetchLatestRelease(): ReleasePayload? {
        val conn = openTrustedConnection(LATEST_RELEASE_API_URL, accept = "application/vnd.github+json", allowAssetsHost = false)
        return try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (code !in 200..299) {
                throw IOException("GitHub respondió HTTP $code")
            }
            val body = readLimitedUtf8(conn, MAX_API_BYTES)
            val json = JSONObject(body)
            if (json.optBoolean("draft", false)) return null
            val tagName = json.optString("tag_name").trim()
            if (tagName.isEmpty()) return null
            val htmlUrl = json.optString("html_url").trim()
                .takeIf { isTrustedGithubUrl(it, allowAssetsHost = false) }
                ?: RELEASES_WEB_URL
            val title = json.optString("name").trim().ifEmpty { "PaintMusic $tagName" }
            val notes = json.optString("body").trim().takeIf { it.isNotEmpty() }
            val asset = pickBestApkAsset(json.optJSONArray("assets"))
            ReleasePayload(
                tagName = tagName,
                title = title,
                notes = notes,
                htmlUrl = htmlUrl,
                downloadUrl = asset?.downloadUrl,
                assetName = asset?.name,
                assetSizeBytes = asset?.sizeBytes ?: 0L,
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun pickBestApkAsset(assets: JSONArray?): ApkAsset? {
        if (assets == null || assets.length() == 0) return null
        val candidates = mutableListOf<ApkAsset>()
        for (index in 0 until assets.length()) {
            val item = assets.optJSONObject(index) ?: continue
            val name = item.optString("name").trim()
            val url = item.optString("browser_download_url").trim()
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            if (!isTrustedGithubUrl(url, allowAssetsHost = true)) continue
            candidates += ApkAsset(
                name = name,
                downloadUrl = url,
                sizeBytes = item.optLong("size", 0L).coerceAtLeast(0L),
            )
        }
        return candidates.firstOrNull { !it.name.contains("unsigned", ignoreCase = true) }
            ?: candidates.firstOrNull()
    }

    private fun downloadApk(url: String, rawAssetName: String, expectedBytes: Long): File {
        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            throw IOException("No se pudo crear la carpeta temporal de descargas.")
        }
        val safeName = sanitizeFileName(rawAssetName)
        val targetFile = File(updatesDir, safeName)
        val partFile = File(updatesDir, "$safeName.part")

        updatesDir.listFiles()?.forEach { file ->
            if (file.name != safeName && file.isFile) {
                runCatching { file.delete() }
            }
        }
        if (partFile.exists()) partFile.delete()

        val conn = openTrustedConnection(url, accept = "application/octet-stream", allowAssetsHost = true)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("La descarga falló (HTTP $code).")
            }
            val contentLength = conn.contentLengthLong.takeIf { it > 0L } ?: expectedBytes
            if (contentLength > MAX_APK_BYTES) {
                throw IOException("El archivo de actualización supera el límite permitido.")
            }

            var totalRead = 0L
            var lastEmitElapsed = 0L
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        totalRead += read
                        if (totalRead > MAX_APK_BYTES) {
                            throw IOException("La descarga superó el tamaño máximo permitido.")
                        }
                        output.write(buffer, 0, read)
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastEmitElapsed >= PROGRESS_INTERVAL_MS) {
                            lastEmitElapsed = now
                            val snapshotBytes = totalRead
                            _state.update {
                                if (it.status == AppUpdateStatusUi.DOWNLOADING) {
                                    it.copy(
                                        downloadedBytes = snapshotBytes,
                                        assetSizeBytes = if (contentLength > 0L) contentLength else it.assetSizeBytes,
                                    )
                                } else {
                                    it
                                }
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (totalRead <= 0L || (expectedBytes > 0L && totalRead != expectedBytes)) {
                throw IOException("La descarga quedó incompleta. Intenta de nuevo.")
            }
            if (!isValidApkFile(partFile)) {
                throw IOException("El archivo descargado no es un APK válido.")
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            return targetFile
        } catch (error: Exception) {
            runCatching { partFile.delete() }
            throw error
        } finally {
            conn.disconnect()
        }
    }

    private fun openTrustedConnection(
        initialUrl: String,
        accept: String,
        allowAssetsHost: Boolean,
    ): HttpURLConnection {
        var nextUrl = initialUrl
        repeat(MAX_REDIRECTS) {
            if (!isTrustedGithubUrl(nextUrl, allowAssetsHost = allowAssetsHost)) {
                throw IOException("Redirección no permitida fuera de GitHub.")
            }
            val conn = (URL(nextUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "PaintMusic-Android/$currentVersion")
            }
            val code = conn.responseCode
            if (code in 301..303 || code == 307 || code == 308) {
                val location = conn.getHeaderField("Location")?.trim()
                conn.disconnect()
                if (location.isNullOrEmpty()) {
                    throw IOException("Redirección inválida al consultar GitHub.")
                }
                nextUrl = URL(URL(nextUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IOException("Demasiadas redirecciones al consultar GitHub.")
    }

    private fun readLimitedUtf8(conn: HttpURLConnection, limitBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        conn.inputStream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                if (output.size() + read > limitBytes) {
                    throw IOException("Respuesta demasiado grande.")
                }
                output.write(buffer, 0, read)
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private data class ApkAsset(
        val name: String,
        val downloadUrl: String,
        val sizeBytes: Long,
    )

    private data class ReleasePayload(
        val tagName: String,
        val title: String,
        val notes: String?,
        val htmlUrl: String,
        val downloadUrl: String?,
        val assetName: String?,
        val assetSizeBytes: Long,
    )

    companion object {
        private const val TAG = "PaintMusicUpdater"
        private const val LATEST_RELEASE_API_URL =
            "https://api.github.com/repos/paintdev16/paint-music-mobile/releases/latest"
        private const val RELEASES_WEB_URL =
            "https://github.com/paintdev16/paint-music-mobile/releases/latest"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 25_000
        private const val MAX_REDIRECTS = 5
        private const val MAX_API_BYTES = 1024 * 1024
        private const val MAX_APK_BYTES = 200L * 1024L * 1024L
        private const val PROGRESS_INTERVAL_MS = 100L

        private fun readCurrentVersion(context: Context): String {
            return runCatching {
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.packageManager.getPackageInfo(
                        context.packageName,
                        PackageManager.PackageInfoFlags.of(0),
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0)
                }
                info.versionName?.trim()?.takeIf { it.isNotEmpty() } ?: "0.0.0"
            }.getOrDefault("0.0.0")
        }

        private fun sanitizeFileName(raw: String): String {
            val base = raw.substringAfterLast('/').substringAfterLast('\\')
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .replace("..", "_")
            return if (base.endsWith(".apk", ignoreCase = true)) base else "$base.apk"
        }

        private fun isValidApkFile(file: File): Boolean {
            if (!file.isFile || file.length() < 4L) return false
            return runCatching {
                FileInputStream(file).use { input ->
                    val header = ByteArray(4)
                    input.read(header) == 4 &&
                        header[0] == 0x50.toByte() &&
                        header[1] == 0x4B.toByte() &&
                        header[2] == 0x03.toByte() &&
                        header[3] == 0x04.toByte()
                }
            }.getOrDefault(false)
        }

        private fun isTrustedGithubUrl(rawUrl: String, allowAssetsHost: Boolean): Boolean {
            val parsed = runCatching { URI(rawUrl) }.getOrNull() ?: return false
            if (!parsed.scheme.equals("https", ignoreCase = true)) return false
            if (parsed.userInfo != null) return false
            val host = parsed.host?.lowercase() ?: return false
            if (host == "github.com" || host == "api.github.com") return true
            return allowAssetsHost && host.endsWith(".githubusercontent.com")
        }
    }
}
