package compressedge.joshattic.us

import android.net.Uri
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito
import kotlin.math.abs

class CutNativeExportTest {
    private val uri=Mockito.mock(Uri::class.java)
    private fun clip(id:String,bitrate:Long,size:Long,w:Int=3840,h:Int=2160)=CutInput(
        uri,id,"$id.mp4",size,8_000,w,h,29.97,emptyList(),null,"video/mp4",null,null,null,bitrate,0
    )
    @Test fun audioOnlyFreezesM4aAndDoesNotUseTheVideoBudget(){
        val c=clip("music",20_000_000,20_000_000).copy(tracks=listOf("audio/mp4a-latm"))
        val config=CutConfig(container=CutContainer.WEBM,audioMode=CutAudioMode.AAC,audioKbps=128,
            mode=CutMode.SIZE,size=.1).withVideoEnabled(false)
        val s=CutUiState(clips=listOf(c),config=config)
        val task=ExportEstimator.effective(s,c)
        assertTrue(s.canStageExport)
        assertFalse(task.exportVideo)
        assertEquals(CutContainer.MP4,task.container)
        assertEquals("audio/mp4",task.outputMime)
        assertEquals("music.m4a",ExportEstimator.preview(task,0))
        assertNull(task.outputVideoMime)
        assertEquals(0L,ExportEstimator.ratePlan(task).targetBps)
        assertEquals(128_000L,ExportEstimator.estimatedBytes(task))
        val restored=config.withVideoEnabled(true)
        assertEquals(CutContainer.WEBM,restored.container)
        assertEquals(CutAudioMode.OPUS,restored.audioMode)
        assertFalse(task.exportVideo)
    }
    @Test fun neitherOutputAndKnownSilentSourcesCannotStageAudioOnly(){
        val silent=clip("silent",20_000_000,20_000_000)
        val withAudio=silent.copy(tracks=listOf("audio/mp4a-latm"))
        val config=CutConfig().withVideoEnabled(false)
        assertFalse(CutUiState(clips=listOf(silent),config=config).canStageExport)
        assertFalse(CutUiState(clips=listOf(withAudio),config=config.withAudioEnabled(false)).canStageExport)
        assertTrue(CutUiState(clips=listOf(silent,withAudio),config=config).canStageExport)
        assertTrue(CutUiState(clips=listOf(silent),config=config.withVideoEnabled(true).withAudioEnabled(false)).canStageExport)
    }
    @Test fun sharedCapNeverUpscalesLowerRateSource(){
        val big=clip("big",50_000_000,50_000_000)
        val small=clip("small",10_000_000,10_000_000)
        val s=CutUiState(clips=listOf(big,small),config=CutConfig(ratePct=40f))
        assertEquals(20.0,ExportEstimator.effective(s,big).limit,0.001)
        assertEquals(20.0,ExportEstimator.effective(s.copy(focus=1),small).limit,0.001)
        assertEquals(10.0,ExportEstimator.estimate(ExportEstimator.effective(s,small)),0.001)
    }
    @Test fun queueCapsEstimatedAndMeasuredVideoAcrossCodecsAndAudioPresence(){
        val high=clip("high",0,2_400_000_000).copy(durationMs=147_353,videoMime="video/hevc")
        val medium=clip("medium",0,279_700_000,2688,1512).copy(durationMs=54_048,
            videoMime="video/avc",tracks=listOf("audio/mp4a-latm"))
        val low=clip("low",9_600_000,9_600_000)
        val state=CutUiState(clips=listOf(high,medium,low),config=CutConfig(rate=20.1))
        val rows=state.clips.map{ExportEstimator.globalTask(state,it)}
        val plans=rows.map{ExportEstimator.ratePlan(it)}
        assertEquals(listOf(20_100_000L,20_100_000L,9_600_000L),plans.map{it.targetBps})
        assertEquals(listOf(true,true,false),plans.map{it.reduced})
        assertEquals(listOf(true,true,false),plans.map{it.sourceEstimated})
        assertEquals(20_100_000.0*high.durationMs/8_000,ExportEstimator.estimatedBytes(rows[0]).toDouble(),.5)
        assertTrue(ExportEstimator.estimatedBytes(rows[1])<medium.size)
        assertEquals(low.size,ExportEstimator.estimatedBytes(rows[2]))
        assertEquals(20_100_000L,ExportEstimator.ratePlan(rows[0],130_300_000L).targetBps)
        val verifiedLower=ExportEstimator.ratePlan(rows[0],9_600_000L)
        assertEquals(9_600_000L,verifiedLower.targetBps)
        assertFalse(verifiedLower.reduced)
    }

    @Test fun unsetFieldsInheritAndOverrideModeHasIndependentLimits(){
        val a=clip("a",50_000_000,50_000_000)
        val custom=CutDir(uri,"测试")
        val global=CutConfig(name="@name_@seq",dir=custom,edge=1080,rate=20.0,size=8.0)
        val s=CutUiState(clips=listOf(a),config=global,overrides=mapOf(a.id to CutOverride(edge=0,dir=CutDir(),mode=CutMode.SIZE,
            size=5.0,codec=CutCodec.AVC,keep=false)))
        val t=ExportEstimator.effective(s,a)
        assertEquals("@name_@seq",t.name)
        assertNull(t.dir.uri)
        assertEquals(0,t.edge)
        assertFalse(t.keep)
        assertEquals(CutCodec.AVC,t.codec)
        assertEquals(5.0,t.limit,.001)
        assertEquals("a_01.mp4",ExportEstimator.preview(t,0))
        val restored=ExportEstimator.effective(s.copy(overrides=emptyMap()),a)
        assertEquals(custom,restored.dir)
        assertEquals(20.0,restored.limit,.001)
        assertEquals(1920 to 1080,ExportEstimator.dims(a,restored.edge))
    }
    @Test fun customFilenameAndSeparatorAreFrozenInBothExportRows(){
        val a=clip("a",10_000_000,10_000_000)
        val b=clip("b",10_000_000,10_000_000)
        val config=CutConfig(name="@name_@seq",customName="批次@fps",nameSeparator="-")
        val state=CutUiState(clips=listOf(a,b),config=config)
        val queued=state.clips.map{ExportEstimator.globalTask(state,it)}
        val changed=state.copy(config=config.copy(customName=null,nameSeparator="@"))
        assertEquals("批次@fps-01.mp4",ExportEstimator.preview(queued[0],0))
        assertEquals("批次@fps-02.mp4",ExportEstimator.preview(queued[1],1))
        assertEquals("b@02.mp4",ExportEstimator.preview(ExportEstimator.globalTask(changed,b),1))
    }
    @Test fun allOutputDimensionsKeepAspectAndNeverUpscale(){
        val upright=clip("p",10_000_000,10_000_000,1080,1920)
        assertEquals(720 to 1280,ExportEstimator.dims(upright,720))
        assertEquals(1080 to 1920,ExportEstimator.dims(upright,2160))
    }
    @Test fun compactResolutionMenuKeepsRealOptionsAndHidesDuplicateCinema4k(){
        val wide=clip("w",10_000_000,10_000_000,7680,4320)
        val cinema=clip("c",10_000_000,10_000_000,8192,4320)
        val fhd=clip("fhd",10_000_000,10_000_000,1920,1080)
        assertEquals(listOf("自定义","复制","6K","UHD","2.7K","QHD","FHD","HD","SD"),
            ExportEstimator.resolutionOptions(listOf(wide)).map{it.second})
        assertTrue(ExportEstimator.resolutionOptions(listOf(cinema)).any{it.second=="C4K"})
        assertEquals(listOf("自定义","复制","FHD","HD","SD"),
            ExportEstimator.resolutionOptions(listOf(wide,fhd)).map{it.second})
        assertEquals(4096 to 2160,cutResolutionPresetDims(8192,4320,-2))
        assertEquals(3840 to 2024,cutResolutionPresetDims(8192,4320,2160))
        assertEquals(1080 to 1920,cutResolutionPresetDims(1080,1920,3456))
    }
    @Test fun speedOverridesBatchFpsWithoutErasingSavedSetting(){
        val a=clip("a",10_000_000,10_000_000).copy(fps=120.0,tracks=listOf("audio/mp4a-latm"))
        val b=clip("b",10_000_000,10_000_000).copy(fps=60.0)
        val state=CutUiState(clips=listOf(a,b),config=CutConfig(fps=24,rate=15.0),
            edits=mapOf(a.id to CutClipEdit(startUs=1_000_000L,endUs=7_000_000L,speed=2f)))
        val fast=ExportEstimator.effective(state,a)
        assertTrue(state.hasRetimedClips)
        assertEquals(240.0,fast.outputFps,.01)
        assertEquals(3_000L,fast.outputDurationMs)
        assertEquals(CutAudioMode.AAC,fast.effectiveAudioMode)
        assertFalse(fast.canKeepAudioBytes)
        assertEquals(60.0,ExportEstimator.effective(state,b).outputFps,.01)
        assertEquals(24.0,ExportEstimator.effective(state.copy(edits=emptyMap()),b).outputFps,.01)
        val bypassed=state.copy(edits=mapOf(a.id to fast.edit.copy(retimeOverride=false)))
        assertFalse(bypassed.hasRetimedClips)
        assertEquals(24.0,ExportEstimator.globalTask(bypassed,b).outputFps,.01)
    }
    @Test fun pitchControlRequiresEffectiveSpeedAndRetainedAudio(){
        val c=clip("pitch",10_000_000,10_000_000).copy(tracks=listOf("audio/mp4a-latm"))
        val state=CutUiState(clips=listOf(c),edits=mapOf(c.id to CutClipEdit(speed=.5f)))
        val task=ExportEstimator.effective(state,c)
        assertTrue(task.pitchCorrectionAvailable)
        assertFalse(task.copy(audioMode=CutAudioMode.MUTE).pitchCorrectionAvailable)
        assertFalse(task.copy(input=c.copy(tracks=emptyList())).pitchCorrectionAvailable)
        assertFalse(task.copy(edit=task.edit.copy(retimeOverride=false)).pitchCorrectionAvailable)
    }
    @Test fun timelineDragAndSliderTicksStayBounded(){
        assertEquals(5_000L,cutScrubTime(4_000L,-50f,400,8_000L))
        assertEquals(0L,cutScrubTime(3_000L,1000f,400,8_000L))
        assertEquals(8_000L,cutScrubTime(3_000L,-1000f,400,8_000L))
        assertEquals(0,cutTickCount(-1,15))
        assertEquals(0,cutTickCount(8,8))
        assertEquals(3,cutTickCount(13,10))
        assertEquals(5,cutTickCount(0,20))
    }
    @Test fun deckSwipeOnlyCommitsPastThresholdOrOnForwardFling(){
        assertEquals(.5f,cutDeckDragProgress(-56f,400f),.001f)
        assertEquals(1f,cutDeckDragProgress(400f,400f),.001f)
        assertFalse(cutDeckShouldTurn(110f,0f,400f,24f,920f))
        assertTrue(cutDeckShouldTurn(112f,0f,400f,24f,920f))
        assertTrue(cutDeckShouldTurn(-48f,-1300f,400f,24f,920f))
        assertFalse(cutDeckShouldTurn(-48f,1300f,400f,24f,920f))
        assertFalse(cutDeckShouldTurn(-12f,-1300f,400f,24f,920f))
    }
    @Test fun drawerShortPullReturnsUnlessFlungInTheRightDirection(){
        assertTrue(cutDrawerShouldSettle(75f,0f,75f,780f))
        assertTrue(cutDrawerShouldSettle(26f,900f,75f,780f))
        assertFalse(cutDrawerShouldSettle(26f,-900f,75f,780f))
        assertFalse(cutDrawerShouldSettle(8f,900f,75f,780f))
    }
    @Test fun explicitAacIsNotPassthroughEvenForAacSource(){
        val c=clip("aac",10_000_000,10_000_000).copy(tracks=listOf("audio/mp4a-latm"),fps=59.94)
        val s=CutUiState(clips=listOf(c),config=CutConfig(audioMode=CutAudioMode.AAC,audioKbps=192,fps=30,rate=20.0))
        val t=ExportEstimator.effective(s,c)
        assertFalse(t.canKeepAudioBytes)
        assertEquals(192_000,ExportEstimator.audioBudget(t))
        assertEquals(30,t.dropFps)
        assertEquals(0,t.copy(fps=60).dropFps)
        assertEquals(10.0,ExportEstimator.rate(t),.001)
        assertEquals(0,ExportEstimator.audioBudget(t.copy(audioMode=CutAudioMode.MUTE)))
        assertTrue(t.copy(input=c.copy(tracks=emptyList())).canKeepAudioBytes)
    }
    @Test fun finishKeepsPublishedRowsUntilDoneAndCancelReturnsToSettings(){
        val c=clip("a",20_000_000,20_000_000)
        val a=CutUiState(screen=CutScreen.QUEUE,clips=listOf(c))
        val s=a.copy(queue=CutQueue(1,listOf(ExportEstimator.effective(a,c))))
        val pending=cutApplyBatchEvent(s,CutBatchEvent.Progress(1,0,100,2_000_000))
        assertTrue(pending.queue!!.results.isEmpty())
        val published=CutExportResult(2_000_000,1920,1080,30.0,1_000_000,"video/avc",
            emptyList(),CutAudioMode.MUTE,"out.mp4")
        val writing=cutApplyBatchEvent(pending,CutBatchEvent.Published(1,0,published))
        val result=cutApplyBatchEvent(writing,CutBatchEvent.Finished(1,false,emptyList(),""))
        assertEquals(CutScreen.QUEUE,result.screen)
        assertEquals(CutQueuePhase.RESULT,result.queue!!.phase)
        assertEquals(published,result.queue!!.results[0])
        assertEquals(result,cutApplyBatchEvent(result,CutBatchEvent.Progress(1,0,15,0)))
        assertEquals(s,cutApplyBatchEvent(s,CutBatchEvent.Published(2,0,published)))
        val cancel=cutApplyBatchEvent(writing.copy(stopping=true),CutBatchEvent.Finished(1,true,emptyList(),""))
        assertEquals(CutScreen.SETUP,cancel.screen)
        assertNull(cancel.queue)
    }

    @Test fun filmPullStartsOnlyForDownwardDragAtTop(){
        assertFalse(cutFilmCanStart(false,0f,25f))
        assertFalse(cutFilmCanStart(true,0f,-25f))
        assertFalse(cutFilmCanStart(true,25f,21f))
        assertTrue(cutFilmCanStart(true,2f,25f))
        assertFalse(cutDrawerShouldSettle(74f,0f,75f,780f))
        assertTrue(cutDrawerShouldSettle(75f,0f,75f,780f))
    }

    @Test fun setupPullCannotCloseFromSliderOrDiagonalDrag(){
        val horizontal=CutDismissPull(8f,88f,1,true)
        assertTrue(cutSliderTakesDrag(12f,2f,8f))
        assertFalse(horizontal.move(12f,2f,true,true))
        assertFalse(horizontal.move(25f,120f,true,false))
        assertFalse(horizontal.shouldDismiss(120f,true))
        val diagonal=CutDismissPull(8f,88f,1,true)
        assertFalse(diagonal.move(12f,12f,true,false))
        assertFalse(diagonal.move(15f,130f,true,false))
        assertFalse(diagonal.shouldDismiss(130f,true))
        val scrolled=CutDismissPull(8f,88f,1,false)
        assertFalse(scrolled.move(0f,100f,true,false))
        assertFalse(scrolled.shouldDismiss(100f,true))
        val intended=CutDismissPull(8f,88f,1,true)
        assertTrue(intended.move(2f,20f,true,false))
        assertFalse(intended.shouldDismiss(87f,true))
        assertTrue(intended.shouldDismiss(88f,true))
        assertFalse(intended.shouldDismiss(100f,false))
    }

    @Test fun globalExportIgnoresOldOverrides(){
        val c=clip("a",50_000_000,50_000_000)
        val s=CutUiState(clips=listOf(c),config=CutConfig(rate=20.0),
            overrides=mapOf(c.id to CutOverride(rate=5.0,keep=false,codec=CutCodec.AVC)))
        val task=ExportEstimator.globalTask(s,c)
        assertEquals(20.0,task.limit,0.001)
        assertTrue(task.keep)
        assertFalse(task.forceCodec)
    }

    @Test fun noDeclaredVideoDepthDoesNotInferFromTransferAlone(){
        val format=Mockito.mock(android.media.MediaFormat::class.java)
        Mockito.`when`(format.getInteger(android.media.MediaFormat.KEY_COLOR_TRANSFER)).thenReturn(6)
        assertNull(cutVideoBitDepth(format,"video/hevc"))
        assertEquals("PQ（ST 2084）",cutColorTransfer(6))
        Mockito.`when`(format.getInteger(android.media.MediaFormat.KEY_PROFILE)).thenReturn(2)
        assertEquals(10,cutVideoBitDepth(format,"video/hevc"))
        assertNull(cutVideoBitDepth(format,"video/avc"))
    }

    @Test fun detailsOnlyCountsExtraUpwardDragAfterBottom(){
        val pull=CutScrollEdgePull(8f,-1)
        assertEquals(0f,pull.move(0f,-180f,-180f,false),0f)
        assertEquals(0f,pull.move(0f,-200f,-20f,true),0f)
        assertEquals(32f,pull.move(0f,-232f,-32f,true),0f)
        assertFalse(pull.shouldDismiss(CUT_DETAIL_RETURN_DP.toFloat()))
        assertEquals(111f,pull.move(0f,-311f,-79f,true),0f)
        assertTrue(pull.shouldDismiss(CUT_DETAIL_RETURN_DP.toFloat()))
        assertTrue(pull.shouldDismiss(110f))
        assertEquals(0f,pull.move(0f,-190f,121f,false),0f)
        assertFalse(pull.shouldDismiss(110f))
    }

    @Test fun filmTopPullWorksFromHeaderOrFromListEdgeWithoutCountingListScroll(){
        val header=CutScrollEdgePull(8f,1,initialAtEdge=true)
        assertEquals(85f,header.move(4f,85f,85f,true),0f)
        assertTrue(cutDrawerShouldSettle(header.distance,0f,75f,780f))
        val list=CutScrollEdgePull(8f,1)
        assertEquals(0f,list.move(0f,100f,100f,false),0f)
        assertEquals(0f,list.move(0f,110f,10f,true),0f)
        assertEquals(80f,list.move(0f,190f,80f,true),0f)
        assertTrue(cutDrawerShouldSettle(list.distance,0f,75f,780f))
        val horizontal=CutScrollEdgePull(8f,1,true)
        assertEquals(0f,horizontal.move(15f,2f,2f,true),0f)
        assertEquals(0f,horizontal.move(15f,140f,138f,true),0f)
    }

    @Test fun audioSwitchRestoresPreviousCodecAndPreferences(){
        val original=CutConfig()
        assertEquals(CutAudioMode.COPY,original.audioMode)
        val aac=original.copy(audioMode=CutAudioMode.AAC,audioKbps=192,audioSampleRate=CutAudioRate.KHZ_44_1)
        val muted=aac.withAudioEnabled(false)
        assertEquals(CutAudioMode.MUTE,muted.audioMode)
        assertEquals(CutAudioMode.AAC,muted.withAudioEnabled(true).audioMode)
        assertEquals(CutAudioRate.KHZ_44_1,muted.withAudioEnabled(true).audioSampleRate)
        assertEquals(192,muted.withAudioEnabled(true).audioKbps)
        assertEquals(CutAudioMode.COPY,original.withAudioEnabled(false).withAudioEnabled(true).audioMode)
    }

    @Test fun audioSampleRateFollowsCodecAndIsIgnoredByCopyAndMute(){
        val c=clip("sound",50_000_000,50_000_000).copy(tracks=listOf("audio/mp4a-latm"),audioHz=48_000)
        val aac=CutConfig(audioMode=CutAudioMode.AAC,audioKbps=192,audioSampleRate=CutAudioRate.KHZ_44_1)
        val s=CutUiState(clips=listOf(c),config=aac)
        val t=ExportEstimator.globalTask(s,c)
        assertEquals(44_100,t.encoderSampleRate)
        assertNull(t.copy(audioMode=CutAudioMode.COPY).encoderSampleRate)
        assertNull(t.copy(audioMode=CutAudioMode.MUTE).encoderSampleRate)
        val opus=t.copy(audioMode=CutAudioMode.OPUS,audioSampleRate=CutAudioRate.ORIGINAL)
        assertNull(opus.encoderSampleRate)
        assertEquals(24_000,opus.copy(input=c.copy(audioHz=44_100)).encoderSampleRate)
        assertEquals(128_000,ExportEstimator.audioBudget(opus))
        assertFalse(opus.canKeepAudioBytes)
        assertEquals(0,ExportEstimator.audioBudget(opus.copy(input=c.copy(tracks=emptyList()))))
        assertFalse(CutAudioRate.KHZ_44_1 in cutSelectableAudioRates(CutAudioMode.OPUS))
        assertTrue(CutAudioRate.KHZ_44_1 in cutSelectableAudioRates(CutAudioMode.AAC))
    }

    @Test fun selectedMedia3Mp4MuxerAcceptsOpus(){
        val supported=androidx.media3.transformer.InAppMp4Muxer.Factory()
            .getSupportedSampleMimeTypes(androidx.media3.common.C.TRACK_TYPE_AUDIO)
        assertTrue("audio/opus" in supported)
        assertTrue("audio/mp4a-latm" in supported)
    }

    @Test fun filmCanReverseImmediatelyAfterDeckEntryButRejectsStaleRelease(){
        val open=checkNotNull(CutFilmDrag.from(CutScreen.DECK))
        val entered=checkNotNull(open.destinationOnRelease(CutScreen.DECK,true))
        assertEquals(CutScreen.FILM,entered)
        assertNull(open.destinationOnRelease(entered,true))
        assertEquals(CutScreen.DECK,CutFilmDrag.from(entered)?.destinationOnRelease(entered,true))
        assertNull(CutFilmDrag.from(entered)?.destinationOnRelease(entered,false))
        assertNull(CutFilmDrag.from(CutScreen.SETUP))
    }

    @Test fun filmTopSupportsShortContentAndSmallLayoutOffset(){
        assertTrue(cutFilmAtTop(false,0,4))
        assertTrue(cutFilmAtTop(true,0,1))
        assertFalse(cutFilmAtTop(true,0,12))
        assertFalse(cutFilmAtTop(true,1,0))
    }

    @Test fun poolModesRoundTripWithoutReplacingPlaybackOrQueue(){
        val film=CutUiState(screen=CutScreen.FILM, position=mapOf("clip" to 817L), playing=true)
        assertTrue(film.withPoolView(true).list)
        assertEquals(film,film.withPoolView(true).withPoolView(false))
        val queue=film.copy(screen=CutScreen.QUEUE,playing=false,queue=CutQueue(17,emptyList(),percent=43))
        assertEquals(queue.queue,queue.withPoolView(true).queue)
        assertEquals(queue,queue.withPoolView(true).withPoolView(false))
        assertEquals(film.copy(screen=CutScreen.DECK),film.copy(screen=CutScreen.DECK).withPoolView(true))
    }

    @Test fun panelUsesFullWidthUntilHalfHeightAndNeverStretches(){
        assertEquals(202.5f,cutPanelVideoHeight(360f,745f,16f/9f,698f),.02f)
        assertEquals(372.5f,cutPanelVideoHeight(360f,745f,9f/16f,698f),.02f)
        assertEquals(270f,cutPanelVideoHeight(360f,745f,4f/3f,698f),.02f)
    }

    @Test fun gpsOptInAndOriginalFilenameAreDefaultSafe(){
        assertFalse(CutConfig().keepGps)
        assertEquals("@name",CutConfig().name)
        assertTrue(cutHasMp4Location("+28.1+120.2/"))
        assertFalse(cutHasMp4Location("+98.1+120.2/"))
        assertFalse(cutHasMp4Location("unknown"))
    }

    @Test fun filenameBuilderReordersAndDefaultsWithoutDecorations(){
        val original=CutNameDraft()
        assertEquals("@name",original.pattern())
        val prefixed=original.move(CutNameTag.RES,0)
        assertEquals("@res_@name",prefixed.pattern())
        val reordered=prefixed.move(CutNameTag.RES,2).copy(prefix="trip",suffix="backup")
        assertEquals("trip_@name_@res_backup",reordered.pattern())
        assertEquals(reordered,CutNameDraft.from(reordered.pattern()))
        assertEquals("@name",original.remove(CutNameTag.SOURCE).pattern())
    }

    @Test fun poolReturnRequiresAnActualPullAtTop(){
        val threshold=CUT_POOL_RETURN_DP.toFloat()
        assertFalse(cutPoolPullCommits(120f,threshold,false,false))
        assertFalse(cutPoolPullCommits(5f,threshold,true,false))
        assertFalse(cutPoolPullCommits(50f,threshold,true,true))
        assertTrue(cutPoolPullCommits(45f,threshold,true,false))
    }
}
