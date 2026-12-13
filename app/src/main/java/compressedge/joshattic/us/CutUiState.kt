package compressedge.joshattic.us

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToLong

internal enum class CutTone(val label:String) { NEUTRAL("灰色"), BLUE_GRAY("蓝灰") }
internal fun cutStoredTone(value:String?):CutTone = CutTone.entries.firstOrNull{it.name==value}?:CutTone.NEUTRAL
internal enum class CutScreen { EMPTY, DECK, FILM, DETAILS, SETUP, REVIEW, QUEUE }
internal enum class CutTool(val label:String){ TRIM("修剪"), TRANSFORM("画面"), COLOR("调色"), AUDIO("音频") }
internal enum class CutMode(val unit:String,val max:Double) { RATE("Mbps",150.0), SIZE("MB",10000.0) }
internal enum class CutCodec(val label:String,val mime:String) {
    HEVC("H.265","video/hevc"), AVC("H.264","video/avc"), AV1("AV1","video/av01"), APV("APV","video/apv"),
    VP8("VP8","video/x-vnd.on2.vp8"), VP9("VP9","video/x-vnd.on2.vp9"),
    H263("H.263","video/3gpp"), MPEG4("MPEG-4 SP","video/mp4v-es")
}
internal enum class CutAudioMode(val label:String,val encodedMime:String?=null) {
    COPY("复制"), AAC("AAC","audio/mp4a-latm"), OPUS("Opus","audio/opus"), MUTE("静音")
}
internal enum class CutAudioRate(val label:String,val hz:Int?) {
    ORIGINAL("原采样率",null), KHZ_48("48 kHz",48_000), KHZ_44_1("44.1 kHz",44_100)
}
internal fun cutSelectableAudioRates(mode:CutAudioMode):List<CutAudioRate> = when(mode){
    CutAudioMode.AAC->CutAudioRate.entries
    CutAudioMode.OPUS->listOf(CutAudioRate.ORIGINAL,CutAudioRate.KHZ_48)
    else->emptyList()
}
internal fun cutAudioRateForMode(mode:CutAudioMode,rate:CutAudioRate):CutAudioRate = when {
    mode.encodedMime==null->CutAudioRate.ORIGINAL
    mode==CutAudioMode.OPUS&&rate==CutAudioRate.KHZ_44_1->CutAudioRate.KHZ_48
    else->rate
}
internal fun cutEncoderSampleRate(mode:CutAudioMode,rate:CutAudioRate,sourceHz:Int?):Int? {
    if(mode.encodedMime==null)return null
    val source=sourceHz?.takeIf{it>0}?:return null
    val requested=cutAudioRateForMode(mode,rate).hz
    val cap=minOf(requested?:source,source)
    val chosen=if(mode==CutAudioMode.OPUS)listOf(48_000,24_000,16_000,12_000,8_000).firstOrNull{it<=cap}
        else cap
    return chosen?.takeIf{it<source}
}
internal enum class CutQueuePhase { RUNNING, RESULT }
@Immutable
internal data class CutAudioInfo(val mime:String,val channels:Int?=null,val hz:Int?=null,val bits:Int?=null,val bps:Int?=null)
@Immutable
internal data class CutExportResult(
    val bytes:Long,val width:Int?,val height:Int?,val fps:Double?,val videoBps:Long?,
    val videoMime:String?,val audio:List<CutAudioInfo>?,val audioMode:CutAudioMode,val name:String,
    val sourceVideoBps:Long?=null,val durationMs:Long?=null,val container:CutContainer?=null
)
@Immutable
internal data class CutDir(val uri:Uri?=null,val label:String="Movies/CUT")
@Immutable
internal data class CutConfig(
    val name:String=CutOutputName.DEFAULT,val dir:CutDir=CutDir(),val edge:Int=0,
    val codec:CutCodec=CutCodec.HEVC,val mode:CutMode=CutMode.RATE,val keep:Boolean=true,
    val codecExplicit:Boolean=false,val ratePct:Float=70f,val sizePct:Float=70f,val rate:Double?=null,val size:Double?=null,
    val fps:Int=0,val audioMode:CutAudioMode=CutAudioMode.COPY,val audioKbps:Int=128,
    val audioSampleRate:CutAudioRate=CutAudioRate.ORIGINAL,val resumeAudioMode:CutAudioMode=CutAudioMode.COPY,
    val keepGps:Boolean=false,val keepCaptureTime:Boolean=true,val container:CutContainer=CutContainer.MP4,
    val customName:String?=null,val nameSeparator:String=CutOutputName.DEFAULT_SEPARATOR,
    val customWidth:Int?=null,val customHeight:Int?=null,val lockDimensions:Boolean=true,
    val exportVideo:Boolean=true
){
    fun withVideoEnabled(enabled:Boolean):CutConfig {
        if(!enabled)return copy(exportVideo=false)
        val modes=container.audioModes()
        val fallback=if(container==CutContainer.WEBM)CutAudioMode.OPUS else CutAudioMode.AAC
        return copy(exportVideo=true,audioMode=audioMode.takeIf{it in modes}?:fallback,
            resumeAudioMode=resumeAudioMode.takeIf{it in modes}?:fallback)
    }
    fun withAudioEnabled(enabled:Boolean):CutConfig = when{
        enabled&&audioMode==CutAudioMode.MUTE->copy(audioMode=resumeAudioMode.takeUnless{it==CutAudioMode.MUTE}?:CutAudioMode.COPY)
        !enabled&&audioMode!=CutAudioMode.MUTE->copy(audioMode=CutAudioMode.MUTE,resumeAudioMode=audioMode)
        else->this
    }
}
@Immutable
internal data class CutOverride(
    val name:String?=null,val dir:CutDir?=null,val edge:Int?=null,val codec:CutCodec?=null,
    val mode:CutMode?=null,val keep:Boolean?=null,val rate:Double?=null,val size:Double?=null,
    val fps:Int?=null,val audioMode:CutAudioMode?=null,val audioKbps:Int?=null,val audioSampleRate:CutAudioRate?=null
)
@Immutable
internal data class CutExportTask(
    val input:CutInput,val name:String,val dir:CutDir,val edge:Int,val codec:CutCodec,val mode:CutMode,
    val keep:Boolean,val limit:Double,val forceCodec:Boolean=false,
    val fps:Int=0,val audioMode:CutAudioMode=CutAudioMode.COPY,val audioKbps:Int=128,
    val audioSampleRate:CutAudioRate=CutAudioRate.ORIGINAL,val keepGps:Boolean=false,val keepCaptureTime:Boolean=true,val container:CutContainer=CutContainer.MP4,
    val customName:String?=null,val nameSeparator:String=CutOutputName.DEFAULT_SEPARATOR,
    val edit:CutClipEdit=CutClipEdit(),val customWidth:Int?=null,val customHeight:Int?=null,val lockDimensions:Boolean=true,
    val exportVideo:Boolean=true
){
    val outputExtension get()=if(exportVideo)container.ext else "m4a"
    val outputMime get()=if(exportVideo)container.mime else "audio/mp4"
    val hasOutputTrack get()=exportVideo||effectiveAudioMode!=CutAudioMode.MUTE
    val effectiveAudioMode get()=when{
        input.tracks?.isEmpty()==true->CutAudioMode.MUTE
        audioMode==CutAudioMode.COPY&&(edit.changedSpeed||edit.effectiveReverse)->if(container==CutContainer.WEBM)CutAudioMode.OPUS else CutAudioMode.AAC
        else->audioMode
    }
    val pitchCorrectionAvailable get()=edit.changedSpeed&&effectiveAudioMode!=CutAudioMode.MUTE&&
        (input.tracks?.isNotEmpty()==true||input.audioInfo?.isNotEmpty()==true||input.audioHz>0)
    val encoderAudioBps get()=if(effectiveAudioMode==CutAudioMode.OPUS)128_000 else audioKbps*1000
    val encoderSampleRate get()=cutEncoderSampleRate(effectiveAudioMode,audioSampleRate,input.audioInfo?.firstOrNull()?.hz?:input.audioHz.takeIf{it>0})
    val selectedOutputSampleRate get()=encoderSampleRate
    val dropFps get()=fps.takeIf{it>0&&!edit.changedSpeed&&(input.fps<=0.0||it<input.fps-.15)}?:0
    val canKeepAudioBytes get()=effectiveAudioMode==CutAudioMode.COPY||input.tracks?.isEmpty()==true
    val matchesCodec get()=input.videoMime==codec.mime
    val outputDurationMs get()=edit.outputDurationMs(input.durationMs)
    val outputFps get()=dropFps.takeIf{it>0}?.toDouble()?:input.fps*edit.effectiveSpeed
    val outputDimensions get()=if(edge==-1)cutCustomDimensions(input.width,input.height,customWidth,customHeight,lockDimensions)
        else ExportEstimator.dims(input,edge)
    val outputVideoMime get()=ExportEstimator.targetVideoMime(this)
    val sourceContainer get()=CutContainer.entries.firstOrNull{it.mime==input.mime}
}
internal sealed interface CutBatchEvent {
    val run:Int
    data class Notice(override val run:Int,val message:String):CutBatchEvent
    data class Progress(override val run:Int,val index:Int,val percent:Int,val bytes:Long):CutBatchEvent
    data class Source(override val run:Int,val index:Int,val epoch:Int):CutBatchEvent
    data class Frame(override val run:Int,val index:Int,val epoch:Int,val position:Double,val jpeg:ByteArray):CutBatchEvent
    data class Failed(override val run:Int,val index:Int,val message:String):CutBatchEvent
    data class Published(override val run:Int,val index:Int,val result:CutExportResult):CutBatchEvent
    data class Skipped(override val run:Int,val index:Int):CutBatchEvent
    data class Finished(override val run:Int,val cancelled:Boolean,val skipped:List<Int>,val message:String):CutBatchEvent
}
@Immutable
internal data class CutPreviewEvent(val generation:Long,val position:Long,val playing:Boolean,val seek:Long,val error:Boolean)
@Immutable
internal data class CutQueue(
    val id:Int,val tasks:List<CutExportTask>,val index:Int=0,val epoch:Int=-1,val percent:Int=0,
    val bytes:Long=0,val finished:Set<Int> = emptySet(),val skipped:Set<Int> = emptySet(),
    val frame:ByteArray?=null,val frameTime:Double=0.0,val error:String="",
    val phase:CutQueuePhase=CutQueuePhase.RUNNING,val results:Map<Int,CutExportResult> = emptyMap(),val summary:String=""
)
@Immutable
internal data class CutUiState(
    val clips:List<CutInput> = emptyList(),val focus:Int=0,val screen:CutScreen=CutScreen.EMPTY,
    val returnScreen:CutScreen=CutScreen.DECK,
    val list:Boolean=false,val columns:Int=2,
    val config:CutConfig=CutConfig(),val overrides:Map<String,CutOverride> = emptyMap(),
    val position:Map<String,Long> = emptyMap(),val playing:Boolean=false,val mounted:Boolean=false,
    val importing:Boolean=false,val imported:Int=0,val toImport:Int=0,val importSummary:CutImportSummary?=null,
    val queue:CutQueue?=null,val stopping:Boolean=false,val error:String="",val tone:CutTone=CutTone.NEUTRAL,
    val importGuide:Boolean=false,
    val previewMuted:Boolean=false,val reversePlaying:Boolean=false,val editTool:CutTool?=null,val staged:List<CutExportTask> = emptyList(),
    val edits:Map<String,CutClipEdit> = emptyMap(),val poolSort:CutPoolSort=CutPoolSort.IMPORT
) {
    val current get()=clips.getOrNull(focus)
    val canStageExport get()=clips.isNotEmpty()&&(config.exportVideo||clips.any{
        ExportEstimator.effective(this,it).hasOutputTrack
    })
    val hasRetimedClips get()=clips.any{edits[it.id]?.changedSpeed==true}
    fun withImportedClips(result:List<CutInput>,guideSeen:Boolean):CutUiState=when{
        result.isEmpty()->this
        clips.isEmpty()->copy(focus=0,clips=result,screen=CutScreen.DECK,error="",importGuide=!guideSeen)
        else->copy(clips=clips+result,error="")
    }
    /** Done clears the temporary workbench, not the user's files or export preferences. */
    fun finishExportSession():CutUiState =
        if(queue?.phase!=CutQueuePhase.RESULT)this else copy(
            clips=emptyList(),focus=0,screen=CutScreen.EMPTY,returnScreen=CutScreen.DECK,
            overrides=emptyMap(),position=emptyMap(),playing=false,mounted=false,reversePlaying=false,
            importing=false,imported=0,toImport=0,importSummary=null,queue=null,stopping=false,error="",
            importGuide=false,editTool=null,staged=emptyList(),edits=emptyMap()
        )

    fun withPoolView(showSourceData:Boolean):CutUiState =
        if(screen in listOf(CutScreen.FILM,CutScreen.QUEUE)&&list!=showSourceData)copy(list=showSourceData) else this

    /** Removes workbench references only; never writes to the underlying media URI. */
    fun withRemovedPoolClips(ids:Set<String>):CutUiState {
        if(screen!=CutScreen.FILM||editTool!=null||stopping||queue?.phase==CutQueuePhase.RUNNING||ids.isEmpty())return this
        val removed=clips.asSequence().filter{it.id in ids}.map{it.id}.toSet()
        if(removed.isEmpty())return this
        val remaining=clips.filterNot{it.id in removed}
        // Preserve the current clip by identity, or select the next surviving clip at its old slot.
        val activeRetained=current?.id?.let{it !in removed}==true
        val nextFocus=clips.take(focus.coerceIn(0,clips.size)).count{it.id !in removed}
            .coerceIn(0,(remaining.size-1).coerceAtLeast(0))
        return copy(clips=remaining,focus=nextFocus,screen=if(remaining.isEmpty())CutScreen.EMPTY else screen,
            returnScreen=if(remaining.isEmpty())CutScreen.DECK else returnScreen,
            overrides=overrides-removed,position=position-removed,edits=edits-removed,
            playing=activeRetained&&playing,mounted=activeRetained&&mounted,reversePlaying=activeRetained&&reversePlaying,
            queue=null,staged=emptyList(),error=if(activeRetained)error else "",
            importGuide=remaining.isNotEmpty()&&importGuide)
    }
}
internal class CutViewModel:ViewModel(){
    private val live=MutableStateFlow(CutUiState())
    val state=live.asStateFlow()
    val now get()=live.value
    fun edit(change:(CutUiState)->CutUiState)=live.update(change)

}
internal fun cutApplyBatchEvent(s:CutUiState,e:CutBatchEvent):CutUiState {
    val q=s.queue?:return s
    if(q.id!=e.run||q.phase==CutQueuePhase.RESULT||(s.stopping&&e !is CutBatchEvent.Finished))return s
    return when(e){
        is CutBatchEvent.Notice->s.copy(screen=CutScreen.SETUP,queue=null,stopping=false,error=e.message)
        is CutBatchEvent.Finished->if(e.cancelled||s.stopping)s.copy(screen=CutScreen.SETUP,queue=null,stopping=false)
            else s.copy(queue=q.copy(phase=CutQueuePhase.RESULT,summary=e.message,error="",frame=null))
        is CutBatchEvent.Published->s.copy(queue=q.copy(results=q.results+(e.index to e.result),finished=q.finished+e.index))
        is CutBatchEvent.Progress->s.copy(queue=q.copy(index=e.index,percent=e.percent,bytes=e.bytes,error="",
            frame=if(e.index!=q.index)null else q.frame,frameTime=if(e.index!=q.index)0.0 else q.frameTime))
        is CutBatchEvent.Source->s.copy(queue=q.copy(index=e.index,epoch=e.epoch,frame=null,frameTime=0.0,percent=0,bytes=0))
        is CutBatchEvent.Frame->if(e.index==q.index&&e.epoch==q.epoch&&e.index !in q.finished)
            s.copy(queue=q.copy(frame=e.jpeg,frameTime=e.position)) else s
        is CutBatchEvent.Failed->s.copy(queue=q.copy(index=e.index,error=e.message))
        is CutBatchEvent.Skipped->s.copy(queue=q.copy(skipped=q.skipped+e.index,error=""))
    }
}

internal data class CutRatePlan(val sourceBps:Long?,val targetBps:Long,val sourceEstimated:Boolean){
    val reduced:Boolean get()=sourceBps?.let{targetBps<it}==true
}

internal object ExportEstimator {
    val edges=listOf(0 to "复制",2160 to "4K",1530 to "2.7K",1440 to "2K",1080 to "1080P",720 to "720P",480 to "480P")
    fun source(c:CutInput,m:CutMode)=when(m){
        CutMode.SIZE->c.size/1e6
        CutMode.RATE->if(c.videoBps>0)c.videoBps/1e6 else if(c.durationMs>0)c.size*8.0/c.durationMs/1000 else 0.0
    }
    fun scale(clips:List<CutInput>,m:CutMode)=(clips.maxOfOrNull{source(it,m)}?:.1).coerceIn(.1,m.max)
    fun cap(c:CutConfig,clips:List<CutInput>,m:CutMode)=
        if(m==CutMode.RATE)c.rate?:rounded(scale(clips,m)*c.ratePct/100,m) else c.size?:rounded(scale(clips,m)*c.sizePct/100,m)
    fun rounded(v:Double,m:CutMode)=(round(v*10)/10).coerceIn(.1,m.max)
    fun globalTask(s:CutUiState,c:CutInput)=effective(s.copy(overrides=emptyMap()),c)
    // Legacy pure merge kept for regression tests; 0.5.7 UI and batch use globalTask only.
    fun effective(s:CutUiState,c:CutInput):CutExportTask{
        val o=s.overrides[c.id];val g=s.config;val mode=o?.mode?:g.mode
        return CutExportTask(c,o?.name?:g.name,o?.dir?:g.dir,o?.edge?:g.edge,o?.codec?:g.codec,mode,o?.keep?:g.keep,
            (if(mode==CutMode.RATE)o?.rate else o?.size)?:cap(g,s.clips,mode),o?.codec!=null||g.codecExplicit,
            if(s.hasRetimedClips)0 else o?.fps?:g.fps,
            o?.audioMode?:g.audioMode,o?.audioKbps?:g.audioKbps,o?.audioSampleRate?:g.audioSampleRate,
            g.keepGps,g.keepCaptureTime,if(g.exportVideo)g.container else CutContainer.MP4,g.customName,g.nameSeparator,
            (s.edits[c.id]?:CutClipEdit()).normalized(c.durationMs*1000L),g.customWidth,g.customHeight,g.lockDimensions,
            g.exportVideo)
    }
    fun resolutionOptions(clips:List<CutInput>):List<Pair<Int,String>> =
        listOf(-1 to "自定义",0 to "复制")+cutResolutionPresets.filter{preset->
            clips.isNotEmpty()&&clips.all{it.width>0&&it.height>0&&
                minOf(it.width,it.height)>=preset.short&&maxOf(it.width,it.height)>=preset.long}&&
                clips.any{dims(it,preset.id)!=(it.width to it.height)}&&
                (preset.id!=CUT_CINEMA_4K||clips.any{dims(it,preset.id)!=dims(it,2160)})
        }.map{it.id to it.label}

    fun dims(c:CutInput,edge:Int):Pair<Int,Int> = cutResolutionPresetDims(c.width,c.height,edge)
    fun audioBudget(t:CutExportTask):Int=when{
        t.effectiveAudioMode==CutAudioMode.MUTE -> 0
        t.effectiveAudioMode.encodedMime!=null -> t.encoderAudioBps
        else -> t.input.audioInfo.orEmpty().sumOf{it.bps?:160_000}.takeIf{it>0}?:160_000
    }
    fun ratePlan(t:CutExportTask,measuredSourceBps:Long?=null):CutRatePlan{
        if(!t.exportVideo)return CutRatePlan(null,0L,false)
        val c=t.input
        val known=measuredSourceBps?.takeIf{it>0}?:c.videoBps.takeIf{it>0}
        val from=known?:source(c,CutMode.RATE).takeIf{it>0}?.let{(it*1e6).roundToLong()}
        val duration=(t.outputDurationMs/1000.0).coerceAtLeast(.05)
        val requested=if(t.mode==CutMode.RATE)t.limit else t.limit*8/duration*.91-audioBudget(t)/1e6
        val bounded=(requested.coerceIn(.07,150.0)*1e6).roundToLong()
        return CutRatePlan(from,minOf(bounded,from?:Long.MAX_VALUE),known==null&&from!=null)
    }
    fun rate(t:CutExportTask)=ratePlan(t).targetBps/1e6
    fun estimatedBytes(t:CutExportTask)=(estimate(t)*1e6).roundToLong()
    private fun likelyCopy(t:CutExportTask):Boolean{
        val c=t.input
        return t.container==CutContainer.MP4&&t.keep&&t.canKeepAudioBytes&&!t.edit.needsVideoEdit&&t.dropFps==0&&
            (!t.forceCodec||t.matchesCodec)&&t.outputDimensions==(c.width to c.height)&&c.mime=="video/mp4"&&
            source(c,t.mode) in .00001..t.limit
    }
    fun targetVideoMime(t:CutExportTask):String? {
        if(!t.exportVideo)return null
        val c=t.input
        val remux=t.container==CutContainer.MP4&&t.mode==CutMode.RATE&&!t.edit.needsVideoEdit&&
            t.dropFps==0&&t.outputDimensions==(c.width to c.height)&&c.videoMime in setOf("video/avc","video/hevc")&&
            (!t.forceCodec||t.matchesCodec)&&source(c,t.mode) in .00001..t.limit
        return if(likelyCopy(t)||remux)c.videoMime else t.codec.mime
    }
    fun estimate(t:CutExportTask):Double{
        if(!t.exportVideo)return audioBudget(t)*t.outputDurationMs/8e9
        val c=t.input
        if(likelyCopy(t))return c.size/1e6
        val guess=(rate(t)+audioBudget(t)/1e6)*t.outputDurationMs/8000.0
        return if(t.mode==CutMode.SIZE)minOf(t.limit,guess) else guess
    }
    fun preview(t:CutExportTask,index:Int):String{
        val c=t.input;val (w,h)=if(t.exportVideo)t.outputDimensions else 0 to 0
        val audio=when{t.effectiveAudioMode==CutAudioMode.MUTE->"mute"; t.effectiveAudioMode.encodedMime!=null->t.effectiveAudioMode.label; c.tracks==null->"unknown";else->"audio"+if(c.audioHz>0)"_${c.audioHz/1000.0}kHz" else ""}
        val codec=if(!t.exportVideo)"audio" else
            CutCodec.entries.firstOrNull{it.mime==t.outputVideoMime}?.label?.replace(".","")?:t.codec.label.replace(".","")
        return CutOutputName.stem(t.name,CutOutputName.Values(c.name,codec,w,h,if(t.exportVideo)t.outputFps else 0.0,
            ratePlan(t).targetBps,audio,t.outputDurationMs,index,LocalDateTime.now(),capturedAt=c.recordedAt),t.customName,t.nameSeparator)+".${t.outputExtension}"
    }
    fun num(value:Double)=String.format(Locale.ROOT,"%.1f",value)
    fun mb(value:Double)=if(value>=1000)num(value/1000)+" GB" else num(value)+" MB"
    fun clock(ms:Long):String {val s=(ms/1000).coerceAtLeast(0);return if(s>=3600) String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60)
        else String.format(Locale.ROOT,"%02d:%02d",s/60,s%60)}
}

private const val CUT_CINEMA_4K=-2
private data class CutResolutionPreset(val id:Int,val label:String,val long:Int,val short:Int)
private val cutResolutionPresets=listOf(
    CutResolutionPreset(3456,"6K",6144,3456),
    CutResolutionPreset(CUT_CINEMA_4K,"C4K",4096,2160),
    CutResolutionPreset(2160,"UHD",3840,2160),
    CutResolutionPreset(1530,"2.7K",2704,1530),
    CutResolutionPreset(1440,"QHD",2560,1440),
    CutResolutionPreset(1080,"FHD",1920,1080),
    CutResolutionPreset(720,"HD",1280,720),
    CutResolutionPreset(480,"SD",854,480)
)

internal fun cutResolutionOptionLabel(id:Int):String = when(id){
    -1->"自定义"
    else->cutResolutionPresets.firstOrNull{it.id==id}?.label?:"复制"
}

internal fun cutResolutionPresetDims(width:Int,height:Int,id:Int):Pair<Int,Int>{
    if(width<2||height<2)return width to height
    val cap=cutResolutionPresets.firstOrNull{it.id==id}
    val short=minOf(width,height)
    val long=maxOf(width,height)
    val scale=when{
        cap!=null->minOf(cap.short.toDouble()/short,cap.long.toDouble()/long,1.0)
        id>0->minOf(id.toDouble()/short,1.0)
        else->1.0
    }
    if(scale>=1.0)return width to height
    fun even(value:Int)=(floor(value*scale/2+.00001).toInt()*2).coerceAtLeast(2)
    return even(width) to even(height)
}

/** Standard tiers label the short edge in either orientation; nonstandard sizes stay exact. */
internal fun cutExportedResolutionLabel(width:Int,height:Int):String =
    ExportEstimator.edges.firstOrNull{it.first>0&&it.first==minOf(width,height)}?.second?:"${width}×${height}"
