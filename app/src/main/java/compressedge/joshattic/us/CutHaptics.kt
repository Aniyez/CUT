package compressedge.joshattic.us

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

internal class CutHaptics(private val context:Context,private val active:()->Boolean){
    private val handler=Handler(Looper.getMainLooper())
    private val pending=Any()
    @Suppress("DEPRECATION")
    private val vibrator=if(Build.VERSION.SDK_INT>=31)context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else context.getSystemService(Vibrator::class.java)
    private val audio=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()
    private var lastTick=-100L
    private var lastClick=-100L
    private fun primitive(id:Int,strength:Float,fallback:Int):VibrationEffect {
        val supported=if(Build.VERSION.SDK_INT>=30)runCatching{
            vibrator?.arePrimitivesSupported(id)?.firstOrNull()==true
        }.getOrDefault(false) else false
        return if(supported&&Build.VERSION.SDK_INT>=30)
            VibrationEffect.startComposition().addPrimitive(id,strength).compose()
        else VibrationEffect.createPredefined(fallback)
    }
    private val tick by lazy {primitive(VibrationEffect.Composition.PRIMITIVE_TICK,.55f,VibrationEffect.EFFECT_TICK)}
    private val confirm by lazy {primitive(VibrationEffect.Composition.PRIMITIVE_CLICK,.82f,VibrationEffect.EFFECT_CLICK)}
    private val success by lazy {
        val t=VibrationEffect.Composition.PRIMITIVE_TICK
        val c=VibrationEffect.Composition.PRIMITIVE_CLICK
        val supported=Build.VERSION.SDK_INT>=30&&runCatching{
            vibrator?.arePrimitivesSupported(t,c)?.all{it}==true
        }.getOrDefault(false)
        if(supported&&Build.VERSION.SDK_INT>=30)
            VibrationEffect.startComposition().addPrimitive(t,.48f).addPrimitive(c,.9f,78).compose()
        else if(vibrator?.hasAmplitudeControl()==true)
            VibrationEffect.createWaveform(longArrayOf(0,12,76,22),intArrayOf(0,83,0,220),-1)
        else VibrationEffect.createWaveform(longArrayOf(0,12,76,22),-1)
    }
    private val failure by lazy {
        if(vibrator?.hasAmplitudeControl()==true)
            VibrationEffect.createWaveform(longArrayOf(0,16,52,16),intArrayOf(0,145,0,145),-1)
        else VibrationEffect.createWaveform(longArrayOf(0,16,52,16),-1)
    }
    private fun send(effect:VibrationEffect,fallbackMs:Long):Boolean {
        val v=vibrator?:return false
        if(!active()||!v.hasVibrator())return false
        val enabled=runCatching{Settings.System.getInt(context.contentResolver,Settings.System.HAPTIC_FEEDBACK_ENABLED,1)!=0}.getOrDefault(true)
        if(!enabled)return false
        return runCatching{vibrate(v,effect)}.recoverCatching{
            vibrate(v,VibrationEffect.createOneShot(fallbackMs,VibrationEffect.DEFAULT_AMPLITUDE))
        }.isSuccess
    }
    fun adjustTick(){
        val now=SystemClock.uptimeMillis()
        if(now-lastTick>=30&&now-lastClick>=26&&send(tick,10))lastTick=now
    }
    fun buttonDown(){
        val now=SystemClock.uptimeMillis()
        clear()
        if(now-lastClick>=25&&send(tick,10))lastClick=now
    }
    fun click(){
        val now=SystemClock.uptimeMillis()
        clear()
        if(now-lastClick>=25&&send(confirm,17))lastClick=now
    }
    fun result(ok:Boolean){
        clear()
        if(send(if(ok)success else failure,22))lastClick=SystemClock.uptimeMillis()
    }
    fun exportHaptic(ticks:Int=1){
        clear()
        if(ticks<=1){adjustTick();return}
        val start=maxOf(SystemClock.uptimeMillis(),lastTick+30,lastClick+26)
        repeat(ticks.coerceIn(1,5)){i->handler.postAtTime({adjustTick()},pending,start+i*32L)}
    }
    fun clear(){handler.removeCallbacksAndMessages(pending)}
    @Suppress("DEPRECATION")
    private fun vibrate(v:Vibrator,e:VibrationEffect){
        if(Build.VERSION.SDK_INT>=33)v.vibrate(e,VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        else v.vibrate(e,audio)
    }
}

internal fun cutScrubTime(from:Long,dx:Float,width:Int,duration:Long):Long =
    (from-dx.toDouble()*duration/width.coerceAtLeast(1)).toLong().coerceIn(0L,duration.coerceAtLeast(0L))

internal fun cutTickCount(previous:Int,current:Int):Int =
    if(previous<0)0 else kotlin.math.abs(current-previous).coerceAtMost(5)
