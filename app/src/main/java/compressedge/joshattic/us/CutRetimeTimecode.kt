package compressedge.joshattic.us

import kotlin.math.floor

/** Elapsed edited duration and frame remainder, matching the transport's elapsed-time notation. */
internal data class CutDurationTimecode(val clock:String,val frames:String)

internal fun cutRetimeTimecode(sourceSpanUs:Long,speed:Double,effectiveFps:Double?):CutDurationTimecode{
    val secondsOut=sourceSpanUs.coerceAtLeast(0L)/1_000_000.0/
        (speed.takeIf{it.isFinite()&&it>0.0}?:1.0)
    val seconds=secondsOut.toLong()
    val hours=seconds/3600
    fun Long.two()=toString().padStart(2,'0')
    val clock=(if(hours>0L)"${hours.two()}:" else "")+
        "${(seconds/60%60).two()}:${(seconds%60).two()}"
    val frames=effectiveFps?.takeIf{it.isFinite()&&it>0.0}
        ?.let{floor((secondsOut-seconds)*it+1e-8).toLong().toString().padStart(3,'0')}?:"---"
    return CutDurationTimecode(clock,frames)
}
