package compressedge.joshattic.us.model

/** Mode selector, never passed to MediaCodec or used as a media MIME type. */
const val COPY_ORIGINAL_AUDIO = "copy_original_audio"

fun canCopyOriginalAudio(tracks: List<String>, supportedMimeTypes: Collection<String>): Boolean =
    tracks.isEmpty() || (tracks.size == 1 && tracks.single() in supportedMimeTypes)

fun estimatedAudioBitsPerSecond(
    removed: Boolean,
    copy: Boolean,
    original: Int,
    requested: Int
): Int = when {
    removed -> 0
    copy -> original.takeIf { it > 0 } ?: 128_000
    requested > 0 -> requested
    else -> original.takeIf { it > 0 } ?: 128_000
}
