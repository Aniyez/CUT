package compressedge.joshattic.us

/** Map .25x–4x to a fixed scale, giving the original value a central home. */
internal fun cutRetimePointer(ratio:Double):Double{
    val r=ratio.coerceIn(.25,4.0)
    return if(r<=1.0)(r-.25)/1.5 else .5+(r-1.0)/6.0
}

internal fun cutRetimeRatio(pointer:Double):Double{
    val p=pointer.coerceIn(0.0,1.0)
    return if(p<=.5).25+1.5*p else 1.0+6.0*(p-.5)
}
