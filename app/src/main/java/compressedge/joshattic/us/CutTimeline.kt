package compressedge.joshattic.us

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

internal const val CUT_SHORT_FRAME_INDEX_MS=20L*60*1_000

/** The playhead always stays at the viewport center. The ruler and strip may
 * leave empty space at the start or end; they never displace the playhead. */
internal class CutContinuousViewport(width:Double,zoom:Double,duration:Long,positionMs:Double){
    private val width=width.coerceAtLeast(1.0)
    private val duration=duration.coerceAtLeast(1).toDouble()
    private val fitWidth=this.width*.94
    val pixelsPerMs=fitWidth*zoom.coerceAtLeast(1.0)/this.duration
    val playheadX=this.width/2.0
    private val origin=playheadX-positionMs.coerceIn(0.0,this.duration)*pixelsPerMs
    val startMs:Double get()=time(0.0)
    val endMs:Double get()=time(width)
    fun x(timeMs:Double)=origin+timeMs*pixelsPerMs
    fun time(x:Double)=((x-origin)/pixelsPerMs).coerceIn(0.0,duration)
    fun drag(fromMs:Double,deltaX:Double)=(fromMs-deltaX/pixelsPerMs).coerceIn(0.0,duration)
}

private val majorIntervals=longArrayOf(1_000L,5_000L,10_000L,60_000L,600_000L,3_600_000L)
internal fun cutTimelineMajorInterval(pixelsPerMs:Double,spacingPx:Double):Long=
    majorIntervals.firstOrNull{it*pixelsPerMs>=spacingPx}?:majorIntervals.last()

internal fun cutMaximumTimelineZoom(duration:Long,fps:Double,widthDp:Double):Double{
    val sourceFps=fps.takeIf{it.isFinite()&&it in 1.0..300.0}?:30.0
    return (duration.coerceAtLeast(1)*sourceFps/1000.0*14.0/(widthDp.coerceAtLeast(1.0)*.94))
        .coerceIn(1.0,200_000.0)
}

internal fun cutContinuousZoom(current:Double,multiplier:Float,maximum:Double):Double=
    ((current.takeIf{it.isFinite()}?:1.0)*(multiplier.takeIf{it.isFinite()&&it>0f}?:1f))
        .coerceIn(1.0,maximum.coerceAtLeast(1.0))

internal fun cutRulerClock(ms:Long,hours:Boolean):String{
    val total=ms.coerceAtLeast(0L)/1_000
    return if(hours)String.format(Locale.ROOT,"%d:%02d:%02d",total/3_600,total/60%60,total%60)
        else String.format(Locale.ROOT,"%02d:%02d",total/60,total%60)
}

/** No track zoom, thumbnail loading, or magnetic frame snapping on the source viewer. */
@Composable
internal fun Timeline(a:CutActivity,s:CutUiState,c:CutInput,interactive:Boolean,suspended:Boolean=false,
                      fullscreen:Boolean=false,sharesBottomRule:Boolean=false,
                      externalSeek:()->Long?={null},onPlay:(Long?)->Unit={a.forward(gesture=false)}){
    val sourceDuration=c.durationMs.coerceAtLeast(1L)
    val edit=s.edits[c.id]?.takeIf{it.needsVideoEdit}?.normalized(sourceDuration*1_000L)
    val startUs=edit?.startUs?:0L
    val endUs=edit?.endUs?:sourceDuration*1_000L
    val speed=edit?.effectiveSpeed?.toDouble()?:1.0
    val projection=edit?.let{CutTransportProjection(startUs,endUs,speed,it.effectiveReverse)}
    val duration=projection?.durationMs?:sourceDuration
    val modelPosition=s.position[c.id]?:0L
    var local by remember(c.id,edit){mutableDoubleStateOf(-1.0)}
    var displayed by remember(c.id){mutableDoubleStateOf(modelPosition.toDouble())}
    var frames by remember(c.id){mutableStateOf<CutFrameIndex?>(null)}
    var indexAttempted by remember(c.id){mutableStateOf(false)}
    val loadIndex=sourceDuration<=CUT_SHORT_FRAME_INDEX_MS&&!suspended&&s.mounted
    val active=interactive&&!suspended
    val dragging by remember(c.id,edit){derivedStateOf{local>=0.0}}
    val isReverse by rememberUpdatedState(s.reversePlaying)
    val pausedMs by rememberUpdatedState(modelPosition)
    val seekOutside by rememberUpdatedState(externalSeek)
    fun retainedFirstUs()=frames?.let{
        val at=it.frameAt(startUs)
        it.timeUs(if(it.timeUs(at)<startUs)at+1 else at)
    }?:startUs
    fun retainedLastUs()=frames?.let{it.timeUs(it.frameAt(endUs-1L))}
        ?:if(edit?.endUs!=null)(endUs-(1_000_000.0/(c.fps.takeIf{it>0.0}?:30.0)).roundToLong()).coerceAtLeast(startUs)
        else cutLastTimelineDecodeMs(sourceDuration,c.fps)*1_000L
    fun sourcePosition()=(seekOutside()?.toDouble()?:when{
        isReverse->a.reverseShown?.ptsUs?.div(1_000.0)?:pausedMs.toDouble()
        else->displayed
    }).coerceIn(0.0,sourceDuration.toDouble())
    fun position():Double {
        if(local>=0.0)return local
        val ms=sourcePosition()
        return projection?.elapsedMs(ms,retainedFirstUs(),retainedLastUs())?:ms
    }
    fun mapSource(ms:Double):Long =
        projection?.seekSourceMs(ms,retainedFirstUs(),retainedLastUs())
            ?:ms.roundToLong().coerceIn(0L,sourceDuration)
    val timecode=remember(a,c.id,c.fps,duration,edit){
        derivedStateOf(structuralEqualityPolicy()){
            cutTransportTimecode(position(),if(edit!=null)c.fps*speed else c.fps,frames.takeIf{edit==null})
        }
    }
    val timecodeSeconds=remember(c.id,duration,edit){
        derivedStateOf(structuralEqualityPolicy()){(position()/1_000.0).toLong()}
    }
    fun lastDecodeFrame()=frames?.let{it.targetMillis(it.count-1)}
        ?:cutLastTimelineDecodeMs(sourceDuration,c.fps)

    LaunchedEffect(c.id,loadIndex){
        if(loadIndex&&!indexAttempted){
            frames=cutReadFrameIndex(a,c.uri)
            indexAttempted=true
        }
    }
    LaunchedEffect(c.id,s.mounted,s.playing,s.reversePlaying,suspended,dragging){
        if(!s.mounted||!s.playing||s.reversePlaying||suspended||dragging)return@LaunchedEffect
        displayed=(a.timelinePosition(c.id)?:modelPosition).toDouble()
        var lastNanos=0L
        while(true)withFrameNanos{ now->
            if(local<0.0){
                val elapsed=if(lastNanos==0L)0L else now-lastNanos
                displayed=cutDisplayClock(displayed,elapsed,a.timelinePosition(c.id)?.toDouble(),
                    a.timelineSpeed(),sourceDuration,a.timelineAdvancing())
            }
            lastNanos=now
        }
    }
    LaunchedEffect(c.id,s.playing,s.reversePlaying,modelPosition,dragging){
        if(!s.playing&&!s.reversePlaying&&!dragging)
            displayed=modelPosition.coerceIn(0L,sourceDuration).toDouble()
    }
    val scrub=if(active)Modifier.pointerInput(c.id,duration,edit){
        awaitEachGesture{
            val down=awaitFirstDown(requireUnconsumed=false)
            val start=position()
            val tracker=VelocityTracker()
            tracker.addPosition(down.uptimeMillis,down.position)
            var target=start
            fun at(x:Float):Double = cutScrubPosition(x.toDouble(),size.width.toDouble(),duration)
            fun finish(commit:Boolean){
                val final=if(commit)target else start
                val ms=mapSource(final)
                displayed=ms.toDouble()
                a.finishScrub(c.id,ms,if(edit==null&&ms==sourceDuration)lastDecodeFrame() else null)
                local=-1.0
            }
            down.consume()
            local=at(down.position.x)
            a.beginScrub(c.id,frameAccurate=true)
            target=local
            a.previewScrub(c.id,mapSource(target),fast=false)
            var finished=false
            try{
                while(true){
                    val event=awaitPointerEvent()
                    val change=event.changes.firstOrNull{it.id==down.id}?:break
                    if(change.isConsumed)break
                    if(change.changedToUpIgnoreConsumed()){
                        target=at(change.position.x)
                        change.consume()
                        finished=true
                        finish(true)
                        break
                    }
                    if(!change.pressed)break
                    tracker.addPosition(change.uptimeMillis,change.position)
                    target=at(change.position.x)
                    local=target
                    val fast=abs(tracker.calculateVelocity().x)>680.dp.toPx()
                    a.previewScrub(c.id,mapSource(target),fast=fast)
                    change.consume()
                }
            }finally{if(!finished)finish(false)}
        }
    }else Modifier
    val paint=LocalCutPalette.current
    Column(Modifier.fillMaxSize().background(if(fullscreen)Color.Transparent else paint.preview)
        .cutTopRule(paint.divider).then(if(sharesBottomRule)Modifier else Modifier.drawWithContent{
            drawContent()
            val y=(size.height-.5.dp.toPx()).coerceAtLeast(0f)
            drawLine(paint.divider,Offset(0f,y),Offset(size.width,y),1.dp.toPx())
        })){
        val progressSecond by timecodeSeconds
        Canvas(Modifier.fillMaxWidth().height(19.dp).then(scrub).semantics{
            contentDescription="播放进度"
            stateDescription=ExportEstimator.clock(progressSecond*1_000L)+" / "+ExportEstimator.clock(duration)
        }){
            val endpoint=(size.width*position()/duration).toFloat()
            val y=size.height/2
            val track=1.dp.toPx()
            drawLine(paint.outline,Offset(0f,y),Offset(size.width,y),track)
            val thumbWidth=4.dp.toPx().coerceAtMost(size.width)
            val thumbHeight=10.dp.toPx().coerceAtMost(size.height)
            val x=(endpoint-thumbWidth/2).coerceIn(0f,(size.width-thumbWidth).coerceAtLeast(0f))
            drawRoundRect(if(paint.light)paint.ink else Color.White,Offset(x,y-thumbHeight/2),
                Size(thumbWidth,thumbHeight),CornerRadius(.65.dp.toPx()))
        }
        Box(Modifier.fillMaxWidth().height(12.dp),contentAlignment=Alignment.Center){
            CutTransportReadout(timecode)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)){
            // Reserve identical flanks so the pause glyph stays precisely on the screen center.
            val flank=cutBarFlank(maxWidth)
            val transportWidth=(maxWidth-flank*2).coerceAtLeast(0.dp)
            val button=transportWidth/5
            val outerButton=minOf(38.dp,flank/2)
            Box(Modifier.fillMaxSize()){
                Row(Modifier.align(Alignment.CenterStart).width(flank).fillMaxHeight(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
                    TransportButton(if(s.previewMuted)TransportMark.Mute else TransportMark.Volume,
                        if(s.previewMuted)"取消静音" else "静音",active,outerButton,selected=s.previewMuted){a.togglePreviewMute()}
                    if(!fullscreen)Box(Modifier.width(outerButton).fillMaxHeight().semantics{contentDescription="调色（预留）"},
                        contentAlignment=Alignment.Center){TransportIcon(TransportMark.Palette,paint.sub)}
                }
                Row(Modifier.align(Alignment.Center).fillMaxHeight(),verticalAlignment=Alignment.CenterVertically){
                    TransportButton(TransportMark.First,"第一帧",active,button){
                        val target=mapSource(0.0)
                        displayed=target.toDouble()
                        a.seekPreviewFrame(c.id,target)
                    }
                    TransportButton(TransportMark.Back,"倒放",active,button,selected=s.reversePlaying){a.startReverse()}
                    TransportButton(TransportMark.Pause,"暂停",active,button){a.pauseTransport(gesture=false)}
                    TransportButton(TransportMark.Play,"播放",active,button,selected=s.playing){
                        onPlay(retainedLastUs().takeIf{edit!=null&&frames!=null})
                    }
                    TransportButton(TransportMark.Last,"片尾",active,button){
                        val target=mapSource(duration.toDouble())
                        displayed=target.toDouble()
                        a.seekPreviewFrame(c.id,target,lastDecodeFrame().takeIf{edit==null})
                    }
                }
                if(fullscreen||cutAllowsFullscreen(s.screen)&&s.editTool==null)
                    Box(Modifier.align(Alignment.CenterEnd).width(flank).fillMaxHeight(),contentAlignment=Alignment.Center){
                        TransportButton(if(fullscreen)TransportMark.ExitFullscreen else TransportMark.Fullscreen,
                            if(fullscreen)"退出全屏" else "全屏播放",active,flank){a.setFullscreen(!fullscreen)}
                    }
            }
        }
    }
}

@Composable
private fun CutTransportReadout(time:State<String>){
    val palette=LocalCutPalette.current
    val code=time.value
    Layout(content={
        Text(code.substringBeforeLast(':'),color=if(palette.light)palette.ink else Color.White,
            style=TextStyle(fontFeatureSettings="'tnum'"),fontFamily=FontFamily.Monospace,fontSize=9.sp,lineHeight=11.sp,maxLines=1,softWrap=false)
        Text(":"+code.substringAfterLast(':'),color=palette.sub,
            style=TextStyle(fontFeatureSettings="'tnum'"),fontFamily=FontFamily.Monospace,fontSize=7.sp,lineHeight=9.sp,maxLines=1,softWrap=false)
    },modifier=Modifier.fillMaxSize()){measurables,constraints->
        val loose=constraints.copy(minWidth=0,minHeight=0)
        val main=measurables[0].measure(loose)
        val frames=measurables[1].measure(loose)
        val width=constraints.maxWidth
        val height=constraints.maxHeight
        val mainX=(width-main.width)/2
        val mainY=(height-main.height)/2
        val first=main[FirstBaseline]
        val second=frames[FirstBaseline]
        val framesY=if(first!=Int.MIN_VALUE&&second!=Int.MIN_VALUE)mainY+first-second else (height-frames.height)/2
        layout(width,height){
            // Only the HH:MM:SS block is centered. The frame count never shifts its midpoint.
            main.place(mainX,mainY)
            frames.place(mainX+main.width,framesY)
        }
    }
}

private enum class TransportMark{ Palette,First,Back,Play,Pause,Last,Volume,Mute,Fullscreen,ExitFullscreen }

@Composable
private fun TransportButton(mark:TransportMark,label:String,active:Boolean,width:androidx.compose.ui.unit.Dp,selected:Boolean=false,onClick:()->Unit){
    val press=rememberCutPress(riseMs=0,holdMs=65L,fadeMs=65)
    val palette=LocalCutPalette.current
    val base=if(selected)palette.accent else palette.sub
    val highlight=if(palette.light)palette.ink else Color.White
    Box(Modifier.width(width).fillMaxHeight().semantics{contentDescription=label}
        .cutTouch(press,enabled=active,onClick=onClick),contentAlignment=Alignment.Center){
        TransportIcon(mark,lerp(base,highlight,press.glow))
    }
}

@Composable
private fun TransportIcon(mark:TransportMark,color:Color){
    Canvas(Modifier.size(22.dp)){
        val u=size.width/24f
        val stroke=1.5.dp.toPx()
        fun p(x:Float,y:Float)=Offset(x*u,y*u)
        fun line(x:Float,y:Float,a:Float,b:Float)=drawLine(color,p(x,y),p(a,b),stroke,StrokeCap.Round)
        fun triangle(left:Boolean,x:Float=7f,w:Float=11f){
            val edge=if(left)x+w else x
            val tip=if(left)x else x+w
            drawPath(Path().apply{
                moveTo(edge*u,5f*u);lineTo(edge*u,19f*u);lineTo(tip*u,12f*u);close()
            },color)
        }
        when(mark){
            TransportMark.First->{triangle(true,5f,8f);triangle(true,13f,8f);line(3f,5f,3f,19f)}
            TransportMark.Back->triangle(true)
            TransportMark.Play->triangle(false)
            TransportMark.Pause->drawRect(color,p(6.5f,6.5f),Size(11f*u,11f*u))
            TransportMark.Last->{triangle(false,3f,8f);triangle(false,11f,8f);line(21f,5f,21f,19f)}
            TransportMark.Fullscreen,TransportMark.ExitFullscreen->{
                val inward=mark==TransportMark.ExitFullscreen
                val from=if(inward)10f else 4f
                val to=if(inward)4f else 10f
                fun corner(xSign:Float,ySign:Float){
                    fun flip(value:Float,sign:Float)=12f+(value-12f)*sign
                    val x=flip(from,xSign)
                    val y=flip(from,ySign)
                    line(x,y,flip(to,xSign),y)
                    line(x,y,x,flip(to,ySign))
                }
                corner(1f,1f);corner(-1f,1f);corner(1f,-1f);corner(-1f,-1f)
            }
            TransportMark.Palette->{
                drawPath(Path().apply{
                    moveTo(20f*u,10f*u)
                    cubicTo(20f*u,4f*u,13f*u,2f*u,8f*u,4.5f*u)
                    cubicTo(1f*u,7f*u,2f*u,18f*u,9f*u,20f*u)
                    cubicTo(15f*u,22f*u,16f*u,19f*u,15f*u,17f*u)
                    cubicTo(13f*u,13f*u,20f*u,15f*u,20f*u,10f*u)
                    close()
                },color,style=Stroke(stroke))
                drawCircle(color,1f*u,p(7.7f,10f));drawCircle(color,1f*u,p(11.4f,7f))
                drawCircle(color,1f*u,p(15.8f,8.9f))
            }
            TransportMark.Volume,TransportMark.Mute->{
                drawPath(Path().apply{
                    moveTo(3f*u,9f*u);lineTo(7f*u,9f*u);lineTo(12f*u,5f*u)
                    lineTo(12f*u,19f*u);lineTo(7f*u,15f*u);lineTo(3f*u,15f*u);close()
                },color,style=Stroke(stroke))
                if(mark==TransportMark.Mute){line(16f,9f,21f,15f);line(21f,9f,16f,15f)}
                else drawPath(Path().apply{
                    moveTo(16f*u,7f*u);quadraticTo(22f*u,12f*u,16f*u,17f*u)
                },color,style=Stroke(stroke,cap=StrokeCap.Round))
            }
        }
    }
}
