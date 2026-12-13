@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package compressedge.joshattic.us

import android.graphics.Bitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.Dp
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.boundsInRoot
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs

private val Sub:Color @Composable @ReadOnlyComposable get()=CutSecondary
private val Red:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.error
private val Green:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.success
private val Shape=RoundedCornerShape(12.dp)
private val PrimaryExportInk:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.accentInk
private val CutNumericStyle=TextStyle(fontFeatureSettings="tnum")
private val CutEase=CubicBezierEasing(.22f,.78f,.23f,1f)
private val Dim=ColorFilter.colorMatrix(ColorMatrix().apply{setToSaturation(0f)})

@Composable
internal fun CutApp(a:CutActivity){
    val fullscreen=a.fullscreen
    val s by a.model.state.collectAsStateWithLifecycle()
    val palette=cutPalette(s.tone)
    val focusManager=LocalFocusManager.current
    val toolMotion=remember{CutToolMotion()}
    val toolStillVisible by remember{derivedStateOf{toolMotion.progress.value>.025f}}
    val toolClosing=s.editTool==null&&toolStillVisible
    LaunchedEffect(s.screen){if(s.screen==CutScreen.EMPTY)toolMotion.settle(0f)}
    val guideOnDeck=s.screen==CutScreen.DECK&&s.importGuide
    var fanOpen by remember{mutableStateOf(false)}
    var fanDragging by remember{mutableStateOf(false)}
    var fanAim by remember{mutableStateOf<CutTool?>(null)}
    val fanAllowed=!fullscreen&&!toolClosing&&s.editTool==null&&s.screen in setOf(CutScreen.DECK,CutScreen.FILM,CutScreen.DETAILS)
    fun selectTool(tool:CutTool){fanOpen=false;fanDragging=false;fanAim=null;a.openTool(tool)}
    LaunchedEffect(fanAllowed){if(!fanAllowed){fanOpen=false;fanDragging=false;fanAim=null}}
    BackHandler(fullscreen||guideOnDeck||fanOpen||(s.screen!=CutScreen.EMPTY&&(s.screen!=CutScreen.DECK||s.mounted))){
        if(fullscreen)a.setFullscreen(false)
        else if(guideOnDeck)a.dismissImportGuide()
        else if(fanOpen){fanOpen=false}
        else{focusManager.clearFocus();a.back()}
    }
    val basic=if(palette.light)lightColorScheme() else darkColorScheme()
    LaunchedEffect(palette.light){a.updateSystemBarTone(palette.light)}
    MaterialTheme(colorScheme=basic.copy(
        primary=palette.ink,onPrimary=palette.accentInk,primaryContainer=palette.raised,onPrimaryContainer=palette.ink,
        secondary=palette.secondary,onSecondary=palette.background,secondaryContainer=palette.raised,onSecondaryContainer=palette.ink,
        background=palette.background,onBackground=palette.ink,surface=palette.panel,onSurface=palette.ink,
        surfaceVariant=palette.raised,onSurfaceVariant=palette.secondary,surfaceContainerLowest=palette.background,
        surfaceContainerLow=palette.bar,surfaceContainer=palette.panel,surfaceContainerHigh=palette.popover,
        surfaceContainerHighest=palette.raised,outline=palette.outline,outlineVariant=palette.divider,
        surfaceTint=Color.Transparent,error=palette.error)){
        CompositionLocalProvider(LocalContentColor provides palette.ink,LocalIndication provides NoIndication,LocalCutPalette provides palette,
            LocalCutButtonHaptic provides {a.buttonDown()}){
        Box(Modifier.fillMaxSize().background(if(fullscreen)Color.Black else palette.background)){
            val insets=if(fullscreen)Modifier else Modifier.safeDrawingPadding().imePadding()
            Column(Modifier.fillMaxSize().background(if(fullscreen)Color.Black else palette.background).then(insets)){
                when(s.screen){
                    CutScreen.EMPTY -> Empty(a,s,Modifier.weight(1f))
                    else -> s.current?.let{c->
                        Workbench(a,s,c,Modifier.weight(1f),fullscreen,toolMotion)
                        if(!fullscreen&&s.error.isNotBlank())Text(s.error,color=Red,fontSize=12.sp,modifier=Modifier.padding(horizontal=14.dp,vertical=3.dp))
                        if(!fullscreen)Bottom(a,s,toolClosing,fanOpen,{fanOpen=!fanOpen},::selectTool){tool,drag->
                            fanAim=tool;fanDragging=drag
                        }
                    }
                }
            }
            CutToolTray(Modifier.matchParentSize().safeDrawingPadding().imePadding().zIndex(6f),
                fanAllowed&&(fanOpen||fanDragging),fanAim,::selectTool)
            if(!fullscreen)a.touchDiagnostics?.let{trace->
                CutTouchReadout(trace,Modifier.align(Alignment.TopStart).statusBarsPadding().zIndex(12f))
            }
            a.playbackDiagnostics?.let{probe->
                CutPlaybackReadout(probe,Modifier.align(Alignment.TopStart).statusBarsPadding().zIndex(12f))
            }
            if(!fullscreen&&guideOnDeck&&!s.importing){
                CutFirstImportGuide(Modifier.matchParentSize(),s.clips.size>1,
                    onShown=a::markImportGuideShown,onDismiss=a::dismissImportGuide)
            }
        }
    }
    }
}
@Composable
private fun CutPlaybackReadout(probe:CutPlaybackDiagnostics,modifier:Modifier){
    Text(probe.readout,modifier.padding(4.dp).background(Color.Black.copy(alpha=.82f)).padding(5.dp),
        color=Color.White,fontSize=10.sp,lineHeight=13.sp)
}

@Composable
private fun CutTouchReadout(trace:CutTouchDiagnostics,modifier:Modifier){
    Text(trace.readout,modifier.padding(4.dp).background(Color.Black.copy(alpha=.82f)).padding(5.dp),
        color=Color.White,fontSize=10.sp,lineHeight=13.sp)
}

private data class WorkPose(val y:Float,val scale:Float,val opacity:Float,val film:Float,val setup:Float,val details:Float,val fan:Float,val queue:Float) {
    fun to(b:WorkPose,p:Float):WorkPose {
        fun f(a:Float,end:Float)=a+(end-a)*p
        return WorkPose(f(y,b.y),f(scale,b.scale),f(opacity,b.opacity),f(film,b.film),f(setup,b.setup),f(details,b.details),f(fan,b.fan),f(queue,b.queue))
    }
}
private data class WorkPreviewDrag(val origin:CutScreen,val stops:CutPreviewStops,val start:Float,
                                   val film:WorkPose,val deck:WorkPose,val details:WorkPose)

private class WorkMotion(initial:WorkPose) {
    var from by mutableStateOf(initial)
    var to by mutableStateOf(initial)
    var progress by mutableFloatStateOf(1f)
    var job:Job?=null
    fun mix(a:Float,b:Float)=a+(b-a)*progress
    fun current()=from.to(to,progress)
    fun follow(a:WorkPose,b:WorkPose,fraction:Float){
        from=a;to=b;progress=fraction
    }
    fun change(next:WorkPose) {
        val here=from.to(to,progress)
        from=here;to=next;progress=0f
    }
    val running by derivedStateOf{progress<1f}
    suspend fun animate(target:Float,settle:Boolean=false) {
        Animatable(progress).animateTo(target,if(settle)spring(dampingRatio=.85f,stiffness=Spring.StiffnessMediumLow)
            else tween(260,easing=CutEase)){progress=value.coerceIn(0f,1f)}
        progress=target
    }
}

private class CutToolMotion {
    private val animation=Animatable(0f)
    private var following by mutableStateOf<Float?>(null)
    private var revision=0
    val progress:State<Float> = derivedStateOf{following?:animation.value}
    fun drag(fraction:Float){revision++;following=fraction.coerceIn(0f,1f)}
    suspend fun settle(target:Float){
        val ticket=++revision
        val from=progress.value
        animation.snapTo(from)
        if(ticket!=revision)return
        following=null
        animation.animateTo(target,tween(maxOf(90,(260*kotlin.math.abs(target-from)).roundToInt()),easing=CutEase))
    }
}

@Composable
private fun Workbench(a:CutActivity,s:CutUiState,c:CutInput,modifier:Modifier,fullscreen:Boolean,toolAnimation:CutToolMotion){
    LaunchedEffect(fullscreen,c.id,c.width,c.height){
        if(fullscreen)a.syncFullscreenOrientation(c)
    }
    val route=s.screen
    val queue=s.queue.takeIf{s.screen==CutScreen.QUEUE}
    val review=route==CutScreen.REVIEW
    val queueSheet=review||queue!=null
    var previousQueue by remember{mutableStateOf<CutQueue?>(null)}
    SideEffect{if(queue!=null||review)previousQueue=queue}
    var previousStage by remember{mutableStateOf<List<CutExportTask>>(emptyList())}
    SideEffect{if(s.staged.isNotEmpty())previousStage=s.staged}
    LaunchedEffect(queueSheet){
        if(!queueSheet){
            delay(340L)
            previousStage=emptyList()
            previousQueue=null
        }
    }
    val toolProgress=toolAnimation.progress
    val morphRunning by remember{derivedStateOf{toolProgress.value>.001f&&toolProgress.value<.999f}}
    val toolVisible by remember{derivedStateOf{toolProgress.value>.001f}}
    val toolOrigin=a.toolOrigin
    val baseRoute=if(s.editTool!=null)toolOrigin else route
    var toolFace by remember{mutableStateOf<CutTool?>(null)}
    SideEffect{if(s.editTool!=null)toolFace=s.editTool}
    val poolCoords=remember{mutableStateMapOf<String,LayoutCoordinates>()}
    val stripCoords=remember{mutableStateMapOf<String,LayoutCoordinates>()}
    var morphOrigin by remember{mutableStateOf<Offset?>(null)}
    val transportHeight=72.dp
    var fullscreenControls by remember(fullscreen){mutableStateOf(fullscreen)}
    var fullscreenSeek by remember(fullscreen){mutableStateOf<Long?>(null)}
    var fullscreenControlsTouched by remember(fullscreen){mutableStateOf(false)}
    LaunchedEffect(fullscreen,fullscreenControlsTouched){
        if(fullscreen&&!fullscreenControlsTouched){
            delay(2_200L)
            fullscreenControls=false
        }
    }
    val controlsAlpha=animateFloatAsState(if(fullscreenControls)1f else 0f,tween(190,easing=CutEase),label="fullscreen HUD")
    val stageClip=c
    val drop=remember{Animatable(0f)}
    var previousCount by remember{mutableIntStateOf(0)}
    LaunchedEffect(s.clips.size){
        if(route==CutScreen.DECK&&s.clips.size>previousCount){
            previousCount=s.clips.size
            drop.snapTo(1f)
            drop.animateTo(0f,tween(330,easing=FastOutSlowInEasing))
        }else previousCount=s.clips.size
    }
    val fallPx=with(LocalDensity.current){112.dp.toPx()}
    fun frontDropPx()=if(fullscreen)0f else -fallPx*drop.value
    val scope=rememberCoroutineScope()
    BoxWithConstraints(modifier.fillMaxWidth().clipToBounds()){
        val available=maxHeight
        val deckSpace=(if(fullscreen)available else available-transportHeight).coerceAtLeast(1.dp)
        val ratio=stageClip.width.toFloat().coerceAtLeast(1f)/stageClip.height.coerceAtLeast(1)
        val baseHeight=minOf(deckSpace,maxWidth/ratio).coerceAtLeast(1.dp)
        val panelVideo= cutPanelVideoHeight(maxWidth.value,available.value,ratio,deckSpace.value).dp
        val portrait=ratio<1f
        val density=LocalDensity.current
        val foldRange=cutFilmFoldRange(maxWidth.value,panelVideo.value,portrait&&!fullscreen).dp
        var filmFoldFraction by remember(portrait){mutableFloatStateOf(0f)}
        val poolDock=panelVideo-foldRange*filmFoldFraction
        val toolOpen=s.editTool!=null&&!fullscreen
        val toolMax=minOf(baseHeight,if(ratio<=1f)available/2 else baseHeight)
        val toolMin=minOf(toolMax,maxWidth*9/16)
        val toolRange=with(density){(toolMax-toolMin).toPx()}
        var toolCollapse by remember(c.id){mutableFloatStateOf(0f)}
        var toolContentPx by remember(c.id){mutableIntStateOf(0)}
        var toolPullPx by remember(c.id){mutableFloatStateOf(0f)}
        LaunchedEffect(s.editTool){
            if(s.editTool!=null){toolCollapse=0f;toolContentPx=0}
            toolAnimation.settle(if(toolOpen)1f else 0f)
            if(!toolOpen){toolCollapse=0f;toolPullPx=0f;stripCoords.clear()}
        }
        val toolMaxViewport=with(density){(available-toolMax-transportHeight-CutClipStripHeight).toPx()}.coerceAtLeast(0f)
        val toolOverflow=toolContentPx>toolMaxViewport+1f
        val toolDock=with(density){toolMax-toolCollapse.coerceIn(0f,toolRange).toDp()}
        val filmDock=poolDock
        val setupDock=if(s.returnScreen==CutScreen.FILM)poolDock else panelVideo
        val detailDock=cutDetailsDockHeight(maxWidth.value,available.value,transportHeight.value,ratio).dp
        val detailTimelineTop=(available-transportHeight).coerceAtLeast(1.dp)
        val detailVideoTop=(detailTimelineTop-detailDock).coerceAtLeast(0.dp)
        val workWidth=with(density){maxWidth.toPx().coerceAtLeast(1f)}
        fun pose(page:CutScreen,filmHeight:androidx.compose.ui.unit.Dp=filmDock):WorkPose {
            if(fullscreen)return WorkPose(0f,1f,1f,0f,0f,0f,0f,0f)
            val dock=when(page){
                CutScreen.SETUP,CutScreen.REVIEW->setupDock
                CutScreen.FILM,CutScreen.QUEUE->filmHeight
                CutScreen.DETAILS->detailDock
                else->deckSpace
            }
            val desired=if(page==CutScreen.DECK)baseHeight*cutDeckSettledScale(deckSpace.value,baseHeight.value) else minOf(dock,baseHeight)
            val center=when(page){
                CutScreen.DECK->deckSpace/2
                CutScreen.DETAILS->detailTimelineTop-dock/2
                else->dock/2
            }
            return with(density){WorkPose(
                (center-deckSpace/2).toPx(),(desired/baseHeight).coerceIn(.01f,1f),1f,
                if(page==CutScreen.FILM||page==CutScreen.SETUP&&s.returnScreen==CutScreen.FILM)1f else 0f,if(page==CutScreen.SETUP)1f else 0f,
                if(page==CutScreen.DETAILS)1f else 0f,if(page==CutScreen.DECK)1f else 0f,if(page==CutScreen.QUEUE)1f else 0f)}
        }
        val target=pose(baseRoute)
        val filmTarget=pose(CutScreen.FILM)
        val reviewMotion=animateFloatAsState(if(queueSheet)1f else 0f,tween(320,easing=CutEase),label="queue sheet")
        val deckTarget=pose(CutScreen.DECK)
        // A clip with a different aspect ratio has a different unscaled stage.
        // Do not reuse an old clip's scale factor against the newly measured stage.
        val motion=remember(ratio,fullscreen) { WorkMotion(target) }
        DisposableEffect(motion){onDispose{motion.job?.cancel()}}
        val detailsTarget=pose(CutScreen.DETAILS)
        var dragging by remember(motion){mutableStateOf<WorkPreviewDrag?>(null)}
        var panelPull by remember(motion){mutableStateOf<CutScreen?>(null)}
        val filmList=rememberLazyListState()
        val filmGrid=rememberLazyGridState()
        val foldRangePx=with(density){foldRange.toPx()}
        var expandFilmJob by remember(motion){mutableStateOf<Job?>(null)}
        DisposableEffect(route,fullscreen,motion){onDispose{expandFilmJob?.cancel()}}
        fun setFilmFold(fraction:Float){
            filmFoldFraction=fraction.coerceIn(0f,1f)
            val next=pose(CutScreen.FILM,panelVideo-foldRange*filmFoldFraction)
            motion.follow(next,next,1f)
        }
        fun expandFilmForPlayback():Boolean{
            if(fullscreen||toolOpen||a.model.now.screen!=CutScreen.FILM||foldRangePx<=0f||filmFoldFraction<=.0001f)
                return false
            if(expandFilmJob?.isActive!=true){
                motion.job?.cancel()
                expandFilmJob=scope.launch{
                    Animatable(filmFoldFraction).animateTo(0f,tween(220,easing=CutEase)){
                        setFilmFold(value)
                    }
                }
            }
            return true
        }
        fun moveFilmFold(deltaY:Float):Float{
            val current=a.model.now
            if(foldRangePx<=0f||current.screen!=CutScreen.FILM||current.editTool!=null||
                dragging!=null||motion.progress<1f)return 0f
            val from=filmFoldFraction*foldRangePx
            val to=cutFilmFoldDrag(from,deltaY,foldRangePx)
            if(to==from)return 0f
            expandFilmJob?.cancel()
            setFilmFold(to/foldRangePx)
            return from-to
        }
        LaunchedEffect(motion,target,baseRoute){
            if(dragging?.origin==baseRoute)return@LaunchedEffect
            dragging=null
            panelPull=null
            if(motion.to!=target||motion.progress<1f){
                motion.job?.cancel()
                if(motion.to!=target)motion.change(target)
                motion.job=scope.launch{
                    motion.animate(1f)
                }
            }
        }
        val videoCoords=remember{arrayOfNulls<LayoutCoordinates>(1)}
        fun visibleVideoY()=videoCoords[0]?.takeIf{it.isAttached}?.localToWindow(Offset.Zero)?.y
        fun beginPreview():Boolean{
            val block=when{
                s.editTool!=null||toolVisible->"工具"
                route !in cutPreviewRoutes||a.model.now.screen!=route->"页面切换"
                dragging!=null->"已有拖动"
                else->null
            }
            if(block!=null){a.touchDiagnostics?.start(block);return false}
            val current=motion.current()
            if(current.setup>.001f||current.queue>.001f){a.touchDiagnostics?.start("导出覆盖");return false}
            a.touchDiagnostics?.let{it.start("成功",visibleVideoY())}
            expandFilmJob?.cancel()
            motion.job?.cancel()
            motion.job=null
            val stops=CutPreviewStops(filmTarget.y,deckTarget.y,detailsTarget.y)
            dragging=WorkPreviewDrag(route,stops,current.y,filmTarget,deckTarget,detailsTarget)
            return true
        }
        val homeBuffer=with(density){24.dp.toPx()}
        fun dragFrame(drag:WorkPreviewDrag,distance:Float)=
            drag.stops.dragFrame(drag.start+distance,drag.origin,homeBuffer)
        fun movePreview(distance:Float){
            val drag=dragging?:return
            val frame=dragFrame(drag,distance)
            val p=frame.motion
            val position=if(p<0f)drag.film.to(drag.deck,1f+p) else drag.deck.to(drag.details,p)
            val pose=position.copy(film=(-frame.panel).coerceAtLeast(0f),details=frame.panel.coerceAtLeast(0f))
            motion.follow(pose,pose,1f)
            a.touchDiagnostics?.let{it.frame(position.y-drag.start,visibleVideoY())}
        }
        fun endPreview(distance:Float,commit:Boolean,homeSwipe:Boolean=false,poolSwipe:Boolean=false){
            val drag=dragging?:return
            a.touchDiagnostics?.let{it.sample(visibleVideoY());it.end(if(commit)"松手" else "取消")}
            dragging=null
            if(a.model.now.screen!=drag.origin)return
            val nearest=if(commit)cutPreviewProgressDestination(dragFrame(drag,distance).panel) else drag.origin
            val destination=cutPreviewReleaseRoute(drag.origin,nearest,
                with(density){distance.toDp().value},commit,homeSwipe,poolSwipe)
            if(destination!=drag.origin){
                a.go(destination,settled=true)
            }else{
                motion.change(pose(drag.origin))
                motion.job=scope.launch{motion.animate(1f,settle=true)}
            }
        }
        fun beginPanelPull(origin:CutScreen):Boolean{
            if(a.model.now.screen!=origin||!beginPreview())return false
            panelPull=origin
            return true
        }
        fun finishPanelPull(distance:Float,commit:Boolean){
            val origin=panelPull?:return
            panelPull=null
            endPreview(distance,commit,poolSwipe=origin==CutScreen.FILM)
        }
        val toolDismissGate=with(density){56.dp.toPx()}
        val toolTravel=with(density){maxOf(124.dp,(available-toolDock)*.55f).toPx()}
        fun setToolFold(value:Float){toolCollapse=value.coerceIn(0f,toolRange)}
        LaunchedEffect(toolOpen,toolOverflow,toolRange){
            if(toolOpen&&!toolOverflow&&toolCollapse>0f)setToolFold(0f)
        }
        fun finishToolPull(commit:Boolean){
            val distance=toolPullPx
            if(distance<=0f)return
            toolPullPx=0f
            if(commit&&distance>=toolDismissGate)a.closeTool()
            else scope.launch{toolAnimation.settle(1f)}
        }
        fun consumeToolEdge(delta:Float,atStart:Boolean,beforeChild:Boolean):Float{
            if(!toolOpen||a.model.now.editTool==null)return 0f
            if(toolPullPx>0f&&beforeChild){
                val last=toolPullPx
                toolPullPx=(last+delta).coerceIn(0f,toolTravel)
                toolAnimation.drag(1f-toolPullPx/toolTravel)
                return if(delta>0f)delta else toolPullPx-last
            }
            if(beforeChild&&delta<0f&&toolOverflow&&toolCollapse<toolRange){
                val next=(toolCollapse-delta).coerceAtMost(toolRange)
                val consumed=toolCollapse-next
                setToolFold(next)
                return consumed
            }
            if(!beforeChild&&delta>0f&&atStart){
                val restored=minOf(toolCollapse,delta)
                if(restored>0f)setToolFold(toolCollapse-restored)
                val remaining=delta-restored
                if(remaining>0f){
                    toolPullPx=remaining.coerceAtMost(toolTravel)
                    toolAnimation.drag(1f-toolPullPx/toolTravel)
                }
                return delta
            }
            return 0f
        }
        val toolPose=pose(CutScreen.FILM,toolDock)
        fun stagePose():WorkPose {
            val base=motion.current()
            if(fullscreen||toolProgress.value<=0f)return base
            val p=toolProgress.value
            return base.copy(y=base.y+(toolPose.y-base.y)*p,
                scale=base.scale+(toolPose.scale-base.scale)*p,fan=base.fan*(1f-p))
        }
        val filmDockPx=with(density){filmDock.toPx()}
        val deckCenterPx=with(density){deckSpace.toPx()/2f}
        val stageBasePx=with(density){baseHeight.toPx()}
        fun previewBottomPx():Float{
            val pose=stagePose()
            return cutPreviewTransportTop(deckCenterPx,pose.y,stageBasePx,pose.scale,frontDropPx())
        }
        val detailBottomPx=with(density){detailVideoTop.toPx()}
        val detailDockPx=with(density){detailDock.toPx()}
        val viewportHeightPx=with(density){available.toPx()}
        val controlHeightPx=with(density){transportHeight.toPx()}
        val workWidthPx=with(density){maxWidth.toPx()}
        val workbenchCoords=remember{arrayOfNulls<LayoutCoordinates>(1)}
        val setupPresent=!fullscreen&&cutSetupShieldVisible(route,motion.to.setup>0f,
            motion.from.setup>0f&&motion.running)
        val focus=LocalFocusManager.current
        val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        val dismissSetupFromScrim={
            // A tap during the exit animation must not back out of the underlying page.
            if(a.model.now.screen==CutScreen.SETUP){
                focus.clearFocus()
                keyboard?.hide()
                // DECK is the main workbench route; do not restore the sheet's origin here.
                a.go(CutScreen.DECK)
            }
            Unit
        }
        fun matchedBounds(id:String):Pair<Rect,Rect>?{
            if(toolOrigin!=CutScreen.FILM)return null
            val start=poolCoords[id]?.takeIf{it.isAttached}?.boundsInRoot()?:return null
            val end=stripCoords[id]?.takeIf{it.isAttached}?.boundsInRoot()?:return null
            return (start to end).takeIf{start.width>0f&&start.height>0f&&end.width>0f&&end.height>0f}
        }
        fun endpointAlpha(id:String)=if(morphRunning&&matchedBounds(id)!=null)0f else 1f

        fun isOnPicture(point:Offset):Boolean{
            val scale=stagePose().scale
            return cutPreviewBandGrab(point.y,previewBottomPx(),stageBasePx,scale)!=null&&
                abs(point.x-workWidthPx/2f)<=stageBasePx*ratio*scale/2f
        }
        val currentTouchRoute:(Float,Float)->CutScreen?={x,y->
            if(fullscreen||setupPresent||a.model.now.screen==CutScreen.SETUP||
                route !in cutPreviewRoutes||!toolOpen&&toolVisible)null
            else {
                val video=videoCoords[0]?.takeIf{it.isAttached}
                // Use the same transformed node that owns the preview tap. A portrait
                // card, status inset, or card animation must not change the hit target.
                val hit=video?.let{ node->
                    val local=node.windowToLocal(Offset(x,y))
                    cutPreviewLocalHit(local.x,local.y,node.size.width,node.size.height)
                }
                val origin=workbenchCoords[0]?.takeIf{it.isAttached}?.positionInWindow()
                if(hit==true||(hit==null&&origin!=null&&isOnPicture(Offset(x,y)-origin)))route else null
            }
        }
        // Publish hit-testing and drag handlers together after each applied composition.
        // Kotlin local function references can compare equal even when they capture a
        // different route, so rememberUpdatedState(::beginPreview) retained DECK.
        val startVideoPull:()->Boolean={
            when{
                setupPresent||a.model.now.screen==CutScreen.SETUP->false
                toolOpen->true
                else->beginPreview()
            }
        }
        val moveVideoPull:(Float)->Unit={delta->
            if(toolOpen){
                toolPullPx=delta.coerceIn(0f,toolTravel)
                toolAnimation.drag(1f-toolPullPx/toolTravel)
            }else movePreview(delta)
        }
        val endVideoPull:(Float,Boolean)->Unit={distance,commit->
            if(toolOpen)finishToolPull(commit)
            else endPreview(distance,commit,homeSwipe=route==CutScreen.DECK)
        }
        SideEffect{
            a.previewTouchBridge=CutPreviewTouchBridge(
                at=currentTouchRoute,start=startVideoPull,move=moveVideoPull,end=endVideoPull)
        }
        DisposableEffect(a){onDispose{a.previewTouchBridge=null}}
        Box(Modifier.fillMaxSize().onGloballyPositioned{workbenchCoords[0]=it;morphOrigin=it.positionInRoot()}
            .cutWorkbenchVerticalPull(if(fullscreen||setupPresent||toolOpen||toolVisible)CutScreen.EMPTY else route,
            blockedAt={point->
                val edge=previewBottomPx()
                isOnPicture(point)||(point.y>=edge&&point.y<edge+controlHeightPx)
            },
            begin=startVideoPull,move=moveVideoPull,
            end={distance,commit->endPreview(distance,commit,homeSwipe=true)})){
            val filmPresent=baseRoute==CutScreen.FILM||dragging!=null||
                (motion.from.film>0f&&motion.running)||motion.to.film>0f
            // SETUP covers, rather than replaces, FILM. Its scroll state also survives leaving FILM.
            if(!fullscreen&&filmPresent)Box(Modifier.zIndex(2.5f).fillMaxSize().padding(top=filmDock+transportHeight).graphicsLayer{
                val p=motion.mix(motion.from.film,motion.to.film)
                val covered=motion.mix(motion.from.setup,motion.to.setup)
                alpha=p*(1f-covered)*(1f-toolProgress.value)
                val base=motion.current()
                val timelineTop=cutPreviewTransportTop(deckCenterPx,base.y,stageBasePx,base.scale,frontDropPx())
                // Rise from the bottom before docking under the moving transport.
                // The export sheet still fades over the existing pool.
                translationY=if(covered>.001f)timelineTop-filmDockPx
                    else cutFilmEntryOffset(p,timelineTop,filmDockPx,viewportHeightPx,controlHeightPx)
            }){
                Film(a,s,Modifier.fillMaxSize(),interactive=route==CutScreen.FILM&&(dragging==null||panelPull==CutScreen.FILM)&&s.editTool==null&&!toolVisible,
                    onThumb={id,coords->poolCoords[id]=coords},
                    listState=filmList,gridState=filmGrid,
                    portraitFolding=foldRangePx>0f,expanded={foldRangePx<=0f||filmFoldFraction<=.0001f},
                    onFold=::moveFilmFold,
                    onPullStart={beginPanelPull(CutScreen.FILM)},onPullMove=moveVideoPull,onPullEnd={distance,commit->finishPanelPull(distance,commit)},
                    onRemove=a::removePoolClips,
                    thumbAlpha=::endpointAlpha)
            }
            val detailsPresent=baseRoute==CutScreen.DETAILS||dragging!=null||(motion.from.details>0f&&motion.running)||motion.to.details>0f
            if(!fullscreen&&detailsPresent)Box(Modifier.zIndex(2.6f).fillMaxWidth()
                .height(detailVideoTop).clipToBounds().graphicsLayer{
                val y=motion.mix(motion.from.y,motion.to.y)
                val scale=motion.mix(motion.from.scale,motion.to.scale)
                val p=motion.mix(motion.from.details,motion.to.details)
                val previewTop=deckCenterPx+y+frontDropPx()*scale-maxOf(stageBasePx*scale,detailDockPx*p)/2f
                translationY=cutDetailsEntryOffset(p,previewTop,detailBottomPx)
                alpha=p*(1f-toolProgress.value)
            }){
                Details(a,c,Modifier.fillMaxSize(),
                    interactive=route==CutScreen.DETAILS&&!toolVisible&&(dragging==null||panelPull==CutScreen.DETAILS),
                    onPullStart={beginPanelPull(CutScreen.DETAILS)},onPullMove=moveVideoPull,onPullEnd={distance,commit->finishPanelPull(distance,commit)})
            }
            if(!fullscreen&&detailsPresent&&!toolOpen&&!toolVisible)Box(Modifier.zIndex(2.7f).align(Alignment.BottomCenter)
                .fillMaxWidth().padding(bottom=transportHeight).height(detailDock).graphicsLayer{
                    val p=motion.mix(motion.from.details,motion.to.details)
                    translationY=detailDockPx*(1f-p)
                    alpha=p
                }.background(LocalCutPalette.current.preview))
            if(setupPresent){
                Box(Modifier.fillMaxSize().zIndex(3.9f).graphicsLayer{
                    alpha=motion.mix(motion.from.setup,motion.to.setup)
                }.background(Color.Black.copy(alpha=0.70f))
                    .cutSetupScrimInput(route==CutScreen.SETUP,dismissSetupFromScrim))
                Box(Modifier.fillMaxSize().padding(top=setupDock+transportHeight).zIndex(4f).graphicsLayer{
                    val p=motion.mix(motion.from.setup,motion.to.setup)
                    translationY=size.height*(1f-p)
                }){
                    Setup(a,s,Modifier.fillMaxSize())
                }
            }
            val displayTool=s.editTool?:toolFace
            if(!fullscreen&&displayTool!=null&&(s.editTool!=null||toolVisible)){
                Box(Modifier.zIndex(2.75f).fillMaxSize().padding(top=toolDock+transportHeight)
                    .graphicsLayer{
                        if(toolOrigin!=CutScreen.FILM)
                            translationY=(previewBottomPx()-with(density){toolDock.toPx()}).coerceAtLeast(0f)
                    }.clipToBounds()){
                    CutToolSheet(a,s,c,displayTool,toolProgress,
                        active=s.editTool!=null,
                        stripAlpha=::endpointAlpha,
                        dockFromPool=toolOrigin==CutScreen.FILM,
                        onThumb={id,coords->stripCoords[id]=coords},
                        onContentHeight={toolContentPx=it},
                        onScrollEdge={delta,atStart,before->consumeToolEdge(delta,atStart,before)},
                        onGestureDone={finishToolPull(it)})
                }
                val origin=morphOrigin
                if(toolOrigin==CutScreen.FILM&&origin!=null&&morphRunning){
                    Box(Modifier.matchParentSize().zIndex(2.79f).clipToBounds()){
                        for(clip in s.clips){
                            val pair=matchedBounds(clip.id)
                            if(pair!=null){
                                val (start,end)=pair
                                val x=start.left-origin.x
                                val y=start.top-origin.y
                                val width=with(density){start.width.toDp()}
                                val height=with(density){start.height.toDp()}
                                val shape=RoundedCornerShape(4.dp)
                                val selected=clip.id==c.id
                                val selectedInk=CutAccent
                                Box(Modifier.offset{IntOffset(x.roundToInt(),y.roundToInt())}
                                    .requiredSize(width,height).graphicsLayer{
                                        val t=toolProgress.value
                                        translationX=(end.left-start.left)*t
                                        translationY=(end.top-start.top)*t
                                        scaleX=1f+(end.width/start.width-1f)*t
                                        scaleY=1f+(end.height/start.height-1f)*t
                                        transformOrigin=TransformOrigin(0f,0f)
                                        alpha=if(selected)1f else (1f-.25f*4f*t*(1f-t))
                                    }.clip(shape)){
                                    Tile(clip,false,Modifier.matchParentSize())
                                    if(selected)Canvas(Modifier.matchParentSize()){
                                        val t=toolProgress.value
                                        val line=(2f-.5f*t).dp.toPx()
                                        val r=(8f-4f*t).dp.toPx()
                                        drawRoundRect(selectedInk,topLeft=Offset(line/2,line/2),
                                            size=androidx.compose.ui.geometry.Size((size.width-line).coerceAtLeast(0f),
                                                (size.height-line).coerceAtLeast(0f)),
                                            cornerRadius=androidx.compose.ui.geometry.CornerRadius((r-line/2).coerceAtLeast(0f)),
                                            style=Stroke(line))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // The view is outside the panels and remains measured and attached for all routes.
            Stage(a,s,stageClip,Modifier.zIndex(2.8f).height(deckSpace).fillMaxWidth().graphicsLayer{
                val pose=stagePose()
                translationY=pose.y
                scaleX=pose.scale;scaleY=scaleX
                alpha=pose.opacity
            },enabled=queue==null&&!review&&!setupPresent,fullscreen=fullscreen,workWidth=workWidth,fan={stagePose().fan},
                outerScale={stagePose().scale},
                frontDrop=::frontDropPx,dropFraction={drop.value},fallPx=fallPx,
                onVideoCoordinates={videoCoords[0]=it},onVerticalStart=startVideoPull,onVerticalMove=moveVideoPull,
                onVerticalEnd=endVideoPull,
                onTap={
                    if(a.model.now.screen==CutScreen.SETUP)Unit
                    else if(s.editTool==CutTool.TRIM)a.trimPlayback(c.id)
                    else if(route==CutScreen.FILM&&expandFilmForPlayback()){
                        if(!a.model.now.playing||a.model.now.reversePlaying)a.forward() else a.tick()
                    }else a.toggle()
                })
            if(fullscreen)CutFullscreenGestureLayer(a,c,Modifier.matchParentSize().zIndex(2.9f),
                onToggleControls={
                    fullscreenControlsTouched=true
                    fullscreenControls=!fullscreenControls
                },onSeek={fullscreenSeek=it})
            val sharesBottomRule=route==CutScreen.DETAILS
            val timelineAnchor=if(fullscreen)Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal+WindowInsetsSides.Bottom))
                .height(transportHeight)
            else Modifier.height(transportHeight)
            if(!fullscreen||fullscreenControls||controlsAlpha.value>.001f)
                Box(timelineAnchor.zIndex(3f).fillMaxWidth().graphicsLayer{
                    if(fullscreen){alpha=controlsAlpha.value}
                    else{
                        translationY=previewBottomPx()
                    }
                }.then(if(fullscreen)Modifier.background(Brush.verticalGradient(
                    listOf(Color.Transparent,Color.Black.copy(alpha=.7f)))) else Modifier)
                    ){
                    if(queue==null)CompositionLocalProvider(
                        LocalCutPalette provides cutPalette(s.tone)
                    ){
                        Timeline(a,s,c,interactive=!review&&!setupPresent&&(!fullscreen||fullscreenControls),fullscreen=fullscreen,
                            sharesBottomRule=sharesBottomRule,externalSeek={fullscreenSeek},onPlay={lastFrameUs->
                                if(s.editTool==CutTool.TRIM)a.trimPlayback(c.id,lastFrameUs)
                                else{
                                    expandFilmForPlayback()
                                    if(lastFrameUs!=null)a.trimPlayback(c.id,lastFrameUs) else a.forward(gesture=false)
                                }
                            })
                    }
                }
            if(queueSheet||reviewMotion.value>.001f)Box(Modifier.fillMaxSize().zIndex(7f).graphicsLayer{
                translationY=size.height*(1f-reviewMotion.value)
            }){
                val visibleQueue=queue?:previousQueue.takeUnless{review}
                val tasks=visibleQueue?.tasks?:s.staged.ifEmpty{previousStage}
                if(tasks.isNotEmpty())CutQueueSheet(a,tasks,visibleQueue,Modifier.fillMaxSize(),queueSheet)
            }

        }
    }
}

@Composable
private fun Modifier.cutSetupScrimInput(enabled:Boolean,dismiss:()->Unit):Modifier{
    val canDismiss by rememberUpdatedState(enabled)
    val close by rememberUpdatedState(dismiss)
    return then(if(enabled)Modifier.semantics{
        contentDescription="关闭导出设置"
        onClick{close();true}
    } else Modifier).pointerInput(Unit){
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            val startedInSetup=canDismiss
            val tap=CutSetupScrimTap(viewConfiguration.touchSlop)
            down.consume()
            while(true){
                val event=awaitPointerEvent(PointerEventPass.Initial)
                val pointer=event.changes.firstOrNull{it.id==down.id}?:break
                tap.move((pointer.position-down.position).getDistance(),
                    event.changes.any{it.id!=down.id&&it.pressed})
                event.changes.forEach{it.consume()}
                if(!pointer.pressed){
                    if(tap.release(startedInSetup&&canDismiss))close()
                    break
                }
            }
        }
    }
}

@Composable
private fun Modifier.cutWorkbenchVerticalPull(route:CutScreen,blockedAt:(Offset)->Boolean,
    begin:()->Boolean,move:(Float)->Unit,end:(Float,Boolean)->Unit):Modifier{
    if(route!=CutScreen.DECK)return this
    val occupied by rememberUpdatedState(blockedAt)
    val start by rememberUpdatedState(begin)
    val update by rememberUpdatedState(move)
    val finish by rememberUpdatedState(end)
    return pointerInput(route){
        awaitEachGesture{
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            if(occupied(down.position))return@awaitEachGesture
            var owned=false
            var distance=0f
            try{
                while(true){
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    if(event.changes.any{it.id!=down.id&&it.pressed})break
                    val change=event.changes.firstOrNull{it.id==down.id}?:break
                    val delta=change.position-down.position
                    if(!change.pressed){
                        if(owned){
                            change.consume()
                            owned=false
                            finish(delta.y,true)
                        }
                        break
                    }
                    if(!owned){
                        if(change.isConsumed)break
                        if(maxOf(abs(delta.x),abs(delta.y))<viewConfiguration.touchSlop)continue
                        if(!cutPreviewPullDirection(route,delta.x,delta.y)||!start())break
                        owned=true
                    }
                    change.consume()
                    distance=delta.y
                    update(distance)
                }
            }finally{
                if(owned)finish(distance,false)
            }
        }
    }
}

@Composable
private fun Photo(bytes:ByteArray?,modifier:Modifier=Modifier,scale:ContentScale=ContentScale.Fit,dim:Boolean=false,sample:Int=1){
    val bitmap=remember(bytes,sample){bytes?.let{
        val opts=BitmapFactory.Options().apply{inSampleSize=sample}
        BitmapFactory.decodeByteArray(it,0,it.size,opts)?.asImageBitmap()
    }}
    if(bitmap!=null)Image(bitmap,null,modifier,contentScale=scale,colorFilter=if(dim)Dim else null)
    else Box(modifier.background(LocalCutPalette.current.raised))
}
@Composable
private fun Empty(a:CutActivity,s:CutUiState,modifier:Modifier){
    val quote=remember{CutQuotes.random()}
    val showProgress=s.importing&&s.toImport>0
    Box(modifier.fillMaxWidth().background(LocalCutPalette.current.background),contentAlignment=Alignment.Center){
        Column(Modifier.widthIn(max=310.dp).padding(18.dp)){
            AnimatedVisibility(!showProgress,
                enter=fadeIn(tween(180))+expandVertically(tween(220),expandFrom=Alignment.Top),
                exit=fadeOut(tween(120))+shrinkVertically(tween(220),shrinkTowards=Alignment.Top)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(18.dp)){
                    ImportChoice(CutGlyph.Gallery,"图库",Modifier.weight(1f)){a.import(true)}
                    ImportChoice(CutGlyph.Folder,"文件",Modifier.weight(1f)){a.import(false)}
                }
            }
            Text(quote.first,color=CutSecondary,fontSize=15.sp)
            Text("—— "+quote.second,color=CutSub,fontSize=13.sp,
                modifier=Modifier.align(Alignment.End).padding(top=8.dp))
            AnimatedVisibility(showProgress,enter=fadeIn(tween(180))+expandVertically(tween(220),expandFrom=Alignment.Top),
                exit=fadeOut(tween(120))+shrinkVertically(tween(160),shrinkTowards=Alignment.Top)){
                Column(Modifier.fillMaxWidth().padding(top=16.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    LinearProgressIndicator(progress={if(s.toImport>0)s.imported.toFloat()/s.toImport else 0f},
                        modifier=Modifier.fillMaxWidth().height(2.dp),color=CutInk,trackColor=LocalCutPalette.current.divider)
                    Text("${s.imported} / ${s.toImport}",color=Sub,modifier=Modifier.padding(top=6.dp),fontSize=12.sp)
                }
            }
            if(s.error.isNotBlank())Text(s.error,color=Red)
        }
    }
}
@Composable
private fun ImportChoice(glyph:CutGlyph,label:String,modifier:Modifier,onClick:()->Unit){
    val press=rememberCutPress()
    val scale=cutPressScale(press,.95f)
    Column(modifier.height(92.dp).cutTouch(press,onClick=onClick),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
        CutIcon(glyph,Modifier.size(34.dp).graphicsLayer{scaleX=scale.value;scaleY=scale.value},CutSecondary,{press.glow})
        Spacer(Modifier.height(8.dp))
        CutGlowText(label,CutInk,18,press)
    }
}
// Decode the soft card once per neighboring image. Scaling a tiny bitmap back
// with interpolation gives the background its defocused look without a live blur.
@Composable
private fun SoftCard(bytes:ByteArray?,modifier:Modifier){
    val bitmap by produceState<ImageBitmap?>(null,bytes){
        value=null
        value=withContext(Dispatchers.Default){
            bytes?.let{
                val opts=BitmapFactory.Options().apply{inSampleSize=8}
                val source=BitmapFactory.decodeByteArray(it,0,it.size,opts) ?: return@let null
                val factor=18f/maxOf(source.width,source.height)
                val soft=Bitmap.createScaledBitmap(source,(source.width*factor).toInt().coerceAtLeast(1),
                    (source.height*factor).toInt().coerceAtLeast(1),true)
                if(soft!==source)source.recycle()
                soft.asImageBitmap()
            }
        }
    }
    val shade=remember{ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
        .69f,0f,0f,0f,0f, 0f,.69f,0f,0f,0f, 0f,0f,.69f,0f,0f, 0f,0f,0f,1f,0f)))}
    bitmap?.let{Image(it,null,modifier,contentScale=ContentScale.Fit,colorFilter=shade)}
}

@Composable
private fun Stage(a:CutActivity,s:CutUiState,c:CutInput,modifier:Modifier,enabled:Boolean,fullscreen:Boolean,workWidth:Float,
                  fan:()->Float,outerScale:()->Float,
                  frontDrop:()->Float,dropFraction:()->Float,fallPx:Float,
                  onVideoCoordinates:(LayoutCoordinates)->Unit,onVerticalStart:()->Boolean,
                  onVerticalMove:(Float)->Unit,onVerticalEnd:(Float,Boolean)->Unit,onTap:()->Unit){
    val screen=s.screen
    var follow by remember{mutableFloatStateOf(0f)}
    var movingId by remember{mutableStateOf(c.id)}
    var direction by remember{mutableIntStateOf(1)}
    val scope=rememberCoroutineScope()
    var job by remember{mutableStateOf<Job?>(null)}
    val coordinates=remember{arrayOfNulls<LayoutCoordinates>(1)}
    val tap by rememberUpdatedState(onTap)
    val startVertical by rememberUpdatedState(onVerticalStart)
    val moveVertical by rememberUpdatedState(onVerticalMove)
    val finishVertical by rememberUpdatedState(onVerticalEnd)

    fun offset()=if(movingId==c.id)follow else 0f
    fun localOffset()=offset()/outerScale().coerceAtLeast(.01f)
    fun release(exit:Float?=null,clipDirection:Int=0){job?.cancel();job=scope.launch{
        Animatable(follow).animateTo(exit?:0f,if(exit!=null)tween(175,easing=CutEase)
            else spring(dampingRatio=.75f,stiffness=Spring.StiffnessMediumLow)){follow=value}
        if(exit!=null&&a.model.now.screen==CutScreen.DECK)a.shift(clipDirection,play=true)
        follow=0f
    }}
    val dragGesture=if(enabled&&!fullscreen)Modifier.pointerInput(screen,c.id,s.clips.size,workWidth){
        awaitEachGesture{
            val down=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            fun root(point:Offset)=coordinates[0]?.takeIf{it.isAttached}?.localToRoot(point)?:point
            if(screen==CutScreen.DECK&&job?.isActive==true&&abs(follow)>=workWidth*.28f)
                return@awaitEachGesture
            val start=root(down.position)
            val tracker=VelocityTracker().apply{addPosition(down.uptimeMillis,start)}
            val swipeWidth=cutDeckSwipeWidth(workWidth,size.width*outerScale().coerceAtLeast(.01f))
            var mode=0 // 1 horizontal, 2 preview drag, 3 export dismiss
            var dy=0f
            try{
                while(true){
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    if(event.changes.any{it.id!=down.id&&it.pressed})break
                    val touch=event.changes.firstOrNull{it.id==down.id}?:break
                    val point=root(touch.position)
                    val delta=point-start
                    if(touch.pressed)a.touchDiagnostics?.layerMove()
                    dy=delta.y
                    if(!touch.pressed){
                        val completed=mode
                        mode=0
                        if(completed!=0)touch.consume()
                        when(completed){
                            1->{
                                if(cutDeckShouldTurn(delta.x,tracker.calculateVelocity().x,swipeWidth,24.dp.toPx(),920.dp.toPx())){
                                    val next=if(delta.x>0f)-1 else 1
                                    if(screen==CutScreen.DECK)release(if(next<0)workWidth*1.15f else -workWidth*1.15f,next)
                                    else if(a.model.now.screen==screen)a.shift(next,play=true)
                                }else if(screen==CutScreen.DECK)release()
                            }
                            2->finishVertical(delta.y,true)
                            3->if(dy>=88.dp.toPx()&&dy>abs(delta.x)*1.5f)a.back()
                        }
                        break
                    }
                    if(mode==0){
                        if(touch.isConsumed)break
                        if(maxOf(abs(delta.x),abs(delta.y))<viewConfiguration.touchSlop)continue
                        mode=when{
                            abs(delta.x)>abs(delta.y)&&s.clips.size>1&&screen in cutPreviewRoutes->1
                            cutPreviewPullDirection(screen,delta.x,delta.y)&&startVertical()->2
                            screen==CutScreen.SETUP&&delta.y>abs(delta.x)->3
                            else->break
                        }
                        job?.cancel()
                        movingId=c.id
                    }
                    touch.consume()
                    tracker.addPosition(touch.uptimeMillis,point)
                    if(mode==2)moveVertical(delta.y)
                    if(mode==1&&screen==CutScreen.DECK){
                        direction=if(delta.x>0f)-1 else 1
                        follow=delta.x
                    }
                }
            }finally{
                if(mode==1&&screen==CutScreen.DECK)release()
                if(mode==2)finishVertical(dy,false)
            }
        }
    }else Modifier
    BoxWithConstraints(modifier,contentAlignment=Alignment.Center){
        val ratio=c.width.toFloat().coerceAtLeast(1f)/c.height.coerceAtLeast(1)
        val h=minOf(maxHeight,maxWidth/ratio).coerceAtLeast(1.dp)
        val w=h*ratio
        val widthPx=with(LocalDensity.current){maxWidth.toPx().coerceAtLeast(1f)}
        val cardWidthPx=with(LocalDensity.current){w.toPx()}
        fun progress()=cutDeckDragProgress(offset(),cutDeckSwipeWidth(widthPx,cardWidthPx*outerScale()))
        if(!fullscreen&&s.clips.size>1){
            for(i in minOf(2,s.clips.lastIndex) downTo 1){
                val back=s.clips[(s.focus+s.clips.size+direction*i)%s.clips.size]
                val r=back.width.toFloat().coerceAtLeast(1f)/back.height.coerceAtLeast(1)
                val naturalH=minOf(maxHeight,maxWidth/r)
                val shift=with(LocalDensity.current){(if(i==1)-12 else 12).dp.toPx()}
                val rise=with(LocalDensity.current){(if(i==1)9 else -9).dp.toPx()}
                Box(Modifier.size(naturalH*r,naturalH).graphicsLayer{
                    val p=progress()
                    val blend=if(i==1)1f-p else 1f
                    val deckH=minOf(h.value*.94f,w.value*.94f/r)
                    val restingScale=deckH/naturalH.value.coerceAtLeast(1f)
                    // Finish at this neighbor's own home fit, regardless of the outgoing ratio.
                    val destinationScale=cutDeckSettledScale(maxHeight.value,naturalH.value)/outerScale().coerceAtLeast(.01f)
                    scaleX=if(i==1)restingScale*blend+destinationScale*p else restingScale
                    scaleY=scaleX
                    translationX=shift*blend;translationY=rise*blend-fallPx*dropFraction()*(.75f+i*.16f)
                    rotationZ=(if(i==1)-10f else 8f)*blend
                    alpha=fan()*(if(i==1).63f+.37f*p else .45f*(1f-p))*(1f-dropFraction()*.55f)
                }){
                    Photo(back.preview,Modifier.matchParentSize())
                    SoftCard(back.preview,Modifier.matchParentSize().graphicsLayer{alpha=if(i==1)1f-progress() else 1f})
                }
            }
        }
        val previewPress=rememberCutPress(riseMs=20,holdMs=45L,fadeMs=110)
        val previewTap=when{
            !enabled||fullscreen->Modifier
            else->Modifier.clickable(interactionSource=previewPress.source,indication=null,onClick={tap()})
                .cutImageMask(previewPress,0.dp)
                .semantics{contentDescription=if(s.playing||s.reversePlaying)"暂停视频" else "播放视频"}
        }
        Box(Modifier.size(w,h).graphicsLayer{
            translationY=frontDrop();translationX=if(fullscreen)0f else localOffset()
            rotationZ=if(fullscreen)0f else (offset()/widthPx)*6f
        }.clipToBounds().background(if(fullscreen)Color.Black else LocalCutPalette.current.preview),contentAlignment=Alignment.Center){
            AndroidView(factory={a.preview.surface},modifier=Modifier.fillMaxSize())
            // The surface stays visible to the decoder during preparation.
            // Only the separate Compose poster disappears on the first real frame.
            val reverseFrame=a.reverseShown.takeIf{s.current?.id==c.id}
            if(reverseFrame!=null){
                val bitmap=remember(reverseFrame){reverseFrame.bitmap.asImageBitmap()}
                Image(bitmap,contentDescription=null,modifier=Modifier.fillMaxSize().zIndex(1f),contentScale=ContentScale.Fit)
            }else if(!a.preview.frameVisible)
                Photo(c.preview,Modifier.fillMaxSize().zIndex(1f))
            // A distinct Compose layer wins the hit over the native TextureView.
            // It moves with the same stage; its gesture measures travel in root coordinates.
            if(enabled&&!fullscreen)Box(Modifier.matchParentSize().zIndex(2f)
                .onGloballyPositioned{coordinates[0]=it;onVideoCoordinates(it)}.then(dragGesture).then(previewTap))
        }
    }
}
@Composable
private fun Modifier.cutEdgeDismiss(enabled:Boolean,down:Boolean,atEdge:()->Boolean,
                                     blocked:()->Boolean={false},onDismiss:()->Unit):Modifier{
    val edge by rememberUpdatedState(atEdge)
    val block by rememberUpdatedState(blocked)
    val dismiss by rememberUpdatedState(onDismiss)
    if(!enabled)return this
    // Observe the real pointer vector, not the vertical-only residual from nested scrolling.
    return pointerInput(down){
        awaitEachGesture{
            val first=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            val beganAtEdge=edge()
            val axisLock=CutDismissPull(viewConfiguration.touchSlop,88.dp.toPx(),if(down)1 else -1,beganAtEdge)
            var prev=first.position
            var x=0f;var y=0f;var cancelled=false
            do{
                val event=awaitPointerEvent(PointerEventPass.Initial)
                val change=event.changes.firstOrNull{it.id==first.id}?:break
                if(event.changes.count{it.pressed}>1)cancelled=true
                x+=change.position.x-prev.x;y+=change.position.y-prev.y;prev=change.position
                val taking=axisLock.move(x,y,edge(),block()||cancelled)
                if(taking)change.consume()
                if(!change.pressed){
                    if(axisLock.shouldDismiss(y,edge()))dismiss()
                    break
                }
            }while(true)
        }
    }
}

private val PoolHeaderSquare=38.dp
private val PoolHeaderGap=4.dp

@Composable
private fun FilmSwitch(selectedDetails:Boolean,enabled:Boolean,onChange:(Boolean)->Unit){
    val paint=LocalCutPalette.current
    Row(Modifier.selectableGroup()){
        listOf(true,false).forEach { details ->
            val current=selectedDetails==details
            val ink by animateColorAsState(if(current)Color.White else paint.sub,tween(150),label="pool view icon")
            Box(Modifier.size(PoolHeaderSquare).cutButtonHaptic(enabled)
                .selectable(current,enabled=enabled,role=androidx.compose.ui.semantics.Role.Tab,
                    interactionSource=remember{MutableInteractionSource()},indication=null,onClick={onChange(details)})
                .semantics{contentDescription=if(details)"源数据" else "缩略图"},
                contentAlignment=Alignment.Center){
                Canvas(Modifier.size(20.dp)){
                    fun block(x:Float,y:Float,width:Float,height:Float){
                        val unit=size.width/24f
                        drawRoundRect(ink,Offset(x*unit,y*unit),
                            androidx.compose.ui.geometry.Size(width*unit,height*unit),
                            androidx.compose.ui.geometry.CornerRadius(unit))
                    }
                    if(details){
                        block(2f,5f,7f,14f)
                        block(12f,5f,10f,3f);block(12f,10.5f,10f,3f);block(12f,16f,10f,3f)
                    }else{
                        block(3f,3f,7.5f,7.5f);block(13.5f,3f,7.5f,7.5f)
                        block(3f,13.5f,7.5f,7.5f);block(13.5f,13.5f,7.5f,7.5f)
                    }
                }
            }
        }
    }
}

@Composable
private fun FilmSortControl(selected:CutPoolSort,enabled:Boolean,modifier:Modifier,onChange:(CutPoolSort)->Unit){
    val paint=LocalCutPalette.current
    val shape=RoundedCornerShape(6.dp)
    Row(modifier.height(32.dp).clip(shape).background(paint.control).padding(2.dp),
        horizontalArrangement=Arrangement.spacedBy(2.dp)){
        CutPoolSort.entries.forEach{option->
            val active=option==selected
            val press=rememberCutPress()
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(4.dp))
                .background(if(!active)Color.Transparent else if(paint.light)paint.panel else paint.raised)
                .cutButtonHaptic(enabled)
                .selectable(active,enabled=enabled,role=androidx.compose.ui.semantics.Role.Tab,
                    interactionSource=press.source,indication=null,onClick={press.release();onChange(option)})
                .semantics{contentDescription=option.accessibleLabel},contentAlignment=Alignment.Center){
                Text(option.label,Modifier.cutTextMotion(press),
                    color=cutTextInk(if(active)paint.ink else paint.sub,press),
                    fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun CutSquareToggle(selected:Int,enabled:Boolean,
    first:CutGlyph,firstLabel:String,second:CutGlyph,secondLabel:String,onChange:(Int)->Unit){
    val tray=RoundedCornerShape(7.dp)
    val cell=RoundedCornerShape(4.dp)
    val paint=LocalCutPalette.current
    val maskOffset by animateDpAsState(
        if(selected==0)0.dp else PoolHeaderSquare+PoolHeaderGap,
        tween(185,easing=CutEase),label="pool view selection"
    )
    Box(Modifier.clip(tray).background(paint.control).padding(3.dp)){
        Box(Modifier.offset(x=maskOffset).size(PoolHeaderSquare)
            .background(if(paint.light)paint.panel else paint.raised,cell))
        Row(horizontalArrangement=Arrangement.spacedBy(PoolHeaderGap)){
            listOf(first to firstLabel,second to secondLabel).forEachIndexed{index,(glyph,label)->
                val current=selected==index
                val ink by animateColorAsState(if(current)paint.ink else paint.sub,tween(160),label="view glyph")
                Box(Modifier.size(PoolHeaderSquare).clip(cell).cutButtonHaptic(enabled)
                    .selectable(current,enabled=enabled,role=androidx.compose.ui.semantics.Role.Tab,
                        interactionSource=remember{MutableInteractionSource()},indication=null,onClick={onChange(index)})
                    .semantics{contentDescription=label},
                    contentAlignment=Alignment.Center){
                    CutIcon(glyph,Modifier.size(20.dp),ink)
                }
            }
        }
    }
}

@Composable
private fun FilmTrashIcon(ink:Color){
    Canvas(Modifier.size(21.dp)){
        val u=size.width/24f
        fun line(x1:Float,y1:Float,x2:Float,y2:Float)=
            drawLine(ink,Offset(x1*u,y1*u),Offset(x2*u,y2*u),1.45.dp.toPx(),
                androidx.compose.ui.graphics.StrokeCap.Round)
        line(4f,7f,20f,7f)
        line(9f,7f,9f,4f);line(9f,4f,15f,4f);line(15f,4f,15f,7f)
        line(6f,7f,7.3f,20f);line(7.3f,20f,16.7f,20f);line(16.7f,20f,18f,7f)
        line(10f,10f,10f,17f);line(14f,10f,14f,17f)
    }
}

@Composable
private fun FilmDeleteControl(selecting:Boolean,anySelected:Boolean,enabled:Boolean,
                              allWidth:Dp,onAll:()->Unit,onEnter:()->Unit,onCancel:()->Unit,onDelete:()->Unit){
    val paint=LocalCutPalette.current
    val shape=RoundedCornerShape(6.dp)
    val square=PoolHeaderSquare
    val action=cutPoolSelectionAction(selecting,anySelected)
    val leftWidth=when(action){
        CutPoolSelectionAction.NONE->0.dp
        CutPoolSelectionAction.SELECT_ALL->allWidth+PoolHeaderGap
        CutPoolSelectionAction.REMOVE->square+PoolHeaderGap
    }
    val offset by animateDpAsState(
        leftWidth,
        tween(185,easing=CutEase),label="pool actions expand left")
    Box(Modifier.width(square+offset).height(square).clipToBounds()){
        val available=(offset-PoolHeaderGap).coerceAtLeast(0.dp)
        if(available>0.dp){
            Box(Modifier.align(Alignment.CenterEnd).offset(x=-square-PoolHeaderGap).width(available).height(square)
                .clipToBounds(),contentAlignment=Alignment.CenterEnd){
                AnimatedContent(action,Modifier.fillMaxSize(),contentAlignment=Alignment.CenterEnd,
                    transitionSpec={
                        (fadeIn(tween(150,delayMillis=25))+slideInHorizontally(tween(185,easing=CutEase)){it/5})
                            .togetherWith(fadeOut(tween(95)))
                    },label="pool select all or delete"){slot->
                    val clickable=enabled&&slot==action&&available>=leftWidth-PoolHeaderGap-1.dp
                    when(slot){
                        CutPoolSelectionAction.NONE->Unit
                        CutPoolSelectionAction.SELECT_ALL->CutMetaToggle(false,"全选",clickable,
                            Modifier.wrapContentWidth(Alignment.End,unbounded=true).width(allWidth)
                                .clip(shape).background(paint.panel).padding(horizontal=4.dp),compact=true){onAll()}
                        CutPoolSelectionAction.REMOVE->{
                            val deletePress=rememberCutPress()
                            Box(Modifier.size(square).clip(shape).background(paint.error)
                                .semantics{contentDescription="移除选中的素材"}
                                .cutTouch(deletePress,clickable,onDelete),contentAlignment=Alignment.Center){
                                FilmTrashIcon(Color.White)
                            }
                        }
                    }
                }
            }
        }
        // The right edge never changes position, and X is only cancel in selection mode.
        val actionPress=rememberCutPress()
        Box(Modifier.align(Alignment.CenterEnd).size(square).clip(shape)
            .background(if(selecting)CutInspectorSwitchTrack else paint.control)
            .semantics{contentDescription=if(selecting)"取消素材多选" else "选择要移除的素材"}
            .cutTouch(actionPress,enabled){if(selecting)onCancel() else onEnter()},
            contentAlignment=Alignment.Center){
            if(selecting)CutIcon(CutGlyph.Stop,Modifier.size(20.dp),paint.ink)
            else FilmTrashIcon(paint.ink)
        }
    }
}

@Composable
private fun FilmCountFooter(count:Int,modifier:Modifier=Modifier){
    val paint=LocalCutPalette.current
    Row(modifier.fillMaxWidth().heightIn(min=34.dp).padding(horizontal=7.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
        HorizontalDivider(Modifier.weight(1f),thickness=1.dp,color=paint.divider)
        Text(count.toString(),color=paint.sub,fontSize=12.sp,maxLines=1)
        HorizontalDivider(Modifier.weight(1f),thickness=1.dp,color=paint.divider)
    }
}

/** After list travel is exhausted, the same finger continues moving the shared preview. */
@Composable
private fun Modifier.cutPanelEdgePull(enabled:Boolean,direction:Int,atEdge:()->Boolean,
                                      onPullStart:()->Boolean,onPullMove:(Float)->Unit,onPullEnd:(Float,Boolean)->Unit,
                                      expanded:()->Boolean={true},slider:()->Rect?={null},includeHeader:Boolean=false):Modifier{
    if(!enabled)return this
    val edgeCheck by rememberUpdatedState(atEdge)
    val fullyOpen by rememberUpdatedState(expanded)
    val sliderBounds by rememberUpdatedState(slider)
    val beginPull by rememberUpdatedState(onPullStart)
    val movePull by rememberUpdatedState(onPullMove)
    val finishPull by rememberUpdatedState(onPullEnd)
    val coords=remember{arrayOfNulls<LayoutCoordinates>(1)}
    return onGloballyPositioned{coords[0]=it}.pointerInput(direction,includeHeader){
        val headerHeight=46.dp.toPx()
        awaitEachGesture{
            val start=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
            val header=includeHeader&&start.position.y<headerHeight
            fun root(point:Offset)=coords[0]?.takeIf{it.isAttached}?.localToRoot(point)?:point
            val point=root(start.position)
            if(sliderBounds()?.contains(point)==true)return@awaitEachGesture
            val pull=CutScrollEdgePull(viewConfiguration.touchSlop,direction,fullyOpen()&&(header||edgeCheck()))
            var last=point
            var distance=0f
            var owned=false
            try{
                while(true){
                    val initial=awaitPointerEvent(PointerEventPass.Initial)
                    if(initial.changes.any{it.id!=start.id&&it.pressed})break
                    val first=initial.changes.firstOrNull{it.id==start.id}?:break
                    if(owned)first.consume()
                    val event=awaitPointerEvent(PointerEventPass.Final)
                    val change=event.changes.firstOrNull{it.id==start.id}?:break
                    val edge=fullyOpen()&&(header||edgeCheck())
                    val position=root(change.position)
                    if(!change.pressed){
                        if(owned){
                            owned=false
                            finishPull((distance+(position.y-last.y)*direction).coerceAtLeast(0f)*direction,true)
                        }
                        break
                    }
                    if(owned)distance=(distance+(position.y-last.y)*direction).coerceAtLeast(0f)
                    else{
                        distance=pull.move(position.x-point.x,position.y-point.y,position.y-last.y,edge)
                        if(distance>0f)owned=beginPull()
                    }
                    if(owned){change.consume();movePull(distance*direction)}
                    last=position
                }
            }finally{
                if(owned)finishPull(distance*direction,false)
            }
        }
    }
}

@Composable
private fun Film(a:CutActivity,s:CutUiState,modifier:Modifier,interactive:Boolean,
                 listState:LazyListState,gridState:LazyGridState,onThumb:(String,LayoutCoordinates)->Unit,
                 portraitFolding:Boolean,expanded:()->Boolean,onFold:(Float)->Float,
                 onPullStart:()->Boolean,onPullMove:(Float)->Unit,onPullEnd:(Float,Boolean)->Unit,
                 onRemove:(Set<String>)->Unit,thumbAlpha:(String)->Float={1f}){
    val shades=LocalCutPalette.current
    val isList=s.list
    val clips=s.clips
    val listClips=remember(clips,s.poolSort){cutPoolPresentationOrder(clips,s.poolSort,CutInput::durationMs,CutInput::size)}
    var selecting by remember{mutableStateOf(false)}
    var checked by remember{mutableStateOf(emptySet<String>())}
    val clipIds=remember(clips){clips.mapTo(linkedSetOf()){it.id}}
    val chosen=checked.intersect(clipIds)
    fun exitSelection(){checked=emptySet();selecting=false}
    fun tapClip(id:String){
        if(selecting)checked=if(id in chosen)chosen-id else chosen+id
        else a.selectClip(id)
    }
    LaunchedEffect(s.screen,s.editTool){
        if(s.screen!=CutScreen.FILM||s.editTool!=null)exitSelection()
    }
    BackHandler(enabled=interactive&&selecting){exitSelection()}
    var sliderCoords by remember{mutableStateOf<LayoutCoordinates?>(null)}
    val fold by rememberUpdatedState(onFold)
    val foldScroll=remember{
        object:NestedScrollConnection{
            override fun onPreScroll(available:Offset,source:NestedScrollSource):Offset =
                if(source==NestedScrollSource.UserInput&&available.y<0f)Offset(0f,fold(available.y)) else Offset.Zero
            override fun onPostScroll(consumed:Offset,available:Offset,source:NestedScrollSource):Offset =
                if(source==NestedScrollSource.UserInput&&available.y>0f)Offset(0f,fold(available.y)) else Offset.Zero
        }
    }
    // Even an empty area in the header can hand its vertical drag to the fold.
    val headerScroll=if(interactive&&portraitFolding)Modifier.scrollable(rememberScrollableState{0f},Orientation.Vertical)
        else Modifier
    val foldModifier=if(interactive&&portraitFolding)Modifier.nestedScroll(foldScroll) else Modifier
    Box(modifier.fillMaxWidth().background(LocalCutPalette.current.well).then(foldModifier)
        .cutPanelEdgePull(interactive&&!selecting,direction=1,atEdge={
            if(isList)!listState.canScrollBackward else !gridState.canScrollBackward
        },expanded=expanded,slider={if(isList)null else sliderCoords?.takeIf{it.isAttached}?.boundsInRoot()},
            onPullStart=onPullStart,onPullMove=onPullMove,onPullEnd=onPullEnd,includeHeader=true)){
    Column(Modifier.fillMaxSize()){
        val rail:@Composable (Modifier)->Unit={railModifier->
            if(isList)FilmSortControl(s.poolSort,interactive,railModifier){sort->
                if(s.poolSort!=sort){
                    listState.requestScrollToItem(0)
                    a.model.edit{it.copy(poolSort=sort)}
                }
            }else CutThinSlider((4-s.columns)/3f,"缩略图大小",
                railModifier.onGloballyPositioned{sliderCoords=it},change={f->
                    val columns=4-(f*3).roundToInt().coerceIn(0,3)
                    if(columns!=a.model.now.columns){
                        a.model.edit{it.copy(columns=columns)};a.tick()
                    }
                },finished={})
        }
        val viewSwitch:@Composable ()->Unit={
            FilmSwitch(isList,interactive){details->
                if(details!=a.model.now.list)a.model.edit{it.withPoolView(details)}
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().then(headerScroll).padding(horizontal=12.dp)){
            val fontScale=LocalDensity.current.fontScale.coerceIn(1f,2.6f)
            val allWidth=(34f+8f+8f+26f*fontScale).dp
                .coerceAtMost((maxWidth-PoolHeaderSquare-PoolHeaderGap).coerceAtLeast(50.dp))
            val actions=if(selecting)PoolHeaderSquare+PoolHeaderGap+allWidth else PoolHeaderSquare
            val gaps=if(selecting)12.dp else 19.dp
            val fit=cutPoolHeaderArrangement(maxWidth.value,PoolHeaderSquare.value*2,actions.value,
                if(isList)84f*fontScale else 58f,gaps.value)
            Column{
                Row(Modifier.fillMaxWidth().heightIn(min=46.dp),verticalAlignment=Alignment.CenterVertically){
                    if(fit!=CutPoolHeaderArrangement.VIEW_AND_RAIL_BELOW)viewSwitch()
                    if(fit==CutPoolHeaderArrangement.INLINE){
                        rail(Modifier.weight(1f).padding(start=if(selecting)6.dp else 9.dp,end=if(selecting)6.dp else 10.dp))
                    }else Spacer(Modifier.weight(1f))
                    FilmDeleteControl(selecting,chosen.isNotEmpty(),interactive&&clips.isNotEmpty(),
                        allWidth=allWidth,onAll={checked=clipIds},
                        onEnter={checked=emptySet();selecting=true},
                        onCancel=::exitSelection,
                        onDelete={
                            if(selecting&&chosen.isNotEmpty()){
                                onRemove(chosen)
                                exitSelection()
                            }
                        })
                }
                if(fit!=CutPoolHeaderArrangement.INLINE){
                    Row(Modifier.fillMaxWidth().padding(bottom=4.dp),
                        verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        if(fit==CutPoolHeaderArrangement.VIEW_AND_RAIL_BELOW)viewSwitch()
                        rail(Modifier.weight(1f))
                    }
                }
            }
        }
        val scrollModifier=Modifier.weight(1f).fillMaxWidth()
        val density=LocalDensity.current
        val listGap=with(density){6.dp.roundToPx()}
        val gridGap=with(density){5.dp.roundToPx()}
        // All source-data cards share the same one-line fields and thumbnail height.
        // Keep one measurement available even if an exceptionally short window shows only the footer.
        var sourceRowHeight by remember(density.density,density.fontScale){mutableIntStateOf(0)}
        val listCountFooter by remember(listState,clips.size,listGap){
            derivedStateOf {
                val info=listState.layoutInfo
                val cards=info.visibleItemsInfo.filter{it.index<clips.size}
                val rowHeight=cards.maxOfOrNull{it.size}?:sourceRowHeight
                if(clips.size>=2&&cards.size==clips.size&&info.viewportSize.height>0){
                    cards.sumOf{it.size.toLong()}+(clips.size-1L)*listGap+2L*listGap>info.viewportSize.height
                }else cutPoolNeedsCountFooter(clips.size,1,rowHeight,info.viewportSize.height,listGap,listGap)
            }
        }
        val gridCountFooter by remember(gridState,clips.size,s.columns,gridGap){
            derivedStateOf {
                val viewport=gridState.layoutInfo.viewportSize
                val columns=s.columns.coerceAtLeast(1)
                val cellsWidth=(viewport.width-2*gridGap-(columns-1)*gridGap).coerceAtLeast(0)
                // GridCells.Fixed splits remainder pixels into the leading cells; each row
                // includes the first (widest) cell and therefore uses its height.
                val widestCell=(cellsWidth+columns-1)/columns
                val rowHeight=(widestCell/1.65f).roundToInt()
                cutPoolNeedsCountFooter(clips.size,columns,rowHeight,viewport.height,gridGap,gridGap)
            }
        }
        if(isList)LazyColumn(scrollModifier,state=listState,userScrollEnabled=interactive,
            contentPadding=PaddingValues(6.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            itemsIndexed(listClips,key={_,c->c.id}){_,c->
                val cardPress=rememberCutPress()
                DetailCard(c,Modifier.onSizeChanged{if(sourceRowHeight!=it.height)sourceRowHeight=it.height}
                    .cutTouch(cardPress,interactive){tapClip(c.id)},
                    outline=if(selecting)c.id in chosen else c.id==s.current?.id,
                    outlineColor=if(selecting)shades.error else CutAccent,onThumb={onThumb(c.id,it)},
                    thumbAlpha=thumbAlpha(c.id),press=cardPress)
            }
            if(listCountFooter)item(key="cut-pool-count-footer"){FilmCountFooter(clips.size)}
        }else LazyVerticalGrid(GridCells.Fixed(s.columns),scrollModifier.pointerInput(interactive){
            awaitEachGesture{
                var zoom=1f;var used=false
                do{
                    val event=awaitPointerEvent(PointerEventPass.Initial)
                    if(interactive&&event.changes.count{it.pressed}>1){
                        used=true;zoom*=event.calculateZoom();event.changes.forEach{it.consume()}
                        if(zoom>1.24f||zoom<.80f){
                            val delta=if(zoom>1.24f)-1 else 1;zoom=1f
                            a.model.edit{it.copy(columns=(it.columns+delta).coerceIn(1,4))}
                        }
                    }else if(used)event.changes.forEach{it.consume()}
                }while(event.changes.any{it.pressed})
            }
        },state=gridState,userScrollEnabled=interactive,contentPadding=PaddingValues(5.dp),
            horizontalArrangement=Arrangement.spacedBy(5.dp),verticalArrangement=Arrangement.spacedBy(5.dp)){
            itemsIndexed(clips,key={_,c->c.id}){i,c->
                Tile(c,false,Modifier.fillMaxWidth().aspectRatio(1.65f).onGloballyPositioned{onThumb(c.id,it)}
                    .cutPoolClick(enabled=interactive){tapClip(c.id)},outline=if(selecting)c.id in chosen else i==s.focus,
                    outlineColor=if(selecting)shades.error else CutAccent,contentAlpha=thumbAlpha(c.id))
            }
            if(gridCountFooter)item(key="cut-pool-count-footer",span={GridItemSpan(maxLineSpan)}){FilmCountFooter(clips.size)}
        }
    }
    Canvas(Modifier.matchParentSize()){
        val edge=10.dp.toPx().coerceAtMost(size.height/2)
        if(edge>0f)drawRect(Brush.verticalGradient(
            listOf(Color.Black.copy(alpha=if(shades.light).20f else .80f),Color.Transparent),0f,edge),
            size=androidx.compose.ui.geometry.Size(size.width,edge))
        val stroke=.5.dp.toPx()
        val y=(size.height-stroke/2).coerceAtLeast(0f)
        drawLine(if(shades.accent==CutSelectionOrange)CutWellBottomRim else Color(0xFF2A2D36),Offset(0f,y),Offset(size.width,y),stroke)
    }
    }
}
@Composable
private fun Tile(c:CutInput,selected:Boolean,modifier:Modifier,outline:Boolean=false,gray:Float=0f,previewBytes:ByteArray?=c.preview,
                 outlineColor:Color=CutAccent,contentAlpha:Float=1f){
    val corner=RoundedCornerShape(8.dp)
    Box(modifier.clip(corner)){
        Box(Modifier.matchParentSize().graphicsLayer{alpha=contentAlpha}.background(CutCard)
            .then(if(outline)Modifier.border(2.dp,outlineColor,corner) else Modifier)){
            Photo(previewBytes,Modifier.fillMaxSize(),ContentScale.Crop,gray>=1f)
            if(gray>0f&&gray<1f)Photo(previewBytes,Modifier.fillMaxSize().drawWithContent{
                clipRect(right=size.width*gray){this@drawWithContent.drawContent()}
            },ContentScale.Crop,true)
            if(selected)Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(7.dp).background(Red,RoundedCornerShape(100)))
        }
    }
}
private fun date(ms:Long?)=ms?.let{DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.MEDIUM).format(Date(it))}?:"—"
private fun compared(a:Long?,b:Long?,paint:CutPalette):Color=when{
    a==null||b==null||a==b->paint.sub
    b<a->paint.success
    else->paint.error
}
private fun codecShort(mime:String?):String=when(mime){
    "video/avc"->"H.264";"video/hevc"->"H.265";"video/av01"->"AV1";"video/apv"->"APV";"video/x-vnd.on2.vp8"->"VP8";"video/x-vnd.on2.vp9"->"VP9"
    "video/3gpp"->"H.263";"video/mp4v-es"->"MPEG-4 SP";"audio/mp4a-latm"->"AAC";"audio/opus"->"Opus"
    "audio/mpeg"->"MP3";"audio/eac3"->"E-AC-3";"audio/ac3"->"AC-3";"audio/raw"->"PCM"
    null->"未知编码";else->mime.substringAfter('/').uppercase()
}
private fun CutInput.containerLabel()=when{
    mime=="video/quicktime"||name.endsWith(".mov",true)->"MOV"
    mime=="video/mp4"||name.endsWith(".mp4",true)->"MP4"
    else->name.substringAfterLast('.',missingDelimiterValue="").uppercase().ifBlank{"—"}
}
@Composable
private fun MetaPill(label:String,color:Color=LocalCutPalette.current.secondary){
    val paint=LocalCutPalette.current
    val textColor=if(paint.light) when(color){
        Color(0xff81C784)->Color(0xff236C39)
        Color(0xffFF8A80)->Color(0xff9F2823)
        Color(0xffFFD54F)->Color(0xff765500)
        else->color
    }else color
    Text(label,Modifier.clip(RoundedCornerShape(4.dp))
        .background(if(paint.light)Color.Black.copy(alpha=.05f) else CutMetaPillSurface)
        .padding(horizontal=6.dp,vertical=2.dp),color=textColor,fontSize=10.sp,
        maxLines=1,overflow=TextOverflow.Ellipsis,style=CutNumericStyle)
}

@Composable
private fun DetailCard(c:CutInput,modifier:Modifier=Modifier,outline:Boolean=false,
                       onThumb:((LayoutCoordinates)->Unit)?=null,outlineColor:Color=CutAccent,thumbAlpha:Float=1f,
                       press:CutPressState?=null){
    val paint=LocalCutPalette.current
    val audio=c.audioInfo?.firstOrNull()
    val audioLabel=listOfNotNull(
        if(c.tracks?.isEmpty()==true)"无音轨" else codecShort(audio?.mime?:c.tracks?.firstOrNull()),
        audio?.channels?.let{"${it}ch"},
        audio?.hz?.let{(it/1000.0).toString().removeSuffix(".0")+" kHz"},
        audio?.bits?.let{"${it}bit"}
    ).joinToString(" · ")
    val rate=c.videoBps.takeIf{it>0}?.let{ExportEstimator.num(it/1e6)+" Mbps"}
        ?:ExportEstimator.source(c,CutMode.RATE).takeIf{it>0}?.let{"≈"+ExportEstimator.num(it)+" Mbps"}?:"—"
    val fps=c.fps.takeIf{it>0}?.let{ExportEstimator.num(it)+" fps"}?:"—"
    Box(modifier.fillMaxWidth().clip(Shape).background(paint.card)
        .then(if(outline)Modifier.border(2.dp,outlineColor.copy(alpha=thumbAlpha),Shape) else Modifier)){
        Column(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=8.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                Text(c.name,Modifier.weight(1f).then(if(press!=null)Modifier.cutTextMotion(press) else Modifier),
                    color=if(press!=null)cutTextInk(paint.ink,press) else paint.ink,
                    fontSize=13.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(c.size.takeIf{it>0}?.let{ExportEstimator.mb(it/1e6)}?:"—",
                    color=if(outline&&!paint.light)outlineColor else paint.ink,
                    fontSize=13.sp,fontWeight=FontWeight.Bold,maxLines=1,style=CutNumericStyle)
            }
            Row(Modifier.fillMaxWidth().padding(top=7.dp),verticalAlignment=Alignment.CenterVertically){
                Tile(c,false,Modifier.width(100.dp).height(64.dp).onGloballyPositioned{onThumb?.invoke(it)}
                    .then(if(press!=null)Modifier.cutImageMask(press) else Modifier),contentAlpha=thumbAlpha)
                Column(Modifier.weight(1f).padding(start=10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                    Text(date(c.recordedAt)+" · "+ExportEstimator.clock(c.durationMs),color=paint.sub,fontSize=10.sp,
                        maxLines=1,overflow=TextOverflow.Ellipsis,style=CutNumericStyle)
                    FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp),
                        verticalArrangement=Arrangement.spacedBy(4.dp)){
                        MetaPill(c.containerLabel())
                        MetaPill(codecShort(c.videoMime))
                        MetaPill("${c.width}×${c.height}")
                        MetaPill(fps)
                        MetaPill(rate)
                        MetaPill(audioLabel)
                    }
                }
            }
        }
    }
}

private data class CutQueuePart(val text:String,val change:CutQueueChange=CutQueueChange.NONE)
private fun CutQueueChange.color(neutral:Color):Color=when(this){
    CutQueueChange.NONE->neutral
    CutQueueChange.DECREASE->Color(0xff81C784)
    CutQueueChange.INCREASE->Color(0xffFF8A80)
    CutQueueChange.CATEGORY->Color(0xffFFD54F)
}

@Composable
private fun CutQueueLine(parts:List<CutQueuePart>,color:Color){
    if(parts.isEmpty())return
    FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp),
        verticalArrangement=Arrangement.spacedBy(3.dp)){
        parts.forEach{part->MetaPill(part.text,part.change.color(color))}
    }
}

@Composable
private fun CutQueueCard(task:CutExportTask,index:Int,result:CutExportResult?,queueProgress:Float?,
                         liveFrame:ByteArray?,note:String?,noOutput:Boolean){
    val paint=LocalCutPalette.current
    val source=task.input
    val complete=result!=null
    val shape=Shape
    if(noOutput){
        Column(Modifier.fillMaxWidth().clip(shape).background(paint.card)
            .padding(horizontal=9.dp,vertical=7.dp)){
            Text(source.name,color=paint.sub,fontSize=14.sp,fontWeight=FontWeight.Bold,maxLines=1,
                overflow=TextOverflow.Ellipsis)
            Text(note?:"未导出",color=paint.sub,fontSize=11.sp)
        }
        return
    }
    val name=if(result!=null)result.name else remember(task,index){ExportEstimator.preview(task,index)}
    val changedName=!complete&&(!task.customName.isNullOrBlank()||task.name!=CutOutputName.DEFAULT)
    val width=if(result!=null)result.width else task.outputDimensions.first.takeIf{task.exportVideo}
    val height=if(result!=null)result.height else task.outputDimensions.second.takeIf{task.exportVideo}
    val fps=if(result!=null)result.fps else task.outputFps.takeIf{task.exportVideo&&it>0.0}
    val duration=if(result!=null)result.durationMs else task.outputDurationMs
    val container=if(!task.exportVideo)"M4A" else if(result!=null)result.container?.label else task.container.label
    val mime=if(result!=null)result.videoMime else task.outputVideoMime
    val targetRate=remember(task){ExportEstimator.ratePlan(task)}
    val bps=if(result!=null)result.videoBps else targetRate.targetBps
    val outputBytes=if(result!=null)result.bytes else remember(task){ExportEstimator.estimatedBytes(task)}
    val outputPixels=if(width!=null&&height!=null)width.toLong()*height else null
    val originalAudio=source.audioInfo?.firstOrNull()
    val audio=if(result!=null)result.audio?.firstOrNull() else originalAudio
    val audioMode=task.effectiveAudioMode
    val sourceHz=originalAudio?.hz?:source.audioHz.takeIf{it>0}
    val audioHz=if(result!=null)audio?.hz else if(audioMode==CutAudioMode.MUTE||source.tracks?.isEmpty()==true)null
        else task.encoderSampleRate?:sourceHz
    val audioBps=if(result!=null)audio?.bps else if(audioMode==CutAudioMode.MUTE||source.tracks?.isEmpty()==true)null
        else audioMode.encodedMime?.let{task.encoderAudioBps}?:originalAudio?.bps
    fun number(text:String,original:Number?,target:Number?,epsilon:Double=0.0)=CutQueuePart(text,
        if(complete)CutQueueChange.NONE else cutQueueNumberChange(original,target,epsilon))
    fun category(text:String,changed:Boolean)=CutQueuePart(text,
        if(!complete&&changed)CutQueueChange.CATEGORY else CutQueueChange.NONE)
    val audioParts=buildList{
        when{
            result!=null&&result.audio==null -> add(CutQueuePart("音频未读取"))
            result?.audio?.isEmpty()==true -> add(CutQueuePart("无音轨"))
            !complete&&audioMode==CutAudioMode.MUTE -> add(CutQueuePart("静音",if(source.tracks?.isEmpty()==true)
                CutQueueChange.NONE else CutQueueChange.DECREASE))
            !complete&&source.tracks?.isEmpty()==true -> add(CutQueuePart("无音轨"))
            else -> {
                val audioMime=if(result!=null)audio?.mime else audioMode.encodedMime?:originalAudio?.mime?:source.tracks?.firstOrNull()
                add(category(audioMime?.let(::codecShort)?:"—",audioMode.encodedMime!=null&&audioMime!=
                    (originalAudio?.mime?:source.tracks?.firstOrNull())))
                audioHz?.takeIf{it>0}?.let{add(number((it/1000.0).toString().removeSuffix(".0")+" kHz",sourceHz,it))}
                audioBps?.takeIf{it>0}?.let{add(number(ExportEstimator.num(it/1000.0).removeSuffix(".0")+" kbps",originalAudio?.bps,it))}
                audio?.channels?.takeIf{it>0}?.let{add(CutQueuePart("${it}ch"))}
            }
        }
    }
    val editParts=buildList{
        if(!complete&&task.edit.changedSpeed){
            val speed=task.edit.effectiveSpeed.toDouble()
            add(number(ExportEstimator.num(speed)+"×",1.0,speed))
            if(task.pitchCorrectionAvailable)
                add(category(if(task.edit.keepPitch)"保持音高" else "随速度变调",task.edit.keepPitch))
        }
    }
    Column(Modifier.fillMaxWidth().clip(shape).background(paint.card)
        .padding(vertical=7.dp)){
        Text(name,Modifier.padding(horizontal=9.dp),color=if(changedName)CutQueueChange.CATEGORY.color(paint.ink)
            else if(complete)paint.sub else paint.ink,fontSize=14.sp,fontWeight=FontWeight.Bold,maxLines=1,
            overflow=TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Canvas(Modifier.fillMaxWidth().height(1.dp)){
            drawRect(paint.divider)
            val fraction=queueProgress?.coerceIn(0f,1f)?:0f
            if(fraction>0f)drawRect(paint.success,size=androidx.compose.ui.geometry.Size(size.width*fraction,size.height))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=9.dp).padding(top=5.dp),verticalAlignment=Alignment.CenterVertically){
            Tile(source,false,Modifier.width(102.dp).height(73.dp),gray=if(complete)1f else 0f,previewBytes=liveFrame?:source.preview)
            Column(Modifier.weight(1f).padding(start=8.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                if(task.exportVideo)CutQueueLine(listOf(
                    number(if(width!=null&&height!=null)"${width}×${height}" else "—",source.width.toLong()*source.height,outputPixels),
                    number(fps?.let{ExportEstimator.num(it)+" fps"}?:"—",source.fps,fps,.05),
                    number(bps?.takeIf{it>0}?.let{ExportEstimator.num(it/1e6)+" Mbps"}?:"—",targetRate.sourceBps,bps)
                ),paint.sub)
                CutQueueLine(audioParts,paint.sub)
                val descriptors=listOfNotNull(
                    if(task.exportVideo)category(mime?.let(::codecShort)?:"—",mime!=null&&source.videoMime!=null&&mime!=source.videoMime) else null,
                    category(container?:"—",container!=null&&task.sourceContainer?.let{it!=task.container}==true),
                    number(duration?.let{ExportEstimator.clock(it)}?:"—",source.durationMs,duration)
                )+editParts
                CutQueueLine(descriptors,paint.sub)
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(4.dp)){
                    if(note!=null)Text(note,Modifier.weight(1f),color=paint.sub,fontSize=10.sp,maxLines=1,
                        overflow=TextOverflow.Ellipsis) else Spacer(Modifier.weight(1f))
                    Text(cutQueueBytesLabel(outputBytes,estimated=!complete),fontSize=14.sp,fontWeight=FontWeight.Bold,maxLines=1,
                        color=number("",source.size,outputBytes).change.color(paint.sub),style=CutNumericStyle)
                }
            }
        }
    }
}
private fun inspectorRate(bps:Long?,audio:Boolean=false):String=
    bps?.takeIf{it>0}?.let{ExportEstimator.num(it/(if(audio)1000.0 else 1e6))+
        if(audio)" kbps" else " Mbps"}?:"—"

private fun aspect(w:Int,h:Int):String{
    if(w<=0||h<=0)return "—"
    var a=w;var b=h
    while(b!=0){val r=a%b;a=b;b=r}
    return "${w/a}:${h/a}"
}

private data class InspectorValue(val label:String,val value:String?,val wide:Boolean=false)

@Composable
private fun InspectorValues(values:List<InspectorValue>,title:String?=null){
    BoxWithConstraints(Modifier.fillMaxWidth().clip(Shape).background(LocalCutPalette.current.card)
        .padding(horizontal=10.dp,vertical=8.dp)){
        val columns=if(maxWidth.value>=276f*LocalDensity.current.fontScale.coerceAtLeast(1f))2 else 1
        val rows=remember(values,columns){cutInspectorRows(values.map{it.wide},columns)}
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
            if(title!=null){
                Text(title,color=CutInk,fontSize=13.sp,fontWeight=FontWeight.Bold)
            }
            rows.forEach{indices->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.Top){
                    indices.forEach{index->
                        val entry=values[index]
                        Row(Modifier.weight(1f),verticalAlignment=Alignment.Top){
                            Text(entry.label,Modifier.weight(if(entry.wide).28f else .45f),color=CutSub,fontSize=11.sp)
                            Text(entry.value?.takeIf{it.isNotBlank()}?:"—",
                                Modifier.weight(if(entry.wide).72f else .55f),color=CutInk,fontSize=12.sp,style=CutNumericStyle)
                        }
                    }
                    if(columns==2&&indices.size==1&&!values[indices.single()].wide)Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Details(a:CutActivity,c:CutInput,modifier:Modifier,interactive:Boolean,
                    onPullStart:()->Boolean,onPullMove:(Float)->Unit,onPullEnd:(Float,Boolean)->Unit){
    var category by rememberSaveable{mutableIntStateOf(0)}
    val scroll=key(c.id,category){rememberScrollState()}
    val size=c.size.takeIf{it>0}?.let{ExportEstimator.mb(it/1e6)}
    val duration=c.durationMs.takeIf{it>0}?.let(ExportEstimator::clock)
    Column(modifier.fillMaxWidth().background(LocalCutPalette.current.background).padding(horizontal=10.dp,vertical=6.dp)){
        CutSegmentedToggle(ExportSettingsTabLabels,category,Modifier.fillMaxWidth()){
            if(interactive&&it!=category){category=it}
        }
        Column(Modifier.weight(1f).fillMaxWidth()
            .cutPanelEdgePull(interactive,direction=-1,atEdge={scroll.maxValue!=Int.MAX_VALUE&&!scroll.canScrollForward},
                onPullStart=onPullStart,onPullMove=onPullMove,onPullEnd=onPullEnd)
            .verticalScroll(scroll,enabled=interactive).padding(top=8.dp,bottom=8.dp),
            verticalArrangement=Arrangement.spacedBy(7.dp)){
            when(category){
                0->InspectorValues(listOf(
                    InspectorValue("编码",c.videoMime?.let(::codecShort)),
                    InspectorValue("分辨率","${c.width}×${c.height}"),
                    InspectorValue("画幅",aspect(c.width,c.height)),
                    InspectorValue("帧率",c.fps.takeIf{it>0}?.let{ExportEstimator.num(it)+" fps"}),
                    InspectorValue("视频码率",inspectorRate(c.videoBps)),
                    InspectorValue("视频位深",c.bitDepth?.let{"$it bit"}),
                    InspectorValue("色彩原色",c.colorStandard),
                    InspectorValue("传输特性",c.colorTransfer),
                    InspectorValue("色彩范围",c.colorRange)
                ))
                1->{
                    val audio=c.audioInfo
                    if(c.tracks?.isEmpty()==true)InspectorValues(listOf(InspectorValue("状态","无音轨")))
                    else if(!audio.isNullOrEmpty())audio.forEachIndexed{index,track->
                        InspectorValues(listOf(
                            InspectorValue("编码",codecShort(track.mime)),
                            InspectorValue("声道",track.channels?.let{"$it 声道"}),
                            InspectorValue("采样率",track.hz?.let{ExportEstimator.num(it/1_000.0)+" kHz"}),
                            InspectorValue("音频码率",inspectorRate(track.bps?.toLong(),true)),
                            InspectorValue("音频位深",track.bits?.let{"$it bit"})
                        ),title=if(audio.size>1)"音轨 ${index+1}" else null)
                    }else InspectorValues(listOf(
                        InspectorValue("音轨",c.tracks?.size?.let{"$it 条音轨"}),
                        InspectorValue("编码",c.tracks?.firstOrNull()?.let(::codecShort)),
                        InspectorValue("采样率",c.audioHz.takeIf{it>0}?.let{ExportEstimator.num(it/1_000.0)+" kHz"})
                    ))
                }
                else->{
                    InspectorValues(listOf(
                        InspectorValue("封装格式",c.containerLabel()),InspectorValue("时长",duration),
                        InspectorValue("文件大小",size),InspectorValue("总码率",inspectorRate(c.totalBps)),
                        InspectorValue("拍摄时间",c.recordedAt?.let(::date),wide=true),
                        InspectorValue("修改时间",c.modifiedAt?.let(::date),wide=true),
                        InspectorValue("存储路径",c.relativePath,wide=true),InspectorValue("编码程序",c.encoderName,wide=true)
                    )+c.extraTracks.groupingBy{it}.eachCount().map{(mime,n)->InspectorValue(mime,"$n 条",wide=true)},title=c.name)
                }
            }
        }
    }
}
@Composable
private fun Bottom(a:CutActivity,s:CutUiState,toolClosing:Boolean,fanOpen:Boolean,onFanToggle:()->Unit,
                   onTool:(CutTool)->Unit,onAim:(CutTool?,Boolean)->Unit){
    if(s.screen==CutScreen.QUEUE){
        val q=s.queue?:return
        Row(Modifier.fillMaxWidth().height(CutBottomBarHeight).background(LocalCutPalette.current.bar),verticalAlignment=Alignment.CenterVertically){
            if(q.phase==CutQueuePhase.RESULT){
                Column(Modifier.weight(1f).padding(horizontal=12.dp)){
                    Text("${q.results.size} / ${q.tasks.size} 条已导出",color=CutSub,fontSize=11.sp)
                    if(q.results.isNotEmpty())Text(ExportEstimator.mb(q.results.values.sumOf{it.bytes}/1e6),
                        color=CutInk,fontSize=14.sp,fontWeight=FontWeight.SemiBold,style=CutNumericStyle)
                }
            }else Text("${q.percent}%  ·  "+ExportEstimator.mb(q.bytes/1e6),
                Modifier.weight(1f).padding(start=12.dp),color=CutSub,style=CutNumericStyle)
            if(q.phase==CutQueuePhase.RESULT){
                val donePress=rememberCutPress()
                Box(Modifier.weight(.5f).fillMaxHeight().padding(horizontal=8.dp,vertical=6.dp)
                    .clip(CutControlShape).background(CutAccent)
                    .cutTouch(donePress){a.finishQueue()},contentAlignment=Alignment.Center){
                    Text("完成",Modifier.cutTextMotion(donePress),color=cutTextInk(PrimaryExportInk,donePress,onLightSurface=true),
                        fontWeight=FontWeight.Bold)
                }
            }else Box(Modifier.weight(.5f).fillMaxHeight().padding(horizontal=8.dp,vertical=6.dp)
                .clip(CutControlShape).background(Red).cutClick{a.cancel()}
                .semantics{contentDescription="中止导出"},contentAlignment=Alignment.Center){CutIcon(CutGlyph.Stop,Modifier.size(24.dp),Color.Black)}
        }
        return
    }
    var adding by remember{mutableStateOf(false)}
    val reviewing=s.screen==CutScreen.REVIEW
    val expanding=animateFloatAsState(if(reviewing)1f else 0f,tween(320,easing=CutEase),label="expand export")
    val wide=expanding.value
    val focus=LocalFocusManager.current
    val setup=s.screen==CutScreen.SETUP
    val scope=rememberCoroutineScope()
    var handoff by remember{mutableStateOf<Job?>(null)}
    fun handOff(action:()->Unit){
        handoff?.cancel()
        val current=a.model.now
        if(current.screen!=CutScreen.SETUP){action();return}
        val destination=current.returnScreen
        focus.clearFocus()
        a.back()
        handoff=scope.launch{
            // Start the incoming menu on the tail of the drawer's existing 260ms close.
            delay(195L)
            if(a.model.now.screen==destination&&!a.model.now.importing)action()
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(CutBottomBarHeight).background(LocalCutPalette.current.bar)){
        val flank=cutBarFlank(maxWidth)
        Row(Modifier.fillMaxSize().graphicsLayer{alpha=1f-wide},
            verticalAlignment=Alignment.CenterVertically){
            BoxWithConstraints(Modifier.width(flank).fillMaxHeight(),contentAlignment=Alignment.Center){
                CutGlyphButton(CutGlyph.Add,"导入",Modifier.fillMaxWidth()){
                    if(!reviewing&&!s.importing){handOff{adding=true}}
                }
                CutCompactAddPopup(adding&&!s.importing&&!reviewing&&!setup,maxWidth,{adding=false},{a.import(true)},{a.import(false)})
                if(!adding&&!reviewing)CutAppendImportStatus(maxWidth,s.importing,s.imported,s.toImport,s.importSummary)
            }
            Box(Modifier.weight(1f).fillMaxHeight(),contentAlignment=Alignment.Center){
                if(!reviewing){
                    if(s.editTool!=null||toolClosing)CutGlyphButton(CutGlyph.Stop,"关闭工具",Modifier.fillMaxWidth()){a.closeTool()}
                    else if(setup)CutToolTrayTrigger(Modifier.fillMaxSize(),false,{handOff(onFanToggle)},
                        {tool->handOff{onTool(tool)}},{_,_->})
                    else CutToolTrayTrigger(Modifier.fillMaxSize(),fanOpen,onFanToggle,onTool,onAim)
                }
            }
            Box(Modifier.width(flank).fillMaxHeight(),contentAlignment=Alignment.Center){
                if(!setup&&!reviewing&&wide<.01f){
                    val setupPress=rememberCutPress()
                    Box(Modifier.fillMaxSize().padding(horizontal=8.dp,vertical=6.dp)
                        .clip(CutControlShape).background(CutAccent)
                        .semantics{contentDescription="导出设置"}.cutTouch(setupPress){a.go(CutScreen.SETUP)},
                        contentAlignment=Alignment.Center){
                        CutIcon(CutGlyph.Export,Modifier.size(18.dp),PrimaryExportInk,{setupPress.glow})
                    }
                }
            }
        }
        if(setup||reviewing||wide>.001f){
            val press=rememberCutPress()
            val enabled=!s.stopping&&(reviewing||setup&&s.canStageExport)
            Box(Modifier.align(Alignment.CenterEnd).width(flank+(maxWidth-flank)*wide).fillMaxHeight()
                .padding(horizontal=8.dp,vertical=6.dp).clip(CutControlShape).background(CutAccent)
                .graphicsLayer{alpha=if(enabled)1f else .45f}
                .cutTouch(press,enabled=enabled){
                    focus.clearFocus()
                    if(reviewing)a.start() else a.addToQueue()
                },contentAlignment=Alignment.Center){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    if(reviewing||flank>=102.dp)CutIcon(CutGlyph.Export,Modifier.size(18.dp),PrimaryExportInk)
                    Text(if(reviewing)"导出" else "添加到队列",Modifier.cutTextMotion(press),
                        color=cutTextInk(PrimaryExportInk,press,onLightSurface=true),fontWeight=FontWeight.Bold,
                        fontSize=if(reviewing)13.sp else 11.sp,
                        maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun QueueSizeLine(source:Long?,output:Long){
    val paint=LocalCutPalette.current
    Text(buildAnnotatedString{
        append(source?.let{ExportEstimator.mb(it/1e6)}?:"—")
        append(" / ")
        withStyle(SpanStyle(color=cutQueueNumberChange(source,output).color(paint.sub))){
            append(cutQueueBytesLabel(output,estimated=true))
        }
    },color=paint.sub,fontSize=14.sp,fontWeight=FontWeight.Bold,maxLines=1,style=CutNumericStyle)
}

@Composable
private fun CutQueueSheet(a:CutActivity,tasks:List<CutExportTask>,queue:CutQueue?,modifier:Modifier,interactive:Boolean){
    val paint=LocalCutPalette.current
    val original=remember(tasks){tasks.takeIf{it.all{t->t.input.size>0}}?.sumOf{it.input.size}}
    val estimate=remember(tasks){tasks.sumOf(ExportEstimator::estimatedBytes)}
    val list=rememberLazyListState()
    val running=queue?.phase==CutQueuePhase.RUNNING
    val complete=queue?.phase==CutQueuePhase.RESULT
    val activeIndex=queue?.index
    LaunchedEffect(interactive,queue?.id,activeIndex,running){
        if(interactive&&running&&activeIndex!=null&&activeIndex in tasks.indices&&
            list.layoutInfo.visibleItemsInfo.none{it.index==activeIndex}){
            list.scrollToItem(activeIndex)
        }
    }
    Column(modifier.background(paint.well).cutTopRule().then(if(interactive)Modifier.pointerInput(Unit){
        awaitPointerEventScope{while(true)awaitPointerEvent()}
    }else Modifier)){
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),state=list,userScrollEnabled=interactive,
            contentPadding=PaddingValues(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            itemsIndexed(tasks,key={_,t->t.input.id}){index,task->
                val output=queue?.results?.get(index)
                val skipped=queue?.skipped?.contains(index)==true
                val active=running&&index==activeIndex&&output==null&&!skipped
                CutQueueCard(task,index,result=output,queueProgress=if(active)(queue?.percent?:0)/100f else null,
                    liveFrame=queue?.frame.takeIf{active},note=when{
                        skipped->"已跳过"
                        active&&queue?.error?.isNotBlank()==true->"等待处理"
                        active->"导出中 · ${queue?.percent?:0}%"
                        complete&&output==null->"未导出"
                        else->null
                    },noOutput=output==null&&(skipped||complete))
            }
        }
        if(queue==null)Row(Modifier.fillMaxWidth().cutTopRule().padding(horizontal=14.dp,vertical=10.dp),
            verticalAlignment=Alignment.CenterVertically){
            Text("${tasks.size} 条 · 原始 / 预计",Modifier.weight(1f),color=paint.sub,fontSize=12.sp)
            QueueSizeLine(original,estimate)
        }
        if(interactive&&running&&queue?.error?.isNotBlank()==true)Column(Modifier.fillMaxWidth().cutTopRule().padding(horizontal=10.dp)){
            Text(queue.error,color=Red,fontSize=12.sp)
            Row{CutTextButton(onClick={a.decide("retry")}){Text("重试")};CutTextButton(onClick={a.decide("skip")}){Text("跳过")}}
        }
        if(complete&&queue?.summary?.isNotBlank()==true)Text(queue.summary,color=Red,fontSize=12.sp,
            modifier=Modifier.fillMaxWidth().cutTopRule().padding(horizontal=12.dp,vertical=6.dp))
    }
}

private val CutClipStripCardWidth=64.dp
private val CutClipStripCardHeight=CutClipStripCardWidth*9/16
private val CutClipStripPadding=6.dp
private val CutClipStripHeight=CutClipStripCardHeight+CutClipStripPadding*2

@Composable
private fun CutToolSheet(a:CutActivity,s:CutUiState,c:CutInput,tool:CutTool,progress:State<Float>,active:Boolean,
                         stripAlpha:(String)->Float,dockFromPool:Boolean,
                         onThumb:(String,LayoutCoordinates)->Unit,onContentHeight:(Int)->Unit,
                         onScrollEdge:(Float,Boolean,Boolean)->Float,onGestureDone:(Boolean)->Unit){
    val paint=LocalCutPalette.current
    val strip=rememberLazyListState(maxOf(0,s.focus-4))
    LaunchedEffect(active,s.focus){
        if(active&&s.focus in s.clips.indices&&strip.layoutInfo.visibleItemsInfo.none{it.index==s.focus})
            strip.animateScrollToItem(s.focus)
    }
    val scroll=key(tool,c.id){rememberScrollState()}
    val edge by rememberUpdatedState(onScrollEdge)
    val settle by rememberUpdatedState(onGestureDone)
    val height by rememberUpdatedState(onContentHeight)
    val relay=remember(scroll){
        object:NestedScrollConnection{
            override fun onPreScroll(available:Offset,source:NestedScrollSource):Offset=
                if(source!=NestedScrollSource.UserInput)Offset.Zero
                else Offset(0f,edge(available.y,scroll.value==0,true))
            override fun onPostScroll(consumed:Offset,available:Offset,source:NestedScrollSource):Offset=
                if(source!=NestedScrollSource.UserInput)Offset.Zero
                else Offset(0f,edge(available.y,scroll.value==0,false))
            override suspend fun onPreFling(available:Velocity):Velocity{
                settle(true)
                return Velocity.Zero
            }
        }
    }
    Column(Modifier.fillMaxSize()){
        LazyRow(Modifier.fillMaxWidth().height(CutClipStripHeight).graphicsLayer{
            alpha=progress.value
            if(!dockFromPool)translationY=size.height*(1f-progress.value)
        },
            state=strip,userScrollEnabled=active,contentPadding=PaddingValues(horizontal=6.dp,vertical=CutClipStripPadding),
            horizontalArrangement=Arrangement.spacedBy(6.dp)){
            itemsIndexed(s.clips,key={_,clip->clip.id}){i,clip->
                val shape=RoundedCornerShape(4.dp)
                Box(Modifier.size(CutClipStripCardWidth,CutClipStripCardHeight).clip(shape)
                    .onGloballyPositioned{onThumb(clip.id,it)}
                    .cutPoolClick(enabled=active){a.select(i,false)},contentAlignment=Alignment.Center){
                    Box(Modifier.matchParentSize().graphicsLayer{alpha=stripAlpha(clip.id)}){
                        Tile(clip,false,Modifier.matchParentSize())
                        if(i==s.focus)Box(Modifier.matchParentSize().border(1.5.dp,CutAccent,shape))
                    }
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().graphicsLayer{
            val p=progress.value
            translationY=size.height*(1f-p);alpha=p
        }.background(paint.panel).cutTopRule().nestedScroll(relay)){
            // With content no larger than the viewport ScrollState remains at zero.
            // Keeping the node installed lets edge drag relay without enabling inner travel.
            Column(Modifier.fillMaxSize().verticalScroll(scroll,enabled=active,overscrollEffect=null)){
                Column(Modifier.fillMaxWidth().onSizeChanged{height(it.height)}){
                    if(tool!=CutTool.TRIM)Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal=14.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        CutToolIcon(tool,Modifier.size(20.dp),paint.ink)
                        Text(tool.label,Modifier.weight(1f),color=paint.ink,fontSize=15.sp,fontWeight=FontWeight.SemiBold)
                        if(active)CutGlyphButton(CutGlyph.Stop,"关闭${tool.label}",Modifier.width(42.dp)){a.closeTool()}
                    }
                    when(tool){
                        CutTool.TRIM->CutTrimContent(a,s,c,active)
                        CutTool.AUDIO->CutEditorAudio(a,s,c,active)
                        else->Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportDrawer(modifier:Modifier,onBlankTap:()->Unit,onPullClose:(()->Unit)?,
                         content:@Composable ColumnScope.()->Unit){
    val corner=22.dp
    val shape=RoundedCornerShape(corner)
    val keyboardFocus=LocalFocusManager.current
    val keyboard=androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val close by rememberUpdatedState(onPullClose)
    Column(modifier.fillMaxSize().padding(start=12.dp,end=12.dp,top=4.dp,bottom=10.dp)
        .shadow(24.dp,shape,clip=false,ambientColor=Color.Black,spotColor=Color.Black)
        .clip(shape).background(LocalCutPalette.current.panel).cutTopRimLight(corner)
        .cutClearFocusOnBlankTap{keyboardFocus.clearFocus();keyboard?.hide();onBlankTap()}
        .padding(horizontal=12.dp,vertical=8.dp)){
        Box(Modifier.align(Alignment.CenterHorizontally).width(72.dp).height(16.dp)
            .pointerInput(Unit){
                var pull=0f
                detectVerticalDragGestures(onDragStart={pull=0f},
                    onDragEnd={if(pull>=28.dp.toPx())close?.invoke()}){change,dy->
                    change.consume()
                    pull=(pull+dy).coerceAtLeast(0f)
                }
            },contentAlignment=Alignment.Center){
            Box(Modifier.size(36.dp,4.dp).background(if(CutAccent==CutSelectionOrange)CutDragHandleColor else Color(0xFF525662),RoundedCornerShape(2.dp)))
        }
        content()
    }
}

// The parent observes the final pass, so text inputs, buttons and scrolling still own their gestures.
@Composable
private fun Modifier.cutClearFocusOnBlankTap(clear:()->Unit):Modifier{
    val callback by rememberUpdatedState(clear)
    return pointerInput(Unit){
        awaitEachGesture {
            val first=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Final)
            if(first.isConsumed)return@awaitEachGesture
            val slop=viewConfiguration.touchSlop
            while(true){
                val event=awaitPointerEvent(PointerEventPass.Final)
                if(event.changes.any{it.id!=first.id&&it.pressed})break
                val pointer=event.changes.firstOrNull{it.id==first.id}?:break
                if(pointer.isConsumed||(pointer.position-first.position).getDistance()>slop)break
                if(!pointer.pressed){callback();break}
            }
        }
    }
}
@Composable
private fun Setup(a:CutActivity,s:CutUiState,modifier:Modifier){
    val c=s.current?:return
    var liveLimit by remember{mutableStateOf<Pair<CutMode,Double>?>(null)}
    var tagsExpanded by remember{mutableStateOf(false)}
    val focus=LocalFocusManager.current
    ExportDrawer(modifier.fillMaxWidth(),onBlankTap={tagsExpanded=false},onPullClose={
        if(a.model.now.screen==CutScreen.SETUP){focus.clearFocus();a.back()}
    }){
        Controls(a,s,c,Modifier.weight(1f),tagsExpanded,{tagsExpanded=it}){liveLimit=it}
        Estimate(s,liveLimit)
    }
}
@Composable
internal fun Group(content:@Composable ColumnScope.()->Unit){
    val shape=Shape
    Column(Modifier.fillMaxWidth().clip(shape).background(CutCard).padding(CutExportInset),
        verticalArrangement=Arrangement.spacedBy(6.dp),content=content)
}
@Composable
private fun RowLabel(label:String,content:@Composable RowScope.()->Unit){
    Row(Modifier.fillMaxWidth().heightIn(min=CutExportRowHeight),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)){
        Text(label,color=CutSub,fontSize=13.sp,modifier=Modifier.width(58.dp),
            maxLines=1,overflow=TextOverflow.Ellipsis)
        content()
    }
}
@Composable
private fun ExportOptionPair(left:@Composable ()->Unit,right:@Composable ()->Unit={}){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(9.dp),
        verticalAlignment=Alignment.Top){
        Column(Modifier.weight(1f),content={left()})
        Column(Modifier.weight(1f),content={right()})
    }
}

@Composable
private fun ExportOptionField(label:String,content:@Composable ()->Unit){
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(3.dp)){
        Text(label,color=CutSub,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis,
            modifier=Modifier.padding(start=1.dp))
        content()
    }
}
@Composable
private fun <T> ChoiceBubbles(value:String,items:List<Pair<T,String>>,
                              wide:ExportWideMenuAnchor?=null,valueColor:Color?=null,selectedLabel:String=value,
                              compact:Boolean=false,onChange:(T)->Unit){
    val focus=LocalFocusManager.current
    var open by remember{mutableStateOf(false)}
    val press=rememberCutPress()
    val palette=LocalCutPalette.current
    BoxWithConstraints(Modifier.fillMaxWidth()){
        Row(Modifier.fillMaxWidth().heightIn(min=35.dp).cutInspectorField(open)
            .cutTouch(press,items.isNotEmpty()){if(wide!=null)focus.clearFocus();open=true}
            .padding(horizontal=if(compact)5.dp else 8.dp),verticalAlignment=Alignment.CenterVertically){
            AnimatedContent(value,Modifier.weight(1f),transitionSpec={
                (fadeIn(tween(145))+slideInVertically(tween(145)){it/3})
                    .togetherWith(fadeOut(tween(90)))
            },label="option applied"){text->
                Text(text,Modifier.cutTextMotion(press),
                    color=cutTextInk(valueColor?:palette.ink,press),maxLines=1,overflow=TextOverflow.Ellipsis,
                    fontSize=if(compact)12.sp else 13.sp,style=if(compact)CutNumericStyle else TextStyle.Default)
            }
            if(!compact&&items.isNotEmpty())CutIcon(CutGlyph.Chevron,Modifier.size(16.dp),palette.secondary)
        }
        val menuOptions:@Composable ColumnScope.()->Unit={
            FlowRow(Modifier.padding(5.dp),horizontalArrangement=Arrangement.spacedBy(5.dp),
                verticalArrangement=Arrangement.spacedBy(5.dp)){
                items.forEach{(option,label)->
                    val selected=label==selectedLabel
                    val shape=RoundedCornerShape(7.dp)
                    val pillPress=rememberCutPress()
                    Box(Modifier.heightIn(min=32.dp).clip(shape)
                        .background(if(!selected)palette.control else if(palette.light)palette.panel else palette.raised)
                        .cutTouch(pillPress){open=false;onChange(option)}
                        .padding(horizontal=8.dp,vertical=4.dp),contentAlignment=Alignment.Center){
                        Text(label,Modifier.cutTextMotion(pillPress),
                            color=cutTextInk(if(selected&&!palette.light)CutAccent else palette.ink,pillPress),
                            fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Normal,
                            fontSize=12.sp,maxLines=if(wide==null)1 else Int.MAX_VALUE)
                    }
                }
            }
        }
        if(wide!=null)ExportWideMenu(open&&items.isNotEmpty(),{open=false},wide,menuOptions)
        else CutMenu(open&&items.isNotEmpty(),{open=false},centeredWidth=maxWidth,content=menuOptions)
    }
}

private class ExportWideMenuAnchor(val width:Dp,val leftPx:()->Int)

@Composable
private fun ExportWideMenu(open:Boolean,dismiss:()->Unit,anchor:ExportWideMenuAnchor,
                          content:@Composable ColumnScope.()->Unit){
    val transition=remember{MutableTransitionState(false)}
    transition.targetState=open
    if(!transition.currentState&&!transition.targetState&&transition.isIdle)return
    val side=12.dp
    val sidePx=with(LocalDensity.current){side.roundToPx()}
    val origin by rememberUpdatedState(anchor.leftPx)
    val position=remember(sidePx){object:PopupPositionProvider{
        override fun calculatePosition(anchorBounds:IntRect,windowSize:IntSize,layoutDirection:LayoutDirection,
                                       popupContentSize:IntSize):IntOffset{
            val maxX=(windowSize.width-popupContentSize.width-sidePx).coerceAtLeast(sidePx)
            val x=origin().coerceIn(sidePx,maxX)
            val maxY=(windowSize.height-popupContentSize.height).coerceAtLeast(0)
            val y=if(anchorBounds.bottom<=maxY)anchorBounds.bottom
                else (anchorBounds.top-popupContentSize.height).coerceIn(0,maxY)
            return IntOffset(x,y)
        }
    }}
    Popup(position,dismiss,PopupProperties(focusable=true)){
        AnimatedVisibility(transition,enter=fadeIn(tween(150)),exit=fadeOut(tween(100))){
            // No fixed-height clipping: wrap naturally, and scroll only if the popup reaches the actual screen bounds.
            Column(Modifier.width(anchor.width).cutOptionPopover()
                .verticalScroll(rememberScrollState()).padding(4.dp),content=content)
        }
    }
}

private val ExportSpeedTint=Color(0xffFF8A80)
private const val ExportCustomEdge=-1

private fun exportEven(value:Int,max:Int):Int{
    val cap=(max/2*2).coerceAtLeast(2)
    return (value/2*2).coerceIn(2,cap)
}

@Composable
private fun ExportDimensionInput(label:String,value:Int,maximum:Int,modifier:Modifier,editable:Boolean,onChange:(Int)->Unit){
    var focused by remember{mutableStateOf(false)}
    var draft by remember{mutableStateOf("")}
    val focus=LocalFocusManager.current
    Row(modifier.heightIn(min=35.dp).graphicsLayer{alpha=if(editable)1f else .54f}
        .cutInspectorField(focused&&editable).padding(horizontal=7.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
        Text(if(label=="W")"宽" else "高",color=CutSub,fontSize=12.sp)
        BasicTextField(value=if(focused&&editable)draft else value.toString(),onValueChange={text->
            if(text.length<=8&&text.all{it in '0'..'9'}){
                draft=text
                text.toIntOrNull()?.takeIf{it>=2}?.let{onChange(exportEven(it,maximum))}
            }
        },modifier=Modifier.weight(1f).onFocusChanged{next->
            if(next.isFocused&&!focused)draft=value.toString()
            focused=next.isFocused
        }.semantics{contentDescription=if(label=="W")"输出宽度" else "输出高度"},
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number,imeAction=ImeAction.Done),
            keyboardActions=KeyboardActions(onDone={focus.clearFocus()}),singleLine=true,enabled=editable,
            textStyle=TextStyle(color=CutInk,fontSize=13.sp),cursorBrush=SolidColor(CutInk))
    }
}

@Composable
private fun ExportAspectLink(locked:Boolean,editable:Boolean,onClick:()->Unit){
    val color=if(locked)CutInk else CutSub
    Box(Modifier.size(38.dp,35.dp).graphicsLayer{alpha=if(editable)1f else .54f}
        .cutInspectorField().cutButtonHaptic(editable)
        .clickable(interactionSource=null,indication=null,enabled=editable,onClick=onClick)
        .semantics{contentDescription=if(!editable)"宽高同步，选择自定义后可调整" else
            if(locked)"锁定宽高比，点击解锁" else "独立宽高，点击锁定"},
        contentAlignment=Alignment.Center){
        Canvas(Modifier.size(20.dp)){
            val stroke=Stroke(width=1.3.dp.toPx())
            val w=size.width
            val h=size.height
            rotate(-42f){
                val gap=if(locked).00f else .18f
                drawRoundRect(color,Offset(w*.09f,h*.32f),androidx.compose.ui.geometry.Size(w*(.47f-gap),h*.36f),
                    androidx.compose.ui.geometry.CornerRadius(h*.15f),style=stroke)
                drawRoundRect(color,Offset(w*(.44f+gap),h*.32f),androidx.compose.ui.geometry.Size(w*(.47f-gap),h*.36f),
                    androidx.compose.ui.geometry.CornerRadius(h*.15f),style=stroke)
            }
        }
    }
}

private enum class ExportSettingsTab(val label:String){ VIDEO("视频"), AUDIO("音频"), FILE("文件") }

private val ExportSettingsTabLabels=ExportSettingsTab.entries.map{it.label}

@Composable
private fun Controls(a:CutActivity,s:CutUiState,c:CutInput,modifier:Modifier,
                     tagsExpanded:Boolean,onTagsExpanded:(Boolean)->Unit,
                     onEstimate:(Pair<CutMode,Double>?)->Unit){
    val t=ExportEstimator.globalTask(s,c)
    var sliderContact by remember{mutableStateOf(false)}
    var qualityExpanded by rememberSaveable{mutableStateOf(true)}
    fun global(change:(CutConfig)->CutConfig)=a.model.edit{it.copy(config=change(it.config))}
    fun limit(next:Double){
        val v=ExportEstimator.rounded(next,t.mode)
        global{if(t.mode==CutMode.RATE)it.copy(rate=v) else it.copy(size=v)}
    }
    val encoders by produceState(emptySet<String>()){
        value=withContext(Dispatchers.IO){cutAvailableVideoEncoderMimes()}
    }
    val videoPage:@Composable ColumnScope.()->Unit={
        CutMetaToggle(t.exportVideo,label="导出视频",modifier=Modifier.fillMaxWidth()){v->
            onEstimate(null)
            global{it.withVideoEnabled(v)}
        }
        if(t.exportVideo){
        BoxWithConstraints(Modifier.fillMaxWidth()){
            var menuLeft by remember{mutableIntStateOf(0)}
            val popup=ExportWideMenuAnchor(maxWidth){menuLeft}
            val speedOverride=s.hasRetimedClips
            val columnGap=if(maxWidth<285.dp)6.dp else 8.dp
            Column(Modifier.fillMaxWidth().onGloballyPositioned{menuLeft=it.positionInWindow().x.roundToInt()},
                verticalArrangement=Arrangement.spacedBy(5.dp)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(columnGap),
                    verticalAlignment=Alignment.Top){
                    Column(Modifier.weight(1f)){
                        ExportOptionField("格式"){
                            val formats=CutContainer.entries.filter{it.supportedCodecs(encoders).isNotEmpty()}
                            ChoiceBubbles(t.container.label,formats.map{it to it.label},wide=popup,compact=true){v->
                                if(v!=t.container)global{it.withContainer(v,v.supportedCodecs(encoders))}
                            }
                        }
                    }
                    Column(Modifier.weight(1f)){
                        ExportOptionField("编码"){
                            val installed=t.container.supportedCodecs(encoders)
                            val autoCodec=CutCodec.HEVC.takeIf{it in installed}?:installed.firstOrNull()?:t.codec
                            val auto="自动（默认 ${autoCodec.label}）"
                            val codecs:List<Pair<CutCodec?,String>> =
                                (if(t.container==CutContainer.MP4)listOf(null to auto) else emptyList())+installed.map{it to it.label}
                            val isAuto=t.container==CutContainer.MP4&&!s.config.codecExplicit
                            val short=if(t.codec==CutCodec.MPEG4)"MPEG4" else t.codec.label
                            ChoiceBubbles(if(isAuto)"自动" else short,codecs,wide=popup,
                                selectedLabel=if(isAuto)auto else t.codec.label,compact=true){v->
                                global{it.copy(codec=v?:autoCodec,codecExplicit=v!=null)}
                            }
                        }
                    }
                    Column(Modifier.weight(1f)){
                        ExportOptionField("帧率"){
                            if(speedOverride){
                                ChoiceBubbles("自定义*",listOf(Unit to "自定义 * · 按各片段变速联动"),wide=popup,
                                    valueColor=ExportSpeedTint,selectedLabel="自定义 * · 按各片段变速联动",compact=true){}
                            }else{
                                val opts=listOf(0 to "复制",24 to "24 fps",25 to "25 fps",30 to "30 fps",
                                    48 to "48 fps",50 to "50 fps",60 to "60 fps")
                                ChoiceBubbles(if(s.config.fps==0)"复制" else s.config.fps.toString(),opts,wide=popup,
                                    selectedLabel=if(s.config.fps==0)"复制" else "${s.config.fps} fps",compact=true){v->
                                    global{it.copy(fps=v)}
                                }
                            }
                        }
                    }
                    Column(Modifier.weight(1f)){
                        ExportOptionField("分辨率"){
                            val choices=remember(s.clips){ExportEstimator.resolutionOptions(s.clips)}
                            ChoiceBubbles(cutResolutionOptionLabel(t.edge),choices,wide=popup,compact=true){v->
                                global{it.copy(edge=v)}
                            }
                        }
                    }
                }
                run {
                    val editable=t.edge==ExportCustomEdge
                    val sourceW=c.width.coerceAtLeast(2)
                    val sourceH=c.height.coerceAtLeast(2)
                    // Lock stores the most recently edited axis only; the estimator
                    // derives the opposite one once, avoiding double even-pixel rounding.
                    val (width,height)=t.outputDimensions
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(7.dp)){
                        ExportDimensionInput("W",width,sourceW,Modifier.weight(1f),editable){next->
                            global{it.copy(customWidth=next,customHeight=if(it.lockDimensions)null else it.customHeight?:height)}
                        }
                        ExportAspectLink(!editable||s.config.lockDimensions,editable){
                            global{cfg->if(cfg.lockDimensions)cfg.copy(lockDimensions=false,customWidth=width,customHeight=height)
                                else cfg.copy(lockDimensions=true,customWidth=width,customHeight=null)}
                        }
                        ExportDimensionInput("H",height,sourceH,Modifier.weight(1f),editable){next->
                            global{it.copy(customHeight=next,customWidth=if(it.lockDimensions)null else it.customWidth?:width)}
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp),
            verticalAlignment=Alignment.CenterVertically){
            val press=rememberCutPress()
            Row(Modifier.heightIn(min=36.dp)
                .semantics{contentDescription=if(qualityExpanded)"质量，收起调整" else "质量，展开调整"}
                .cutTouch(press){qualityExpanded=!qualityExpanded},
                horizontalArrangement=Arrangement.spacedBy(5.dp),verticalAlignment=Alignment.CenterVertically){
                Text("质量",Modifier.cutTextMotion(press),color=cutTextInk(CutInk,press),fontSize=13.sp)
                CutIcon(if(qualityExpanded)CutGlyph.Up else CutGlyph.Chevron,Modifier.size(13.dp),CutSecondary)
            }
            CutModeToggle(t.mode){m->
                if(m!=t.mode){global{it.copy(mode=m)}}
                qualityExpanded=true
            }
        }
        if(qualityExpanded){
        val scale=ExportEstimator.scale(s.clips,t.mode)
        val pct=(t.limit/scale).toFloat().coerceIn(0f,1f)
        var drag by remember(t.mode){mutableFloatStateOf(-1f)}
        var step by remember(t.mode){mutableIntStateOf(-1)}
        val sliderLabel=if(t.mode==CutMode.RATE)"最大码率" else "最大体积"
        val original=ExportEstimator.source(c,t.mode)
        RowLabel(if(t.mode==CutMode.RATE)"最大码率" else "最大体积"){
            Spacer(Modifier.weight(1f))
            LimitField(if(drag<0f)t.limit else ExportEstimator.rounded(drag*scale,t.mode),t.mode,Modifier.width(67.dp),::limit)
            Text(t.mode.unit+(if(original>0)" / "+(if(t.mode==CutMode.SIZE)ExportEstimator.mb(original) else ExportEstimator.num(original)+" Mbps") else ""),
                color=Sub,fontSize=11.sp,maxLines=1)
        }
        CutThinSlider(if(drag<0f)pct else drag,sliderLabel,contact={sliderContact=it},compact=true,change={f->
            val n=(f*20).toInt()
            val previous=if(step<0)(pct*20).toInt() else step
            a.exportTicks(cutTickCount(previous,n))
            step=n;drag=f
            onEstimate(t.mode to ExportEstimator.rounded(f*scale,t.mode))
        },finished={commit->
            val latest=drag
            drag=-1f;step=-1
            if(commit&&latest>=0f)limit(latest*scale)
            onEstimate(null)
        })
        }
        }
    }
    val audioPage:@Composable ColumnScope.()->Unit={
        val kept=t.audioMode!=CutAudioMode.MUTE
        CutMetaToggle(kept,label="导出音频",modifier=Modifier.fillMaxWidth()){v->global{it.withAudioEnabled(v)}}
        if(kept){
            BoxWithConstraints(Modifier.fillMaxWidth()){
                var menuLeft by remember{mutableIntStateOf(0)}
                val popup=ExportWideMenuAnchor(maxWidth){menuLeft}
                Row(Modifier.fillMaxWidth().onGloballyPositioned{menuLeft=it.positionInWindow().x.roundToInt()},
                    horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.Top){
                    Column(Modifier.weight(1f)){
                        ExportOptionField("编码格式"){
                            val modes=t.container.audioModes().filter{it!=CutAudioMode.MUTE}.map{it to it.label}
                            ChoiceBubbles(t.audioMode.label,modes,wide=popup){v->global{it.copy(audioMode=v)}}
                        }
                    }
                    Column(Modifier.weight(1f)){
                        ExportOptionField("采样率"){
                            val rates=cutSelectableAudioRates(t.audioMode)
                            ChoiceBubbles(cutAudioRateForMode(t.audioMode,t.audioSampleRate).label,
                                rates.map{it to it.label},wide=popup){v->global{it.copy(audioSampleRate=v)}}
                        }
                    }
                    Column(Modifier.weight(1f)){
                        if(t.audioMode==CutAudioMode.AAC)ExportOptionField("码率"){
                            ChoiceBubbles("${t.audioKbps} kbps",listOf(64,128,192).map{it to "$it kbps"},wide=popup){v->
                                global{it.copy(audioKbps=v)}
                            }
                        }
                    }
                }
            }
            if(t.audioMode==CutAudioMode.OPUS)Text("Opus 不支持 44.1 kHz；使用不高于源值的可用采样率。",
                color=Sub,fontSize=11.sp)
            if(t.audioMode.encodedMime!=null&&s.clips.any{(it.tracks?.size?:0)>1})
                Text("批次中含多音轨素材；重编码时每个素材仅输出一条音轨。",color=Sub,fontSize=11.sp)
        }
    }
    val filePage:@Composable ColumnScope.()->Unit={
        val first=s.clips.firstOrNull()?:c
        val fm=LocalFocusManager.current
        CutNameEditor(t.name,ExportEstimator.preview(ExportEstimator.globalTask(s,first),0),
            first.name,t.customName,t.nameSeparator,tagsExpanded,onTagsExpanded,
            onCustomName={text->global{it.copy(customName=text?.let{v->CutOutputName.customStem(v,t.outputExtension)})}},
            onSeparator={text->global{it.copy(nameSeparator=text)}},
            {sliderContact=it},showCaptureDate=s.clips.any{it.recordedAt!=null},below={
            Group {
                val pathLabel=if(!t.exportVideo&&t.dir.uri==null)"Music/CUT" else t.dir.label
                RowLabel("路径"){
                    val pathPress=rememberCutPress()
                    Box(Modifier.weight(1f).heightIn(min=38.dp).cutInspectorField()
                        .cutTouch(pathPress){fm.clearFocus();a.chooseDir()}
                        .semantics{contentDescription="选择文件夹，当前路径 $pathLabel"}
                        .padding(horizontal=8.dp),contentAlignment=Alignment.CenterStart){
                        Text(pathLabel,Modifier.cutTextMotion(pathPress),color=cutTextInk(CutInk,pathPress),
                            fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    val resetPress=rememberCutPress()
                    Box(Modifier.width(CutExportAccessoryWidth).height(CutExportRowHeight)
                        .semantics{contentDescription="恢复默认路径"}
                        .cutTouch(resetPress){fm.clearFocus();a.resetDir()},contentAlignment=Alignment.Center){
                        CutIcon(CutGlyph.Reset,Modifier.size(18.dp),CutSecondary,{resetPress.glow})
                    }
                }
            }
            Group {
                CutDataControls(a,s)
                if(t.container!=CutContainer.MP4)Text("该格式不内嵌拍摄日期或位置。保存到系统相册时，可保留相册中的拍摄时间。",
                    color=CutSecondary,fontSize=11.sp)
            }
        }){global{g->g.copy(name=it)}}
    }

    var tabIndex by rememberSaveable{mutableIntStateOf(ExportSettingsTab.VIDEO.ordinal)}
    var settings by remember{mutableStateOf(false)}
    val tab=ExportSettingsTab.entries[tabIndex]
    val focusManager=LocalFocusManager.current
    Column(modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Row(Modifier.fillMaxWidth(),
            horizontalArrangement=Arrangement.spacedBy(6.dp),verticalAlignment=Alignment.CenterVertically){
            Box{
                CutExportHeaderButton(CutGlyph.Settings,"界面设置",s.screen==CutScreen.SETUP){
                    focusManager.clearFocus()
                    onTagsExpanded(false)
                    settings=true
                }
                DropdownMenu(settings,{settings=false},containerColor=LocalCutPalette.current.popover){
                    Box(Modifier.padding(horizontal=CutExportInset,vertical=3.dp)){
                        CutSegmentedToggle(CutTone.entries.map{it.label},s.tone.ordinal,Modifier.width(132.dp)){i->
                            a.setTone(CutTone.entries[i])
                            settings=false
                        }
                    }
                }
            }
            CutSegmentedToggle(ExportSettingsTabLabels,tabIndex,Modifier.weight(1f)){next->
                if(next!=tabIndex){
                    focusManager.clearFocus()
                    sliderContact=false
                    onEstimate(null)
                    onTagsExpanded(false)
                    tabIndex=next
                }
            }
            CutExportHeaderButton(CutGlyph.Stop,"关闭导出设置",s.screen==CutScreen.SETUP){
                focusManager.clearFocus()
                sliderContact=false
                a.back()
            }
        }
        key(tab){
            val scroll=rememberScrollState()
            val body=Modifier.weight(1f)
                .cutEdgeDismiss(s.screen==CutScreen.SETUP,true,{scroll.value==0},{sliderContact}){focusManager.clearFocus();a.back()}
                .verticalScroll(scroll)
            Box(body.fillMaxWidth()){
                when(tab){
                    ExportSettingsTab.VIDEO->Group(content=videoPage)
                    ExportSettingsTab.AUDIO->Group(content=audioPage)
                    ExportSettingsTab.FILE->Column(content=filePage)
                }
            }
        }
    }
}

@Composable
private fun CutExportHeaderButton(glyph:CutGlyph,label:String,enabled:Boolean,onClick:()->Unit){
    val press=rememberCutPress()
    val circle=RoundedCornerShape(50)
    Box(Modifier.width(32.dp).height(30.dp).semantics{contentDescription=label}.cutTouch(press,enabled,onClick),
        contentAlignment=Alignment.Center){
        Box(Modifier.size(26.dp).background(LocalCutPalette.current.control,circle),contentAlignment=Alignment.Center){
            CutIcon(glyph,Modifier.size(14.dp),CutSecondary,{press.glow})
        }
    }
}

@Composable
private fun LimitField(value:Double,mode:CutMode,modifier:Modifier,onChange:(Double)->Unit){
    var focused by remember(mode){mutableStateOf(false)}
    var draft by remember(mode){mutableStateOf("")}
    var dirty by remember(mode){mutableStateOf(false)}
    val fm=LocalFocusManager.current
    val commit by rememberUpdatedState(onChange)
    BasicTextField(value=if(focused)draft else ExportEstimator.num(value),onValueChange={draft=it.take(10);dirty=true},singleLine=true,
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal,imeAction=ImeAction.Done),
        keyboardActions=KeyboardActions(onDone={fm.clearFocus()}),
        textStyle=TextStyle(color=CutInk,fontSize=14.sp),cursorBrush=SolidColor(CutInk),
        modifier=modifier.cutInspectorField(focused).padding(horizontal=6.dp,vertical=4.dp).onFocusChanged{event->
            if(event.isFocused&&!focused){draft=ExportEstimator.num(value);dirty=false}
            if(!event.isFocused&&focused&&dirty)draft.trim().replace(',','.').toDoubleOrNull()
                ?.takeIf{n->n.isFinite()&&n in .1..mode.max}?.let{commit(it)}
            focused=event.isFocused
        }
            .semantics{contentDescription="输入最大值"})
}
@Composable
private fun SizeComparison(out:Long,source:Long?,estimated:Boolean){
    val paint=LocalCutPalette.current
    val estimate=if(estimated)cutEstimatedSizeColor(source,out,paint.sub) else compared(source,out,paint)
    val amountColor=if(estimated&&paint.light&&estimate!=paint.sub)lerp(estimate,Color.Black,.47f) else estimate
    val after=ExportEstimator.mb(out/1e6)
    val before=source?.let{ExportEstimator.mb(it/1e6)}?:"—"
    Text(buildAnnotatedString{
        withStyle(SpanStyle(color=amountColor,fontWeight=FontWeight.Bold)){
            append(if(estimated)"≈ $after" else after)
        }
        append(" / $before")
    },color=paint.sub,fontSize=17.sp,maxLines=1,overflow=TextOverflow.Ellipsis,style=CutNumericStyle)
}
@Composable
private fun Estimate(s:CutUiState,liveLimit:Pair<CutMode,Double>?=null){
    if(!s.canStageExport){
        val hint=if(s.config.audioMode==CutAudioMode.MUTE)"请至少开启一项输出" else "当前素材没有可导出的音轨"
        Text(hint,Modifier.fillMaxWidth().padding(horizontal=CutExportInset,vertical=8.dp),color=CutSecondary,fontSize=12.sp)
        return
    }
    val estimate=remember(s.clips,s.config,liveLimit){
        val adjusted=if(liveLimit!=null&&liveLimit.first==s.config.mode){
            val cfg=if(s.config.mode==CutMode.RATE)s.config.copy(rate=liveLimit.second) else s.config.copy(size=liveLimit.second)
            s.copy(config=cfg)
        }else s
        (s.clips.sumOf{ExportEstimator.estimate(ExportEstimator.globalTask(adjusted,it))}*1e6).toLong()
    }
    val source=remember(s.clips){s.clips.takeIf{it.isNotEmpty()&&it.all{clip->clip.size>0}}?.sumOf{it.size}}
    Row(Modifier.fillMaxWidth().padding(top=5.dp).cutTopRule().padding(horizontal=CutExportInset,vertical=8.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
        Text(if(s.config.exportVideo)"${s.clips.size} 条 · 预计" else "仅导出音频 · M4A",
            modifier=Modifier.weight(1f),color=CutInk,fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        SizeComparison(estimate,source,true)
    }
}
