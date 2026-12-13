package compressedge.joshattic.us
internal object CutRange {
    private val format=Regex("bytes=(\\d*)-(\\d*)")
    fun parse(header:String,size:Long):LongRange?{
        if(size<=0)return null
        val (lo,hi)=(format.matchEntire(header.trim())?:return null).destructured
        if(lo.isEmpty()){
            val tail=hi.toLongOrNull()?.takeIf{it>0}?:return null
            return (size-minOf(tail,size))..(size-1)
        }
        val start=lo.toLongOrNull()?.takeIf{it in 0 until size}?:return null
        val stop=if(hi.isEmpty())size-1 else hi.toLongOrNull()?.coerceAtMost(size-1)?:return null
        return if(start<=stop)start..stop else null
    }
}
