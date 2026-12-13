package compressedge.joshattic.us.compression

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File
import java.time.Instant
import java.time.OffsetDateTime
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

internal data class OriginalVideo(
    val takenMs: Long?,
    val modifiedMs: Long?,
    val relativePath: String?,
    val volume: String?,
    val location: String? = null,
    val textTags: Map<String, String> = emptyMap()
) {
    companion object {
        private val exports = ConcurrentHashMap<String, OriginalVideo>()
        fun lookup(file: File) = exports.remove(file.absolutePath)
        fun remember(file: File, original: OriginalVideo) {
            exports[file.absolutePath] = original
        }

        fun read(context: Context, input: Uri, includeTags: Boolean = false): OriginalVideo {
            val resolver = context.contentResolver
            val mediaUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching { MediaStore.getMediaUri(context, input) }.getOrNull()
            } else null
            val candidates = listOfNotNull(mediaUri, input).distinct()

            fun column(column: String): String? = candidates.firstNotNullOfOrNull { uri ->
                runCatching {
                    resolver.query(uri, arrayOf(column), null, null, null)?.use {
                        if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null
                    }
                }.getOrNull()
            }
            val modified = column(MediaStore.MediaColumns.DATE_MODIFIED)?.toLongOrNull()
                ?.takeIf { it in 1..(Long.MAX_VALUE / 1000) }?.let { it * 1000 }
                ?: column(DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.toLongOrNull()?.takeIf { it > 0 }
            val indexedTaken = column(MediaStore.MediaColumns.DATE_TAKEN)?.toLongOrNull()?.takeIf { it > 0 }
            var embeddedTaken: Long? = null
            var location: String? = null
            val textTags = mutableMapOf<String, String>()
            if (indexedTaken == null || includeTags) runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, input)
                    fun get(key: Int) = runCatching { retriever.extractMetadata(key) }.getOrNull()
                    if (indexedTaken == null) embeddedTaken = parseDate(get(MediaMetadataRetriever.METADATA_KEY_DATE))
                    if (includeTags) {
                        location = get(MediaMetadataRetriever.METADATA_KEY_LOCATION)
                        mapOf(
                            "title" to MediaMetadataRetriever.METADATA_KEY_TITLE,
                            "artist" to MediaMetadataRetriever.METADATA_KEY_ARTIST,
                            "author" to MediaMetadataRetriever.METADATA_KEY_AUTHOR,
                            "album" to MediaMetadataRetriever.METADATA_KEY_ALBUM,
                            "genre" to MediaMetadataRetriever.METADATA_KEY_GENRE
                        ).forEach { (name, key) ->
                            get(key)?.trim()?.takeIf { it.isNotEmpty() && it.length <= 4096 && '\u0000' !in it }
                                ?.let { textTags[name] = it }
                        }
                    }
                } finally {
                    retriever.release()
                }
            }
            val externalDoc = if (input.authority == "com.android.externalstorage.documents") {
                runCatching { DocumentsContract.getDocumentId(input) }.getOrNull()
            } else null
            val path = column(MediaStore.MediaColumns.RELATIVE_PATH)
                ?: externalDoc?.substringAfter(':', "")?.substringBeforeLast('/', "")?.takeIf { it.isNotBlank() }
            val volume = column(MediaStore.MediaColumns.VOLUME_NAME)
                ?: externalDoc?.substringBefore(':')?.let {
                    if (it == "primary") MediaStore.VOLUME_EXTERNAL_PRIMARY else it.lowercase()
                }
            return OriginalVideo(indexedTaken ?: embeddedTaken, modified, path, volume, location, textTags)
        }

        internal fun parseDate(value: String?): Long? {
            val date = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val millis = runCatching { Instant.parse(date).toEpochMilli() }.getOrNull()
                ?: runCatching { OffsetDateTime.parse(date).toInstant().toEpochMilli() }.getOrNull()
                ?: listOf("uuuuMMdd'T'HHmmss.SSSX", "uuuuMMdd'T'HHmmssX").firstNotNullOfOrNull { format ->
                    runCatching { OffsetDateTime.parse(date, DateTimeFormatter.ofPattern(format)).toInstant().toEpochMilli() }.getOrNull()
                }
                ?: runCatching {
                    LocalDateTime.parse(date, DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss"))
                        .toInstant(ZoneOffset.UTC).toEpochMilli()
                }.getOrNull()
            return millis?.takeIf { it > 0 }
        }
    }
}
