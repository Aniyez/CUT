package compressedge.joshattic.us

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Only present in the side-by-side diagnostic package. No media or filenames are recorded. */
internal class CutTouchDiagnostics {
    private var page = "-"
    private var hit = "-"
    private var windowMoves = 0
    private var layerMoves = 0
    private var motionSteps = 0
    private var requestedY = 0
    private var shownY = 0
    private var originalY: Float? = null
    private var axis = "-"
    private var start = "-"
    private var end = "-"
    var readout by mutableStateOf("CUT 拖动诊断：在画面中央上下拖动")
        private set

    fun down(page:CutScreen,hit:CutScreen?) {
        this.page=page.name
        this.hit=hit?.name?:"MISS"
        windowMoves=0;layerMoves=0;motionSteps=0;requestedY=0;shownY=0
        originalY=null;axis="-";start="-";end="-"
        publish()
    }
    fun windowMove(){windowMoves++;publish()}
    fun axis(value:String){axis=value;publish()}
    fun layerMove(){layerMoves++;publish()}
    fun start(value:String,y:Float?=null){start=value;originalY=y;publish()}
    fun frame(requested:Float,rendered:Float?){
        motionSteps++
        requestedY=requested.toInt()
        sample(rendered)
    }
    fun sample(rendered:Float?){
        val base=originalY
        if(base!=null&&rendered!=null&&rendered.isFinite()){
            val delta=(rendered-base).toInt()
            if(kotlin.math.abs(delta)>kotlin.math.abs(shownY))shownY=delta
        }
        publish()
    }
    fun end(value:String){end=value;publish()}
    private fun publish(){
        readout="CUT 拖动诊断 · $page / $hit\n窗口 $windowMoves · 视频层 $layerMoves · $axis\n接管 $start · 位移 $requestedY / $shownY · 更新 $motionSteps\n结束 $end"
    }
}
