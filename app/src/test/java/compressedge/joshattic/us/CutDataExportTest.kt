package compressedge.joshattic.us

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.container.MdtaMetadataEntry
import androidx.media3.container.Mp4TimestampData
import compressedge.joshattic.us.compression.OriginalVideo
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

@OptIn(UnstableApi::class)
class CutDataExportTest {
    @Test
    fun captureOffRewritesEmbeddedDateAndPublishedDate() {
        val taken=1_680_345_600_000L
        val modified=taken+5_000L
        val now=1_790_000_000_000L
        val original=OriginalVideo(takenMs=taken,modifiedMs=modified,relativePath=null,volume=null)
        val provider=CutExportMetadata(original,now={now},keepCaptureTime=false)
        val entries=mutableSetOf<Metadata.Entry>()
        provider.updateMetadataEntries(entries)
        assertEquals(CutExportMetadata.Dates(now,modified),provider.publishedDates())
        assertTrue(entries.contains(Mp4TimestampData(
            Mp4TimestampData.unixTimeToMp4TimeSeconds(now),
            Mp4TimestampData.unixTimeToMp4TimeSeconds(modified)
        )))
        assertTrue(entries.contains(MdtaMetadataEntry("com.apple.quicktime.creationdate",
            Instant.ofEpochMilli(now).toString().encodeToByteArray(), MdtaMetadataEntry.TYPE_INDICATOR_STRING)))
        assertTrue(runCatching{provider.sourceDatesForUnchangedCopy()}.isFailure)
    }

    @Test
    fun flagsAreIndependentAndRawCopyDoesNotBypassThem() {
        assertTrue(CutConfig().keepCaptureTime)
        assertFalse(CutConfig().keepGps)
        assertFalse(cutCanPassRawMetadata(false,false,null))
        assertFalse(cutCanPassRawMetadata(false,true,null))
        assertFalse(cutCanPassRawMetadata(true,false,"+30.0+120.0/"))
        assertTrue(cutCanPassRawMetadata(true,true,"+30.0+120.0/"))
        assertEquals(CutExportMetadata.Dates(90,100),cutExportDates(90,100,200,true))
        assertEquals(CutExportMetadata.Dates(100,100),cutExportDates(null,100,200,true))
    }

    @Test
    fun genericVendorDataIsNotReportedAsGyroscope() {
        assertEquals(emptySet<CutExplicitDataTrack>(),
            cutExplicitDataTracks(listOf("application/x-quicktime-metadata","video/mp4","djmd")))
        assertEquals(setOf(CutExplicitDataTrack.TIMECODE,CutExplicitDataTrack.GYROSCOPE),
            cutExplicitDataTracks(listOf("application/x-quicktime-tmcd","Application/X-Gyroscope; codec=sample")))
    }
}
