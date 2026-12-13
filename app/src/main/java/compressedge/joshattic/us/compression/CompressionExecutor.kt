package compressedge.joshattic.us.compression

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Codec
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import compressedge.joshattic.us.CutContainer
import androidx.media3.transformer.DefaultMuxer
import androidx.media3.transformer.InAppMp4Muxer
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import compressedge.joshattic.us.R
import compressedge.joshattic.us.model.COPY_ORIGINAL_AUDIO
import compressedge.joshattic.us.model.canCopyOriginalAudio
import compressedge.joshattic.us.utils.VolumeAudioProcessor
import java.io.File
import android.os.Handler
import android.os.Looper
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class OriginalAudioCopyException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Runs a single Media3 Transformer export for either the foreground or background path. */
@OptIn(UnstableApi::class)
object CompressionExecutor {

    data class Params(
        val inputUri: Uri,
        val outputPath: String,
        val videoMimeType: String,
        val outputHeight: Int,
        val outputFps: Int,
        val originalWidth: Int,
        val originalHeight: Int,
        val originalFps: Float,
        val targetBitrate: Int,
        val audioBitrate: Int,
        val audioCodec: String,
        val removeAudio: Boolean,
        val audioVolume: Float,
        val onHdrToneMap: (() -> Unit)? = null,
        val clipStartUs: Long = 0L,
        val clipEndUs: Long? = null,
        val speed: Float = 1f,
        val extraVideoEffects: List<Effect> = emptyList(),
        val mp4MetadataProvider: InAppMp4Muxer.MetadataProvider? = null,
        val forceAudioEncode:Boolean=false,val allowVideoCopy:Boolean=false,
        val audioSampleRateHz:Int?=null,val containerMime:String="video/mp4",val keepPitch:Boolean=true,
        val separateAudioUri:Uri?=null,val removeVideo:Boolean=false
    )

    internal fun audioTracks(context: Context, uri: Uri): List<String> {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            val audioTracks = (0 until extractor.trackCount)
                .mapNotNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
                .filter { it.startsWith("audio/") }
            return audioTracks
        } finally {
            extractor.release()
        }
    }

    internal fun canCopyAudio(context: Context, uri: Uri): Boolean = canCopyOriginalAudio(audioTracks(context, uri), DefaultMuxer.Factory().getSupportedSampleMimeTypes(C.TRACK_TYPE_AUDIO))

    internal fun isOriginalAudioCopyError(error: Throwable): Boolean =
        generateSequence(error) { it.cause?.takeIf { cause -> cause !== it } }
            .take(12).any { it is OriginalAudioCopyException }

    fun execute(
        context: Context,
        params: Params,
        onCompleted: (Long) -> Unit,
        onError: (ExportException) -> Unit
    ): Transformer {
        require(!params.removeVideo||!params.removeAudio){"请至少开启一项输出"}
        val original = if (params.containerMime=="video/mp4"&&params.mp4MetadataProvider == null) OriginalVideo.read(context, params.inputUri) else null
        val container=CutContainer.entries.firstOrNull{it.mime==params.containerMime}?:CutContainer.MP4
        val videoMimeType = params.videoMimeType
        val copyAudio = params.audioCodec == COPY_ORIGINAL_AUDIO

        val decoderFactory = DefaultDecoderFactory.Builder(context)
            .setEnableDecoderFallback(true)
            .build()

        val cbrEncoderFactory = DefaultEncoderFactory.Builder(context)
            .setEnableFallback(true)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(params.targetBitrate)
                    .setBitrateMode(android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)
                    .build()
            )
            .setRequestedAudioEncoderSettings(
                AudioEncoderSettings.Builder()
                    .setBitrate(params.audioBitrate)
                    .build()
            )
            .build()

        val vbrEncoderFactory = DefaultEncoderFactory.Builder(context)
            .setEnableFallback(true)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(params.targetBitrate)
                    .setBitrateMode(android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                    .build()
            )
            .setRequestedAudioEncoderSettings(
                AudioEncoderSettings.Builder()
                    .setBitrate(params.audioBitrate)
                    .build()
            )
            .build()

        val isMediaTek = !params.removeVideo&&isMediaTekDeviceOrEncoder(videoMimeType)
        val primaryEncoderFactory = if (isMediaTek) vbrEncoderFactory else cbrEncoderFactory
        val fallbackEncoderFactory = if (isMediaTek) cbrEncoderFactory else vbrEncoderFactory

        val encoderFactory = object : Codec.EncoderFactory {
            override fun createForAudioEncoding(
                format: androidx.media3.common.Format,
                logSessionId: android.media.metrics.LogSessionId?
            ): Codec {
                if (copyAudio) {
                    // Fail closed if Transformer determines that this track needs re-encoding.
                    throw ExportException.createForAssetLoader(
                        OriginalAudioCopyException(context.getString(R.string.edge_audio_copy_blocked)),
                        ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED
                    )
                }
                return primaryEncoderFactory.createForAudioEncoding(format, logSessionId)
            }

            override fun createForVideoEncoding(
                format: androidx.media3.common.Format,
                logSessionId: android.media.metrics.LogSessionId?
            ): Codec {
                val targetFps = if (params.outputFps > 0) params.outputFps.toFloat() else params.originalFps
                var modifiedFormatBuilder = format.buildUpon()
                if (targetFps > 0f) {
                    modifiedFormatBuilder.setFrameRate(targetFps)
                }
                if (format.colorInfo == null || !androidx.media3.common.ColorInfo.isTransferHdr(format.colorInfo)) {
                    modifiedFormatBuilder.setColorInfo(null)
                }
                val modifiedFormat = modifiedFormatBuilder.build()

                return try {
                    primaryEncoderFactory.createForVideoEncoding(modifiedFormat, logSessionId)
                } catch (e: Exception) {
                    fallbackEncoderFactory.createForVideoEncoding(modifiedFormat, logSessionId)
                }
            }

            override fun audioNeedsEncoding(): Boolean = !copyAudio && !params.removeAudio && (params.forceAudioEncode || primaryEncoderFactory.audioNeedsEncoding())
            override fun videoNeedsEncoding(): Boolean = !params.removeVideo && !params.allowVideoCopy && (
                params.clipStartUs>0L||params.clipEndUs!=null||params.speed!=1f||primaryEncoderFactory.videoNeedsEncoding()
            )
        }

        val audioMimeType = when (params.audioCodec) {
            COPY_ORIGINAL_AUDIO -> null
            MimeTypes.AUDIO_OPUS -> MimeTypes.AUDIO_OPUS
            else -> MimeTypes.AUDIO_AAC
        }

        val transformerBuilder = Transformer.Builder(context)
            .setLooper(Looper.getMainLooper())
            .apply {
                if (!params.removeVideo) setVideoMimeType(videoMimeType)
                if (audioMimeType != null) setAudioMimeType(audioMimeType)
                if(container!=CutContainer.MP4){
                    setMuxerFactory(CutContainerMuxerFactory(container))
                    if(container==CutContainer.WEBM)setPortraitEncodingEnabled(true)
                } else if (params.mp4MetadataProvider != null) {
                    setMuxerFactory(InAppMp4Muxer.Factory(params.mp4MetadataProvider))
                } else if (audioMimeType == MimeTypes.AUDIO_OPUS) {
                    // Media3's MP4 muxer supports Opus; the platform MP4 muxer cannot be assumed to.
                    setMuxerFactory(InAppMp4Muxer.Factory())
                } else if (copyAudio) {
                    setMuxerFactory(DefaultMuxer.Factory())
                }
            }
            .setAssetLoaderFactory(DefaultAssetLoaderFactory(context, decoderFactory, Clock.DEFAULT, android.media.metrics.LogSessionId.LOG_SESSION_ID_NONE))
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    val file = File(params.outputPath)
                    original?.let { OriginalVideo.remember(file, it) }
                    onCompleted(file.length())
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    onError(exportException)
                }
            })

        val transformer = transformerBuilder.build()

        val effectsList = if(params.removeVideo)mutableListOf() else params.extraVideoEffects.toMutableList()

        if (!params.removeVideo && params.outputHeight > 0 && params.outputHeight != params.originalHeight) {
            val aspectRatio =
                if (params.originalHeight > 0) params.originalWidth.toFloat() / params.originalHeight else 16f / 9f
            var width = (params.outputHeight * aspectRatio).toInt()
            var height = params.outputHeight

            if (width % 2 != 0) width -= 1
            if (height % 2 != 0) height -= 1

            if (width > 0 && height > 0) {
                effectsList.add(Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT))
            }
        }

        if (!params.removeVideo && params.outputFps > 0) {
            // Choose frames from their actual timestamps instead of dropping every Nth frame.
            effectsList.add(FrameDropEffect.createDefaultFrameDropEffect(params.outputFps.toFloat()))
        }

        val mediaItem = MediaItem.Builder().setUri(params.inputUri).apply {
            if (params.clipStartUs > 0L || params.clipEndUs != null) {
                val clipping = MediaItem.ClippingConfiguration.Builder().setStartPositionUs(params.clipStartUs)
                params.clipEndUs?.let { clipping.setEndPositionUs(it) }
                setClippingConfiguration(clipping.build())
            }
        }.build()
        val audioProcessors: List<AudioProcessor> = if (!params.removeAudio && !copyAudio) {
            val volumeProcessor = VolumeAudioProcessor().apply { setVolume(params.audioVolume) }
            listOf(volumeProcessor, SonicAudioProcessor().apply {
                params.audioSampleRateHz?.let(::setOutputSampleRateHz)
            })
        } else {
            emptyList()
        }
        fun EditedMediaItem.Builder.applySourceSpeed():EditedMediaItem.Builder = apply {
            if (params.speed != 1f) setSpeed(androidx.media3.common.SpeedParameters(object : androidx.media3.common.audio.SpeedProvider {
                override fun getSpeed(timeUs: Long) = params.speed
                override fun getNextSpeedChangeTimeUs(timeUs: Long) = androidx.media3.common.C.TIME_UNSET
            },params.keepPitch))
        }
        val separateAudio=params.separateAudioUri?.takeUnless{params.removeAudio}
        val editedMediaItem = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(if(separateAudio==null)audioProcessors else emptyList(), effectsList))
            .setRemoveVideo(params.removeVideo)
            .setRemoveAudio(params.removeAudio||separateAudio!=null)
            .applySourceSpeed()
            .build()
        val sequences=if(params.removeVideo){
            listOf(EditedMediaItemSequence.withAudioFrom(listOf(editedMediaItem)))
        }else if(separateAudio!=null){
            val audio=EditedMediaItem.Builder(MediaItem.fromUri(separateAudio))
                .setEffects(Effects(audioProcessors,emptyList()))
                .setRemoveVideo(true)
                .applySourceSpeed()
                .build()
            listOf(EditedMediaItemSequence.withVideoFrom(listOf(editedMediaItem)),
                EditedMediaItemSequence.withAudioFrom(listOf(audio)))
        }else listOf(if (params.removeAudio) EditedMediaItemSequence.withVideoFrom(listOf(editedMediaItem))
            else EditedMediaItemSequence.withAudioAndVideoFrom(listOf(editedMediaItem)))

        var hdrMode = Composition.HDR_MODE_KEEP_HDR
        if (!params.removeVideo && Build.MANUFACTURER.equals("Google", ignoreCase = true) && Build.MODEL.contains("Pixel 10")) {
            if (videoMimeType == MimeTypes.VIDEO_H265 || videoMimeType == MimeTypes.VIDEO_H264) {
                if (isHdr(context, params.inputUri)) {
                    hdrMode = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL
                    params.onHdrToneMap?.invoke()
                }
            }
        }

        val composition = Composition.Builder(sequences)
            .setHdrMode(hdrMode)
            .build()

        transformer.start(composition, params.outputPath)
        return transformer
    }

    suspend fun executeSuspend(
        context: Context,
        params: Params,
        onProgress: (androidx.media3.transformer.ProgressHolder, Transformer) -> Unit
    ): Long = withContext(Dispatchers.Main) {
        var progressJob: Job? = null
        try {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                val transformer = try {
                    execute(
                        context,
                        params,
                        onCompleted = { size -> if (cont.isActive) cont.resume(size) },
                        onError = { err -> if (cont.isActive) cont.resumeWithException(err) }
                    )
                } catch (e: Exception) {
                    if (cont.isActive) cont.resumeWithException(e)
                    return@suspendCancellableCoroutine
                }

                progressJob = launch {
                    while (isActive) {
                        val holder = androidx.media3.transformer.ProgressHolder()
                        val state = transformer.getProgress(holder)
                        if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                            onProgress(holder, transformer)
                        }
                        delay(200)
                    }
                }

                cont.invokeOnCancellation {
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        try {
                            transformer.cancel()
                        } catch (_: Exception) {}
                    } else {
                        Handler(Looper.getMainLooper()).post {
                            try {
                                transformer.cancel()
                            } catch (_: Exception) {}
                        }
                    }
                }
            }
        } finally {
            progressJob?.cancel()
        }
    }

    fun errorMessage(context: Context, exception: ExportException): String {
        val isCodecError = exception.errorCode == ExportException.ERROR_CODE_DECODER_INIT_FAILED ||
            exception.errorCode == ExportException.ERROR_CODE_ENCODER_INIT_FAILED
        val isDecoderInitError = exception.errorCode == ExportException.ERROR_CODE_DECODER_INIT_FAILED
        val isEncoderInitError = exception.errorCode == ExportException.ERROR_CODE_ENCODER_INIT_FAILED
        val isMuxerError = exception.errorCode == ExportException.ERROR_CODE_MUXING_FAILED
        val isHuawei = Build.MANUFACTURER.equals("HUAWEI", ignoreCase = true)

        return when {
            isMuxerError && isHuawei -> context.getString(R.string.error_huawei_muxer)
            isDecoderInitError -> context.getString(R.string.error_decoder_config_unsupported)
            isEncoderInitError -> context.getString(R.string.error_encoder_config_unsupported)
            isCodecError -> context.getString(R.string.error_codec_unsupported)
            else -> exception.localizedMessage ?: context.getString(R.string.error_unknown)
        }
    }

    private fun isMediaTekDeviceOrEncoder(mimeType: String): Boolean {
        try {
            val hardware = Build.HARDWARE.lowercase()
            val board = Build.BOARD.lowercase()
            val manufacturer = Build.MANUFACTURER.lowercase()
            val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL.lowercase() else ""

            if (hardware.contains("mediatek") || board.contains("mediatek") || manufacturer.contains("mediatek") ||
                soc.contains("mediatek") || soc.contains("dimensity") ||
                hardware.matches(Regex(""".*mt\d{4}.*""")) || board.matches(Regex(""".*mt\d{4}.*"""))
            ) {
                return true
            }

            val list = android.media.MediaCodecList(android.media.MediaCodecList.ALL_CODECS)
            for (info in list.codecInfos) {
                if (!info.isEncoder) continue
                if (info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }) {
                    val name = info.name.lowercase()
                    if (name.contains("mtk") || name.contains("mediatek")) {
                        return true
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return false
    }

    internal fun isHdr(context: Context, uri: Uri): Boolean {
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= 30) {
                val transfer =
                    retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)
                return transfer == "6" || transfer == "7"
            }
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            try { retriever.release() } catch (e: Exception) {}
        }
        return false
    }
}
