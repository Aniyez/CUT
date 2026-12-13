package compressedge.joshattic.us

import android.opengl.GLES20
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import androidx.media3.effect.PassthroughShaderProgram
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Samples the existing SDR render texture. The original texture is passed to the encoder unchanged. */
@OptIn(UnstableApi::class)
internal fun cutRenderTap(
    reserve: () -> Boolean,
    deliver: (Int, Int, ByteArray, Long) -> Unit,
    releaseReservation: () -> Unit
): GlEffect = GlEffect { _, useHdr ->
    if (useHdr) PassthroughShaderProgram()
    else RenderTap(reserve,deliver,releaseReservation)
}

@OptIn(UnstableApi::class)
private class RenderTap(
    private val reserve:()->Boolean,
    private val deliver:(Int,Int,ByteArray,Long)->Unit,
    private val releaseReservation:()->Unit
): PassthroughShaderProgram() {
    private var program:GlProgram?=null
    private var texture=0
    private var framebuffer=0
    private var width=0
    private var height=0
    private var buffer:ByteBuffer?=null
    private var nextAt=0L
    private var unavailable=false

    override fun queueInputFrame(provider:GlObjectsProvider,input:GlTextureInfo,presentationTimeUs:Long) {
        val now=SystemClock.elapsedRealtime()
        if(!unavailable&&now>=nextAt){
            nextAt=now+520
            if(reserve()){
                try {
                    val (w,h,rgba)=sample(input)
                    // Back off if synchronous GPU readback is slow; preview must not lead encoding.
                    nextAt=SystemClock.elapsedRealtime()+maxOf(520L,(SystemClock.elapsedRealtime()-now)*20L)
                    deliver(w,h,rgba,presentationTimeUs)
                } catch(_:Exception) {
                    // Disable this preview tap, not the export, if the GL driver rejects readback.
                    unavailable=true
                    releaseReservation()
                }
            }
        }
        super.queueInputFrame(provider,input,presentationTimeUs)
    }

    private fun sample(input:GlTextureInfo):Triple<Int,Int,ByteArray> {
        val factor=minOf(1.0,1080.0/maxOf(input.width,input.height))
        val w=(input.width*factor).roundToInt().coerceAtLeast(1)
        val h=(input.height*factor).roundToInt().coerceAtLeast(1)
        fun readInt(key:Int):Int=IntArray(1).also{GLES20.glGetIntegerv(key,it,0)}[0]
        val framebufferBefore=readInt(GLES20.GL_FRAMEBUFFER_BINDING)
        val viewport=IntArray(4).also{GLES20.glGetIntegerv(GLES20.GL_VIEWPORT,it,0)}
        val programBefore=readInt(GLES20.GL_CURRENT_PROGRAM)
        val activeTexture=readInt(GLES20.GL_ACTIVE_TEXTURE)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        val binding=readInt(GLES20.GL_TEXTURE_BINDING_2D)
        val blend=GLES20.glIsEnabled(GLES20.GL_BLEND)
        val scissor=GLES20.glIsEnabled(GLES20.GL_SCISSOR_TEST)
        val depth=GLES20.glIsEnabled(GLES20.GL_DEPTH_TEST)
        val cull=GLES20.glIsEnabled(GLES20.GL_CULL_FACE)
        val colorMask=BooleanArray(4).also{GLES20.glGetBooleanv(GLES20.GL_COLOR_WRITEMASK,it,0)}
        try {
            if(width!=w||height!=h){
                dropTarget()
                texture=GlUtil.createTexture(w,h,false)
                framebuffer=GlUtil.createFboForTexture(texture)
                buffer=ByteBuffer.allocateDirect(w*h*4)
                width=w;height=h
            }
            val sampleProgram=program?:GlProgram(VERTEX,FRAGMENT).also {
                program=it
                it.setBufferAttribute("aPosition",floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f),2)
            }
            GlUtil.focusFramebufferUsingCurrentContext(framebuffer,w,h)
            GLES20.glDisable(GLES20.GL_BLEND);GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);GLES20.glDisable(GLES20.GL_CULL_FACE)
            GLES20.glColorMask(true,true,true,true)
            sampleProgram.use()
            sampleProgram.setSamplerTexIdUniform("uTexture",input.texId,0)
            sampleProgram.bindAttributesAndUniforms()
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4)
            val pixels=checkNotNull(buffer)
            pixels.clear()
            GLES20.glReadPixels(0,0,w,h,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,pixels)
            GlUtil.checkGlError()
            pixels.rewind()
            val bytes=ByteArray(w*h*4)
            pixels.get(bytes)
            return Triple(w,h,bytes)
        } finally {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,framebufferBefore)
            GLES20.glViewport(viewport[0],viewport[1],viewport[2],viewport[3])
            GLES20.glUseProgram(programBefore)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,binding)
            GLES20.glActiveTexture(activeTexture)
            if(blend)GLES20.glEnable(GLES20.GL_BLEND)
            if(scissor)GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
            if(depth)GLES20.glEnable(GLES20.GL_DEPTH_TEST)
            if(cull)GLES20.glEnable(GLES20.GL_CULL_FACE)
            GLES20.glColorMask(colorMask[0],colorMask[1],colorMask[2],colorMask[3])
        }
    }
    private fun dropTarget(){
        if(framebuffer!=0)GLES20.glDeleteFramebuffers(1,intArrayOf(framebuffer),0)
        if(texture!=0)GLES20.glDeleteTextures(1,intArrayOf(texture),0)
        framebuffer=0;texture=0;buffer=null;width=0;height=0
    }
    override fun release(){
        dropTarget()
        runCatching{program?.delete()}
        program=null
        super.release()
    }
    companion object {
        private const val VERTEX="""attribute vec2 aPosition;
            varying vec2 vUv;
            void main(){gl_Position=vec4(aPosition,0.0,1.0);vUv=(aPosition+1.0)*0.5;}
        """
        private const val FRAGMENT="""precision mediump float;
            varying vec2 vUv;
            uniform sampler2D uTexture;
            void main(){gl_FragColor=vec4(texture2D(uTexture,vUv).rgb,1.0);}
        """
    }
}
