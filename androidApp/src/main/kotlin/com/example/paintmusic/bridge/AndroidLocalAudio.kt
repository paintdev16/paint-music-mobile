package com.example.paintmusic.bridge

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.paintmusic.core.model.TrackUi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID

internal class AndroidLocalAudio(private val context: Context) {
    private val directory = File(context.noBackupFilesDir, "local-audio")

    fun pathFor(track: TrackUi): String? {
        if (!LOCAL_ID.matches(track.id)) return null
        return File(directory, track.id).takeIf { it.isFile }?.absolutePath
    }

    suspend fun import(uri: Uri): TrackUi = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = if (uri.scheme == "content") {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } else {
            null
        }
        val filename = displayName ?: uri.lastPathSegment.orEmpty()
        val extension = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
            .takeIf { it in SUPPORTED_EXTENSIONS }
            ?: EXTENSION_BY_MIME[resolver.getType(uri)]
            ?: throw IOException("Selecciona un archivo WAV, MP3, M4A o AAC.")
        val id = "local-${UUID.randomUUID()}.$extension"
        val destination = File(directory, id)

        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("No se pudo crear el directorio de audio.")
        }
        val temporary = File.createTempFile("import-", ".part", directory)
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el archivo.")
            input.use { stream ->
                temporary.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        ensureActive()
                        val count = stream.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_BYTES) throw IOException("El archivo supera los 64 MiB.")
                        output.write(buffer, 0, count)
                    }
                    if (total == 0L) throw IOException("El archivo está vacío.")
                }
            }
            ensureActive()
            if (!temporary.renameTo(destination)) throw IOException("No se pudo guardar el archivo.")
        } finally {
            temporary.delete()
        }

        TrackUi(
            id = id,
            title = filename.substringBeforeLast('.').ifBlank { "Archivo de audio" },
            artistName = "Archivo local",
            artistId = "",
            albumTitle = "",
            albumId = "",
            durationSec = 0,
            playCountText = "",
            palette = AndroidPaintMusicLibrary.LocalArtwork,
        )
    }

    companion object {
        private const val MAX_BYTES = 64L * 1024 * 1024
        private val SUPPORTED_EXTENSIONS = setOf("wav", "mp3", "m4a", "aac")
        private val LOCAL_ID = Regex("""local-[0-9a-f-]{36}\.(wav|mp3|m4a|aac)""")
        private val EXTENSION_BY_MIME = mapOf(
            "audio/wav" to "wav",
            "audio/x-wav" to "wav",
            "audio/mpeg" to "mp3",
            "audio/mp4" to "m4a",
            "audio/x-m4a" to "m4a",
            "audio/aac" to "aac",
        )
    }
}
