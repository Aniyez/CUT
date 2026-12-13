package compressedge.joshattic.us.compression

import android.media.MediaCodec
import android.media.MediaMuxer
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Metadata
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.Muxer
import androidx.media3.muxer.MuxerException
import androidx.media3.muxer.SeekableMuxerOutput
import androidx.media3.muxer.WebmMuxer
import com.google.common.collect.ImmutableList
import compressedge.joshattic.us.CutContainer
import java.nio.ByteBuffer

@androidx.annotation.OptIn(UnstableApi::class)
internal class CutContainerMuxerFactory(private val format:CutContainer):Muxer.Factory{
    override fun getSupportedSampleMimeTypes(trackType:Int):ImmutableList<String> = when(trackType){
        C.TRACK_TYPE_VIDEO->ImmutableList.copyOf(format.codecs.map{it.mime})
        C.TRACK_TYPE_AUDIO->ImmutableList.copyOf(format.audioMimes)
        else->ImmutableList.of()
    }

    override fun create(path:String):Muxer=try{
        when(format){
            CutContainer.WEBM->object:Muxer by WebmMuxer.Builder(SeekableMuxerOutput.of(path)).build(){
                // The bundled WebM muxer does not implement arbitrary metadata entries.
                override fun addMetadataEntry(metadataEntry:Metadata.Entry)=Unit
            }
            CutContainer.THREE_GP->ThreeGpMuxer(MediaMuxer(path,MediaMuxer.OutputFormat.MUXER_OUTPUT_3GPP))
            CutContainer.MP4->error("Use the existing CUT MP4 muxer")
        }
    }catch(e:Exception){throw MuxerException("无法创建 ${format.label} 输出文件",e)}
}

@androidx.annotation.OptIn(UnstableApi::class)
private class ThreeGpMuxer(private val muxer:MediaMuxer):Muxer{
    private var started=false
    override fun addTrack(format:Format):Int{
        if(format.rotationDegrees in listOf(90,180,270))muxer.setOrientationHint(format.rotationDegrees)
        return muxer.addTrack(MediaFormatUtil.createMediaFormatFromFormat(format))
    }
    override fun writeSampleData(trackId:Int,byteBuffer:ByteBuffer,bufferInfo:BufferInfo){
        if(!started){muxer.start();started=true}
        val info=MediaCodec.BufferInfo().apply{
            set(byteBuffer.position(),bufferInfo.size,bufferInfo.presentationTimeUs.coerceAtLeast(0),
                if(bufferInfo.flags and C.BUFFER_FLAG_KEY_FRAME!=0)MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        }
        muxer.writeSampleData(trackId,byteBuffer,info)
    }
    override fun addMetadataEntry(metadataEntry:Metadata.Entry)=Unit
    override fun close(){try{if(started)muxer.stop()}finally{muxer.release()}}
}
