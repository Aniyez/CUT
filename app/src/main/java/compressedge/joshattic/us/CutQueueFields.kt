package compressedge.joshattic.us

/** Queue semantic colors are intentionally identical in both palette modes. */
internal enum class CutQueueChange { NONE, DECREASE, INCREASE, CATEGORY }

internal fun cutQueueBytesLabel(bytes:Long,estimated:Boolean):String =
    (if(estimated)"~" else "")+ExportEstimator.mb(bytes/1e6)

internal fun cutQueueNumberChange(source:Number?,target:Number?,epsilon:Double=0.0):CutQueueChange {
    val from=source?.toDouble()?.takeIf{it.isFinite()&&it>0}?:return CutQueueChange.NONE
    val to=target?.toDouble()?.takeIf{it.isFinite()&&it>0}?:return CutQueueChange.NONE
    return when {
        to < from-epsilon -> CutQueueChange.DECREASE
        to > from+epsilon -> CutQueueChange.INCREASE
        else -> CutQueueChange.NONE
    }
}
