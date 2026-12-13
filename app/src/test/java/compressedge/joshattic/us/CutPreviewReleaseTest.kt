package compressedge.joshattic.us

import org.junit.Assert.*
import org.junit.Test

class CutPreviewReleaseTest{
    @Test fun aCapturedLocalFunctionReferenceCanRetainThePreviousScreen(){
        fun oldHandler(route:CutScreen):()->CutScreen{
            fun current()=route
            return ::current
        }
        val stale=androidx.compose.runtime.mutableStateOf(oldHandler(CutScreen.DECK))
        stale.value=oldHandler(CutScreen.FILM)
        assertEquals(CutScreen.DECK,stale.value())

        fun newHandler(route:CutScreen):()->CutScreen = { route }
        val current=androidx.compose.runtime.mutableStateOf(newHandler(CutScreen.DECK))
        for(route in listOf(CutScreen.FILM,CutScreen.DETAILS,CutScreen.DECK)){
            current.value=newHandler(route)
            assertEquals(route,current.value())
        }
    }

    @Test fun onlyVideoPixelsClaimAWindowTouchAfterTheStageTransform(){
        assertTrue(cutPreviewLocalHit(91f,18f,180,320))
        assertFalse(cutPreviewLocalHit(-1f,18f,180,320))
        assertFalse(cutPreviewLocalHit(91f,320f,180,320))
        assertFalse(cutPreviewLocalHit(Float.NaN,18f,180,320))
    }
    @Test fun nativePreviewPullTracksRealWindowMotionBeforeTheVideoReceivesIt(){
        val details=CutNativePreviewPull(CutScreen.DETAILS,160f,670f)
        assertNull(details.accepts(162f,667f,8f))
        assertEquals(true,details.accepts(164f,620f,8f))
        assertEquals(-195f,details.distance(475f),0f)
        val film=CutNativePreviewPull(CutScreen.FILM,170f,120f)
        assertEquals(true,film.accepts(172f,190f,8f))
        assertEquals(false,film.accepts(224f,122f,8f))
        assertEquals(false,film.accepts(171f,90f,8f))
    }
    @Test fun evenWhenTheOppositePanelIsGatedTheVideoStillMovesWithTheFinger(){
        val stops=CutPreviewStops(100f,300f,560f)
        val up=stops.dragFrame(285f,CutScreen.DETAILS,24f)
        val down=stops.dragFrame(315f,CutScreen.FILM,24f)
        assertEquals(-.075f,up.motion,.0001f)
        assertEquals(0f,up.panel,0f)
        assertEquals(15f/260f,down.motion,.0001f)
        assertEquals(0f,down.panel,0f)
        assertEquals(CutScreen.DECK,cutPreviewProgressDestination(up.panel))
        assertEquals(CutScreen.DECK,cutPreviewProgressDestination(down.panel))
        assertTrue(stops.dragFrame(250f,CutScreen.DETAILS,24f).panel<0f)
        assertTrue(stops.dragFrame(350f,CutScreen.FILM,24f).panel>0f)
    }
    @Test fun crossingHomeRequiresExtraTravelBeforeTheOppositePanelAppears(){
        val stops=CutPreviewStops(100f,300f,560f)
        assertEquals(0f,stops.dragProgress(320f,CutScreen.FILM,24f),0f)
        assertEquals(0f,stops.dragProgress(280f,CutScreen.DETAILS,24f),0f)
        assertEquals(CutScreen.DECK,cutPreviewProgressDestination(stops.dragProgress(340f,CutScreen.FILM,24f)))
        assertEquals(CutScreen.DECK,cutPreviewProgressDestination(stops.dragProgress(260f,CutScreen.DETAILS,24f)))
        assertEquals(CutScreen.DETAILS,cutPreviewProgressDestination(stops.dragProgress(500f,CutScreen.FILM,24f)))
        assertEquals(CutScreen.FILM,cutPreviewProgressDestination(stops.dragProgress(130f,CutScreen.DETAILS,24f)))
        assertTrue(stops.dragProgress(310f,CutScreen.DECK,24f)>0f)
    }
    @Test fun dockedVideoPullsUseTheSameParentButLeavePanelContentToScroll(){
        assertTrue(cutPreviewCanStart(CutScreen.DECK,false))
        assertTrue(cutPreviewCanStart(CutScreen.FILM,true))
        assertTrue(cutPreviewCanStart(CutScreen.DETAILS,true))
        assertFalse(cutPreviewCanStart(CutScreen.FILM,false))
        assertFalse(cutPreviewCanStart(CutScreen.DETAILS,false))
        assertFalse(cutPreviewCanStart(CutScreen.SETUP,true))
        assertTrue(cutPreviewPullDirection(CutScreen.FILM,8f,50f))
        assertFalse(cutPreviewPullDirection(CutScreen.FILM,8f,-50f))
        assertTrue(cutPreviewPullDirection(CutScreen.DETAILS,8f,-50f))
        assertFalse(cutPreviewPullDirection(CutScreen.DETAILS,55f,-50f))
        assertEquals(0f,cutPreviewBandGrab(100f,160f,240f,.5f))
        assertNull(cutPreviewBandGrab(160f,160f,240f,.5f))
    }
    @Test fun playbackControlsFollowTheFrameBottomDuringResizeAndEntry(){
        assertEquals(320f,cutPreviewTransportTop(220f,0f,200f,1f),0f)
        assertEquals(170f,cutPreviewTransportTop(220f,-100f,200f,.5f),0f)
        assertEquals(150f,cutPreviewTransportTop(220f,-100f,200f,.5f,-40f),0f)
        assertEquals(0f,cutPreviewTransportTop(220f,-260f,200f,.3f),0f)
    }
    @Test fun panelEdgePullsCanEitherStopAtHomeOrCrossItWithoutReleasing(){
        val stops=CutPreviewStops(100f,300f,560f)
        fun film(distance:Float)=cutPreviewReleaseRoute(CutScreen.FILM,stops.destination(stops.film+distance),distance,true,false,true)
        fun details(distance:Float)=cutPreviewReleaseRoute(CutScreen.DETAILS,stops.destination(stops.details+distance),distance,true,false)
        assertEquals(CutScreen.FILM,film(25f))
        assertEquals(CutScreen.DECK,film(40f))
        assertEquals(CutScreen.DECK,film(200f))
        assertEquals(CutScreen.DETAILS,film(400f))
        assertEquals(CutScreen.DETAILS,details(-20f))
        assertEquals(CutScreen.DECK,details(-260f))
        assertEquals(CutScreen.FILM,details(-430f))
        assertEquals(CutScreen.DETAILS,cutPreviewReleaseRoute(CutScreen.DETAILS,CutScreen.FILM,-430f,false,false))
    }
    @Test fun shortAndLongPanelListsOnlyPullOnceTheyReachTheirEdge(){
        val short=CutScrollEdgePull(8f,1,true)
        assertEquals(12f,short.move(0f,12f,12f,true),0f)
        val long=CutScrollEdgePull(8f,-1,false)
        assertEquals(0f,long.move(0f,-45f,-45f,false),0f)
        assertEquals(0f,long.move(0f,-50f,-5f,true),0f)
        assertEquals(25f,long.move(0f,-75f,-25f,true),0f)
    }

    @Test fun metadataRowsPairShortValuesAndKeepLongValuesOnSeparateRows(){
        assertEquals(listOf(listOf(0,1),listOf(2),listOf(3,4),listOf(5)),
            cutInspectorRows(listOf(false,false,true,false,false,true),2))
        assertEquals(listOf(listOf(0),listOf(1),listOf(2)),cutInspectorRows(listOf(false,true,false),1))
    }
    @Test fun panelsEnterFromTheirOwnEdgeAndFinishAtTheirDocks(){
        assertEquals(225f,cutDetailsDockHeight(400f,640f,72f,16f/9f),.001f)
        assertEquals(300f,cutDetailsDockHeight(400f,640f,72f,4f/3f),.001f)
        assertEquals(428f,cutDetailsDockHeight(400f,640f,72f,9f/16f),.001f)
        assertEquals(58.667f,cutDetailsDockHeight(400f,160f,72f,16f/9f),.001f)
        assertEquals(328f,cutFilmEntryOffset(0f,400f,240f,640f,72f),0f)
        assertEquals(164f,cutFilmEntryOffset(.5f,320f,240f,640f,72f),0f)
        assertEquals(0f,cutFilmEntryOffset(1f,240f,240f,640f,72f),0f)
        assertEquals(-400f,cutDetailsEntryOffset(0f,200f,400f),0f)
        assertEquals(0f,cutDetailsEntryOffset(1f,400f,400f),0f)
    }
    @Test fun homeSwipeFromTheVideoCanOpenDetailsBeforeCrossingTheMidpoint(){
        val stops=CutPreviewStops(100f,320f,580f)
        val nearest=stops.destination(375f)
        assertEquals(CutScreen.DECK,nearest)
        assertEquals(CutScreen.DETAILS,cutPreviewReleaseRoute(CutScreen.DECK,nearest,55f,true,true))
        assertEquals(CutScreen.DECK,cutPreviewReleaseRoute(CutScreen.DECK,nearest,55f,false,true))
    }
    @Test fun filmDragCanStopAtHomeOrContinueIntoDetailsWithoutAnExtraRelease(){
        val stops=CutPreviewStops(100f,320f,540f)
        fun release(distance:Float)=cutPreviewReleaseRoute(CutScreen.FILM,stops.destination(100f+distance),distance,true,false)
        assertEquals(CutScreen.FILM,release(25f))
        assertEquals(CutScreen.DECK,release(55f))
        assertEquals(CutScreen.DECK,release(220f))
        assertEquals(CutScreen.DETAILS,release(400f))
    }
    @Test fun cancellationNeverLeavesFilmEvenAfterCrossingDetails(){
        assertEquals(CutScreen.FILM,cutPreviewReleaseRoute(CutScreen.FILM,CutScreen.DETAILS,400f,false,false))
    }
}
