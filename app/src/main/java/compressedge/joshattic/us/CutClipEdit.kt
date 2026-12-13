package compressedge.joshattic.us

import androidx.compose.runtime.Immutable
import kotlin.math.floor
import kotlin.math.roundToLong

/** Source presentation timestamps: inclusive start and exclusive end. Never edits the input file. */
@Immutable
internal data class CutClipEdit(
    val startUs:Long=0L,
    val endUs:Long?=null,
    val speed:Float=1f,
    val keepPitch:Boolean=true,
    val reversed:Boolean=false,
    // Null infers the old behavior. Off preserves the user's settings without applying them.
    val retimeOverride:Boolean?=null
){
    val hasTrim get()=startUs>0L||endUs!=null
    val retimeEnabled get()=retimeOverride?: (speed!=1f||reversed)
    val effectiveSpeed get()=if(retimeEnabled)speed else 1f
    val effectiveReverse get()=retimeEnabled&&reversed
    val changedSpeed get()=effectiveSpeed!=1f
    val needsVideoEdit get()=hasTrim||changedSpeed||effectiveReverse
    fun normalized(durationUs:Long):CutClipEdit {
        val length=durationUs.coerceAtLeast(1L)
        val start=startUs.coerceIn(0L,length-1)
        val end=(endUs?:length).coerceIn(start+1,length)
        return copy(startUs=start,endUs=end.takeIf{it<length},speed=speed.takeIf{it.isFinite()}?.coerceIn(.25f,4f)?:1f)
    }
    fun outputDurationMs(durationMs:Long):Long {
        if(durationMs<=0)return 0L
        val length=durationMs*1000
        val n=normalized(length)
        return (((n.endUs?:length)-n.startUs)/1000.0/n.effectiveSpeed).roundToLong().coerceAtLeast(1L)
    }
}

internal fun cutCustomDimensions(w:Int,h:Int,requestedWidth:Int?,requestedHeight:Int?,locked:Boolean):Pair<Int,Int>{
    if(w<2||h<2)return w to h
    val targetW=(requestedWidth?:w).coerceIn(2,w) and -2
    val targetH=(requestedHeight?:h).coerceIn(2,h) and -2
    if(!locked)return targetW to targetH
    val scale=minOf(targetW.toDouble()/w,targetH.toDouble()/h)
    fun even(value:Double,cap:Int)=((floor(value+1e-6).toInt() and -2).coerceIn(2,cap))
    return even(w*scale,targetW) to even(h*scale,targetH)
}
