package compressedge.joshattic.us

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.ceil
import kotlin.math.sqrt

internal data class CutReverseFrame(val ptsUs:Long,val bitmap:Bitmap)
internal const val CUT_REVERSE_WINDOW_US=1_000_000L
internal const val CUT_REVERSE_SYNC_LEEWAY_US=1_050_000L
internal const val CUT_REVERSE_BITMAP_BUDGET=60L*1024*1024

internal fun cutReversePreviewRate(sourceFps:Double,displayHz:Double):Int{
    val source=sourceFps.takeIf{it.isFinite()&&it in 1.0..300.0}
    val display=displayHz.takeIf{it.isFinite()&&it in 20.0..300.0}?.roundToInt()?:60
    return minOf(source?.let{ceil(it).toInt()}?:30,display)
}

internal fun cutReverseFrameLimit(rate:Int,spanUs:Long=CUT_REVERSE_WINDOW_US):Int =
    (spanUs.coerceIn(1L,CUT_REVERSE_WINDOW_US+CUT_REVERSE_SYNC_LEEWAY_US)*rate/1_000_000L+2L).toInt()

internal fun cutReverseRetainLower(requested:Long,sync:Long):Long =
    if(sync in (requested-CUT_REVERSE_SYNC_LEEWAY_US).coerceAtLeast(0L)..requested)sync else requested

// Use a single time grid throughout playback, including across decoder seeks.
internal fun cutReverseBucket(originUpper:Long,pts:Long,rate:Int):Long =
    (originUpper-1L-pts).coerceAtLeast(0L)*rate/1_000_000L

internal fun cutReverseBucketLower(originUpper:Long,bucket:Long,rate:Int):Long =
    (originUpper-((bucket+1L)*1_000_000L+rate-1L)/rate).coerceAtLeast(0L)

internal fun cutReverseDeadlineUs(previousDeadline:Long,now:Long,gap:Long):Long {
    val target=previousDeadline+gap
    // After a decoder stall, resume at normal cadence rather than dumping frames in a burst.
    return if(now-target>maxOf(35_000L,gap))now else target
}

internal fun cutReverseCanPresent(previous:Long?,next:Long,origin:Long,rate:Int):Boolean =
    previous==null||next<previous&&cutReverseBucket(origin,next,rate)>cutReverseBucket(origin,previous,rate)

private data class CutReverseWindow(val frames:ArrayDeque<CutReverseFrame>,val nextUpper:Long)

/** One clipped window playing, one earlier window decoding, no whole-clip frame cache. */
internal suspend fun cutPlayReverse(
    context:Context,uri:Uri,startMs:Long,sourceFps:Double,displayHz:Double,
    minimumUs:Long=0L,speed:Double=1.0,startUs:Long=startMs*1_000L,show:(CutReverseFrame)->Unit
)=coroutineScope{
    val multiplier=speed.takeIf{it.isFinite()&&it>0.0}?:1.0
    val sourceLimit=sourceFps.takeIf{it.isFinite()&&it in 1.0..300.0}?:30.0
    val displayLimit=displayHz.takeIf{it.isFinite()&&it in 20.0..300.0}?:60.0
    val sourceRate=ceil(minOf(sourceLimit,displayLimit/multiplier)).toInt().coerceIn(1,300)
    val originUpper=startUs+1L
    val chunks=Channel<ArrayDeque<CutReverseFrame>>(Channel.RENDEZVOUS,
        onUndeliveredElement={frames->frames.forEach{it.bitmap.recycle()}})
    val producer=launch(Dispatchers.IO){
        try{
            CutReverseDecoder(context,uri,sourceRate).use{decoder->
                var upper=originUpper
                while(upper>minimumUs){
                    currentCoroutineContext().ensureActive()
                    val window=decoder.readBefore(upper,originUpper,minimumUs)
                    if(window.frames.isEmpty())break
                    chunks.send(window.frames)
                    check(window.nextUpper<upper){"倒放帧时间戳未前进"}
                    upper=window.nextUpper
                }
            }
        }finally{chunks.close()}
    }
    try{
        var previousUs:Long?=null
        var deadline=0L
        for(chunk in chunks){
            try{
                while(chunk.isNotEmpty()){
                    val frame=chunk.first()
                    val prior=previousUs
                    if(!cutReverseCanPresent(prior,frame.ptsUs,originUpper,sourceRate)){
                        chunk.removeFirst().bitmap.recycle()
                        continue
                    }
                    val now=SystemClock.elapsedRealtimeNanos()/1_000L
                    deadline=prior?.let{cutReverseDeadlineUs(deadline,now,((it-frame.ptsUs)/multiplier).toLong().coerceAtLeast(1L))}?:now
                    val waitUs=deadline-now
                    if(waitUs>0)delay((waitUs+999L)/1_000L)
                    // Release the consumed cache reference. Rendering still owns the shown bitmap.
                    show(chunk.removeFirst())
                    previousUs=frame.ptsUs
                }
            }finally{chunk.forEach{it.bitmap.recycle()}}
        }
        check(previousUs!=null){"未能读取倒放画面"}
    }finally{producer.cancel();chunks.cancel()}
}

internal fun cutReverseSize(width:Int,height:Int,framesPerWindow:Int=15,quality:Double=1.0):Pair<Int,Int>{
    val scale=minOf(1.0,960.0/maxOf(width,height).coerceAtLeast(1),540.0/minOf(width,height).coerceAtLeast(1))
    val pixels=CUT_REVERSE_BITMAP_BUDGET/((2L*framesPerWindow.coerceAtLeast(1)+2L)*2L)
    val memoryScale=sqrt(pixels.toDouble()/(width.toDouble().coerceAtLeast(1.0)*height.coerceAtLeast(1)))
    val fitted=minOf(scale,memoryScale)*quality.coerceIn(.5,1.0)
    // Floor dimensions when capped so rounding cannot overshoot the bitmap allowance.
    return (width*fitted+1e-8).toInt().coerceAtLeast(1) to (height*fitted+1e-8).toInt().coerceAtLeast(1)
}

private class CutReverseDecoder(context:Context,uri:Uri,private val rate:Int):AutoCloseable{
    private var quality=1.0
    private val extractor=MediaExtractor()
    private var decoder:MediaCodec?=null
    private var started=false
    private var firstWindow=true
    private var rotation=0
    private var pixels=IntArray(0)
    private val info=MediaCodec.BufferInfo()

    init{
        try{
            extractor.setDataSource(context,uri,null)
            val track=(0 until extractor.trackCount).firstOrNull{
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/")==true
            }?:error("未找到视频轨")
            extractor.selectTrack(track)
            val fmt=extractor.getTrackFormat(track)
            val mime=checkNotNull(fmt.getString(MediaFormat.KEY_MIME))
            rotation=runCatching{fmt.getInteger(MediaFormat.KEY_ROTATION)}.getOrDefault(0)
            fmt.setInteger(MediaFormat.KEY_ROTATION,0)
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            decoder=MediaCodec.createDecoderByType(mime).also{codec->
                try{codec.configure(fmt,null,null,0);codec.start();started=true}
                catch(e:Exception){runCatching{codec.release()};throw e}
            }
        }catch(e:Exception){runCatching{extractor.release()};throw e}
    }

    suspend fun readBefore(upper:Long,originUpper:Long,minUs:Long):CutReverseWindow{
        var lower=(upper-CUT_REVERSE_WINDOW_US).coerceAtLeast(minUs)
        while(true){
            extractor.seekTo(lower,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            // Keep a nearby earlier sync frame and everything after it. The next
            // window can then start before that sync instead of re-decoding it.
            val retainedLower=cutReverseRetainLower(lower,extractor.sampleTime).coerceAtLeast(minUs)
            val startedMs=SystemClock.elapsedRealtime()
            val window=readWindow(upper,retainedLower,originUpper)
            val playbackMs=(upper-window.nextUpper)/1_000L
            if(playbackMs>=250L&&SystemClock.elapsedRealtime()-startedMs>playbackMs*3/4)
                quality=(quality*.82).coerceAtLeast(.5)
            if(window.frames.isNotEmpty()||lower==minUs)return window
            // Sparse/VFR: widen the read without growing the bitmap limit.
            lower=(lower-CUT_REVERSE_WINDOW_US*4).coerceAtLeast(minUs)
        }
    }

    private suspend fun readWindow(upper:Long,lower:Long,originUpper:Long):CutReverseWindow{
        val maxFrames=cutReverseFrameLimit(rate,upper-lower)
        val codec=checkNotNull(decoder)
        if(firstWindow)firstWindow=false else codec.flush()
        var inputDone=false
        val stored=java.util.TreeMap<Long,Bitmap>()
        val storedBuckets=mutableSetOf<Long>()
        var truncated=false
        val cancellation=currentCoroutineContext()
        var lastProgress=SystemClock.elapsedRealtime()
        try{
            while(true){
                cancellation.ensureActive()
                if(!inputDone){
                    val i=codec.dequeueInputBuffer(0)
                    if(i>=0){
                        val buffer=checkNotNull(codec.getInputBuffer(i));buffer.clear()
                        val size=extractor.readSampleData(buffer,0)
                        if(size<0){
                            codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone=true
                        }else{
                            codec.queueInputBuffer(i,0,size,extractor.sampleTime,0)
                            extractor.advance()
                        }
                        lastProgress=SystemClock.elapsedRealtime()
                    }
                }
                val o=codec.dequeueOutputBuffer(info,4_000)
                if(o>=0){
                    val end=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                    val pts=info.presentationTimeUs
                    val hasFrame=info.size>0&&info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0
                    try{
                        if(hasFrame&&pts in lower until upper){
                            val bucket=cutReverseBucket(originUpper,pts,rate)
                            // Only convert the first decoded image of a preview slot. The
                            // rest still decode for inter-frame references but make no bitmaps.
                            if(storedBuckets.add(bucket)){
                                codec.getOutputImage(o)?.use{image->
                                    if(stored.size>=maxFrames){
                                        stored.pollFirstEntry()?.value?.recycle()
                                        truncated=true
                                    }
                                    stored[pts]=scaledPreview(image,maxFrames)
                                }?:error("解码器未返回可读取画面")
                            }
                        }
                    }finally{codec.releaseOutputBuffer(o,false)}
                    if(end||hasFrame&&pts>=upper)break
                    lastProgress=SystemClock.elapsedRealtime()
                }else if(o==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    lastProgress=SystemClock.elapsedRealtime()
                }
                check(SystemClock.elapsedRealtime()-lastProgress<3_500L){"逐帧倒放解码超时"}
            }
            val frames=ArrayDeque(stored.descendingMap().map{(pts,bmp)->CutReverseFrame(pts,bmp)})
            val nextUpper=if(truncated)cutReverseBucketLower(originUpper,
                cutReverseBucket(originUpper,frames.last().ptsUs,rate),rate) else lower
            return CutReverseWindow(frames,nextUpper)
        }catch(t:Throwable){
            stored.values.forEach(Bitmap::recycle)
            throw t
        }
    }

    private fun scaledPreview(image:Image,maxFrames:Int):Bitmap{
        check(image.format==ImageFormat.YUV_420_888&&image.planes.size==3){"此素材的解码器不支持 8 位逐帧预览"}
        val crop=image.cropRect
        val srcW=crop.width().coerceAtLeast(1);val srcH=crop.height().coerceAtLeast(1)
        val turned=rotation==90||rotation==270
        val (outputW,outputH)=cutReverseSize(if(turned)srcH else srcW,if(turned)srcW else srcH,maxFrames,quality)
        val (y,u,v)=image.planes
        val yBuf=y.buffer;val uBuf=u.buffer;val vBuf=v.buffer
        val yBase=yBuf.position();val uBase=uBuf.position();val vBase=vBuf.position()
        val yStride=y.rowStride;val uStride=u.rowStride;val vStride=v.rowStride
        val yPixel=y.pixelStride;val uPixel=u.pixelStride;val vPixel=v.pixelStride
        val count=outputW*outputH
        if(pixels.size<count)pixels=IntArray(count)
        var dst=0
        for(oy in 0 until outputH)for(ox in 0 until outputW){
            val sx=when(rotation){
                90->oy*srcW/outputH
                180->srcW-1-ox*srcW/outputW
                270->srcW-1-oy*srcW/outputH
                else->ox*srcW/outputW
            }+crop.left
            val sy=when(rotation){
                90->srcH-1-ox*srcH/outputW
                180->srcH-1-oy*srcH/outputH
                270->ox*srcH/outputW
                else->oy*srcH/outputH
            }+crop.top
            val l=(yBuf.get(yBase+sy*yStride+sx*yPixel).toInt() and 255)-16
            val cb=(uBuf.get(uBase+(sy/2)*uStride+(sx/2)*uPixel).toInt() and 255)-128
            val cr=(vBuf.get(vBase+(sy/2)*vStride+(sx/2)*vPixel).toInt() and 255)-128
            val value=298*l.coerceAtLeast(0)
            val r=((value+459*cr+128) shr 8).coerceIn(0,255)
            val g=((value-55*cb-136*cr+128) shr 8).coerceIn(0,255)
            val b=((value+541*cb+128) shr 8).coerceIn(0,255)
            pixels[dst++]=0xff000000.toInt() or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(outputW,outputH,Bitmap.Config.RGB_565).apply{
            setPixels(pixels,0,outputW,0,0,outputW,outputH)
        }
    }
    override fun close(){
        decoder?.let{if(started)runCatching{it.stop()};runCatching{it.release()}}
        runCatching{extractor.release()}
    }
}
