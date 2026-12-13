package compressedge.joshattic.us

import android.content.Context
import android.graphics.ImageFormat
import android.media.AudioFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.SystemClock
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.TreeMap
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val REVERSE_EXPORT_FRAME_BYTES=72L*1024*1024
private const val REVERSE_EXPORT_WINDOW_US=750_000L
private const val REVERSE_EXPORT_AUDIO_BYTES=512L*1024*1024
private const val VIDEO_AVC="video/avc"
private const val TIMEOUT_MS=8_000L

/** Start each reversed frame after the duration of every original frame following it. */
internal fun cutReverseOutputPts(lastSourceEndUs:Long,nextSourcePtsUs:Long):Long =
    (lastSourceEndUs-nextSourcePtsUs).coerceAtLeast(0L)

/** Reverse sample order, keeping channel samples and byte order together. */
internal fun cutReversePcmFrames(bytes:ByteArray,byteCount:Int,frameBytes:Int){
    require(frameBytes>0&&byteCount in 0..bytes.size&&byteCount%frameBytes==0)
    var left=0
    var right=byteCount-frameBytes
    while(left<right){
        for(i in 0 until frameBytes){
            val a=bytes[left+i]
            bytes[left+i]=bytes[right+i]
            bytes[right+i]=a
        }
        left+=frameBytes
        right-=frameBytes
    }
}

private inline fun <T> withTrack(
    context:Context,uri:Uri,prefix:String,block:(MediaExtractor,MediaFormat)->T
): T? {
    val extractor=MediaExtractor()
    return try{
        extractor.setDataSource(context,uri,null)
        val track=(0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix)==true
        }?:return null
        extractor.selectTrack(track)
        block(extractor,extractor.getTrackFormat(track))
    } finally { runCatching{extractor.release()} }
}

private inline fun <T> withCodec(codec:MediaCodec,format:MediaFormat,encode:Boolean=false,block:(MediaCodec)->T):T{
    try{
        codec.configure(format,null,null,if(encode)MediaCodec.CONFIGURE_FLAG_ENCODE else 0)
        codec.start()
        return try{block(codec)}finally{runCatching{codec.stop()}}
    }finally{runCatching{codec.release()}}
}

private fun pullInput(codec:MediaCodec,extractor:MediaExtractor):Boolean?{
    val i=codec.dequeueInputBuffer(0)
    if(i<0)return null
    val dst=checkNotNull(codec.getInputBuffer(i));dst.clear()
    val n=extractor.readSampleData(dst,0)
    if(n<0){
        codec.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        return false
    }
    codec.queueInputBuffer(i,0,n,extractor.sampleTime,0)
    extractor.advance()
    return true
}

private data class ReverseYuv(val w:Int,val h:Int,val bytes:ByteArray)

private fun copyReverseYuv(image:Image):ReverseYuv{
    check(image.format==ImageFormat.YUV_420_888&&image.planes.size==3){"此设备不支持读取素材的 8 位倒序画面。"}
    val crop=image.cropRect
    val w=crop.width() and -2;val h=crop.height() and -2
    check(w>0&&h>0&&w.toLong()*h*3/2<=REVERSE_EXPORT_FRAME_BYTES){"素材尺寸超出倒序导出的内存预算。"}
    val data=ByteArray(w*h*3/2)
    var offset=0
    image.planes.forEachIndexed{index,plane->
        val factor=if(index==0)1 else 2
        val sw=w/factor;val sh=h/factor
        val buf=plane.buffer
        val base=buf.position()+crop.top/factor*plane.rowStride+crop.left/factor*plane.pixelStride
        for(y in 0 until sh){
            val row=base+y*plane.rowStride
            if(plane.pixelStride==1){
                buf.position(row);buf.get(data,offset,sw);offset+=sw
            }else{
                for(x in 0 until sw)data[offset++]=buf.get(row+x*plane.pixelStride)
            }
        }
    }
    return ReverseYuv(w,h,data)
}

private fun writeReverseYuv(image:Image,frame:ReverseYuv){
    check(image.planes.size==3&&image.width>=frame.w&&image.height>=frame.h){"设备倒序编码器的像素格式不兼容。"}
    var offset=0
    image.planes.forEachIndexed{index,plane->
        val factor=if(index==0)1 else 2
        val sw=frame.w/factor;val sh=frame.h/factor
        val buf=plane.buffer;val base=buf.position()
        for(y in 0 until sh){
            val row=base+y*plane.rowStride
            if(plane.pixelStride==1){buf.position(row);buf.put(frame.bytes,offset,sw);offset+=sw}
            else for(x in 0 until sw)buf.put(row+x*plane.pixelStride,frame.bytes[offset++])
        }
    }
}

private class ReverseVideoWriter(
    file:File,frame:ReverseYuv,rate:Int,bitrate:Int,rotation:Int,sourceFormat:MediaFormat
):AutoCloseable{
    private val mux=MediaMuxer(file.absolutePath,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private var codec:MediaCodec?=null
    private var track=-1
    private var finished=false
    private val info=MediaCodec.BufferInfo()
    init{
        try{
            if(rotation in listOf(90,180,270))mux.setOrientationHint(rotation)
            val fmt=MediaFormat.createVideoFormat(VIDEO_AVC,frame.w,frame.h)
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            fmt.setInteger(MediaFormat.KEY_BIT_RATE,bitrate)
            fmt.setInteger(MediaFormat.KEY_FRAME_RATE,rate)
            fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1)
            fmt.setInteger(MediaFormat.KEY_MAX_B_FRAMES,0)
            for(key in listOf(MediaFormat.KEY_COLOR_STANDARD,MediaFormat.KEY_COLOR_RANGE,MediaFormat.KEY_COLOR_TRANSFER)){
                if(sourceFormat.containsKey(key))fmt.setInteger(key,sourceFormat.getInteger(key))
            }
            val c=MediaCodec.createEncoderByType(VIDEO_AVC);codec=c
            c.configure(fmt,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
        }catch(t:Throwable){close();throw t}
    }

    private fun drain():Boolean {
        val c=checkNotNull(codec)
        val o=c.dequeueOutputBuffer(info,0)
        if(o==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
            check(track<0)
            track=mux.addTrack(c.outputFormat)
            mux.start()
            return true
        }
        if(o<0)return false
        try{
            val eos=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
            if(info.size>0&&info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                check(track>=0)
                mux.writeSampleData(track,checkNotNull(c.getOutputBuffer(o)),info)
            }
            if(eos){finished=true}
            return true
        }finally{c.releaseOutputBuffer(o,false)}
    }

    private suspend fun enqueue(frame:ReverseYuv?,ptsUs:Long){
        val c=checkNotNull(codec)
        val job=currentCoroutineContext()
        var last=SystemClock.elapsedRealtime()
        while(true){
            job.ensureActive()
            if(drain())last=SystemClock.elapsedRealtime()
            val id=c.dequeueInputBuffer(2_000)
            if(id>=0){
                if(frame==null)c.queueInputBuffer(id,0,0,ptsUs,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                else{
                    // The input format's stride can be larger than visible pixel area. Queue the
                    // full codec-backed size when it exposes a contiguous ByteBuffer.
                    val capacity=c.getInputBuffer(id)?.capacity()
                    val inputImage=checkNotNull(c.getInputImage(id)){"设备编码器不支持逐帧倒序输入。"}
                    writeReverseYuv(inputImage,frame)
                    c.queueInputBuffer(id,0,capacity?:frame.bytes.size,ptsUs,0)
                }
                return
            }
            check(SystemClock.elapsedRealtime()-last<TIMEOUT_MS){"倒序导出编码等待超时。"}
        }
    }

    suspend fun write(frame:ReverseYuv,ptsUs:Long)=enqueue(frame,ptsUs)
    suspend fun finish(durationUs:Long){
        enqueue(null,durationUs)
        val job=currentCoroutineContext()
        var last=SystemClock.elapsedRealtime()
        while(!finished){
            job.ensureActive()
            if(drain())last=SystemClock.elapsedRealtime() else Thread.sleep(2L)
            check(SystemClock.elapsedRealtime()-last<TIMEOUT_MS){"倒序导出封装等待超时。"}
        }
        check(track>=0){"未生成倒序视频。"}
        mux.writeSampleData(track,ByteBuffer.allocate(0),
            MediaCodec.BufferInfo().apply{set(0,0,durationUs,MediaCodec.BUFFER_FLAG_END_OF_STREAM)})
        mux.stop()
    }
    override fun close(){
        codec?.let{runCatching{it.stop()};runCatching{it.release()}}
        codec=null
        runCatching{mux.release()}
    }
}

/** Decode forward from the prior sync, drain one bounded window backwards, then move earlier. */
internal suspend fun cutPrepareReversedVideo(context:Context,source:CutInput,edit:CutClipEdit,
                                             file:File,progress:(Int)->Unit){
    check(source.bitDepth?.let{it<=8}!=false){"倒序导出暂支持 8 位素材。"}
    val scope=currentCoroutineContext()
    val endUs=edit.endUs?:source.durationMs*1000L
    val startUs=edit.startUs
    val clipDurationUs=endUs-startUs
    check(clipDurationUs>0)
    withTrack(context,source.uri,"video/"){extractor,fmt->
        val sourceMime=checkNotNull(fmt.getString(MediaFormat.KEY_MIME))
        val rotation=runCatching{fmt.getInteger(MediaFormat.KEY_ROTATION)}.getOrDefault(0)
        val transfer=runCatching{fmt.getInteger(MediaFormat.KEY_COLOR_TRANSFER)}.getOrDefault(0)
        check(transfer!=MediaFormat.COLOR_TRANSFER_ST2084&&transfer!=MediaFormat.COLOR_TRANSFER_HLG){"HDR 素材暂不支持倒序导出。"}
        fmt.setInteger(MediaFormat.KEY_ROTATION,0)
        fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        val nominalFps=source.fps.takeIf{it.isFinite()&&it>=1}?.roundToInt()?.coerceAtMost(240)?:30
        val bitrate=source.videoBps.coerceIn(8_000_000,110_000_000).toInt()
        var writer:ReverseVideoWriter?=null
        try{
            withCodec(MediaCodec.createDecoderByType(sourceMime),fmt){codec->
                var upper=endUs
                var nextSource=endUs
                var written=0L
                var firstWindow=true
                while(upper>startUs){
                    scope.ensureActive()
                    val lower=(upper-REVERSE_EXPORT_WINDOW_US).coerceAtLeast(startUs)
                    extractor.seekTo(lower,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    if(firstWindow)firstWindow=false else codec.flush()
                    val frames=TreeMap<Long,ReverseYuv>()
                    var usedBytes=0L
                    var trimOldest=false
                    val info=MediaCodec.BufferInfo()
                    var fedEos=false
                    var last=SystemClock.elapsedRealtime()
                    while(true){
                        scope.ensureActive()
                        if(!fedEos)pullInput(codec,extractor)?.let{fedEos=!it;last=SystemClock.elapsedRealtime()}
                        val o=codec.dequeueOutputBuffer(info,3_000)
                        if(o>=0){
                            val pts=info.presentationTimeUs
                            val eos=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                            val normal=info.size>0&&info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0
                            try{
                                if(normal&&pts in lower until upper){
                                    val image=checkNotNull(codec.getOutputImage(o)){"设备无法读取倒序画面。"}
                                    val frame=image.use(::copyReverseYuv)
                                    frames.put(pts,frame)?.let{usedBytes-=it.bytes.size}
                                    usedBytes+=frame.bytes.size
                                    while(usedBytes>REVERSE_EXPORT_FRAME_BYTES&&frames.size>1){
                                        usedBytes-=checkNotNull(frames.pollFirstEntry()).value.bytes.size
                                        trimOldest=true
                                    }
                                }
                            }finally{codec.releaseOutputBuffer(o,false)}
                            // Do not flush on input timestamps; reordered frames can be emitted
                            // before the first presentation frame beyond the selected window.
                            if(eos||normal&&pts>=upper)break
                            last=SystemClock.elapsedRealtime()
                        }else if(o==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)last=SystemClock.elapsedRealtime()
                        check(SystemClock.elapsedRealtime()-last<TIMEOUT_MS){"倒序导出解码等待超时。"}
                    }
                    val nextUpper=if(trimOldest)frames.firstKey() else lower
                    for((pts,frame) in frames.descendingMap()){
                        if(writer==null)writer=ReverseVideoWriter(file,frame,nominalFps,bitrate,rotation,fmt)
                        writer!!.write(frame,cutReverseOutputPts(endUs,nextSource))
                        nextSource=pts
                        written++
                    }
                    check(nextUpper<upper){"倒序导出区间未前进。"}
                    upper=nextUpper
                    progress(((endUs-upper)*100/clipDurationUs).toInt().coerceIn(0,100))
                }
                check(written>0){"修剪区间内没有可导出的画面。"}
                checkNotNull(writer).finish(clipDurationUs)
            }
        }finally{writer?.close()}
    }?:error("未找到视频轨。")
}

/** Build a PCM16 WAVE file for the same selected interval, reversing whole sample frames. */
internal suspend fun cutPrepareReversedAudio(context:Context,input:CutInput,edit:CutClipEdit,
                                             scratch:File,wave:File):Boolean{
    val scope=currentCoroutineContext()
    val startUs=edit.startUs
    val endUs=edit.endUs?:input.durationMs*1000L
    return withTrack(context,input.uri,"audio/"){ex,format->
        val decoderMime=checkNotNull(format.getString(MediaFormat.KEY_MIME))
        if(decoderMime=="audio/raw"){
            error("此音轨不支持倒序重编码，可改选静音后导出。")
        }
        format.setInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
        RandomAccessFile(scratch,"rw").use{pcm->
            pcm.setLength(0)
            withCodec(MediaCodec.createDecoderByType(decoderMime),format){codec->
                ex.seekTo(startUs,MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val info=MediaCodec.BufferInfo()
                var rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                var channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                var fedEos=false
                var gotFormat=false
                var last=SystemClock.elapsedRealtime()
                val tmp=ByteArray(64*1024)
                fun frameCount():Long=((endUs-startUs)*rate/1_000_000.0).roundToLong().coerceAtLeast(1L)
                while(true){
                    scope.ensureActive()
                    if(!fedEos)pullInput(codec,ex)?.let{fedEos=!it;last=SystemClock.elapsedRealtime()}
                    val o=codec.dequeueOutputBuffer(info,3_000)
                    if(o==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                        val actual=codec.outputFormat
                        val enc=runCatching{actual.getInteger(MediaFormat.KEY_PCM_ENCODING)}.getOrDefault(AudioFormat.ENCODING_PCM_16BIT)
                        check(enc==AudioFormat.ENCODING_PCM_16BIT){"此设备的倒序音频需要 16 位 PCM 解码。"}
                        val newRate=actual.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        val newChannels=actual.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        check(!gotFormat||newRate==rate&&newChannels==channels){"倒序音频不支持中途改变采样格式。"}
                        rate=newRate;channels=newChannels;gotFormat=true
                        check(rate in 8000..192000&&channels in 1..8&&frameCount()*channels*2<=REVERSE_EXPORT_AUDIO_BYTES){"倒序音频超出临时空间预算，缩短选区或改用静音。"}
                        last=SystemClock.elapsedRealtime()
                    }
                    if(o>=0){
                        val eos=info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
                        val pts=info.presentationTimeUs
                        try{
                            if(info.size>0&&pts<endUs&&info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0){
                                val frameBytes=2*channels
                                val frames=info.size/frameBytes
                                val position=((pts-startUs)*rate/1_000_000.0).roundToLong()
                                val skip=(-position).coerceIn(0L,frames.toLong())
                                val dst=(position+skip).coerceAtLeast(0L)
                                var n= (minOf(frames-skip,frameCount()-dst).coerceAtLeast(0L)*frameBytes).toInt()
                                if(n>0){
                                    val src=checkNotNull(codec.getOutputBuffer(o))
                                    src.position(info.offset+(skip*frameBytes).toInt())
                                    pcm.seek(dst*frameBytes)
                                    while(n>0){
                                        val batch=minOf(n,tmp.size)
                                        src.get(tmp,0,batch);pcm.write(tmp,0,batch);n-=batch
                                    }
                                }
                            }
                        }finally{codec.releaseOutputBuffer(o,false)}
                        if(eos||info.size>0&&pts>=endUs)break
                        last=SystemClock.elapsedRealtime()
                    }
                    check(SystemClock.elapsedRealtime()-last<TIMEOUT_MS){"倒序音频解码等待超时。"}
                }
                val frameBytes=2*channels
                val bytes=frameCount()*frameBytes
                check(bytes<=REVERSE_EXPORT_AUDIO_BYTES)
                pcm.setLength(bytes)
                wave.outputStream().buffered().use{out->
                    val header=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                    header.put("RIFF".toByteArray()).putInt((36+bytes).toInt()).put("WAVEfmt ".toByteArray())
                        .putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate*frameBytes)
                        .putShort(frameBytes.toShort()).putShort(16).put("data".toByteArray()).putInt(bytes.toInt())
                    out.write(header.array())
                    val step=(tmp.size/frameBytes)*frameBytes
                    var seek=bytes
                    while(seek>0){
                        scope.ensureActive()
                        val take=minOf(seek,step.toLong()).toInt()
                        seek-=take
                        pcm.seek(seek);pcm.readFully(tmp,0,take)
                        cutReversePcmFrames(tmp,take,frameBytes)
                        out.write(tmp,0,take)
                    }
                }
                true
            }
        }
    }?:false
}
