package compressedge.joshattic.us

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.MdtaMetadataEntry
import androidx.media3.container.Mp4LocationData
import androidx.media3.container.Mp4OrientationData
import androidx.media3.container.Mp4TimestampData
import androidx.media3.transformer.InAppMp4Muxer
import compressedge.joshattic.us.compression.OriginalVideo
import java.time.Instant

private val cutIso6709=Regex("""([+-]\d{1,2}(?:\.\d+)?)([+-]\d{1,3}(?:\.\d+)?)(?:[+-]\d+(?:\.\d+)?)?/?""")
internal fun cutHasMp4Location(value:String):Boolean {
    val match=cutIso6709.matchEntire(value.trim())?:return false
    return (match.groupValues[1].toDoubleOrNull()?:999.0) in -90.0..90.0 &&
        (match.groupValues[2].toDoubleOrNull()?:999.0) in -180.0..180.0
}

/** Tags on the derived file only. No arbitrary maker-data, side tracks or XMP are copied. */
@OptIn(UnstableApi::class)
internal class CutExportMetadata(
    private val original: OriginalVideo?,
    private val now: () -> Long = System::currentTimeMillis,
    private val keepCaptureTime:Boolean = true
) : InAppMp4Muxer.MetadataProvider {
    data class Dates(val takenMs: Long, val modifiedMs: Long)

    @Volatile private var muxedDates: Dates? = null

    fun publishedDates(): Dates = checkNotNull(muxedDates) { "未写入导出视频日期" }

    fun sourceDatesForUnchangedCopy():Dates {
        check(keepCaptureTime) { "原样复制不能更改拍摄时间" }
        return dates(now())
    }

    private fun dates(nowMs: Long):Dates = cutExportDates(original?.takenMs,original?.modifiedMs,nowMs,keepCaptureTime)

    override fun updateMetadataEntries(entries: MutableSet<Metadata.Entry>) {
        // Rotation is generated from the output video format by the muxer.
        // Never copy the source rotation on top of that.
        entries.retainAll { it is Mp4OrientationData }
        val dates = dates(now())
        entries.add(Mp4TimestampData(
            Mp4TimestampData.unixTimeToMp4TimeSeconds(dates.takenMs),
            Mp4TimestampData.unixTimeToMp4TimeSeconds(dates.modifiedMs)
        ))
        fun text(key: String, value: String) {
            entries.add(MdtaMetadataEntry("com.apple.quicktime.$key",
                value.encodeToByteArray(), MdtaMetadataEntry.TYPE_INDICATOR_STRING))
        }
        text("creationdate", Instant.ofEpochMilli(dates.takenMs).toString())
        original?.textTags?.forEach { (k, v) -> text(k, v) }
        val coords = original?.location?.let { cutIso6709.matchEntire(it.trim()) }
        val lat = coords?.groupValues?.get(1)?.toFloatOrNull()
        val lon = coords?.groupValues?.get(2)?.toFloatOrNull()
        if (coords != null && lat != null && lon != null && lat in -90f..90f && lon in -180f..180f) {
            entries.add(Mp4LocationData(lat, lon))
            // The legacy location box rounds to four decimals. Preserve the original
            // precision (and altitude, when present) as a QuickTime keyed tag too.
            text("location.ISO6709", coords.value.removeSuffix("/") + "/")
        }
        muxedDates = dates
    }

}

internal fun cutExportDates(sourceTaken:Long?,sourceModified:Long?,exportTime:Long,keepCaptureTime:Boolean):CutExportMetadata.Dates {
    val taken=if(keepCaptureTime)sourceTaken?:sourceModified?:exportTime else exportTime
    // The new option changes the media capture tag, not the independent filesystem modification policy.
    return CutExportMetadata.Dates(taken,sourceModified?:taken)
}

internal fun cutCanPassRawMetadata(keepCaptureTime:Boolean,keepGps:Boolean,location:String?):Boolean =
    keepCaptureTime && (keepGps || location.isNullOrBlank())

/** Only tracks explicitly identified as these formats; e.g. generic DJI djmd is not enough. */
internal enum class CutExplicitDataTrack(val label:String) {
    TIMECODE("时间码"), GYROSCOPE("陀螺仪")
}

internal fun cutExplicitDataTracks(trackTypes:Iterable<String>):Set<CutExplicitDataTrack> =
    trackTypes.mapNotNull { type ->
        when(type.substringBefore(';').trim().lowercase(java.util.Locale.ROOT)){
            "tmcd","application/tmcd","application/x-tmcd","application/timecode","application/x-timecode",
            "application/x-quicktime-tmcd","application/x-quicktime-timecode"->CutExplicitDataTrack.TIMECODE
            "application/gyroscope","application/x-gyroscope","application/gyro","application/x-gyro"->CutExplicitDataTrack.GYROSCOPE
            else->null
        }
    }.toSet()
