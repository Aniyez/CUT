package compressedge.joshattic.us

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Side-by-side diagnostic build only. No filename, pixels, or external logging. */
internal class CutPlaybackDiagnostics {
    private val lock=Any()
    private var generation=-1L
    private var source=""
    private var running=false
    private var frames=0
    private var lastRelease=0L
    private var maxGap=0L
    private var sampleStart=0L
    var readout by mutableStateOf("CUT 正放诊断：导入后正放几秒")
        private set

    fun reset(token:Long,width:Int,height:Int,fps:Double){
        synchronized(lock){
            generation=token;running=false;frames=0;lastRelease=0L;maxGap=0L
        }
        source="${width}×${height} · ${decimal(fps)} fps"
        readout="CUT 正放诊断\n原片 $source\n等待正放"
    }
    fun start(){
        sampleStart=SystemClock.elapsedRealtime()
        synchronized(lock){running=true;frames=0;lastRelease=0L;maxGap=0L}
    }
    fun pause(){synchronized(lock){running=false}}
    fun frame(token:Long,releaseNanos:Long){
        synchronized(lock){
            if(!running||token!=generation)return
            frames++
            if(lastRelease>0L&&releaseNanos>=lastRelease)maxGap=maxOf(maxGap,releaseNanos-lastRelease)
            if(releaseNanos>0L)lastRelease=releaseNanos
        }
    }
    fun sample(displayHz:Float,dropped:Int){
        val now=SystemClock.elapsedRealtime()
        val elapsed=now-sampleStart
        if(elapsed<1500L)return
        val (count,gap)=synchronized(lock){
            Pair(frames,maxGap).also{frames=0;maxGap=0L}
        }
        readout="CUT 正放诊断\n原片 $source · 屏幕 ${decimal(displayHz.toDouble())} Hz\n送显 ${decimal(count*1000.0/elapsed)} fps · 最长间隔 ${gap/1_000_000} ms\n解码器累计丢帧 $dropped"
        sampleStart=now
    }
    private fun decimal(value:Double)=if(value.isFinite()&&value>0)String.format(Locale.ROOT,"%.1f",value) else "—"
}
