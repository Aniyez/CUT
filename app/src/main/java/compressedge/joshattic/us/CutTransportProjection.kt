package compressedge.joshattic.us

import kotlin.math.roundToLong

/** Source timestamps remain canonical. The transport shows an edited clock over that source. */
internal data class CutTransportProjection(
    val startUs: Long,
    val endUs: Long,
    val speed: Double,
    val reversed: Boolean
) {
    val durationMs = ((endUs - startUs) / 1_000.0 / speed).roundToLong().coerceAtLeast(1L)

    fun elapsedMs(sourceMs: Double, firstUs: Long, lastUs: Long): Double {
        // The slider should reach its endpoint while the actual last frame is still displayed,
        // not seek to the exclusive trim boundary to fill the last pixel.
        val firstMs = firstUs / 1_000L
        val lastMs = lastUs / 1_000L
        if (sourceMs <= firstMs) return if (reversed) durationMs.toDouble() else 0.0
        if (sourceMs >= lastMs) return if (reversed) 0.0 else durationMs.toDouble()
        val sourceUs = sourceMs * 1_000.0
        return ((if (reversed) endUs - sourceUs else sourceUs - startUs) / 1_000.0 / speed)
            .coerceIn(0.0, durationMs.toDouble())
    }

    fun seekSourceMs(elapsedMs: Double, firstUs: Long, lastUs: Long): Long {
        val last = lastUs.coerceAtLeast(firstUs)
        if (elapsedMs <= 0.0) return (if (reversed) last else firstUs) / 1_000L
        if (elapsedMs >= durationMs) return (if (reversed) firstUs else last) / 1_000L
        val travelUs = elapsedMs * speed * 1_000.0
        return (if (reversed) endUs - travelUs else startUs + travelUs)
            .roundToLong().coerceIn(firstUs, last) / 1_000L
    }
}
