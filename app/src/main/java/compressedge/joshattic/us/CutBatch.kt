package compressedge.joshattic.us

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Environment
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import compressedge.joshattic.us.compression.CompressionExecutor
import compressedge.joshattic.us.compression.OriginalVideo
import compressedge.joshattic.us.model.COPY_ORIGINAL_AUDIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import kotlin.math.roundToLong
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
internal class CutBatch(
    private val context:Context, private val scope:CoroutineScope,
    private val previewVisible:()->Boolean, private val emit:(CutBatchEvent)->Unit
) {
    private var job:Job?=null
    private var answer:CompletableDeferred<String>?=null
    private var activeRunId=0
    val running get()=job?.isCompleted==false
    fun decide(command:String,runId:Int){
        if(runId==activeRunId&&(command=="skip"||command=="retry"))answer?.complete(command)
    }
    fun cancel(runId:Int=activeRunId){if(runId==activeRunId)job?.cancel()}

    fun start(rows:List<CutExportTask>,runId:Int) {
        if(running){emit(CutBatchEvent.Notice(runId,"上一批还在结束，请稍后重试。"));return}
        if(rows.size !in 1..96){emit(CutBatchEvent.Notice(runId,"请先导入要压缩的视频。"));return}
        if(rows.any{!it.limit.isFinite()||it.limit !in .1..it.mode.max}){emit(CutBatchEvent.Notice(runId,"目标数值无效"));return}
        val grants=context.contentResolver.persistedUriPermissions.filter{it.isWritePermission}.map{it.uri}.toSet()
        if(rows.any{ row->row.dir.uri?.let{it !in grants||it.scheme!="content"||!DocumentsContract.isTreeUri(it)}==true }){
            emit(CutBatchEvent.Notice(runId,"导出目录的权限已失效，请重新选择或恢复默认路径。"));return
        }
        val namingDate=LocalDateTime.now()
        val skipped=mutableListOf<Int>()
        var failure=""
        val encodingEpoch=AtomicInteger(0)
        val captureBusy=AtomicBoolean(false)
        val power=context.getSystemService(PowerManager::class.java)
        val attempt=scope.launch(start=CoroutineStart.LAZY) {
            val owner=currentCoroutineContext().job
            try {
                val dir=File(context.cacheDir,"cut-export").apply{mkdirs()}
                for((index,row) in rows.withIndex()){
                    val src=row.input;val mode=if(row.mode==CutMode.RATE)"rate" else "size"
                    val max=row.limit
                    val outputTree=row.dir.uri
                    owner.ensureActive()
                    while(true) {
                        val f=File.createTempFile("cut-", ".${row.outputExtension}",dir)
                        // Transformer creates the output; don't pass an existing temporary file.
                        f.delete()
                        val reverseTemps=mutableListOf<File>()
                        emit(CutBatchEvent.Progress(runId,index,0,0))
                        try{
                            val sourceRate=if(!row.exportVideo)0L else withContext(Dispatchers.IO){
                                measureVideoBps { it.setDataSource(context,src.uri,null) }
                            }.takeIf{it>0}?:src.videoBps
                            val configuredCap=(max*1_000_000).roundToLong()
                            val sourceMetric=if(mode=="rate")sourceRate else src.size
                            val cap=minOf(configuredCap,sourceMetric.takeIf{it>0}?:Long.MAX_VALUE)
                            val resize=row.exportVideo&&row.outputDimensions!=(src.width to src.height)
                            val below=sourceMetric in 1..cap
                            val original=withContext(Dispatchers.IO){OriginalVideo.read(context,src.uri,includeTags=true)}
                            // Raw copy is safe for these known fields only if nothing needs stripping.
                            val metadataCanPass=cutCanPassRawMetadata(row.keepCaptureTime,row.keepGps,original.location?:src.location)
                            if(row.exportVideo&&row.container==CutContainer.MP4&&metadataCanPass&&original.textTags.isEmpty()&&src.extraTracks.isEmpty()&&!resize&&!row.edit.needsVideoEdit&&below&&row.dropFps==0&&row.canKeepAudioBytes&&
                                (!row.forceCodec||row.matchesCodec)&&withContext(Dispatchers.IO){isMp4(src.uri)}){
                                emit(CutBatchEvent.Source(runId,index,encodingEpoch.incrementAndGet()))
                                val result=withContext(Dispatchers.IO+NonCancellable) {
                                    var total=0L
                                    checkNotNull(context.contentResolver.openInputStream(src.uri)){"无法读取原视频"}.use { input ->
                                        f.outputStream().use { out ->
                                            val buf=ByteArray(256*1024)
                                            while(true){
                                                owner.ensureActive()
                                                val n=input.read(buf);if(n<0)break
                                                total+=n
                                                if(mode=="size"&&total>cap)break
                                                out.write(buf,0,n)
                                            }
                                        }
                                    }
                                    if(mode=="size"&&total>cap) f.delete()
                                    if(f.length()<=0) null else {
                                        val meta=CutExportMetadata(original)
                                        val snapshot=exportSnapshot(f,row,index,namingDate,sourceRate,sourceRate,unchanged=true){owner.ensureActive()}
                                        val published=if(outputTree==null)publish(f,snapshot.name,meta.sourceDatesForUnchangedCopy(),row){owner.ensureActive()}
                                        else publishToTree(f,snapshot.name,outputTree,row){owner.ensureActive()}
                                        snapshot.copy(name=published)
                                    }
                                }
                                if(result!=null){
                                    emit(CutBatchEvent.Progress(runId,index,100,result.bytes))
                                    emit(CutBatchEvent.Published(runId,index,result))
                                    break
                                }
                                f.delete()
                            }
                            val meta=CutExportMetadata(original.copy(
                                takenMs=original.takenMs?:src.recordedAt,
                                modifiedMs=original.modifiedMs?:src.modifiedAt,
                                location=(original.location?:src.location).takeIf{row.keepGps},
                                textTags=emptyMap()
                            ), keepCaptureTime=row.keepCaptureTime)
                            val planned=withContext(Dispatchers.IO){
                                plan(row,f,cap,sourceRate).copy(mp4MetadataProvider=meta.takeIf{row.container==CutContainer.MP4})
                            }
                            val prepPercent=if(row.edit.effectiveReverse)42 else 0
                            val params=if(row.edit.effectiveReverse){
                                val rev=if(row.exportVideo)File.createTempFile("cut-reverse-", ".mp4",dir).also(reverseTemps::add) else null
                                val audio=if(!planned.removeAudio)File.createTempFile("cut-reverse-", ".wav",dir).also(reverseTemps::add) else null
                                val pcm=if(audio!=null)File.createTempFile("cut-reverse-", ".pcm",dir).also(reverseTemps::add) else null
                                val audioReady=withContext(Dispatchers.IO){
                                    if(rev!=null)cutPrepareReversedVideo(context,src,row.edit,rev){pct->
                                        emit(CutBatchEvent.Progress(runId,index,pct*36/100,0))
                                    }
                                    if(audio!=null&&pcm!=null){
                                        cutPrepareReversedAudio(context,src,row.edit,pcm,audio).also{pcm.delete()}
                                    }else false
                                }
                                emit(CutBatchEvent.Progress(runId,index,prepPercent,0))
                                if(rev!=null)planned.copy(inputUri=Uri.fromFile(rev),clipStartUs=0L,clipEndUs=null,
                                    separateAudioUri=audio?.takeIf{audioReady}?.let(Uri::fromFile),removeAudio=!audioReady)
                                else planned.copy(inputUri=Uri.fromFile(checkNotNull(audio?.takeIf{audioReady}){"无法生成倒放音轨"}),
                                    clipStartUs=0L,clipEndUs=null)
                            }else planned
                            suspend fun encode(p:CompressionExecutor.Params, pass:Int):Long {
                                val epoch=encodingEpoch.incrementAndGet()
                                emit(CutBatchEvent.Source(runId,index,epoch))
                                val capture=cutRenderTap(
                                    reserve={
                                        owner.isActive&&encodingEpoch.get()==epoch&&previewVisible()&&
                                            (power?.currentThermalStatus ?: 0)<PowerManager.THERMAL_STATUS_SEVERE&&
                                            captureBusy.compareAndSet(false,true)
                                    },
                                    deliver={w,h,rgba,timeUs->
                                        scope.launch(Dispatchers.Default) {
                                            try {
                                                if(owner.isActive&&encodingEpoch.get()==epoch&&previewVisible()){
                                                    val jpeg=encodePreviewJpeg(w,h,rgba)
                                                    if(jpeg!=null&&owner.isActive&&encodingEpoch.get()==epoch&&previewVisible()){
                                                        emit(CutBatchEvent.Frame(runId,index,epoch,timeUs.coerceAtLeast(0)/1_000_000.0,jpeg))
                                                    }
                                                }
                                            } finally { captureBusy.set(false) }
                                        }
                                    },
                                    releaseReservation={captureBusy.set(false)}
                                )
                                try {
                                    return CompressionExecutor.executeSuspend(context,p.copy(extraVideoEffects=if(p.removeVideo||p.allowVideoCopy)p.extraVideoEffects else p.extraVideoEffects+capture)) { progress,_ ->
                                        val pct=progress.progress.coerceIn(0,99)
                                        val p=if(pass==1)pct*80/100 else 80+pct*19/100
                                        emit(CutBatchEvent.Progress(runId,index,prepPercent+p*(100-prepPercent)/100,f.length()))
                                    }
                                } finally { encodingEpoch.compareAndSet(epoch,epoch+1) }
                            }
                            var actual=encode(params,1)
                            if(actual<=0)error("未生成有效文件")
                            suspend fun measured()=if(mode=="size")actual else withContext(Dispatchers.IO){
                                measureVideoBps { it.setDataSource(f.absolutePath) }
                            }
                            var measured=if(row.exportVideo)measured() else 0L
                            if(row.exportVideo&&measured<=0)error("无法核对导出码率")
                            if(row.exportVideo&&measured>cap){
                                val adjusted=(params.targetBitrate*(cap.toDouble()/measured)*.88).toInt().coerceAtLeast(70_000)
                                if(adjusted<params.targetBitrate||params.allowVideoCopy){
                                    OriginalVideo.lookup(f)
                                    check(f.delete())
                                    actual=encode(params.copy(targetBitrate=adjusted,allowVideoCopy=false),2)
                                    if(actual<=0)error("未生成有效视频")
                                    measured=measured()
                                }
                                if(measured<=0)error("无法核对导出码率")
                                if(measured>cap)error(if(mode=="size")"未能压到指定大小，请调大上限或降低分辨率。"
                                    else "未能压到指定码率，请调大上限或降低分辨率。")
                            }
                            val result=withContext(Dispatchers.IO+NonCancellable) {
                                val encodedRate=if(!row.exportVideo)0L else if(mode=="rate")measured else measureVideoBps { it.setDataSource(f.absolutePath) }
                                val snapshot=exportSnapshot(f,row,index,namingDate,encodedRate,sourceRate){owner.ensureActive()}
                                if(!row.exportVideo&&(snapshot.videoMime!=null||snapshot.audio.isNullOrEmpty()))
                                    error("未能验证仅含音轨的文件，已停止保存。")
                                if(row.exportVideo&&(row.forceCodec||row.container!=CutContainer.MP4)&&snapshot.videoMime!=row.codec.mime)
                                    error("设备没有按所选视频编码器输出，请切换编码后重试。")
                                if(params.removeAudio&&snapshot.audio?.isNotEmpty()==true)
                                    error("导出后仍存在音轨。")
                                val expectMime=row.effectiveAudioMode.encodedMime
                                if(expectMime!=null&&!params.removeAudio){
                                    val outputAudio=snapshot.audio?:error("无法核对导出音轨。")
                                    if(outputAudio.size!=1||outputAudio.any{it.mime!=expectMime})
                                        error("设备没有按 ${row.effectiveAudioMode.label} 输出音轨。")
                                    row.selectedOutputSampleRate?.let{hz->
                                        if(outputAudio.single().hz!=hz)
                                            error("设备没有按所选采样率输出音轨（${hz/1000.0} kHz）。")
                                    }
                                }
                                val published=if(outputTree==null)publish(f,snapshot.name,meta.publishedDates(),row){owner.ensureActive()}
                                else publishToTree(f,snapshot.name,outputTree,row){owner.ensureActive()}
                                snapshot.copy(name=published)
                            }
                            emit(CutBatchEvent.Progress(runId,index,100,result.bytes))
                            emit(CutBatchEvent.Published(runId,index,result))
                            break
                        }catch(e:CancellationException){throw e}
                        catch(e:Exception){
                            val request=CompletableDeferred<String>()
                            answer=request
                            emit(CutBatchEvent.Failed(runId,index,errorText(e,src)))
                            val decision=request.await()
                            answer=null
                            if(decision=="skip"){skipped.add(index);emit(CutBatchEvent.Skipped(runId,index));break}
                        }finally{OriginalVideo.lookup(f); f.delete();reverseTemps.forEach{it.delete()}}
                    }
                }
            }catch(e:CancellationException){throw e}
            catch(e:Exception){failure="导出提前结束："+(e.message?.take(110)?.ifBlank { null } ?: "处理失败")}
            finally{answer=null}
        }
        activeRunId=runId
        job=attempt
        attempt.invokeOnCompletion { cause ->
            emit(CutBatchEvent.Finished(runId,cause is CancellationException,skipped.toList(),failure))
        }
        attempt.start()
    }

    private fun encodePreviewJpeg(width:Int,height:Int,rgba:ByteArray):ByteArray?=runCatching {
        val argb=IntArray(width*height)
        for(y in 0 until height)for(x in 0 until width){
            val i=((height-1-y)*width+x)*4
            argb[y*width+x]=0xff000000.toInt() or ((rgba[i].toInt() and 255) shl 16) or
                ((rgba[i+1].toInt() and 255) shl 8) or (rgba[i+2].toInt() and 255)
        }
        val bmp=Bitmap.createBitmap(argb,width,height,Bitmap.Config.ARGB_8888)
        try {
            val output=ByteArrayOutputStream()
            if(bmp.compress(Bitmap.CompressFormat.JPEG,84,output)&&output.size()<=786_432)
                output.toByteArray() else null
        } finally { bmp.recycle() }
    }.getOrNull()

    private fun errorText(e:Exception,src:CutInput):String = when {
        CompressionExecutor.isOriginalAudioCopyError(e) -> src.name+"：原音轨不能直通；可跳过，或中止后改选 AAC / Opus 或关掉音频。"
        e is SecurityException -> src.name+"：无法读取原文件或写入相册。"
        else -> src.name+"："+(e.message?.take(165)?.ifBlank { null } ?: "编码失败")
    }

    private fun plan(row:CutExportTask,f:File,cap:Long,sourceRate:Long):CompressionExecutor.Params{
        val src=row.input
        val duration=(row.outputDurationMs/1000.0).coerceAtLeast(.05)
        val audioMode=row.effectiveAudioMode
        val tracks=if(audioMode==CutAudioMode.MUTE)emptyList() else src.tracks?:CompressionExecutor.audioTracks(context,src.uri)
        val remove=tracks.isEmpty()
        require(row.exportVideo||!remove){"此素材没有可导出的音轨。"}
        val copying=!remove&&audioMode==CutAudioMode.COPY
        if(copying&&(tracks.size!=1||
                (if(row.container==CutContainer.MP4)!CompressionExecutor.canCopyAudio(context,src.uri)
                else tracks.any{it !in row.container.audioMimes})))
            throw IllegalArgumentException("原音轨不能直通（多轨或封装不兼容）；可跳过，或中止后改选 AAC / Opus 或关掉音频。")
        val audioMime=if(copying)COPY_ORIGINAL_AUDIO else audioMode.encodedMime?:MimeTypes.AUDIO_AAC
        val audioBps=if(remove)0 else ExportEstimator.audioBudget(row)
        val bit = (if(row.mode==CutMode.SIZE)cap*8.0/duration*.91-audioBps
            else ExportEstimator.ratePlan(row,sourceRate).targetBps.toDouble()).coerceIn(70_000.0,150_000_000.0)
        val preferredMime=row.codec.mime
        val effects=mutableListOf<Effect>()
        if(row.exportVideo){
            val (w,h)=row.outputDimensions
            if(w!=src.width||h!=src.height)effects.add(Presentation.createForWidthAndHeight(w,h,Presentation.LAYOUT_SCALE_TO_FIT))
        }
        val allowVideoCopy=row.exportVideo&&row.container==CutContainer.MP4&&row.mode==CutMode.RATE&&sourceRate in 1..cap&&effects.isEmpty()&&!row.edit.needsVideoEdit&&row.dropFps==0&&
            src.videoMime in setOf(MimeTypes.VIDEO_H264,MimeTypes.VIDEO_H265)&&(!row.forceCodec||row.matchesCodec)
        val videoMime=if(allowVideoCopy)src.videoMime?:preferredMime else preferredMime
        return CompressionExecutor.Params(
            inputUri=src.uri,outputPath=f.absolutePath,videoMimeType=videoMime,outputHeight=0,outputFps=row.dropFps,
            originalWidth=src.width,originalHeight=src.height,originalFps=src.fps.toFloat(),
            targetBitrate=if(row.mode==CutMode.RATE)bit.roundToInt()
                else minOf(bit.roundToInt(),sourceRate.takeIf{it>0}?.coerceIn(70_000,150_000_000)?.toInt()?:Int.MAX_VALUE),
            audioBitrate=row.encoderAudioBps,audioCodec=audioMime,removeAudio=remove,audioVolume=1f,
            extraVideoEffects=effects,forceAudioEncode=!remove&&audioMode.encodedMime!=null,allowVideoCopy=allowVideoCopy,
            audioSampleRateHz=row.encoderSampleRate.takeUnless{remove},containerMime=row.container.mime,
            clipStartUs=row.edit.startUs,clipEndUs=row.edit.endUs,speed=row.edit.effectiveSpeed,keepPitch=row.edit.keepPitch,
            removeVideo=!row.exportVideo
        )
    }

    private fun isMp4(uri:Uri):Boolean = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val h=ByteArray(12)
            var len=0
            while(len<h.size){val n=input.read(h,len,h.size-len);if(n<=0)break;len+=n}
            if(len!=12||String(h,4,4,Charsets.US_ASCII)!="ftyp")return@use false
            val brand=String(h,8,4,Charsets.US_ASCII)
            brand.startsWith("iso")||brand.startsWith("mp4")||brand in setOf("avc1","hvc1","M4V ","MSNV","dash")
        }?:false
    }.getOrDefault(false)

    private suspend fun measureVideoBps(setSource:(MediaExtractor)->Unit):Long {
        val owner=currentCoroutineContext().job
        val ex=MediaExtractor()
        try{
            setSource(ex)
            val idx=(0 until ex.trackCount).firstOrNull {
                ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/")==true
            }?:return 0
            val format=ex.getTrackFormat(idx)
            val duration=if(format.containsKey(MediaFormat.KEY_DURATION))format.getLong(MediaFormat.KEY_DURATION) else 0L
            ex.selectTrack(idx)
            var bytes=0L;var samples=0;var endUs=0L;var firstUs=Long.MAX_VALUE
            while(ex.sampleSize>=0){
                if(samples++%128==0)owner.ensureActive()
                bytes+=ex.sampleSize
                val time=ex.sampleTime
                if(time>=0){endUs=maxOf(endUs,time);firstUs=minOf(firstUs,time)}
                if(!ex.advance())break
            }
            val span=if(endUs>firstUs&&samples>1)((endUs-firstUs).toDouble()*samples/(samples-1)).toLong() else 0L
            val used=if(duration>0)duration else span
            return if(used>0&&bytes>0)(bytes*(8_000_000.0/used)).roundToLong() else 0
        }catch(e:CancellationException){throw e}
        catch(_:Exception){return 0}
        finally{runCatching{ex.release()}}
    }

    private fun exportSnapshot(
        file:File,row:CutExportTask,index:Int,date:LocalDateTime,bitrate:Long,sourceRate:Long,
        unchanged:Boolean=false,checkActive:()->Unit
    ):CutExportResult {
        val src=row.input
        var width=0;var height=0;var fps=0.0;var duration:Long?=null;var rotation=0
        var mime:String?=null;var audio:List<CutAudioInfo>?=null
        val r=MediaMetadataRetriever()
        try{
            checkActive();r.setDataSource(file.absolutePath)
            fun field(k:Int)=r.extractMetadata(k)
            width=field(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?:0
            height=field(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?:0
            rotation=field(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()?:0
            duration=field(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf{it>0}
            fps=(duration?.let{d->field(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()?.let{it*1000.0/d}}
                ?:field(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toDoubleOrNull()?:0.0)
        }catch(e:CancellationException){throw e}
        catch(_:Exception){}finally{runCatching{r.release()}}
        val ex=MediaExtractor()
        try{
            ex.setDataSource(file.absolutePath)
            val audioRows=mutableListOf<CutAudioInfo>()
            fun int(f:MediaFormat,k:String)=runCatching{f.getInteger(k)}.getOrDefault(0)
            for(i in 0 until ex.trackCount){
                checkActive()
                val f=ex.getTrackFormat(i)
                val type=f.getString(MediaFormat.KEY_MIME)?:continue
                when{
                    mime==null&&type.startsWith("video/")->{
                        mime=type
                        if(width<=0)width=int(f,MediaFormat.KEY_WIDTH)
                        if(height<=0)height=int(f,MediaFormat.KEY_HEIGHT)
                        if(rotation==0)rotation=int(f,MediaFormat.KEY_ROTATION)
                        if(fps<=0)fps=int(f,MediaFormat.KEY_FRAME_RATE).toDouble()
                    }
                    type.startsWith("audio/")->audioRows.add(cutReadAudioInfo(f,type))
                }
            }
            audio=audioRows.toList()
        }catch(e:CancellationException){throw e}
        catch(_:Exception){}finally{runCatching{ex.release()}}
        if(rotation%180!=0){val t=width;width=height;height=t}
        if(unchanged){
            if(width<=0||height<=0){width=src.width;height=src.height}
            if(fps<=0)fps=src.fps
            if(mime==null)mime=src.videoMime
            if(audio==null)audio=src.audioInfo
            if(duration==null)duration=src.durationMs.takeIf{it>0}
        }
        val codec=when(mime){"video/avc"->"H264";"video/hevc"->"H265";else->mime?.substringAfter('/')?:if(row.exportVideo)"unknown" else "audio"}
        val audioTag=audio?.joinToString("+"){a->
            val label=when(a.mime){"audio/mp4a-latm"->"AAC";"audio/opus"->"Opus";else->a.mime.substringAfter('/')}
            listOfNotNull(label,a.channels?.let{"${it}ch"},a.hz?.let{(it/1000.0).toString().removeSuffix(".0")+"kHz"}).joinToString("_")
        }?.ifBlank{"mute"}?:"unknown"
        val name=CutOutputName.stem(row.name.take(240),CutOutputName.Values(src.name,codec,width,height,fps,bitrate,audioTag,duration?:row.outputDurationMs,index,date,capturedAt=src.recordedAt),row.customName,row.nameSeparator)
        return CutExportResult(file.length(),width.takeIf{it>0},height.takeIf{it>0},fps.takeIf{it.isFinite()&&it>0},
            bitrate.takeIf{it>0},mime,audio,row.effectiveAudioMode,name,sourceRate.takeIf{it>0},duration,row.container)
    }

    private fun existingNames(uri:Uri,column:String,selection:String?=null,args:Array<String>?=null):List<String>{
        return context.contentResolver.query(uri,arrayOf(column),selection,args,null)?.use { cursor ->
            buildList { while(cursor.moveToNext())cursor.getString(0)?.let{add(it)} }
        }.orEmpty()
    }

    private fun copyExport(f:File,uri:Uri,checkActive:()->Unit){
        checkNotNull(context.contentResolver.openOutputStream(uri,"w")){"无法写入导出文件"}.use { out ->
            f.inputStream().use { input ->
                val buffer=ByteArray(256*1024)
                while(true){
                    checkActive()
                    val read=input.read(buffer)
                    if(read<0)break
                    out.write(buffer,0,read)
                }
            }
        }
        checkActive()
    }

    private fun publishToTree(f:File,stem:String,tree:Uri,row:CutExportTask,checkActive:()->Unit):String{
        checkActive()
        val resolver=context.contentResolver
        val folder=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
        val children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree))
        val name=CutOutputName.available(stem,existingNames(children,DocumentsContract.Document.COLUMN_DISPLAY_NAME),row.outputExtension)
        val uri=checkNotNull(DocumentsContract.createDocument(resolver,folder,row.outputMime,name)){
            "无法在所选文件夹创建文件，请检查目录权限或剩余空间。"
        }
        try{
            // The MP4 already has its metadata. SAF does not provide a MediaStore DATE_TAKEN setter.
            copyExport(f,uri,checkActive)
        }catch(e:Exception){
            runCatching{DocumentsContract.deleteDocument(resolver,uri)}
            throw e
        }
        return runCatching{
            resolver.query(uri,arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)
                ?.use{if(it.moveToFirst())it.getString(0) else null}
        }.getOrNull()?:name
    }

    private fun publish(f:File,stem:String,dates:CutExportMetadata.Dates,row:CutExportTask,checkActive:()->Unit):String{
        checkActive()
        val collection=if(row.exportVideo)MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val relativePath=(if(row.exportVideo)Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC)+"/CUT/"
        val name=CutOutputName.available(stem,existingNames(collection,MediaStore.MediaColumns.DISPLAY_NAME,
            "${MediaStore.MediaColumns.RELATIVE_PATH}=?",arrayOf(relativePath)),row.outputExtension)
        val info=ContentValues().apply{
            put(MediaStore.Video.Media.DISPLAY_NAME,name)
            put(MediaStore.Video.Media.MIME_TYPE,row.outputMime)
            put(MediaStore.Video.Media.RELATIVE_PATH,relativePath)
            put(MediaStore.Video.Media.IS_PENDING,1)
            if(row.exportVideo)put(MediaStore.Video.Media.DATE_TAKEN,dates.takenMs)
        }
        val resolver=context.contentResolver
        checkActive()
        val uri=checkNotNull(resolver.insert(collection,info))
        try{
            copyExport(f,uri,checkActive)
            dates.modifiedMs.let { modified ->
                runCatching{
                    resolver.query(uri,arrayOf(MediaStore.MediaColumns.DATA),null,null,null)
                        ?.use{q->if(q.moveToFirst())q.getString(0) else null}?.let{File(it).setLastModified(modified)}
                }
            }
            checkActive()
            // DATE_ADDED / DATE_MODIFIED are provider-indexed, not writable settings.
            // Publishing lets MediaStore scan the embedded date and owned file mtime.
            check(resolver.update(uri,ContentValues().apply{put(MediaStore.Video.Media.IS_PENDING,0)},null,null)==1)
        }catch(e:Exception){runCatching{resolver.delete(uri,null,null)};throw e}
        return name
    }

}
