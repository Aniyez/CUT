package compressedge.joshattic.us

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

internal fun cutEstimatedSizeColor(original:Long?,estimated:Long,fallback:Color):Color {
    if(original==null||original<=0L||estimated<0L)return fallback
    val ratio=(estimated.toDouble()/original).toFloat().coerceIn(0f,1f)
    val green=Color(0xff00ea63)
    val amber=Color(0xffffbd46)
    val red=Color(0xffff3848)
    return if(ratio<.65f)lerp(green,amber,((ratio-.25f)/.40f).coerceIn(0f,1f))
    else lerp(amber,red,((ratio-.65f)/.35f).coerceIn(0f,1f))
}
