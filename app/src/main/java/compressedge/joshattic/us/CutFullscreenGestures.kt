package compressedge.joshattic.us

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal enum class CutFullscreenAxis{ SEEK, BRIGHTNESS, VOLUME }

internal fun cutFullscreenAxis(dx:Float,dy:Float,startX:Float,width:Float):CutFullscreenAxis=when{
    abs(dx)>=abs(dy)->CutFullscreenAxis.SEEK
    startX<width/2f->CutFullscreenAxis.BRIGHTNESS
    else->CutFullscreenAxis.VOLUME
}

internal fun cutFullscreenSeek(start:Long,dx:Float,width:Float,duration:Long):Long {
    val limit=duration.coerceAtLeast(0L)
    return (start+dx.toDouble()/width.coerceAtLeast(1f)*limit).roundToLong().coerceIn(0L,limit)
}

internal fun cutFullscreenLevel(start:Float,dy:Float,height:Float):Float =
    (start-dy/(height*.8f).coerceAtLeast(1f)).coerceIn(0f,1f)

@Composable
internal fun CutFullscreenGestureLayer(a:CutActivity,clip:CutInput,modifier:Modifier,
                                      onToggleControls:()->Unit,onSeek:(Long?)->Unit){
    val toggleControls by rememberUpdatedState(onToggleControls)
    val showSeek by rememberUpdatedState(onSeek)
    val scope=rememberCoroutineScope()
    var feedback by remember{mutableStateOf("")}
    var dismiss by remember{mutableStateOf<Job?>(null)}
    Box(modifier.pointerInput(a){
        detectTapGestures(onTap={toggleControls()},onDoubleTap={a.toggle()})
    }.pointerInput(a,clip.id,clip.durationMs){
        var axis:CutFullscreenAxis?=null
        var startX=0f
        var startMs=0L
        var finalMs=0L
        var startLevel=0f
        var resume=false
        var dx=0f
        var dy=0f
        fun end(commit:Boolean){
            if(axis==CutFullscreenAxis.SEEK){
                a.finishFullscreenScrub(clip.id,if(commit)finalMs else startMs,resume)
                showSeek(null)
            }
            axis=null
            dismiss?.cancel()
            dismiss=scope.launch{delay(650L);feedback=""}
        }
        try{
            detectDragGestures(orientationLock=null,
                onDragStart={down,_,overSlop->
                    dismiss?.cancel();feedback=""
                    startX=down.position.x
                    dx=0f;dy=0f
                    axis=cutFullscreenAxis(overSlop.x,overSlop.y,startX,size.width.toFloat())
                    when(axis){
                        CutFullscreenAxis.SEEK->{
                            val state=a.model.now
                            startMs=a.timelinePosition(clip.id)?:state.position[clip.id]?:0L
                            finalMs=startMs
                            resume=state.playing||state.reversePlaying
                            a.beginScrub(clip.id)
                        }
                        CutFullscreenAxis.BRIGHTNESS->startLevel=a.fullscreenBrightness()
                        CutFullscreenAxis.VOLUME->startLevel=a.fullscreenVolume()
                        null->Unit
                    }
                },
                onDragEnd={end(true)},onDragCancel={end(false)}
            ){change,delta->
                dx+=delta.x;dy+=delta.y
                change.consume()
                when(axis){
                    CutFullscreenAxis.SEEK->{
                        finalMs=cutFullscreenSeek(startMs,dx,size.width.toFloat(),clip.durationMs)
                        showSeek(finalMs)
                        a.previewScrub(clip.id,finalMs,fast=true)
                        feedback=cutRulerClock(finalMs,hours=clip.durationMs>=3_600_000)
                    }
                    CutFullscreenAxis.BRIGHTNESS->{
                        val level=a.updateFullscreenBrightness(cutFullscreenLevel(startLevel,dy,size.height.toFloat()))
                        feedback="亮度 ${(level*100).roundToInt()}%"
                    }
                    CutFullscreenAxis.VOLUME->{
                        val level=a.updateFullscreenVolume(cutFullscreenLevel(startLevel,dy,size.height.toFloat()))
                        feedback="音量 ${(level*100).roundToInt()}%"
                    }
                    null->Unit
                }
            }
        }finally{
            if(axis!=null)end(false)
        }
    },contentAlignment=Alignment.Center){
        if(feedback.isNotEmpty())Text(feedback,
            Modifier.background(Color.Black.copy(alpha=.66f),RoundedCornerShape(8.dp)).padding(horizontal=14.dp,vertical=7.dp),
            color=Color.White,fontSize=14.sp)
    }
}
