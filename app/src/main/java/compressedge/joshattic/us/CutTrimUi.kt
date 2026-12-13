@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package compressedge.joshattic.us

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val TrimCoral=Color(0xffe64b3d)
private val TrimEdge=Color(0xff141414)
private val TrimCardShape=RoundedCornerShape(12.dp)
private val TrimScaleShape=RoundedCornerShape(10.dp)
private val TrimPointerGlow=listOf(TrimCoral.copy(alpha=.26f),TrimCoral.copy(alpha=0f))
private const val Million=1_000_000L

/** Small UI fallback for sources without a readable frame index. All supported sources
 * prefer the actual video presentation timestamps, including variable-frame-rate input. */
private class TrimMarks(private val exact:CutFrameIndex?,private val duration:Long,fps:Double){
    val frameUs=Million/(fps.takeIf{it.isFinite()&&it in 1.0..300.0}?:30.0)
    val count=(exact?.let{it.frameAt(duration-1)+1}?:ceil(duration/frameUs).toInt()).coerceAtLeast(1)
    fun at(index:Int):Long=when{
        index>=count->duration
        index<=0->(exact?.timeUs(0)?:0L).coerceIn(0L,duration-1)
        else->(exact?.timeUs(index)?:((frameUs*index).roundToLong())).coerceIn(0L,duration-1)
    }
    fun nearest(us:Long):Int{
        val t=us.coerceIn(0L,duration)
        return (exact?.nearestFrame(t)?:(t/frameUs).roundToInt()).coerceIn(0,count-1)
    }
    fun nearestBoundary(us:Long):Int{
        val t=us.coerceIn(0L,duration)
        val nearest=nearest(t)
        return if(duration-t<=abs(t-at(nearest)))count else nearest
    }
    fun atOrBefore(us:Long):Int=(exact?.frameAt(us)?:floor(us/frameUs).toInt()).coerceIn(0,count-1)
}

private fun decimal(value:Double)=String.format(Locale.ROOT,"%.2f",value)

@Composable
internal fun CutTrimContent(a:CutActivity,s:CutUiState,c:CutInput,active:Boolean){
    val edit=s.edits[c.id]?:CutClipEdit()
    val duration=(c.durationMs*1000L).coerceAtLeast(1L)
    val index by produceState<CutFrameIndex?>(null,c.id,active){
        if(active)value=cutReadFrameIndex(a,c.uri)
    }
    val marks=remember(index,duration,c.fps){TrimMarks(index,duration,c.fps)}
    var position by remember(c.id){mutableLongStateOf(((s.position[c.id]?:0L)*1000L).coerceIn(0L,duration))}
    var touching by remember(c.id){mutableStateOf(false)}
    var anchor by remember(c.id,active){mutableStateOf<Long?>(null)}
    var draftEnd by remember(c.id,active){mutableStateOf<Long?>(null)}
    val playerPosition=s.position[c.id]?:0L
    LaunchedEffect(s.playing,c.id,active,touching){
        if(active&&s.playing&&!touching)while(true)withFrameNanos{
            position=((a.timelinePosition(c.id)?:a.model.now.position[c.id]?:0L)*1000L).coerceIn(0L,duration)
        }
    }
    LaunchedEffect(playerPosition,s.playing,touching){
        if(!s.playing&&!touching&&abs(playerPosition*1000L-position)>=1000L)position=(playerPosition*1000L).coerceIn(0L,duration)
    }
    fun onChange(next:CutClipEdit){a.setClipEdit(c.id,next)}
    val start=edit.startUs.coerceIn(0L,duration)
    val end=(edit.endUs?:duration).coerceIn(start,duration)
    val span=(end-start).coerceAtLeast(1L)
    val thumbs by produceState<List<ImageBitmap?>>(emptyList(),c.id,active){
        value=emptyList()
        if(active){
            val bytes=a.timeline(c)
            value=withContext(Dispatchers.Default){bytes.map{img->
                img?.let{runCatching{android.graphics.BitmapFactory.decodeByteArray(it,0,it.size)}.getOrNull()}?.asImageBitmap()
            }}
        }
    }
    fun applySelection(next:CutClipEdit,landAt:Long){
        position=landAt
        a.commitTrimEdit(c.id,next,landAt)
    }
    fun hitFlag(at:Long){
        if(!active)return
        val t=marks.at(marks.nearest(at))
        a.tick()
        val first=anchor
        if(first==null){
            anchor=t
            draftEnd=null
            position=t
            a.trimBrowse(c.id,t,true)
        }else{
            val from=marks.nearest(first)
            val to=draftEnd?.let(marks::nearest)?:return
            if(to==from)return
            val range=cutTrimFrameSelection(from,to,marks.count)
            val startUs=marks.at(range.first)
            val endUs=marks.at(range.last+1).coerceIn(startUs+1,duration)
            anchor=null
            draftEnd=null
            applySelection(edit.copy(startUs=startUs,endUs=endUs.takeIf{it<duration}),
                if(to<from)startUs else marks.at(range.last))
        }
    }
    Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal=8.dp),
        verticalAlignment=Alignment.CenterVertically){
        CutGlyphButton(CutGlyph.Reset,"恢复全片",Modifier.width(48.dp)){
            if(active){
                anchor=null
                draftEnd=null
                a.tick()
                applySelection(edit.copy(startUs=0L,endUs=null),marks.at(0))
            }
        }
        if(anchor!=null)Text("拖动时间线，点旗标确认",color=TrimCoral,fontSize=12.sp,maxLines=1)
    }
    TrimTrack(c,edit,marks,duration,position,anchor,draftEnd,thumbs,active,onTouch={touching=it},onBrowse={us,done->
        if(anchor!=null&&!done)draftEnd=us
        position=us
        a.trimBrowse(c.id,us,done)
    },onFlag=::hitFlag,onHandlePreview={a.trimBrowse(c.id,it,false)},onCommitHandle=::applySelection,
        onBoundarySnap={a.tick(segment=true)})
    CutSpeedCard(c,edit,span,active,onSnap={a.tick(segment=true)},onChange=::onChange)
}

@Composable
private fun TrimTrack(c:CutInput,edit:CutClipEdit,marks:TrimMarks,duration:Long,position:Long,anchor:Long?,
                      draftEnd:Long?,thumbs:List<ImageBitmap?>,active:Boolean,onTouch:(Boolean)->Unit,
                      onBrowse:(Long,Boolean)->Unit,onFlag:(Long)->Unit,
                      onHandlePreview:(Long)->Unit,onCommitHandle:(CutClipEdit,Long)->Unit,onBoundarySnap:()->Unit){
    val paint=LocalCutPalette.current
    val callbacks by rememberUpdatedState(Triple(onTouch,onBrowse,onFlag))
    val clock by rememberUpdatedState(position)
    val currentMarks by rememberUpdatedState(marks)
    val currentEdit by rememberUpdatedState(edit)
    val currentAnchor by rememberUpdatedState(anchor)
    val previewHandle by rememberUpdatedState(onHandlePreview)
    val commitHandle by rememberUpdatedState(onCommitHandle)
    val snapFeedback by rememberUpdatedState(onBoundarySnap)
    var handleDraft by remember(c.id){mutableStateOf<CutClipEdit?>(null)}
    val density=LocalDensity.current
    val measure=rememberTextMeasurer(cacheSize=64)
    var zoom by remember(c.id){mutableDoubleStateOf(1.0)}
    val gesture=if(active)Modifier.pointerInput(c.id,duration,density){
        awaitEachGesture{
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            val source=currentMarks
            val initial=clock
            var desired=initial
            val width=size.width.toDouble().coerceAtLeast(1.0)
            val center=(width/2).toFloat()
            val flagPressed=cutTrimFlagHit(down.position.x,width.toFloat(),24.dp.toPx())
            val pxPerUs=width*.90/duration*zoom
            val maximum=(14.dp.toPx()*duration/(width*.90*source.frameUs)).coerceAtLeast(1.0)
            val originalEdit=currentEdit
            val endBoundary=originalEdit.endUs?:duration
            val lastPlayable=source.at(source.atOrBefore((endBoundary-1L).coerceAtLeast(originalEdit.startUs)))
            val captureUs=(8.dp.toPx()/pxPerUs).roundToLong().coerceIn(1L,220_000L)
            val releaseUs=(13.dp.toPx()/pxPerUs).roundToLong().coerceIn(captureUs,340_000L)
            var snapped:CutTrimEdge?=null
            fun browseTarget(rawUs:Long):Long{
                val rounded=source.at(source.nearest(rawUs))
                if(currentAnchor!=null||!originalEdit.hasTrim)return rounded
                val edge=cutTrimPlaybackSnap(rawUs,originalEdit.startUs,lastPlayable,snapped,captureUs,releaseUs)
                if(edge!=null&&edge!=snapped)snapFeedback()
                snapped=edge
                return when(edge){
                    CutTrimEdge.START->originalEdit.startUs
                    CutTrimEdge.END->lastPlayable
                    null->rounded
                }
            }
            fun positionX(us:Long)=(center+(us-initial)*pxPerUs).toFloat()
            val fingerHalfWidth=14.dp.toPx()
            val handle=if(currentAnchor==null&&originalEdit.hasTrim&&down.position.y>=23.dp.toPx())
                cutTrimHandleHit(down.position.x,positionX(originalEdit.startUs),positionX(endBoundary),fingerHalfWidth)
                else null
            var mode=0 // 1 browse, 2 pinch, 3 trim a confirmed edge
            var pendingBrowse=false
            fun finishHandle(commit:Boolean){
                val draft=handleDraft
                handleDraft=null
                if(commit&&draft!=null)commitHandle(draft,desired)
                else callbacks.second(initial,true)
                callbacks.first(false)
            }
            fun settle(){
                if(pendingBrowse){
                    pendingBrowse=false
                    callbacks.second(desired,true)
                    callbacks.first(false)
                }
            }
            try{
                while(true){
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    val held=event.changes.count{it.pressed}
                    if(held>=2){
                        settle()
                        if(mode==3)finishHandle(false)
                        mode=2
                        zoom=(zoom*event.calculateZoom()).coerceIn(1.0,maximum)
                    }
                    if(mode==2){
                        event.changes.forEach{it.consume()}
                        if(held==0)break
                        continue
                    }
                    val p=event.changes.firstOrNull{it.id==down.id}?:break
                    val movement=p.position-down.position
                    if(!p.pressed){
                        if(mode==0&&movement.getDistance()<=viewConfiguration.touchSlop){
                            if(flagPressed){
                                // A click on the playhead is owned by this track even if a
                                // parent's release observer has already marked the up event.
                                callbacks.third(initial)
                                p.consume()
                            }else if(currentAnchor==null&&!p.isConsumed){
                                val us=(initial+(p.position.x-center)/pxPerUs).roundToLong()
                                callbacks.second(browseTarget(us),true)
                                p.consume()
                            }
                        }else if(mode==1){p.consume();settle()}
                        else if(mode==3){p.consume();mode=0;finishHandle(true)}
                        break
                    }
                    if(mode==0){
                        if(maxOf(abs(movement.x),abs(movement.y))<viewConfiguration.touchSlop)continue
                        if(p.isConsumed)break
                        if(abs(movement.y)>=abs(movement.x))break
                        mode=if(handle==null)1 else 3
                        callbacks.first(true)
                        pendingBrowse=mode==1
                    }
                    if(mode==3&&handle!=null){
                        val begin=source.nearest(originalEdit.startUs)
                        val endFrame=if(endBoundary>=duration)source.count else source.nearest(endBoundary)
                        val shift=(movement.x/pxPerUs).roundToLong()
                        val target=if(handle==CutTrimEdge.START)source.nearest(originalEdit.startUs+shift)
                            else source.nearestBoundary(endBoundary+shift)
                        val range=cutMoveTrimEdge(begin,endFrame,target,source.count,handle)
                        val startUs=source.at(range.first)
                        val endUs=source.at(range.last+1).coerceIn(startUs+1,duration)
                        desired=if(handle==CutTrimEdge.START)startUs else source.at(range.last)
                        handleDraft=originalEdit.copy(startUs=startUs,endUs=endUs.takeIf{it<duration})
                        previewHandle(desired)
                    }else{
                        val us=initial-(movement.x/pxPerUs).roundToLong()
                        desired=browseTarget(us)
                        callbacks.second(desired,false)
                    }
                    p.consume()
                }
            }finally{
                settle()
                if(mode==3)finishHandle(false)
            }
        }
    }else Modifier
    Canvas(Modifier.fillMaxWidth().height(88.dp).clipToBounds().then(gesture)
        .semantics{
            contentDescription=if(anchor==null)"修剪时间线，点中央旗标定锚，双指缩放" else "修剪时间线，点中央旗标应用选区"
            if(active)onClick(if(anchor==null)"定锚" else "应用选区"){callbacks.third(clock);true}
        }){
        val pxPerUs=size.width*.90/duration*zoom
        val center=size.width/2f
        fun x(us:Long)=(center+(us-position)*pxPerUs).toFloat()
        val stripTop=23.dp.toPx()
        val stripBottom=size.height-9.dp.toPx()
        val selecting=anchor!=null
        val seam=anchor!=null&&(draftEnd==null||marks.nearest(anchor)==marks.nearest(draftEnd))
        val renderedEdit=handleDraft?:edit
        val trimLeft=x(anchor?.let{minOf(it,draftEnd?:it)}?:renderedEdit.startUs)
        val trimRight=x(anchor?.let{maxOf(it,draftEnd?:it)}?:(renderedEdit.endUs?:duration))
        val left=x(0L).coerceIn(0f,size.width)
        val right=x(duration).coerceIn(0f,size.width)
        val trackHeight=stripBottom-stripTop
        drawRect(paint.preview)
        if(right>left){
            drawRect(paint.well,Offset(left,stripTop),Size(right-left,trackHeight))
            if(thumbs.isNotEmpty()){
                val cell=52.dp.toPx()
                val sourceLeft=x(0L)
                clipRect(left,stripTop,right,stripBottom){
                    val first=floor((left-sourceLeft)/cell).toInt()
                    var x=sourceLeft+first*cell
                    val height=trackHeight.roundToInt().coerceAtLeast(1)
                    val w=(cell-1.dp.toPx()).roundToInt().coerceAtLeast(1)
                    while(x<right){
                        val at=position+(x+cell/2f-center)/pxPerUs
                        val index=(at/duration*thumbs.size).toInt().coerceIn(0,thumbs.lastIndex)
                        val image=thumbs[index]
                        if(image!=null){
                            val aspect=w.toFloat()/height
                            val sw=minOf(image.width,(image.height*aspect).roundToInt().coerceAtLeast(1))
                            val sh=minOf(image.height,(image.width/aspect).roundToInt().coerceAtLeast(1))
                            drawImage(image,srcOffset=androidx.compose.ui.unit.IntOffset((image.width-sw)/2,(image.height-sh)/2),
                                srcSize=androidx.compose.ui.unit.IntSize(sw,sh),
                                dstOffset=androidx.compose.ui.unit.IntOffset(x.roundToInt(),stripTop.roundToInt()),
                                dstSize=androidx.compose.ui.unit.IntSize(w,height))
                        }
                        x+=cell
                    }
                }
            }
            fun tint(a:Float,b:Float,color:Color){
                val start=a.coerceIn(left,right)
                val finish=b.coerceIn(left,right)
                if(finish>start)drawRect(color,Offset(start,stripTop),Size(finish-start,trackHeight))
            }
            if(seam){
                drawLine(TrimCoral,Offset(trimLeft,stripTop),Offset(trimLeft,stripBottom),1.5.dp.toPx())
            }else if(selecting||renderedEdit.hasTrim){
                if(!selecting){
                    tint(left,trimLeft,Color.Black.copy(alpha=.65f))
                    tint(trimRight,right,Color.Black.copy(alpha=.65f))
                }
                tint(trimLeft,trimRight,TrimCoral.copy(alpha=if(selecting).24f else .08f))
                val a=trimLeft.coerceIn(0f,size.width)
                val b=trimRight.coerceIn(0f,size.width)
                val border=1.5.dp.toPx()
                if(b>a)for(y in listOf(stripTop,stripBottom))drawLine(TrimCoral,Offset(a,y),Offset(b,y),border)
                for(marker in listOf(trimLeft,trimRight)){
                    val gripWidth=10.dp.toPx()
                    if(marker< -gripWidth||marker>size.width+gripWidth)continue
                    drawRoundRect(TrimCoral,Offset(marker-gripWidth/2,stripTop-2.dp.toPx()),
                        Size(gripWidth,trackHeight+4.dp.toPx()),CornerRadius(3.dp.toPx()))
                    drawLine(Color.White,Offset(marker,stripTop+trackHeight*.34f),
                        Offset(marker,stripTop+trackHeight*.66f),1.5.dp.toPx())
                }
            }
        }
        val startUs=(position-center/pxPerUs).toLong().coerceAtLeast(0L)
        val endUs=(position+center/pxPerUs).toLong().coerceAtMost(duration)
        val tickType=TextStyle(fontFamily=FontFamily.Monospace,fontSize=8.sp,color=paint.sub)
        if(pxPerUs*marks.frameUs>=8.dp.toPx()){
            val first=marks.atOrBefore(startUs)
            val last=marks.atOrBefore(endUs).coerceAtMost(first+300)
            for(frame in first..last){
                val at=marks.at(frame)
                val loc=x(at)
                val tall=frame%5==0
                drawLine(paint.sub,Offset(loc,if(tall)14.dp.toPx() else 18.dp.toPx()),Offset(loc,stripTop),1.dp.toPx())
                if(tall)drawText(measure.measure("#$frame",tickType),topLeft=Offset(loc+2.dp.toPx(),5.dp.toPx()))
            }
        }else{
            val seconds=cutTimelineMajorInterval(pxPerUs*1000.0,52.dp.toPx().toDouble())*1000L
            for(i in ceil(startUs.toDouble()/seconds).toLong()..floor(endUs.toDouble()/seconds).toLong()){
                val at=i*seconds
                val loc=x(at)
                drawLine(paint.sub,Offset(loc,14.dp.toPx()),Offset(loc,stripTop),1.dp.toPx())
                drawText(measure.measure(cutRulerClock(at/1000L,duration>=3_600*Million),tickType),
                    topLeft=Offset(loc+2.dp.toPx(),4.dp.toPx()))
            }
        }
        val tip=14.dp.toPx()
        val half=(if(selecting)8.dp else 6.dp).toPx()
        drawLine(TrimEdge,Offset(center,tip),Offset(center,stripBottom+3.dp.toPx()),3.dp.toPx())
        drawLine(TrimCoral,Offset(center,tip),Offset(center,stripBottom+3.dp.toPx()),(if(seam&&anchor==position)1.5.dp else 1.dp).toPx())
        drawPath(Path().apply{
            moveTo(center-half,0f);lineTo(center+half,0f);lineTo(center+half,tip*.55f)
            lineTo(center,tip);lineTo(center-half,tip*.55f);close()
        },TrimCoral)
    }
}

@Composable
private fun CutSpeedCard(c:CutInput,edit:CutClipEdit,span:Long,active:Boolean,onSnap:()->Unit,onChange:(CutClipEdit)->Unit){
    val expanded=edit.retimeEnabled
    val paint=LocalCutPalette.current
    val speed=edit.speed.toDouble()
    val latest by rememberUpdatedState(edit)
    val update by rememberUpdatedState(onChange)
    val sourceFps=c.fps.takeIf{it.isFinite()&&it>0}
    val percent=speed*100.0
    val fps=sourceFps?.times(speed)
    val durationCode=cutRetimeTimecode(span,speed,fps)
    fun changeSpeed(value:Double){
        if(!active||!value.isFinite())return
        val next=value.coerceIn(.25,4.0).toFloat()
        if(abs(next-latest.speed)>.000001f)update(latest.copy(speed=next))
    }
    Column(Modifier.fillMaxWidth().padding(8.dp).clip(TrimCardShape).background(paint.card)){
        Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal=12.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)){
            CutMetaToggle(expanded,"变速",active,Modifier.weight(1f)){
                update(latest.copy(retimeOverride=it))
            }
            val resetPress=rememberCutPress()
            Box(Modifier.size(44.dp,42.dp).semantics{contentDescription="还原变速"}
                .cutTouch(resetPress,enabled=active){update(latest.copy(speed=1f,reversed=false,retimeOverride=expanded))},
                contentAlignment=Alignment.Center){
                CutIcon(CutGlyph.Reset,Modifier.size(16.dp),paint.ink,{resetPress.glow})
            }
        }
        if(expanded)Column(Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=8.dp),
            verticalArrangement=Arrangement.spacedBy(8.dp)){
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("方向",Modifier.width(49.dp),color=paint.sub,fontSize=12.sp)
                CutSquareToggle(if(edit.reversed)1 else 0,active,
                    CutGlyph.ArrowForward,"正向",CutGlyph.ArrowBack,"反向"){
                    update(latest.copy(reversed=it==1))
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.padding(start=8.dp).semantics{
                    contentDescription="时长 ${durationCode.clock}:${durationCode.frames}"
                }){
                    Text(durationCode.clock,Modifier.alignByBaseline(),
                        color=if(paint.light)paint.ink else Color.White,
                        fontFamily=FontFamily.Monospace,fontSize=18.sp,lineHeight=21.sp,fontWeight=FontWeight.SemiBold,
                        style=TextStyle(fontFeatureSettings="tnum"),maxLines=1,softWrap=false)
                    Text(":${durationCode.frames}",Modifier.alignByBaseline(),color=paint.sub,
                        fontFamily=FontFamily.Monospace,fontSize=16.sp,lineHeight=19.sp,fontWeight=FontWeight.SemiBold,
                        style=TextStyle(fontFeatureSettings="tnum"),maxLines=1,softWrap=false)
                }
            }
            SpeedWheel("速度",percent,"%",active,100.0,onSnap){changeSpeed(it/100.0)}
            SpeedWheel("帧率",fps," fps",active&&sourceFps!=null,sourceFps?:0.0,onSnap){value->
                sourceFps?.let{changeSpeed(value/it)}
            }
        }
    }
}

@Composable
private fun SpeedWheel(label:String,value:Double?,suffix:String,active:Boolean,reset:Double,onSnap:()->Unit,onChange:(Double)->Unit){
    val paint=LocalCutPalette.current
    val valuePress=rememberCutPress()
    val latest by rememberUpdatedState(value)
    val update by rememberUpdatedState(onChange)
    val currentReset by rememberUpdatedState(reset)
    val currentSnap by rememberUpdatedState(onSnap)
    var entry by remember(label){mutableStateOf(false)}
    val gesture=if(active)Modifier.pointerInput(Unit){
        var lastTap=Long.MIN_VALUE
        var lastTapPosition=Offset.Unspecified
        awaitEachGesture{
            // A contact starting on the wheel belongs to the wheel for its entire
            // gesture, even before it commits to horizontal movement.
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            down.consume()
            val start=latest?:currentReset
            val slop=viewConfiguration.touchSlop
            val travel=(size.width-16.dp.toPx()).coerceAtLeast(1f)
            val origin=cutRetimePointer(start/currentReset)
            var snapped=abs(origin-.5)<.001
            var moved=false
            var adjusting=false
            while(true){
                val event=awaitPointerEvent(PointerEventPass.Initial)
                val change=event.changes.firstOrNull{it.id==down.id}?:break
                val total=change.position-down.position
                val multiTouch=event.changes.any{it.id!=down.id&&it.pressed}
                if(multiTouch)moved=true
                event.changes.forEach{it.consume()}
                if(!change.pressed){
                    if(!moved&&total.getDistance()<slop){
                        val elapsed=change.uptimeMillis-lastTap
                        val nearby=lastTap!=Long.MIN_VALUE&&
                            (change.position-lastTapPosition).getDistance()<slop*2f
                        if(nearby&&elapsed in 1..viewConfiguration.doubleTapTimeoutMillis){
                            update(currentReset)
                            lastTap=Long.MIN_VALUE
                        }else{
                            lastTap=change.uptimeMillis
                            lastTapPosition=change.position
                        }
                    }else lastTap=Long.MIN_VALUE
                    break
                }
                if(maxOf(abs(total.x),abs(total.y))>=slop)moved=true
                if(!multiTouch&&(adjusting||(abs(total.x)>=slop&&abs(total.x)>=abs(total.y)*.45f))){
                    adjusting=true
                    val pointer=(origin+total.x/travel).coerceIn(0.0,1.0)
                    val magnetic=abs(pointer-.5)*travel<=3.dp.toPx()
                    if(magnetic&&!snapped)currentSnap()
                    snapped=magnetic
                    val target=currentReset*cutRetimeRatio(if(magnetic).5 else pointer)
                    update(target)
                }
            }
        }
    }else Modifier
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Text(label,Modifier.width(49.dp),color=paint.sub,fontSize=12.sp)
        Box(Modifier.weight(1f).height(34.dp).clip(TrimScaleShape).background(paint.control)
            .then(gesture).semantics{contentDescription="$label，左右滑动微调，双击恢复原值"}){
            Canvas(Modifier.matchParentSize()){
                val inset=minOf(8.dp.toPx(),size.width/2f)
                val width=size.width-2*inset
                val y=size.height/2f
                for(i in 0..20){
                    val x=inset+width*i/20
                    val major=i%5==0
                    val h=(if(major)14.dp else 7.dp).toPx()
                    drawLine(paint.ink.copy(alpha=if(major).85f else .35f),
                        Offset(x,y-h/2),Offset(x,y+h/2),1.dp.toPx())
                }
                if(value!=null&&reset>0){
                    val pointer=inset+width*cutRetimePointer(value/reset).toFloat()
                    val top=Offset(pointer,4.dp.toPx())
                    val bottom=Offset(pointer,size.height-4.dp.toPx())
                    val radius=5.dp.toPx()
                    for(end in listOf(top,bottom))drawCircle(
                        Brush.radialGradient(TrimPointerGlow,center=end,radius=radius),radius=radius,center=end)
                    drawLine(TrimCoral,top,bottom,1.6.dp.toPx())
                }
            }
        }
        Box(Modifier.width(100.dp).height(34.dp).semantics{contentDescription="输入$label"}
            .cutTouch(valuePress,enabled=active&&value!=null){entry=true},contentAlignment=Alignment.CenterEnd){
            Text(value?.let{decimal(it)+suffix}?:"—",Modifier.cutTextMotion(valuePress),
                color=cutTextInk(paint.ink,valuePress),fontSize=12.sp,
                fontFamily=FontFamily.Monospace,fontWeight=FontWeight.Medium,
                style=TextStyle(fontFeatureSettings="tnum"),maxLines=1)
        }
    }
    if(entry&&active){
        var input by remember{mutableStateOf(value?.let(::decimal).orEmpty())}
        var focused by remember{mutableStateOf(false)}
        val focus=remember{FocusRequester()}
        val parsed=input.replace(',','.').toDoubleOrNull()?.takeIf{it.isFinite()&&it>0.0}
        fun submit(){parsed?.let{update(it);entry=false}}
        AlertDialog(onDismissRequest={entry=false},title={Text("设置$label")},
            text={
                Row(Modifier.fillMaxWidth().heightIn(min=40.dp).cutInspectorField(focused).padding(horizontal=9.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    BasicTextField(input,{candidate->
                        if(candidate.length<=12&&candidate.all{it.isDigit()||it=='.'||it==','})input=candidate
                    },Modifier.weight(1f).focusRequester(focus).onFocusChanged{focused=it.isFocused}
                        .semantics{contentDescription="输入$label"},singleLine=true,
                        textStyle=TextStyle(color=paint.ink,fontSize=14.sp),cursorBrush=SolidColor(paint.ink),
                        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal,imeAction=ImeAction.Done),
                        keyboardActions=KeyboardActions(onDone={submit()}))
                    Text(suffix.trim(),color=paint.secondary,fontSize=12.sp)
                }
            },
            confirmButton={CutTextButton(onClick={submit()},enabled=parsed!=null){Text("确定")}},
            dismissButton={CutTextButton(onClick={entry=false}){Text("取消")}})
        LaunchedEffect(Unit){focus.requestFocus()}
    }
}

@Composable
internal fun CutEditorAudio(a:CutActivity,s:CutUiState,c:CutInput,active:Boolean){
    val edit=s.edits[c.id]?:CutClipEdit()
    val paint=LocalCutPalette.current
    val hasAudio=c.tracks?.isNotEmpty()==true||c.audioInfo?.isNotEmpty()==true||c.audioHz>0
    val exportAudio=s.overrides[c.id]?.audioMode?:s.config.audioMode
    val applicable=ExportEstimator.effective(s,c).pitchCorrectionAvailable
    Column(Modifier.fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(2.dp)).background(paint.card)
        .padding(horizontal=12.dp,vertical=6.dp)){
        CutMetaToggle(edit.keepPitch,"变速时保持原音调",active&&applicable,Modifier.fillMaxWidth()){
            a.setClipEdit(c.id,edit.copy(keepPitch=it))
        }
        if(!applicable)Text(if(!hasAudio||exportAudio==CutAudioMode.MUTE)"无保留音轨" else "变速后可用",
            Modifier.padding(bottom=5.dp),color=paint.sub,fontSize=11.sp)
    }
}
