package compressedge.joshattic.us

import kotlin.math.abs

internal fun cutDeckDragProgress(distance:Float,screenWidth:Float):Float =
    (abs(distance)/(screenWidth.coerceAtLeast(1f)*.28f)).coerceIn(0f,1f)

internal fun cutDeckShouldTurn(distance:Float,velocity:Float,screenWidth:Float,minFlingDistance:Float,minFlingSpeed:Float):Boolean {
    val forwardSpeed=if(distance<0f)-velocity else velocity
    return cutDeckDragProgress(distance,screenWidth)>=1f ||
        abs(distance)>minFlingDistance&&forwardSpeed>minFlingSpeed
}

internal fun cutDrawerShouldSettle(distance:Float,velocity:Float,cutoff:Float,minFlingSpeed:Float):Boolean =
    distance>=cutoff||distance>=cutoff/3f&&velocity>=minFlingSpeed

internal fun cutFilmCanStart(atTop:Boolean,dx:Float,dy:Float):Boolean =
    atTop && dy>0f && dy>abs(dx)*1.5f

/** Locks once the pointer leaves touch slop; a slider contact cannot turn into dismissal. */
internal class CutDismissPull(private val slop:Float,private val cutoff:Float,
                              private val direction:Int,atEdgeOnDown:Boolean){
    private var axis=if(atEdgeOnDown)0 else -1
    fun move(dx:Float,dy:Float,atEdge:Boolean,blocked:Boolean):Boolean{
        val forward=dy*direction
        if(blocked||!atEdge)axis=-1
        else if(axis==0&&maxOf(abs(dx),abs(dy))>=slop)
            axis=if(forward>abs(dx)*1.5f)1 else -1
        return axis==1
    }
    fun shouldDismiss(dy:Float,atEdge:Boolean):Boolean=axis==1&&atEdge&&dy*direction>=cutoff
}

internal fun cutSliderTakesDrag(dx:Float,dy:Float,slop:Float):Boolean =
    abs(dx)>=slop&&abs(dx)>abs(dy)

/** Counts only unconsumed finger distance AFTER the next pointer event sees the list at its edge. */
internal class CutScrollEdgePull(private val slop:Float,private val direction:Int,initialAtEdge:Boolean=false){
    private var axis=0 // 0 unknown, 1 vertical, -1 horizontal
    private var wasAtEdge=initialAtEdge
    var distance=0f
        private set

    fun move(totalX:Float,totalY:Float,deltaY:Float,atEdge:Boolean):Float{
        if(axis==0&&maxOf(abs(totalX),abs(totalY))>=slop)
            axis=if(abs(totalY)>abs(totalX)*1.25f)1 else -1
        if(!atEdge)distance=0f
        else if(axis==1&&wasAtEdge)
            distance=(distance+deltaY*direction).coerceAtLeast(0f)
        wasAtEdge=atEdge
        return distance
    }

    fun shouldDismiss(cutoff:Float):Boolean = distance>=cutoff
}

internal fun cutFilmAtTop(canScrollBackward:Boolean,index:Int,offset:Int):Boolean =
    !canScrollBackward || (index==0&&offset<=1)

/** The source route owns a pull only until the first release. */
internal enum class CutFilmDrag(val origin:CutScreen,val destination:CutScreen){
    OPEN(CutScreen.DECK,CutScreen.FILM), CLOSE(CutScreen.FILM,CutScreen.DECK);
    fun destinationOnRelease(active:CutScreen,commit:Boolean):CutScreen?=
        destination.takeIf{active==origin&&commit}

    companion object{
        fun from(route:CutScreen):CutFilmDrag?=when(route){
            CutScreen.DECK->OPEN
            CutScreen.FILM->CLOSE
            else->null
        }
    }
}

/** Width-first fit for the shared film, setup, and queue preview. */
internal fun cutPanelVideoHeight(width:Float,available:Float,ratio:Float,stageMax:Float):Float =
    minOf(width/ratio.coerceAtLeast(.01f),available*.5f,stageMax).coerceAtLeast(1f)

internal const val CUT_POOL_RETURN_DP=34
internal const val CUT_DETAIL_RETURN_DP=36

/** Finger-only observer: ordinary list travel, flings and horizontal gestures never dismiss. */
internal fun cutPoolPullCommits(distance:Float,threshold:Float,atEdge:Boolean,blocked:Boolean):Boolean =
    atEdge&&!blocked&&distance>=threshold

internal val cutPreviewRoutes=setOf(CutScreen.FILM,CutScreen.DECK,CutScreen.DETAILS)

/** Keep the shield mounted until the settings layer is visually gone, even after navigation. */
internal fun cutSetupShieldVisible(route:CutScreen,entering:Boolean,leaving:Boolean):Boolean =
    route==CutScreen.SETUP||entering||leaving

/** Only a single, stationary tap may close the export modal. A drag cannot turn back into a tap. */
internal class CutSetupScrimTap(private val slop:Float){
    private var rejected=false
    fun move(distance:Float,multiTouch:Boolean){
        if(multiTouch||distance>slop)rejected=true
    }
    fun release(enabled:Boolean):Boolean=enabled&&!rejected
}

/** Screen-space anchors for the same point on the video, including stage scale. */
internal data class CutPreviewStops(val film:Float,val deck:Float,val details:Float){
    fun position(point:Float):Float=if(point<deck)
        ((point-deck)/(deck-film).coerceAtLeast(1f)).coerceIn(-1f,0f)
    else ((point-deck)/(details-deck).coerceAtLeast(1f)).coerceIn(0f,1f)

    fun destination(point:Float):CutScreen = cutPreviewProgressDestination(position(point))

    /** Deep travel beyond home unlocks the opposite panel; a short cross stays at home. */
    fun dragProgress(point:Float,origin:CutScreen,homeBuffer:Float):Float{
        val buffer=homeBuffer.coerceAtLeast(0f)
        return when{
            origin==CutScreen.FILM&&point>deck->{
                val gap=(details-deck).coerceAtLeast(1f)
                val gate=buffer.coerceAtMost(gap*.35f)
                ((point-deck-gate)/(gap-gate)).coerceIn(0f,1f)
            }
            origin==CutScreen.DETAILS&&point<deck->{
                val gap=(deck-film).coerceAtLeast(1f)
                val gate=buffer.coerceAtMost(gap*.35f)
                -((deck-point-gate)/(gap-gate)).coerceIn(0f,1f)
            }
            else->position(point)
        }
    }
}

/** The drag stays continuous; only finger-up commits a route. A short deliberate
 * swipe from a docked preview may return home without traversing half the screen. */
internal fun cutPreviewReleaseRoute(origin:CutScreen,nearest:CutScreen,distanceDp:Float,
                                    commit:Boolean,homeSwipe:Boolean,poolSwipe:Boolean=false):CutScreen=when{
    !commit->origin
    origin==CutScreen.DETAILS&&nearest==CutScreen.DETAILS&&distanceDp<=-CUT_DETAIL_RETURN_DP.toFloat()->CutScreen.DECK
    origin==CutScreen.FILM&&nearest==CutScreen.FILM&&distanceDp>=(if(poolSwipe)CUT_POOL_RETURN_DP else 48).toFloat()->CutScreen.DECK
    homeSwipe&&origin==CutScreen.DECK&&nearest==CutScreen.DECK&&distanceDp>=45f->CutScreen.DETAILS
    homeSwipe&&origin==CutScreen.DECK&&nearest==CutScreen.DECK&&distanceDp<=-75f->CutScreen.FILM
    else->nearest
}

/** Keep the horizontal swipe proportional to a narrow portrait card, with a
 * viewport-based floor so an extremely skinny clip does not turn accidentally. */
internal fun cutDeckSwipeWidth(viewportWidth:Float,visibleWidth:Float):Float =
    visibleWidth.coerceIn(viewportWidth*.45f,viewportWidth)

internal fun cutDeckSettledScale(stageHeight:Float,contentHeight:Float):Float =
    minOf(1f,stageHeight*.77f/contentHeight.coerceAtLeast(1f)).coerceAtLeast(.01f)

internal fun cutAllowsFullscreen(route:CutScreen):Boolean =
    route==CutScreen.DECK||route==CutScreen.FILM||route==CutScreen.DETAILS

internal fun cutFullscreenLandscape(width:Int,height:Int):Boolean =
    height>0&&width>height

internal fun cutFilmFoldRange(viewportWidth:Float,expandedHeight:Float,portrait:Boolean):Float =
    if(portrait)(expandedHeight-viewportWidth*9f/16f).coerceAtLeast(0f) else 0f

/** Positive drag restores the portrait stage; negative drag folds it. */
internal fun cutFilmFoldDrag(current:Float,availableY:Float,range:Float):Float =
    (current-availableY).coerceIn(0f,range.coerceAtLeast(0f))

/** Fit the actual source aspect above a separate controls row, reserving room for metadata. */
internal fun cutDetailsDockHeight(width:Float,available:Float,controlsHeight:Float,ratio:Float):Float {
    val videoAndInspector=(available-controlsHeight).coerceAtLeast(1f)
    val inspector=minOf(140f,videoAndInspector/3f)
    return minOf(width/ratio.coerceAtLeast(.01f),videoAndInspector-inspector).coerceAtLeast(1f)
}

internal fun cutFilmEntryOffset(progress:Float,timelineTop:Float,dockTop:Float,screenHeight:Float,controlsHeight:Float):Float =
    maxOf(timelineTop-dockTop,(screenHeight-dockTop-controlsHeight).coerceAtLeast(0f)*(1f-progress.coerceIn(0f,1f)))

internal fun cutDetailsEntryOffset(progress:Float,previewTop:Float,dockedTop:Float):Float =
    minOf(previewTop-dockedTop,-dockedTop*(1f-progress.coerceIn(0f,1f)))

/** Preserve field order while letting longer values occupy an entire row. */
internal fun cutInspectorRows(wide:List<Boolean>,columns:Int):List<List<Int>> = buildList{
    val count=columns.coerceAtLeast(1)
    var row=mutableListOf<Int>()
    wide.forEachIndexed{index,spanAll->
        if(spanAll){
            if(row.isNotEmpty()){add(row);row=mutableListOf()}
            add(listOf(index))
        }else{
            row.add(index)
            if(row.size==count){add(row);row=mutableListOf()}
        }
    }
    if(row.isNotEmpty())add(row)
}


/** Controls follow the transformed frame edge, not a separately animated row position. */
internal fun cutPreviewTransportTop(stageCenter:Float,translation:Float,frameHeight:Float,
                                    scale:Float,localDrop:Float=0f):Float =
    (stageCenter+translation+(frameHeight/2f+localDrop)*scale).coerceAtLeast(0f)

/** Parent input stays fixed while the preview translates underneath the finger. */
internal fun cutPreviewCanStart(route:CutScreen,startedInPreview:Boolean):Boolean =
    route==CutScreen.DECK || (startedInPreview&&(route==CutScreen.FILM||route==CutScreen.DETAILS))

internal fun cutPreviewPullDirection(route:CutScreen,dx:Float,dy:Float):Boolean =
    abs(dy)>abs(dx) && when(route){
        CutScreen.DECK->true
        CutScreen.FILM->dy>0f
        CutScreen.DETAILS->dy<0f
        else->false
    }

/** Hit only the displayed card once the window point is mapped through its transform. */
internal fun cutPreviewLocalHit(x:Float,y:Float,width:Int,height:Int):Boolean =
    x>=0f&&y>=0f&&x<width&&y<height

internal fun cutPreviewBandGrab(y:Float,bottom:Float,frameHeight:Float,scale:Float):Float? {
    val top=bottom-frameHeight*scale
    return if(y>=top&&y<bottom)(y-(top+bottom)/2f)/scale.coerceAtLeast(.01f) else null
}

internal fun cutPreviewProgressDestination(progress:Float):CutScreen=when{
    progress<=-.5f->CutScreen.FILM
    progress>=.5f->CutScreen.DETAILS
    else->CutScreen.DECK
}

internal data class CutPreviewDragFrame(val motion:Float,val panel:Float)

/** A reveal threshold changes opacity and the release target, never finger-driven video motion. */
internal fun CutPreviewStops.dragFrame(point:Float,origin:CutScreen,homeBuffer:Float):CutPreviewDragFrame =
    CutPreviewDragFrame(motion=position(point),panel=dragProgress(point,origin,homeBuffer))

internal class CutNativePreviewPull(val route:CutScreen,val x:Float,val y:Float){
    var owned=false
    var rejected=false
    fun distance(screenY:Float):Float=screenY-y

    /** null waits for slop, false relinquishes the stream to tap/horizontal handlers. */
    fun accepts(screenX:Float,screenY:Float,slop:Float):Boolean?{
        val dx=screenX-x
        val dy=distance(screenY)
        if(maxOf(abs(dx),abs(dy))<slop)return null
        return cutPreviewPullDirection(route,dx,dy)
    }
}
