package compressedge.joshattic.us

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Presentation order, not compressed sample order and not an assumed constant FPS. */
internal class CutFrameIndex internal constructor(private val timestampsUs:LongArray){
    val count:Int get()=timestampsUs.size
    fun timeUs(index:Int):Long=timestampsUs[index.coerceIn(0,count-1)]
    fun frameAt(positionUs:Long):Int{
        val found=timestampsUs.binarySearch(positionUs)
        return if(found>=0)found else (-found-2).coerceIn(0,count-1)
    }
    fun nearestFrame(positionUs:Long):Int{
        val left=frameAt(positionUs)
        if(left>=count-1)return left
        val right=left+1
        return if(positionUs-timeUs(left)>timeUs(right)-positionUs)right else left
    }
    fun targetMillis(index:Int):Long=timeUs(index)/1_000L
    fun step(index:Int,delta:Int):Int=(index.toLong()+delta).coerceIn(0L,(count-1).toLong()).toInt()
}

internal fun cutFrameIndexFrom(timestamps:LongArray):CutFrameIndex?{
    timestamps.sort()
    var written=0
    for(time in timestamps){
        if(time>=0L&&(written==0||timestamps[written-1]!=time))timestamps[written++]=time
    }
    return if(written>0)CutFrameIndex(timestamps.copyOf(written)) else null
}

internal fun cutTimelineFrameDelta(dragPx:Float,framePx:Float):Int=
    if(!dragPx.isFinite())0 else (-dragPx/framePx.coerceAtLeast(1f)).roundToInt()

/** Reads sample timestamps in the background only on entering frame zoom. No frame decoding or proxy. */
internal suspend fun cutReadFrameIndex(context:Context,uri:Uri):CutFrameIndex?=withContext(Dispatchers.IO){
    val extractor=MediaExtractor()
    try{
        extractor.setDataSource(context,uri,null)
        val video=(0 until extractor.trackCount).firstOrNull{
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/")==true
        }?:return@withContext null
        extractor.selectTrack(video)
        val maxEntries=1_200_000
        var samples=LongArray(2048)
        var used=0
        while(extractor.sampleTrackIndex>=0){
            if((used and 1023)==0)ensureActive()
            if(used==maxEntries)return@withContext null
            if(used==samples.size)samples=samples.copyOf((samples.size*2).coerceAtMost(maxEntries))
            samples[used++]=extractor.sampleTime
            if(!extractor.advance())break
        }
        ensureActive()
        cutFrameIndexFrom(samples.copyOf(used))
    }catch(e:kotlinx.coroutines.CancellationException){throw e}
    catch(_:Exception){null}
    finally{runCatching{extractor.release()}}
}
