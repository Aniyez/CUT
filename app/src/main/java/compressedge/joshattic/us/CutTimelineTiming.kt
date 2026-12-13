package compressedge.joshattic.us

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** The display is interpolated between renderer updates, not snapped to source FPS. */
internal fun cutDisplayClock(
    priorMs:Double,dtNanos:Long,playerMs:Double?,speed:Double,duration:Long,advancing:Boolean
):Double{
    val limit=duration.coerceAtLeast(0L).toDouble()
    if(!advancing)return (playerMs?:priorMs).coerceIn(0.0,limit)
    val predicted=(priorMs+dtNanos.coerceIn(0L,100_000_000L)/1_000_000.0*speed).coerceIn(0.0,limit)
    val drift=playerMs?.minus(predicted)?:0.0
    val next=if(abs(drift)>55.0)predicted+drift else maxOf(priorMs,predicted+drift*.12)
    return next.coerceIn(0.0,limit)
}

internal data class CutFrameRuler(val fps:Double,val nominal:Int,val step:Int,val fine:Boolean){
    fun timeMs(frame:Long)=frame*1000.0/fps
    fun fullSecond(frame:Long)=frame%nominal==0L
    fun label(frame:Long,hours:Boolean):String{
        val seconds=frame/nominal
        val part=(frame%nominal).toString().padStart(2,'0')
        return if(fullSecond(frame))"${cutRulerClock(seconds*1000L,hours)}:$part" else ":$part"
    }
}
internal fun cutFrameRuler(fps:Double,pixelsPerMs:Double,density:Double):CutFrameRuler?{
    if(pixelsPerMs*1_000<=140*density)return null
    val rate=fps.takeIf{it in 1.0..300.0}?:30.0
    val nominal=rate.roundToInt()
    val candidates=when{
        nominal<=25->intArrayOf(1,3,6,12)
        nominal<=30->intArrayOf(1,2,5,10,15)
        else->intArrayOf(1,2,5,10,15,30)
    }
    val framePx=1000.0*pixelsPerMs/rate
    val step=candidates.firstOrNull{it<nominal&&it*framePx>=64*density}?:nominal
    return CutFrameRuler(rate,nominal,step,framePx>=6*density)
}

internal fun cutFrameStepIndex(
    table:CutFrameIndex,positionMs:Double,picked:Int,duration:Long,delta:Int
):Int{
    val current=when{
        positionMs>=duration->table.count
        picked in 0 until table.count->picked
        else->table.frameAt((positionMs*1_000).roundToLong())
    }
    return (current.toLong()+delta).coerceIn(0L,table.count.toLong()).toInt()
}

internal fun cutScrubPosition(x:Double,width:Double,durationMs:Long):Double=
    durationMs.coerceAtLeast(0)*(x/width.coerceAtLeast(1.0)).coerceIn(0.0,1.0)

private fun cutTransportFps(fps:Double)=fps.takeIf{it in 1.0..300.0}?:30.0

internal fun cutLastTimelineDecodeMs(duration:Long,fps:Double):Long =
    (duration-kotlin.math.ceil(1_000.0/cutTransportFps(fps)).toLong()).coerceAtLeast(0L)

internal fun cutPreviousTimelineFrameMs(position:Double,duration:Long,fps:Double,steps:Int):Double{
    val rate=cutTransportFps(fps)
    val raw=position*rate/1_000.0
    // A millisecond position can be fractionally before or after its actual PTS.
    val index=if(position>=duration)kotlin.math.ceil(raw).toLong() else (raw+.01).toLong()
    return (index-steps.coerceAtLeast(1)).coerceAtLeast(0L)*1_000.0/rate
}

internal fun cutTransportTimecode(ms:Double,fps:Double,frames:CutFrameIndex?=null):String{
    val value=ms.coerceAtLeast(0.0)
    val seconds=(value/1000.0).toLong()
    val inSecond=(value-seconds*1_000.0)
    val frame=if(frames==null)(inSecond*cutTransportFps(fps)/1_000.0).toInt()
        else frames.frameAt((value*1000.0).roundToLong())-frames.frameAt(seconds*1_000_000L)
    fun Long.two()=toString().padStart(2,'0')
    return "${(seconds/3600).two()}:${(seconds/60%60).two()}:${(seconds%60).two()}:${frame.toString().padStart(3,'0')}"
}


/** Reverse is a UI clock; it never asks the Android decoder to run at a negative speed. */
internal fun cutReverseDisplayClock(priorMs:Double,dtNanos:Long,duration:Long):Double =
    (priorMs-dtNanos.coerceIn(0L,100_000_000L)/1_000_000.0)
        .coerceIn(0.0,duration.coerceAtLeast(0L).toDouble())

/** The logical end is distinct from decoding the last visible frame. */
internal fun cutTransportAtEnd(playerEnded:Boolean,positionMs:Long,durationMs:Long):Boolean =
    playerEnded || (durationMs>0L && positionMs>=durationMs)
