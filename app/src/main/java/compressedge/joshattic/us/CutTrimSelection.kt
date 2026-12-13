package compressedge.joshattic.us

/** The two marked frames are inclusive, independent of the direction the user drags. */
internal fun cutTrimFrameSelection(anchor:Int,target:Int,frameCount:Int):IntRange{
    val final=(frameCount-1).coerceAtLeast(0)
    val start=minOf(anchor,target).coerceIn(0,final)
    val end=maxOf(anchor,target).coerceIn(start,final)
    if(start<end||final==0)return start..end
    return if(end<final)start..(end+1) else (start-1)..end
}

/** The whole visible center line is a flag target, not just its tiny painted tip. */
internal fun cutTrimFlagHit(x:Float,trackWidth:Float,halfTarget:Float):Boolean =
    kotlin.math.abs(x-trackWidth/2f)<=halfTarget

internal enum class CutTrimEdge { START, END }

/**
 * Stick to the first or last playable frame of a committed trim.
 * A wider release band keeps tiny finger movements from repeatedly re-snapping.
 */
internal fun cutTrimPlaybackSnap(
    positionUs:Long,startUs:Long,lastFrameUs:Long,latched:CutTrimEdge?,
    captureUs:Long,releaseUs:Long
):CutTrimEdge?{
    val fromStart=kotlin.math.abs(positionUs-startUs)
    val fromEnd=kotlin.math.abs(positionUs-lastFrameUs)
    if(latched==CutTrimEdge.START&&fromStart<=releaseUs)return latched
    if(latched==CutTrimEdge.END&&fromEnd<=releaseUs)return latched
    if(minOf(fromStart,fromEnd)>captureUs)return null
    return if(fromStart<=fromEnd)CutTrimEdge.START else CutTrimEdge.END
}

/** The visible grip is 10 dp; its invisible touch area is independent of the drawing. */
internal fun cutTrimHandleHit(x:Float,start:Float,end:Float,halfTarget:Float):CutTrimEdge?{
    val ds=kotlin.math.abs(x-start)
    val de=kotlin.math.abs(x-end)
    return when{
        minOf(ds,de)>halfTarget->null
        ds<de||ds==de&&x<=(start+end)/2->CutTrimEdge.START
        else->CutTrimEdge.END
    }
}

/** Resize against exclusive end boundaries, keeping two frames where the source allows. */
internal fun cutMoveTrimEdge(
    start:Int,endExclusive:Int,target:Int,frameCount:Int,edge:CutTrimEdge
):IntRange{
    val count=frameCount.coerceAtLeast(1)
    val minimum=minOf(2,count)
    val from=start.coerceIn(0,count-minimum)
    val exclusive=endExclusive.coerceIn(from+minimum,count)
    return when(edge){
        CutTrimEdge.START->target.coerceIn(0,exclusive-minimum) until exclusive
        CutTrimEdge.END->from until target.coerceIn(from+minimum,count)
    }
}
