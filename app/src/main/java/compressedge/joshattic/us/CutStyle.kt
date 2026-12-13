package compressedge.joshattic.us

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val CutControlShape=RoundedCornerShape(10.dp)
internal val CutExportInset=12.dp
internal val CutExportRowHeight=42.dp
internal val CutExportAccessoryWidth=36.dp
@Immutable
internal class CutPalette(
    val light:Boolean,val background:Color,val panel:Color,val preview:Color,val bar:Color,val well:Color,
    val card:Color,val control:Color,val popover:Color,val ink:Color,val sub:Color,val secondary:Color,
    val divider:Color,val outline:Color,val raised:Color,val accentInk:Color,
    val error:Color,val success:Color,val accent:Color
)
private val cutNeutral=CutPalette(
    light=false,background=Color(0xFF1F1F1F),panel=Color(0xFF262626),preview=Color(0xFF1A1A1A),bar=Color(0xFF1F1F1F),
    well=Color(0xFF171717),card=Color(0xFF262626),control=Color(0xFF141414),popover=Color(0xFF2E2E2E),
    ink=Color(0xFFE8E8E8),sub=Color(0xFF787878),secondary=Color(0xFFB0B0B0),
    divider=Color(0xFF363636),outline=Color(0xFF454545),raised=Color(0xFF333333),accentInk=Color(0xFF141414),
    error=Color(0xffff4d4f),success=Color(0xff36d399),accent=Color(0xFFE87D3E)
)
// The cooler surfaces from 0.7.3-1, retaining the current interaction design.
private val cutBlueGray=CutPalette(
    light=false,background=Color(0xff131418),panel=Color(0xff1c1e24),preview=Color(0xff131418),bar=Color(0xff131418),
    well=Color(0xff0b0c0e),card=Color(0xff181a20),control=Color(0xff111216),popover=Color(0xff22252e),
    ink=Color(0xfff2f3f5),sub=Color(0xff8e939e),secondary=Color(0xffb4b9c4),
    divider=Color(0xff23262f),outline=Color(0xff343844),raised=Color(0xff282b33),accentInk=Color(0xff0b0c0e),
    error=Color(0xffff4d4f),success=Color(0xff36d399),accent=Color(0xFFFF8C42)
)
internal fun cutPalette(tone:CutTone)=if(tone==CutTone.BLUE_GRAY)cutBlueGray else cutNeutral
internal val LocalCutPalette=compositionLocalOf{cutNeutral}
internal val CutInk:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.ink
internal val CutSub:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.sub
internal val CutSecondary:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.secondary
internal val CutAccent:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.accent
internal val CutControlLine:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.divider
internal val CutCard:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.card
internal val CutCardLine:Color @Composable @ReadOnlyComposable get()=if(LocalCutPalette.current.light)
    LocalCutPalette.current.divider else Color(0x14ffffff)
internal val CutSelectionOrange=Color(0xFFE87D3E)
internal val CutSelectionOrangeBright=Color(0xFFF28D4B)
internal val CutMetaPillSurface=Color(0x0fffffff)
internal val CutRimLightTop=Color(0x38ffffff)
internal val CutWellBottomRim=Color(0xFF363636)
internal val CutDragHandleColor=Color(0xFF525252)

internal fun Modifier.cutTopRule(color:Color=Color.Unspecified)=composed{
    val paint=LocalCutPalette.current
    if(color==Color.Unspecified&&!paint.light)return@composed this
    val line=if(color==Color.Unspecified)paint.divider.copy(alpha=.65f) else color
    drawWithContent{
        drawContent()
        val stroke=.5.dp.toPx()
        val y=stroke/2f
        drawLine(line,Offset(0f,y),Offset(size.width,y),stroke)
    }
}

/** A top-edge highlight that disappears into the surface, with no side or bottom border. */
internal fun Modifier.cutTopRimLight(cornerRadius:Dp=22.dp)=drawWithCache{
    val stroke=1.dp.toPx().coerceAtMost(minOf(size.width,size.height))
    val inset=stroke/2f
    val right=size.width-inset
    val corner=(cornerRadius.toPx()-inset).coerceIn(0f,(minOf(size.width,size.height)/2f-inset).coerceAtLeast(0f))
    val rim=Brush.verticalGradient(listOf(CutRimLightTop,Color.Transparent),startY=inset,
        endY=(inset+corner+stroke).coerceAtLeast(inset+.001f))
    val outline=Path().apply{
        moveTo(inset,inset+corner)
        if(corner>0f)arcTo(Rect(inset,inset,inset+2f*corner,inset+2f*corner),180f,90f,false)
        lineTo(right-corner,inset)
        if(corner>0f)arcTo(Rect(right-2f*corner,inset,right,inset+2f*corner),270f,90f,false)
    }
    onDrawWithContent{
        drawContent()
        if(stroke>0f)drawPath(outline,rim,style=Stroke(stroke))
    }
}

internal fun Modifier.cutControl()=composed{
    this.clip(CutControlShape).background(LocalCutPalette.current.control)
}

/** Flat, straight-edged inspector entry; keep cards and other controls independent. */
internal fun Modifier.cutInspectorField(focused:Boolean=false)=composed{
    val palette=LocalCutPalette.current
    background(palette.control).border(.5.dp,if(focused)palette.secondary else palette.outline,
        androidx.compose.ui.graphics.RectangleShape)
}

internal fun Modifier.cutOptionPopover(corner:Dp=14.dp,elevation:Dp=20.dp)=composed{
    val shape=RoundedCornerShape(corner)
    shadow(elevation,shape,clip=false).clip(shape)
        .background(LocalCutPalette.current.popover).cutTopRimLight(corner)
}

internal enum class CutGlyph { Gallery,Folder,Add,Play,Pause,Export,Stop,Grid,List,SourceData,ArrowForward,ArrowBack,Chevron,Up,Reset,Help,Info,Settings }

@Composable
internal fun CutIcon(glyph:CutGlyph,modifier:Modifier=Modifier,color:Color=CutInk,glow:()->Float={0f}){
    val glowInk=if(LocalCutPalette.current.light)CutInk else Color.White
    // Cache only the icon silhouette; press feedback adjusts ink rather than adding a halo.
    Box(modifier.drawWithCache{
        val u=size.width/24f;val v=size.height/24f
        fun point(x:Float,y:Float)=Offset(x*u,y*v)
        fun rect(x:Float,y:Float,w:Float,h:Float)=Rect(point(x,y),Size(w*u,h*v))
        val lines=mutableListOf<Path>()
        fun poly(vararg points:Float,closed:Boolean=false){
            lines+=Path().apply{
                moveTo(points[0]*u,points[1]*v)
                for(i in 2 until points.size step 2)lineTo(points[i]*u,points[i+1]*v)
                if(closed)close()
            }
        }
        fun rounded(x:Float,y:Float,w:Float,h:Float){
            lines+=Path().apply{addRoundRect(RoundRect(rect(x,y,w,h),CornerRadius(.85f*u,.85f*v)))}
        }
        fun ring(x:Float,y:Float,r:Float){
            lines+=Path().apply{addOval(rect(x-r,y-r,r*2,r*2))}
        }
        when(glyph){
            CutGlyph.Gallery->{rounded(3f,4f,18f,16f);poly(4f,17f,9.5f,10.5f,13f,14.5f,15.5f,12f,20f,17f);ring(16.7f,8.2f,1.15f)}
            CutGlyph.Folder->poly(3f,6f,10f,6f,12f,8.5f,21f,8.5f,21f,19f,3f,19f,closed=true)
            CutGlyph.Add->{poly(5f,12f,19f,12f);poly(12f,5f,12f,19f)}
            CutGlyph.Play->poly(8f,5f,20f,12f,8f,19f,closed=true)
            CutGlyph.Pause->{poly(9f,6f,9f,18f);poly(15f,6f,15f,18f)}
            CutGlyph.Export->{poly(12f,15f,12f,4f);poly(7f,9f,12f,4f,17f,9f);poly(5f,14f,5f,20f,19f,20f,19f,14f)}
            CutGlyph.Settings->{
                ring(12f,12f,3f)
                val teeth=FloatArray(8*4*2)
                for(i in 0 until 32){
                    val angle=i*Math.PI/16-Math.PI/2
                    val r=if(i%4==1||i%4==2)10f else 7.4f
                    teeth[2*i]=12f+kotlin.math.cos(angle).toFloat()*r
                    teeth[2*i+1]=12f+kotlin.math.sin(angle).toFloat()*r
                }
                poly(*teeth,closed=true)
            }
            CutGlyph.Stop->{poly(6f,6f,18f,18f);poly(18f,6f,6f,18f)}
            CutGlyph.Grid->{rounded(4f,4f,6f,6f);rounded(14f,4f,6f,6f);rounded(4f,14f,6f,6f);rounded(14f,14f,6f,6f)}
            CutGlyph.SourceData->{rounded(2.5f,4.5f,19f,15f);rounded(5.5f,8f,5f,7.5f);poly(13.5f,8.5f,18.7f,8.5f);poly(13.5f,12f,18.7f,12f);poly(13.5f,15.5f,18.7f,15.5f)}
            CutGlyph.List->{rounded(4f,5f,6f,5f);rounded(4f,14f,6f,5f);poly(14f,7.5f,20f,7.5f);poly(14f,16.5f,20f,16.5f)}
            CutGlyph.ArrowForward->{poly(4f,12f,20f,12f);poly(13f,5f,20f,12f,13f,19f)}
            CutGlyph.ArrowBack->{poly(4f,12f,20f,12f);poly(11f,5f,4f,12f,11f,19f)}
            CutGlyph.Chevron->poly(7f,10f,12f,15f,17f,10f)
            CutGlyph.Up->poly(7f,14f,12f,9f,17f,14f)
            CutGlyph.Reset->{lines+=Path().apply{arcTo(rect(5f,5f,14f,14f),213f,302f,true)};poly(5f,4f,5f,9f,10f,9f)}
            CutGlyph.Help->{
                ring(12f,12f,9f)
                lines+=Path().apply{moveTo(9.2f*u,9.3f*v);cubicTo(9.5f*u,6.2f*v,15.4f*u,6.2f*v,15.2f*u,9.5f*v)
                    cubicTo(15f*u,11.4f*v,12f*u,11.5f*v,12f*u,14f*v)}
                ring(12f,17f,.25f)
            }
            CutGlyph.Info->{ring(12f,12f,9f);poly(12f,7.5f,12f,12.8f);ring(12f,16.4f,.25f)}
        }
        val base=Stroke(1.5.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round)
        onDrawBehind{
            val g=glow().coerceIn(0f,1f)
            val stroke=lerp(color,glowInk,g)
            for(path in lines)drawPath(path,stroke,style=base)
        }
    })
}

internal class CutPressState(private val scope:CoroutineScope,
                             private val riseMs:Int=35,private val holdMs:Long=110L,private val fadeMs:Int=180){
    val source=MutableInteractionSource()
    private val light=Animatable(0f)
    private var up:Job?=null
    private var down:Job?=null
    var hold by mutableStateOf(false)
        private set
    val glow get()=light.value

    private fun lightOn(){
        up?.cancel()
        hold=true
        if(down?.isActive!=true)down=scope.launch{
            if(riseMs==0)light.snapTo(1f) else light.animateTo(1f,tween(riseMs))
        }
    }
    fun press(){lightOn()}
    fun release(){
        lightOn()
        up=scope.launch{
            down?.join()
            delay(holdMs)
            hold=false
            light.animateTo(0f,tween(fadeMs,easing=FastOutSlowInEasing))
        }
    }
    fun cancel(){
        up?.cancel();down?.cancel();hold=false
        up=scope.launch{light.animateTo(0f,tween(140))}
    }
}
@Composable
internal fun rememberCutPress(riseMs:Int=35,holdMs:Long=110L,fadeMs:Int=180):CutPressState{
    val scope=rememberCoroutineScope()
    val state=remember(scope,riseMs,holdMs,fadeMs){CutPressState(scope,riseMs,holdMs,fadeMs)}
    LaunchedEffect(state){
        state.source.interactions.collect{event->when(event){
            is PressInteraction.Press->state.press()
            is PressInteraction.Release->state.release()
            is PressInteraction.Cancel->state.cancel()
        }}
    }
    return state
}

@Composable
internal fun cutPressScale(state:CutPressState,factor:Float):State<Float> =
    animateFloatAsState(if(state.hold)factor else 1f,
        if(state.hold)tween(45) else spring(dampingRatio=.65f,stiffness=Spring.StiffnessMedium),label="press recoil")

internal val LocalCutButtonHaptic=staticCompositionLocalOf<()->Unit>{{}}

/** Register a single light tap on physical down, independently of the click on release.
 * Do not consume the event: scrolling, dragging and cancelling a click keep their behavior. */
internal fun Modifier.cutButtonHaptic(enabled:Boolean=true):Modifier=composed{
    if(!enabled)return@composed this
    val feedback by rememberUpdatedState(LocalCutButtonHaptic.current)
    this.pointerInput(Unit){
        awaitEachGesture{
            awaitFirstDown(requireUnconsumed=true,pass=androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            feedback()
        }
    }
}

internal fun Modifier.cutTouch(press:CutPressState,enabled:Boolean=true,onClick:()->Unit)=
    cutButtonHaptic(enabled).clickable(interactionSource=press.source,indication=null,enabled=enabled,role=Role.Button){
        press.release();onClick()
    }

@Composable
internal fun Modifier.cutTextMotion(press:CutPressState):Modifier{
    val scale=cutPressScale(press,.96f)
    return graphicsLayer{scaleX=scale.value;scaleY=scale.value}
}

@Composable
internal fun cutTextInk(normal:Color,press:CutPressState,onLightSurface:Boolean=false):Color{
    val g=press.glow.coerceIn(0f,1f)
    val lightPaper=onLightSurface||LocalCutPalette.current.light
    val target=if(lightPaper)Color(0xff101114) else Color.White
    val ink=lerp(normal,target,g*.72f)
    return ink.copy(alpha=normal.alpha*(.92f+.08f*g))
}

@Composable
internal fun CutGlowText(text:String,normal:Color,size:Int,press:CutPressState){
    Text(text,Modifier.cutTextMotion(press),color=cutTextInk(normal,press),fontSize=size.sp)
}
@Composable
internal fun CutGlyphButton(glyph:CutGlyph,label:String,modifier:Modifier=Modifier,color:Color=CutInk,onClick:()->Unit){
    val press=rememberCutPress()
    val scale=cutPressScale(press,.92f)
    val ink=if(color==CutInk||color==CutSecondary)CutSub else color
    Box(modifier.heightIn(min=42.dp).widthIn(min=38.dp).semantics{contentDescription=label}.cutTouch(press,onClick=onClick),
        contentAlignment=Alignment.Center){
        CutIcon(glyph,Modifier.size(22.dp).graphicsLayer{scaleX=scale.value;scaleY=scale.value},ink,{press.glow})
    }
}

@Composable
internal fun CutSelectionDot(checked:Boolean,enabled:Boolean=true){
    val circle=RoundedCornerShape(50)
    val palette=LocalCutPalette.current
    val ring=if(!enabled)palette.divider else if(checked)palette.ink else palette.outline
    Box(Modifier.size(17.dp).border(1.25.dp,ring,circle),contentAlignment=Alignment.Center){
        if(checked)Box(Modifier.size(9.dp).background(ring,circle))
    }
}

internal val CutInspectorSwitchTrack=Color(0xFF333333)

@Composable
internal fun CutDaVinciSwitch(checked:Boolean,onCheckedChange:(Boolean)->Unit,modifier:Modifier=Modifier,
                              enabled:Boolean=true){
    CutDaVinciSwitchFace(checked,enabled,modifier.cutButtonHaptic(enabled)
        .toggleable(checked,enabled=enabled,role=Role.Switch,interactionSource=null,indication=null,
            onValueChange=onCheckedChange))
}

/** Labeled rows share this face and keep a single row-wide toggle action. */
@Composable
private fun CutDaVinciSwitchFace(checked:Boolean,enabled:Boolean,modifier:Modifier=Modifier){
    val accent=CutAccent
    val slide by animateDpAsState(if(checked)16.dp else 0.dp,tween(160,easing=FastOutSlowInEasing),
        label="setting switch thumb")
    val track by animateColorAsState(if(checked)accent.copy(alpha=46f/255f) else Color(0xFF141414),
        tween(160),label="setting switch track")
    val rim by animateColorAsState(if(checked)accent else Color(0xFF454545),
        tween(160),label="setting switch outline")
    val thumb by animateColorAsState(if(checked)accent else Color(0xFF787878),
        tween(160),label="setting switch thumb color")
    Box(modifier.size(36.dp,20.dp).graphicsLayer{alpha=if(enabled)1f else .48f}
        .clip(CircleShape).background(track).border(1.dp,rim,CircleShape).padding(horizontal=3.dp)){
        Box(Modifier.align(Alignment.CenterStart).offset(x=slide).size(14.dp).background(thumb,CircleShape))
    }
}

@Composable
internal fun CutMetaToggle(checked:Boolean,label:String,enabled:Boolean=true,modifier:Modifier=Modifier,
                           compact:Boolean=false,change:(Boolean)->Unit){
    val press=rememberCutPress()
    Row(modifier.heightIn(min=if(compact)38.dp else 42.dp)
        .then(if(compact)Modifier else Modifier.cutTopRule(LocalCutPalette.current.divider))
        .cutButtonHaptic(enabled)
        .toggleable(checked,enabled=enabled,role=Role.Switch,interactionSource=press.source,indication=null,
            onValueChange={press.release();change(it)})
        ,verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)){
        CutDaVinciSwitchFace(checked,enabled)
        Text(label,Modifier.cutTextMotion(press),color=cutTextInk(if(enabled)CutInk else CutSecondary,press),
            fontSize=13.sp,maxLines=if(compact)1 else Int.MAX_VALUE,
            overflow=if(compact)TextOverflow.Ellipsis else TextOverflow.Clip)
    }
}

@Composable
internal fun CutSegmentedToggle(
    labels:List<String>,selectedIndex:Int,modifier:Modifier=Modifier,
    segmentRole:Role=Role.Tab,onSelect:(Int)->Unit
){
    val shape=RoundedCornerShape(9.dp)
    val direction=if(LocalLayoutDirection.current==LayoutDirection.Rtl)-1f else 1f
    val palette=LocalCutPalette.current
    BoxWithConstraints(modifier.height(32.dp).clip(shape).background(palette.control)
        .padding(3.dp).selectableGroup()){
        val segmentWidth=maxWidth/labels.size
        val offset=animateFloatAsState(selectedIndex.toFloat(),tween(160),label="segment position")
        Box(Modifier.width(segmentWidth).fillMaxHeight()
            .graphicsLayer{translationX=segmentWidth.toPx()*offset.value*direction}
            .background(if(palette.light)palette.panel else palette.raised,RoundedCornerShape(6.dp)))
        Row(Modifier.fillMaxSize()){
            labels.forEachIndexed{index,title->
                val active=index==selectedIndex
                val press=rememberCutPress()
                Box(Modifier.weight(1f).fillMaxHeight()
                    .semantics{contentDescription=title;selected=active;role=segmentRole}
                    .cutTouch(press){onSelect(index)},contentAlignment=Alignment.Center){
                    Text(title,Modifier.cutTextMotion(press),color=cutTextInk(if(active)palette.ink else palette.secondary,press),
                        fontSize=12.sp,fontWeight=if(active)FontWeight.Bold else FontWeight.Normal,maxLines=1)
                }
            }
        }
    }
}

private val CutLimitLabels=listOf("码率","大小")

@Composable
internal fun CutModeToggle(mode:CutMode,change:(CutMode)->Unit){
    CutSegmentedToggle(CutLimitLabels,mode.ordinal,Modifier.width(96.dp),segmentRole=Role.RadioButton){index->
        change(CutMode.entries[index])
    }
}

@Composable
internal fun CutThinSlider(value:Float,label:String,modifier:Modifier=Modifier,contact:(Boolean)->Unit={},
                           compact:Boolean=false,change:(Float)->Unit,finished:(Boolean)->Unit){
    val paint=LocalCutPalette.current
    val set by rememberUpdatedState(change)
    val end by rememberUpdatedState(finished)
    val touch by rememberUpdatedState(contact)
    Canvas(modifier.fillMaxWidth().height(32.dp).then(if(compact)Modifier else Modifier.cutControl())
        .semantics{
            contentDescription=label
            progressBarRangeInfo=ProgressBarRangeInfo(value.coerceIn(0f,1f),0f..1f)
            setProgress{set(it.coerceIn(0f,1f));end(true);true}
        }
        .pointerInput(Unit){
            awaitEachGesture{
                val start=awaitFirstDown(requireUnconsumed=false,pass=androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                touch(true)
                var finishedNormally=false
                var captured=false
                var cancelled=false
                val slop=viewConfiguration.touchSlop
                val edge=19.5.dp.toPx().coerceAtMost(size.width/2f)
                fun update(x:Float){set(((x-edge)/(size.width-2*edge).coerceAtLeast(1f)).coerceIn(0f,1f))}
                try{
                    do{
                        val event=awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val pointer=event.changes.firstOrNull{it.id==start.id}?:break
                        val dx=pointer.position.x-start.position.x
                        val dy=pointer.position.y-start.position.y
                        if(event.changes.any{it.id!=start.id&&it.pressed})cancelled=true
                        if(!captured&&!cancelled&&maxOf(kotlin.math.abs(dx),kotlin.math.abs(dy))>=slop){
                            captured=cutSliderTakesDrag(dx,dy,slop)
                            cancelled=!captured
                        }
                        if(!cancelled&&(captured||!pointer.pressed)){
                            pointer.consume()
                            update(pointer.position.x)
                        }
                        if(!pointer.pressed){
                            finishedNormally=!cancelled
                            break
                        }
                    }while(true)
                }finally{
                    end(finishedNormally)
                    touch(false)
                }
            }
        }){
        val edge=19.5.dp.toPx().coerceAtMost(size.width/2)
        val length=(size.width-2*edge).coerceAtLeast(0f)
        val center=Offset(edge+length*value.coerceIn(0f,1f),size.height/2)
        val trackHeight=(if(compact)2.5.dp else 5.dp).toPx()
        val trackColor=if(compact)paint.outline else if(paint.light)paint.divider else paint.well
        drawRoundRect(trackColor,Offset(edge,size.height/2-trackHeight/2),Size(length,trackHeight),CornerRadius(trackHeight/2))
        drawCircle(paint.secondary,(if(compact)6.dp else 9.5.dp).toPx(),center)
    }
}

internal object NoIndication:androidx.compose.foundation.IndicationNodeFactory{
    override fun create(interactionSource:androidx.compose.foundation.interaction.InteractionSource)=object:Modifier.Node(){}
    override fun equals(other:Any?)=other===this
    override fun hashCode()=16321
}

/** General controls never draw a press scrim. Artwork opts in separately. */
internal fun Modifier.cutClick(enabled:Boolean=true,onClick:()->Unit):Modifier=composed{
    this.cutTouch(rememberCutPress(),enabled,onClick)
}

@Composable
internal fun CutTextButton(onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,content:@Composable RowScope.()->Unit){
    val press=rememberCutPress()
    Box(modifier.heightIn(min=40.dp).cutTouch(press,enabled,onClick).padding(horizontal=8.dp),
        contentAlignment=Alignment.Center){
        Row(Modifier.cutTextMotion(press).graphicsLayer{
            alpha=if(enabled).92f+.08f*press.glow else .48f
        },verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center,content=content)
    }
}

internal fun cutOptionMenuX(anchorCenter:Int,windowWidth:Int,popupWidth:Int,margin:Int,gutter:Int):Int{
    val end=(windowWidth-popupWidth).coerceAtLeast(0)
    val inset=margin.coerceIn(0,end/2)
    val middle=windowWidth/2
    val aligned=if(anchorCenter<middle)middle-gutter-popupWidth else middle+gutter
    return aligned.coerceIn(inset,end-inset)
}

@Composable
internal fun CutMenu(expanded:Boolean,dismiss:()->Unit,centeredWidth:Dp?=null,
                     content:@Composable ColumnScope.()->Unit){
    val state=remember{MutableTransitionState(false)}
    state.targetState=expanded
    if(state.currentState||state.targetState||!state.isIdle){
        val centered=centeredWidth!=null
        val (margin,gutter)=with(androidx.compose.ui.platform.LocalDensity.current){14.dp.roundToPx() to 4.dp.roundToPx()}
        val position=remember(centered,margin,gutter) { object:PopupPositionProvider{
            override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,popupContentSize:IntSize):IntOffset{
                val x=if(centered)cutOptionMenuX(anchorBounds.center.x,windowSize.width,popupContentSize.width,margin,gutter)
                    else anchorBounds.left.coerceIn(0,(windowSize.width-popupContentSize.width).coerceAtLeast(0))
                val y=if(anchorBounds.bottom+popupContentSize.height<=windowSize.height)anchorBounds.bottom
                    else (anchorBounds.top-popupContentSize.height).coerceAtLeast(0)
                return IntOffset(x,y)
            }
        }}
        Popup(position,dismiss,PopupProperties(focusable=true)){
            AnimatedVisibility(state,enter=fadeIn(tween(200))+scaleIn(tween(200),initialScale=.96f),
                exit=fadeOut(tween(140))+scaleOut(tween(140),targetScale=.96f)){
                val shape=RoundedCornerShape(10.dp)
                val width=if(centeredWidth!=null)Modifier.width(centeredWidth.coerceIn(1.dp,240.dp))
                    else Modifier.widthIn(min=116.dp,max=240.dp)
                Column(width.heightIn(max=320.dp).shadow(8.dp,shape).clip(shape).background(LocalCutPalette.current.popover)
                    .verticalScroll(rememberScrollState()).padding(3.dp),content=content)
            }
        }
    }
}

@Composable
private fun rememberCutImportPosition():PopupPositionProvider{
    val gap=with(androidx.compose.ui.platform.LocalDensity.current){3.dp.roundToPx()}
    return remember(gap){object:PopupPositionProvider{
        override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,
                                       popupContentSize:IntSize):IntOffset=
            IntOffset(anchorBounds.left,(anchorBounds.top-popupContentSize.height-gap).coerceAtLeast(0))
    }}
}

@Composable
internal fun CutCompactAddPopup(expanded:Boolean,width:Dp,dismiss:()->Unit,onGallery:()->Unit,onFiles:()->Unit){
    val state=remember{MutableTransitionState(false)}
    state.targetState=expanded
    if(state.currentState||state.targetState||!state.isIdle){
        val position=rememberCutImportPosition()
        Popup(position,dismiss,PopupProperties(focusable=true)){
            AnimatedVisibility(state,
                enter=fadeIn(tween(150))+slideInVertically(tween(150)){it/7},
                exit=fadeOut(tween(100))){
                Row(Modifier.width(width).cutOptionPopover(corner=12.dp,elevation=12.dp).padding(4.dp),
                    horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    CompactAddTile(CutGlyph.Gallery,"图库",expanded,Modifier.weight(1f).aspectRatio(1f)){dismiss();onGallery()}
                    CompactAddTile(CutGlyph.Folder,"文件",expanded,Modifier.weight(1f).aspectRatio(1f)){dismiss();onFiles()}
                }
            }
        }
    }
}

@Composable
internal fun CutAppendImportStatus(width:Dp,importing:Boolean,done:Int,total:Int,result:CutImportSummary?){
    val shown=importing||result!=null
    val state=remember{MutableTransitionState(false)}
    state.targetState=shown
    if(state.currentState||state.targetState||!state.isIdle){
        val position=rememberCutImportPosition()
        val panel=LocalCutPalette.current.panel
        val shape=RoundedCornerShape(8.dp)
        val recent by rememberUpdatedState(result)
        // Keep the final label visible through the fade instead of swapping it for progress.
        var displayResult by remember{mutableStateOf<CutImportSummary?>(result)}
        SideEffect{if(importing)displayResult=null else if(recent!=null)displayResult=recent}
        Popup(position,properties=PopupProperties(focusable=false,dismissOnBackPress=false,dismissOnClickOutside=false)){
            AnimatedVisibility(state,enter=fadeIn(tween(150)),exit=fadeOut(tween(150))){
                val final=if(importing)null else result?:displayResult
                val modifier=Modifier.width(width).shadow(5.dp,shape).clip(shape).background(panel)
                    .padding(horizontal=8.dp,vertical=5.dp)
                if(final==null){
                    Column(modifier,verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Text("正在导入",fontSize=10.sp,color=CutInk)
                        if(total>0)LinearProgressIndicator(progress={(done.toFloat()/total).coerceIn(0f,1f)},
                            modifier=Modifier.fillMaxWidth().height(2.dp),color=CutInk,trackColor=LocalCutPalette.current.divider)
                        else LinearProgressIndicator(modifier=Modifier.fillMaxWidth().height(2.dp),
                            color=CutInk,trackColor=LocalCutPalette.current.divider)
                    }
                }else Row(modifier.semantics{
                    liveRegion=LiveRegionMode.Polite
                    contentDescription="导入完成：成功 ${final.success} 条，失败 ${final.failed} 条，重复 ${final.duplicated} 条"
                }){
                    val counts=listOf("成功" to final.success,"失败" to final.failed,"重复" to final.duplicated)
                    counts.forEach{(label,count)->
                        Column(Modifier.weight(1f).clearAndSetSemantics{},horizontalAlignment=Alignment.CenterHorizontally){
                            Text(count.toString(),fontSize=11.sp,color=if(label=="失败"&&count>0)LocalCutPalette.current.error else CutInk)
                            Text(label,fontSize=8.sp,color=CutSub)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactAddTile(glyph:CutGlyph,label:String,enabled:Boolean,modifier:Modifier,onClick:()->Unit){
    val press=rememberCutPress()
    val scale=cutPressScale(press,.92f)
    val shape=RoundedCornerShape(7.dp)
    Box(modifier.clip(shape).background(LocalCutPalette.current.control)
        .semantics{contentDescription=label}.cutTouch(press,enabled,onClick=onClick),
        contentAlignment=Alignment.Center){
        CutIcon(glyph,Modifier.size(22.dp).graphicsLayer{scaleX=scale.value;scaleY=scale.value},CutInk){press.glow}
    }
}

@Composable
internal fun CutMenuItem(title:String,onClick:()->Unit){
    val press=rememberCutPress()
    Box(Modifier.fillMaxWidth().heightIn(min=38.dp).cutTouch(press,onClick=onClick).padding(horizontal=10.dp,vertical=7.dp),
        contentAlignment=Alignment.CenterStart){
        CutGlowText(title,CutInk,13,press)
    }
}
@Composable
internal fun CutHelpDialog(open:Boolean,dismiss:()->Unit,title:String,body:String){
    val state=remember{MutableTransitionState(false)}
    state.targetState=open
    if(state.currentState||state.targetState||!state.isIdle){
        Dialog(onDismissRequest=dismiss){
            AnimatedVisibility(state,enter=fadeIn(tween(240))+scaleIn(tween(240),initialScale=.96f),
                exit=fadeOut(tween(180))+scaleOut(tween(180),targetScale=.96f)){
                val shape=RoundedCornerShape(13.dp)
                Column(Modifier.fillMaxWidth().shadow(8.dp,shape).clip(shape).background(LocalCutPalette.current.popover).padding(16.dp)){
                    Text(title,color=CutInk,fontSize=17.sp)
                    Text(body,color=CutSecondary,fontSize=13.sp,modifier=Modifier.padding(top=9.dp,bottom=4.dp))
                    CutTextButton(dismiss,Modifier.align(Alignment.End)){Text("关闭",color=CutInk)}
                }
            }
        }
    }
}

/** Only picture surfaces get a scrim. It does not change their scale or outlines. */
internal fun Modifier.cutImageMask(press:CutPressState,corner:Dp=4.dp):Modifier=drawWithContent{
    drawContent()
    if(press.glow>.01f)drawRoundRect(Color.White.copy(alpha=.10f*press.glow),
        cornerRadius=CornerRadius(corner.toPx()))
}

internal fun Modifier.cutPoolClick(
    enabled:Boolean=true,corner:Dp=4.dp,onClick:()->Unit
):Modifier=composed{
    if(!enabled)return@composed this
    val press=rememberCutPress()
    this.cutTouch(press,true,onClick).cutImageMask(press,corner)
}
