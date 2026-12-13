package compressedge.joshattic.us

import android.content.Context
import android.os.PowerManager
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.Choreographer
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.PlayerMessage
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import androidx.media3.exoplayer.source.preload.TargetPreloadStatusControl
import kotlin.math.roundToLong

@androidx.annotation.OptIn(UnstableApi::class)
internal class CutPreview(
    private val context: Context, private val emit: (CutPreviewEvent) -> Unit,
    private val playbackDiagnostics:CutPlaybackDiagnostics?=null
) {
    private val main=Handler(Looper.getMainLooper())
    private val box=object : FrameLayout(context) {
        // The native surface draws video only; Compose owns all gestures
        // and accessibility controls for the entire preview, including portrait.
        override fun dispatchTouchEvent(event: MotionEvent): Boolean = false
    }.apply {
        isClickable=false; isFocusable=false; clipChildren=true
        importantForAccessibility=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    val surface:FrameLayout get()=box
    private val texture=TextureView(context).apply { isClickable=false; isFocusable=false; alpha=1f }
    // Never make the texture invisible to wait for a frame. The independent
    // Compose poster owns loading visibility, not the renderer or its surface.
    var frameVisible by mutableStateOf(false)
        private set
    private var activeId:String?=null
    private var warming:Runnable?=null
    private val warmItems=linkedMapOf<String,MediaItem>()
    private val warmBuilder=DefaultPreloadManager.Builder(context,TargetPreloadStatusControl<Int,DefaultPreloadManager.PreloadStatus>{
        DefaultPreloadManager.PreloadStatus.PRELOAD_STATUS_SOURCE_PREPARED
    }).setRenderersFactory(DefaultRenderersFactory(context).setEnableDecoderFallback(true))
    private val preload=warmBuilder.build()
    private val power=context.getSystemService(PowerManager::class.java)
    private var player:ExoPlayer?=null
    private var token=-1L
    private var readySent=false
    private var completedSeek=0L
    private var pendingSeek=0L
    private var seekFrameReady:(()->Unit)?=null
    private data class ScrubTarget(val generation:Long,val positionMs:Long,val seek:Long,val fast:Boolean)
    private var queuedScrub:ScrubTarget?=null
    private var scrubScheduled=false
    private var scrubActive=false
    private var lastScrub:Pair<Long,Boolean>?=null
    // The video metadata listener is called on the playback thread. Only the ticket is shared.
    @Volatile private var renderSeekTicket=0L
    private var seekInFlight=0L
    private var seekStartedNanos=0L
    private var seekTimeout:Runnable?=null
    private var muted=false
    var bypassColor by mutableStateOf(false)
        private set
    fun setMuted(generation:Long,value:Boolean){
        muted=value
        player?.takeIf{generation==token}?.volume=if(value)0f else 1f
    }
    fun setColorBypass(value:Boolean){bypassColor=value}
    private val scrubFrame=Choreographer.FrameCallback {
        scrubScheduled=false
        if(seekInFlight==0L){
            val p=player
            val request=queuedScrub
            queuedScrub=null
            if(request!=null&&p!=null&&request.generation==token&&scrubActive){
                val key=request.positionMs to request.fast
                if(key!=lastScrub){
                    lastScrub=key
                    seekPlayer(p,request.positionMs,request.seek,scrub=true,fast=request.fast)
                }
            }
        }
    }
    private fun scheduleScrub(){
        if(!scrubScheduled&&scrubActive&&queuedScrub!=null&&seekInFlight==0L){
            scrubScheduled=true
            Choreographer.getInstance().postFrameCallback(scrubFrame)
        }
    }
    private fun finishRenderedSeek(ticket:Long){
        if(!scrubActive||ticket==0L||ticket!=seekInFlight||ticket!=pendingSeek)return
        completedSeek=maxOf(completedSeek,ticket)
        state("time")
        clearSeekGate()
        scheduleScrub()
    }
    private fun clearSeekGate(){
        seekTimeout?.let(main::removeCallbacks)
        seekTimeout=null
        seekInFlight=0L
        renderSeekTicket=0L
    }
    private var trimStop:PlayerMessage?=null
    fun clearTrimStop(){trimStop?.cancel();trimStop=null}
    fun setEditSpeed(generation:Long,speed:Float,keepPitch:Boolean){
        val p=player?.takeIf{generation==token}?:return
        val params=PlaybackParameters(speed,if(keepPitch)1f else speed)
        if(p.playbackParameters!=params)p.playbackParameters=params
    }
    fun stopAtTrimEnd(generation:Long,endMs:Long,atEnd:()->Unit){
        clearTrimStop()
        val p=player?.takeIf{generation==token}?:return
        trimStop=p.createMessage{_,_->
            if(player===p&&generation==token){
                p.pause()
                atEnd()
            }
        }.setLooper(Looper.getMainLooper()).setPosition(endMs).setDeleteAfterDelivery(true).send()
    }
    private var outPointMs:Long?=null
    private fun displayPosition(p:ExoPlayer):Long = outPointMs
        ?:p.duration.takeIf{p.playbackState==Player.STATE_ENDED&&it>0L}
        ?:p.currentPosition.coerceAtLeast(0L)
    fun position(generation:Long):Long? = player?.takeIf{generation==token}?.let(::displayPosition)
    fun isEnded(generation:Long):Boolean = generation==token&&player?.playbackState==Player.STATE_ENDED
    fun playbackSpeed(generation:Long):Double =
        player?.takeIf{generation==token}?.playbackParameters?.speed?.toDouble()?:1.0
    fun isAdvancing(generation:Long):Boolean = generation==token&&player?.isPlaying==true
    fun startScrub(generation:Long){
        val p=player ?: return
        if(generation!=token||scrubActive)return
        scrubActive=true
        lastScrub=null
        // Keep ExoPlayer's default seek mode: the caller controls keyframe vs exact.
        p.setSeekParameters(SeekParameters.EXACT)
    }
    private fun endScrub(){
        queuedScrub=null
        lastScrub=null
        clearSeekGate()
        if(scrubScheduled){Choreographer.getInstance().removeFrameCallback(scrubFrame);scrubScheduled=false}
        scrubActive=false
    }
    private fun seekPlayer(p:ExoPlayer,target:Long,seek:Long,scrub:Boolean=false,fast:Boolean=false){
        pendingSeek=seek
        p.setSeekParameters(if(fast)SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
        if(scrub){
            seekInFlight=seek
            seekStartedNanos=System.nanoTime()
            renderSeekTicket=seek
            seekTimeout=Runnable{finishRenderedSeek(seek)}.also{main.postDelayed(it,180L)}
        }
        p.seekTo(target)
        if(!scrub&&completedSeek<seek){completedSeek=seek;state("time")}
    }
    private val clock=object:Runnable {
        override fun run() {
            val p=player ?: return
            if(p.isPlaying){
                playbackDiagnostics?.let{probe->
                    val counters=p.videoDecoderCounters
                    counters?.ensureUpdated()
                    probe.sample(texture.display?.refreshRate?:0f,counters?.droppedBufferCount?:0)
                }
                state("time");main.postDelayed(this,48)
            }
        }
    }
    init {
        // The outer box moves/resizes; its video surface must fill it throughout.
        val fill=FrameLayout.LayoutParams.MATCH_PARENT
        box.addView(texture,FrameLayout.LayoutParams(fill,fill))

    }
    private fun item(input:CutInput)=MediaItem.Builder().setMediaId(input.id).setUri(input.uri).build()
    fun warm(current:CutInput,neighbors:List<CutInput>){
        warming?.let(main::removeCallbacks)
        val action=Runnable {
            val requested=neighbors.distinctBy{it.id}.associateBy{it.id}
            val drop=warmItems.keys.filter{it!=current.id&&it!=activeId&&it !in requested}
            drop.forEach{key->warmItems.remove(key)?.let{preload.remove(it)}}
            if(power?.currentThermalStatus?.let{it>=PowerManager.THERMAL_STATUS_MODERATE}!=true){
                requested.values.forEach { input ->
                    if(input.id!=activeId&&input.id !in warmItems){
                        val media=item(input)
                        preload.add(media,1);warmItems[input.id]=media
                    }
                }
            }
            preload.invalidate()
        }
        warming=action
        main.postDelayed(action,140L)
    }
    fun open(input:CutInput,generation:Long,positionMs:Long) {
        close()
        token=generation
        outPointMs=null
        activeId=input.id
        playbackDiagnostics?.reset(generation,input.width,input.height,input.fps)
        val p=warmBuilder.buildExoPlayer()
        player=p
        try {
            p.volume=if(muted)0f else 1f
            p.setVideoTextureView(texture)
            p.setVideoFrameMetadataListener { _,releaseNanos,_,_->
                playbackDiagnostics?.frame(generation,releaseNanos)
                val ticket=renderSeekTicket
                if(ticket!=0L){
                    val observed=System.nanoTime()
                    val delayMs=((releaseNanos-observed)/1_000_000L).coerceIn(0L,100L)
                    main.postDelayed({
                        if(player===p&&observed>=seekStartedNanos)finishRenderedSeek(ticket)
                    },delayMs)
                }
            }
            p.setSeekParameters(SeekParameters.EXACT)
            p.addListener(object:Player.Listener {
                override fun onPlaybackStateChanged(playbackState:Int) {
                    if(player!==p)return
                    when(playbackState){
                        Player.STATE_READY -> {
                            if(!readySent){readySent=true;state("ready")}
                            state("state")
                        }
                        Player.STATE_ENDED -> {
                            // Keep the decoder/surface attached so the last frame stays on screen.
                            if(p.playWhenReady)p.pause()
                            state("ended")
                        }
                    }
                }
                override fun onPlayWhenReadyChanged(playWhenReady:Boolean,reason:Int) {
                    if(player===p)state("state")
                }
                override fun onIsPlayingChanged(isPlaying:Boolean) {
                    if(player!==p)return
                    main.removeCallbacks(clock)
                    state("state")
                    if(isPlaying){
                        playbackDiagnostics?.start()
                        main.post(clock)
                    }else playbackDiagnostics?.pause()
                }
                override fun onRenderedFirstFrame() {
                    if(player!==p)return
                    frameVisible=true
                    seekFrameReady?.let{callback->
                        seekFrameReady=null
                        callback()
                    }
                    state("frame")
                }
                override fun onVideoSizeChanged(videoSize:VideoSize) {
                    if(player===p)state("size")
                }
                override fun onPositionDiscontinuity(oldPosition:Player.PositionInfo,newPosition:Player.PositionInfo,reason:Int) {
                    if(player!==p)return
                    if(seekInFlight==0L&&(reason==Player.DISCONTINUITY_REASON_SEEK||reason==Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT))
                        completedSeek=pendingSeek
                    state("time")
                }
                override fun onPlayerError(error:PlaybackException) {
                    if(player!==p)return
                    frameVisible=false;main.removeCallbacks(clock)
                    state("error",error.errorCodeName)
                }
            })
            val media=warmItems[input.id]?:item(input)
            val warmed=preload.getMediaSource(media)
            if(warmed!=null)p.setMediaSource(warmed,positionMs.coerceAtLeast(0L))
            else p.setMediaItem(media,positionMs.coerceAtLeast(0L))
            p.prepare()
        } catch (e:Exception) {
            state("error",e.javaClass.simpleName)
        }
    }
    private fun state(event:String,error:String?=null){
        val p=player ?: return
        emit(CutPreviewEvent(token,displayPosition(p),p.playWhenReady&&
            p.playbackState!=Player.STATE_ENDED&&p.playerError==null,completedSeek,error!=null||event=="error"))
    }
    fun control(generation:Long,action:String,value:Double,seek:Long,visualEndMs:Long?=null,fast:Boolean=false,
                afterSeekFrame:(()->Unit)?=null) {
        val p=player ?: return
        if(token!=generation||!value.isFinite())return
        when(action){
            "play" -> {
                val restart=outPointMs!=null||p.playbackState==Player.STATE_ENDED
                outPointMs=null
                if(restart)p.seekTo(0)
                p.play()
            }
            "pause" -> p.pause()
            "seek","seek-sync" -> {
                outPointMs=visualEndMs
                if(visualEndMs!=null)p.pause()
                val length=p.duration.takeIf{it>0}?:86_400_000
                val target=(value.coerceIn(0.0,86400.0)*1000).roundToLong().coerceAtMost(length)
                val frameAlreadyAtTarget=afterSeekFrame!=null&&frameVisible&&
                    p.playbackState==Player.STATE_READY&&p.currentPosition==target
                seekFrameReady=afterSeekFrame?.takeUnless{frameAlreadyAtTarget}
                if(action=="seek-sync"&&scrubActive){
                    // Keep only the newest request until a frame finishes or the decoder times out.
                    queuedScrub=ScrubTarget(generation,target,seek,fast)
                    scheduleScrub()
                }else{
                    endScrub()
                    seekPlayer(p,target,seek,fast=action=="seek-sync"&&fast)
                }
                if(frameAlreadyAtTarget)afterSeekFrame?.invoke()
            }
        }
    }
    fun pause() { clearTrimStop(); player?.pause(); endScrub(); clearWarm() }
    fun clearWarm(){
        warming?.let(main::removeCallbacks);warming=null
        warmItems.keys.filter{it!=activeId}.forEach{key->warmItems.remove(key)?.let{preload.remove(it)}}
        preload.invalidate()
    }
    fun release(){
        close();clearWarm();preload.release()
    }
    fun close(generation:Long=token) {
        if(generation!=token)return
        main.removeCallbacks(clock)
        clearTrimStop()
        endScrub()
        activeId=null
        seekFrameReady=null
        token=-1;frameVisible=false;readySent=false;completedSeek=0L;pendingSeek=0L
        val p=player;player=null
        if(p!=null){p.clearVideoTextureView(texture);p.release()}
    }
}
