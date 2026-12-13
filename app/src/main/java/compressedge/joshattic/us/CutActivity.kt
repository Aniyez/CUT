package compressedge.joshattic.us

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.WindowManager
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import compressedge.joshattic.us.compression.OriginalVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.roundToInt

@androidx.compose.runtime.Immutable
internal data class CutInput(
    val uri: Uri, val id: String, val name: String, val size: Long, val durationMs: Long,
    val width: Int, val height: Int, val fps: Double, val tracks: List<String>?, val preview: ByteArray?,
    val mime: String, val recordedAt: Long?, val modifiedAt: Long?, val relativePath: String?,
    val videoBps: Long, val audioHz: Int,val videoMime:String?=null,
    val audioInfo:List<CutAudioInfo>?=null,
    val colorStandard:String?=null,val colorTransfer:String?=null,val colorRange:String?=null,
    val bitDepth:Int?=null,val encoderName:String?=null,val extraTracks:List<String> = emptyList(),
    val totalBps:Long?=null,val location:String?=null,val importIdentity:String?=null
)

internal data class CutPreviewTouchBridge(
    val at:(Float,Float)->CutScreen?,
    val start:()->Boolean,
    val move:(Float)->Unit,
    val end:(Float,Boolean)->Unit
)

@OptIn(UnstableApi::class)
class CutActivity : ComponentActivity() {
    internal var previewTouchBridge:CutPreviewTouchBridge?=null
    private var nativePreviewPull:CutNativePreviewPull?=null
    internal val touchDiagnostics by lazy {
        if (packageName.endsWith(".touchdiag")) CutTouchDiagnostics() else null
    }

    internal val playbackDiagnostics by lazy {
        if(packageName.endsWith(".playdiag"))CutPlaybackDiagnostics() else null
    }

    override fun dispatchTouchEvent(event:MotionEvent):Boolean{
        val bridge=previewTouchBridge
        if(event.actionMasked==MotionEvent.ACTION_DOWN){
            val hit=bridge?.at?.invoke(event.x,event.y)
            nativePreviewPull=hit?.let{CutNativePreviewPull(it,event.x,event.y)}
            if (::model.isInitialized)touchDiagnostics?.down(model.now.screen,hit)
            return super.dispatchTouchEvent(event)
        }
        if(event.actionMasked==MotionEvent.ACTION_MOVE)touchDiagnostics?.windowMove()
        if(event.actionMasked==MotionEvent.ACTION_UP)touchDiagnostics?.end("UP")
        if(event.actionMasked==MotionEvent.ACTION_CANCEL)touchDiagnostics?.end("CANCEL")
        val pull=nativePreviewPull?:return super.dispatchTouchEvent(event)
        when(event.actionMasked){
            MotionEvent.ACTION_MOVE->{
                if(pull.owned){
                    if(!pull.rejected)bridge?.move?.invoke(pull.distance(event.y))
                    return true
                }
                if(!pull.rejected){
                    val accepted=pull.accepts(event.x,event.y,ViewConfiguration.get(this).scaledTouchSlop.toFloat())
                    if(accepted!=null){
                        touchDiagnostics?.axis(if(accepted)"纵向" else "轴向未通过")
                        if(accepted&&bridge?.start?.invoke()==true){
                            pull.owned=true
                            val cancel=MotionEvent.obtain(event)
                            try{cancel.action=MotionEvent.ACTION_CANCEL;super.dispatchTouchEvent(cancel)}finally{cancel.recycle()}
                            bridge.move(pull.distance(event.y))
                            return true
                        }
                        pull.rejected=true
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN->{
                if(pull.owned&&!pull.rejected)bridge?.end?.invoke(pull.distance(event.y),false)
                pull.rejected=true
                if(pull.owned)return true
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{
                nativePreviewPull=null
                if(pull.owned){
                    if(!pull.rejected)bridge?.end?.invoke(pull.distance(event.y),event.actionMasked==MotionEvent.ACTION_UP)
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    internal var fullscreen by mutableStateOf(false)
        private set

    private var originalBrightness:Float?=null
    private var originalCutoutMode:Int?=null
    private val mediaAudio by lazy{getSystemService(AudioManager::class.java)}

    internal fun setFullscreen(active:Boolean){
        val state=model.now
        val clip=state.current ?: return
        if(active==fullscreen||active&&(!cutAllowsFullscreen(state.screen)||state.editTool!=null))return
        fullscreen=active
        val attributes=window.attributes
        if(active){
            originalBrightness=attributes.screenBrightness
            if(android.os.Build.VERSION.SDK_INT>=28){
                originalCutoutMode=attributes.layoutInDisplayCutoutMode
                attributes.layoutInDisplayCutoutMode=if(android.os.Build.VERSION.SDK_INT>=30)
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }else{
            originalBrightness?.let{attributes.screenBrightness=it}
            if(android.os.Build.VERSION.SDK_INT>=28)
                originalCutoutMode?.let{attributes.layoutInDisplayCutoutMode=it}
            originalBrightness=null
            originalCutoutMode=null
        }
        window.attributes=attributes
        WindowCompat.setDecorFitsSystemWindows(window,!active)
        syncFullscreenOrientation(clip)
        updateFullscreenBars()
    }

    internal fun syncFullscreenOrientation(clip:CutInput){
        val orientation=if(fullscreen&&cutFullscreenLandscape(clip.width,clip.height))
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        if(requestedOrientation!=orientation)requestedOrientation=orientation
    }

    private fun updateFullscreenBars(){
        WindowCompat.getInsetsController(window,window.decorView).apply{
            systemBarsBehavior=if(fullscreen)WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                else WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            if(fullscreen)hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
    }

    internal fun fullscreenBrightness():Float{
        val local=window.attributes.screenBrightness
        if(local>=0f)return local
        return runCatching{Settings.System.getInt(contentResolver,Settings.System.SCREEN_BRIGHTNESS,128)/255f}
            .getOrDefault(.5f).coerceIn(.035f,1f)
    }

    internal fun updateFullscreenBrightness(value:Float):Float{
        val adjusted=value.coerceIn(.035f,1f)
        if(fullscreen){window.attributes=window.attributes.apply{screenBrightness=adjusted}}
        return adjusted
    }

    internal fun fullscreenVolume():Float{
        val audio=mediaAudio?:return 0f
        val stream=AudioManager.STREAM_MUSIC
        return audio.getStreamVolume(stream).toFloat()/audio.getStreamMaxVolume(stream).coerceAtLeast(1)
    }

    internal fun updateFullscreenVolume(value:Float):Float{
        val audio=mediaAudio?:return 0f
        val stream=AudioManager.STREAM_MUSIC
        if(fullscreen&&!audio.isVolumeFixed){
            val level=(audio.getStreamMaxVolume(stream)*value.coerceIn(0f,1f)).roundToInt()
            if(level!=audio.getStreamVolume(stream))runCatching{audio.setStreamVolume(stream,level,0)}
        }
        return fullscreenVolume()
    }

    internal fun finishFullscreenScrub(clipId:String,position:Long,resume:Boolean){
        val clip=model.now.current?.takeIf{it.id==clipId}?:return
        if(!scrubbing)return
        val atEnd=position>=clip.durationMs
        finishScrub(clipId,position,if(atEnd)cutLastTimelineDecodeMs(clip.durationMs,clip.fps) else null)
        if(resume&&!atEnd)preview.control(generation,"play",0.0,0)
    }

    override fun onWindowFocusChanged(hasFocus:Boolean){
        super.onWindowFocusChanged(hasFocus)
        if(hasFocus&&fullscreen)updateFullscreenBars()
    }

    private fun readInput(uri: Uri): CutInput {
        var name="视频.mp4";var size=0L
        runCatching {
            contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use {
                if(it.moveToFirst()){
                    if(!it.isNull(0))name=it.getString(0)
                    if(!it.isNull(1))size=it.getLong(1)
                }
            }
        }
        if(size<=0)size=runCatching { contentResolver.openAssetFileDescriptor(uri,"r")?.use { it.length } ?: 0 }.getOrDefault(0)
        var videoMime:String?=null
        var videoBps=0L
        val audioInfo=mutableListOf<CutAudioInfo>()
        val extraTracks=mutableListOf<String>()
        var colorStandard:Int?=null;var colorTransfer:Int?=null;var colorRange:Int?=null
        var location:String?=null;var bitDepth:Int?=null;var encoderName:String?=null;var totalBps:Long?=null
        val tracks=runCatching {
            val extractor=MediaExtractor()
            try {
                extractor.setDataSource(this,uri,null)
                val types=mutableListOf<String>()
                for(i in 0 until extractor.trackCount){
                    val fmt=extractor.getTrackFormat(i)
                    val type=fmt.getString(MediaFormat.KEY_MIME)?:continue
                    if(type.startsWith("video/")&&videoMime==null){
                        videoMime=type
                        videoBps=cutPositiveFormatInt(fmt,MediaFormat.KEY_BIT_RATE)?.toLong()?:0L
                        colorStandard=cutPositiveFormatInt(fmt,MediaFormat.KEY_COLOR_STANDARD)
                        colorTransfer=cutPositiveFormatInt(fmt,MediaFormat.KEY_COLOR_TRANSFER)
                        colorRange=cutPositiveFormatInt(fmt,MediaFormat.KEY_COLOR_RANGE)
                        bitDepth=cutVideoBitDepth(fmt,type)
                        encoderName=listOf("encoder","encoder-name").firstNotNullOfOrNull{key->
                            runCatching{fmt.getString(key)}.getOrNull()?.trim()?.takeIf{it.isNotEmpty()}
                        }
                    }
                    if(!type.startsWith("video/")&&!type.startsWith("audio/"))extraTracks.add(type)
                    if(type.startsWith("audio/")){
                        types.add(type)
                        audioInfo.add(cutReadAudioInfo(fmt,type))
                    }
                }
                types.toList()
            }finally{extractor.release()}
        }.getOrNull()
        val dates=OriginalVideo.read(this,uri)
        val r=MediaMetadataRetriever()
        var width=0;var height=0;var fps=0.0;var duration=0L;var thumb:ByteArray?=null;var recordedAt:Long?=null
        try {
            r.setDataSource(this,uri)
            fun meta(key:Int)=runCatching{r.extractMetadata(key)}.getOrNull()
            colorStandard=colorStandard?:meta(MediaMetadataRetriever.METADATA_KEY_COLOR_STANDARD)?.toIntOrNull()
            colorTransfer=colorTransfer?:meta(MediaMetadataRetriever.METADATA_KEY_COLOR_TRANSFER)?.toIntOrNull()
            colorRange=colorRange?:meta(MediaMetadataRetriever.METADATA_KEY_COLOR_RANGE)?.toIntOrNull()
            encoderName=encoderName?:meta(MediaMetadataRetriever.METADATA_KEY_WRITER)?.trim()?.takeIf{it.isNotEmpty()}
            location=meta(MediaMetadataRetriever.METADATA_KEY_LOCATION)?.takeIf(::cutHasMp4Location)
            totalBps=meta(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.takeIf{it>0}
            recordedAt=OriginalVideo.parseDate(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE))
            width=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?:0
            height=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?:0
            val orientation=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()?:0
            if(orientation==90||orientation==270){val w=width;width=height;height=w}
            fps=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toDoubleOrNull()?.takeIf{it.isFinite()}?:0.0
            duration=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0
            if(fps<=0.0&&duration>0) {
                val frames=r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toLongOrNull()?:0
                fps=(frames*1000.0/duration).takeIf{it in 1.0..300.0}?:0.0
            }
            if(width>0&&height>0){
                val scale=minOf(1.0,1080.0/maxOf(width,height))
                val tw=maxOf(2,(width*scale).toInt())
                val th=maxOf(2,(height*scale).toInt())
                val bitmap=runCatching { r.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST,tw,th) }.getOrNull()
                    ?: runCatching { r.getScaledFrameAtTime(0,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,tw,th) }.getOrNull()
                if(bitmap!=null)try{
                    val buffer=ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG,88,buffer)
                    thumb=buffer.toByteArray()
                }finally{bitmap.recycle()}
            }
        }catch (_:Exception){}finally{r.release()}
        require(width>0&&height>0&&duration>0) { "Invalid video" }
        return CutInput(uri,UUID.randomUUID().toString(),name,size.coerceAtLeast(0),duration,width,height,fps,tracks,thumb,contentResolver.getType(uri)?.takeIf { it.startsWith("video/") } ?: "video/mp4",recordedAt?:dates.takenMs,dates.modifiedMs,dates.relativePath,videoBps,audioInfo.firstOrNull()?.hz?:0,videoMime,audioInfo.toList().takeIf{tracks!=null},
            cutColorStandard(colorStandard),cutColorTransfer(colorTransfer),cutColorRange(colorRange),
            bitDepth,encoderName,extraTracks.toList(),totalBps,location)
    }

    internal lateinit var model:CutViewModel
    internal lateinit var preview:CutPreview
    private lateinit var batch:CutBatch
    private var generation=0L
    private var seek=0L
    private var requestedSeek=0L
    private var scrubbing=false
    private var reverseTargetMs:Long?=null
    private var reverseEditPlaying=false
    internal var toolOrigin=CutScreen.DECK
        private set
    private data class ReverseHold(val clipId:String,val positionMs:Long)
    private var reverseHold:ReverseHold?=null
    private var reverseResumeTicket:Long?=null
    private var reverseJob:Job?=null
    internal var reverseShown by mutableStateOf<CutReverseFrame?>(null)
        private set
    private val haptics by lazy { CutHaptics(this){foreground&&hasWindowFocus()} }
    private var run=0
    private var importRun=0
    private var pickingDir=false
    private var picking=false
    @Volatile private var foreground=false
    private val uiPrefs get()=getSharedPreferences("cut-ui",Context.MODE_PRIVATE)
    private val importGuideKey="fullscreen-import-guide-shown"
    private val outputPrefs get()=getSharedPreferences("cut-output",Context.MODE_PRIVATE)
    private val files=registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()){ picking=false;importVideos(it) }
    private val gallery=registerForActivityResult(object:ActivityResultContracts.PickMultipleVisualMedia(96){
        override fun createIntent(context:Context,input:PickVisualMediaRequest)=super.createIntent(context,input).apply{
            when(action){
                MediaStore.ACTION_PICK_IMAGES -> putExtra("android.provider.extra.REQUEST_LOCATION_METADATA_ACCESS",true)
                ActivityResultContracts.PickVisualMedia.ACTION_SYSTEM_FALLBACK_PICK_IMAGES ->
                    putExtra("androidx.activity.result.contract.extra.SYSTEM_FALLBACK_PICK_IMAGES_REQUEST_LOCATION_METADATA_ACCESS",true)
            }
        }
    }){ picking=false;importVideos(it) }
    private val folders=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){ result->
        pickingDir=false
        val data=result.data
        val uri=data?.data
        if(result.resultCode!=Activity.RESULT_OK||uri==null)return@registerForActivityResult
        val flags=data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        val ok=runCatching{
            require(uri.scheme=="content"&&DocumentsContract.isTreeUri(uri)&&flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION!=0)
            contentResolver.takePersistableUriPermission(uri,flags)
        }.isSuccess
        if(!ok){model.edit{it.copy(error="无法取得文件夹写入权限，请另选目录。")};return@registerForActivityResult}
        val id=DocumentsContract.getTreeDocumentId(uri)
        val guess=id.substringAfter(':',id).trimEnd('/').ifBlank{uri.authority.orEmpty()}
        setDir(CutDir(uri,guess))
        lifecycleScope.launch{
            val label=withContext(Dispatchers.IO){
                runCatching{
                    val doc=DocumentsContract.buildDocumentUriUsingTree(uri,id)
                    contentResolver.query(doc,arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)
                        ?.use{if(it.moveToFirst())it.getString(0) else null}
                }.getOrNull()
            }
            val current=model.now.config.dir
            if(!label.isNullOrBlank()&&current.uri==uri)setDir(CutDir(uri,label))
        }
    }
    private fun setDir(next:CutDir){
        val old=model.now.config.dir.uri
        outputPrefs.edit().putString("tree",next.uri?.toString()).putString("label",next.label).apply()
        model.edit{it.copy(config=it.config.copy(dir=next),error="")}
        if(old!=null&&old!=next.uri)runCatching{
            val g=contentResolver.persistedUriPermissions.firstOrNull{it.uri==old}?:return
            val flags=(if(g.isReadPermission)Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                (if(g.isWritePermission)Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
            if(flags!=0)contentResolver.releasePersistableUriPermission(old,flags)
        }
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        model=ViewModelProvider(this)[CutViewModel::class.java]
        preview=CutPreview(this,::previewEvent,playbackDiagnostics)
        batch=CutBatch(this,lifecycleScope,{foreground},::batchEvent)
        val dir=CutDir(outputPrefs.getString("tree",null)?.let(Uri::parse),outputPrefs.getString("label","Movies/CUT")?:"Movies/CUT")
        val tone=cutStoredTone(uiPrefs.getString("tone",null))
        model.edit{state->state.copy(config=state.config.copy(dir=dir),tone=tone,playing=false,reversePlaying=false,mounted=false,
            importing=false,importSummary=null,queue=null,stopping=false,screen=if(state.screen==CutScreen.QUEUE)CutScreen.SETUP else state.screen)}
        setContent{CutApp(this)}
        if(savedInstanceState==null)importVideos(shared(intent))
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);importVideos(shared(intent))}
    @Suppress("DEPRECATION")
    private fun shared(intent:Intent)=when(intent.action){
        Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        else -> emptyList()
    }
    private fun importIdentity(uri:Uri):String{
        val primaryUser=android.os.Process.myUserHandle()==android.os.UserHandle.getUserHandleForUid(0)
        cutLocalMediaKey(uri.authority,uri.pathSegments,matchPrimaryPicker=primaryUser)?.let{return it}
        if(android.os.Build.VERSION.SDK_INT>=31){
            val media=runCatching{MediaStore.getMediaUri(this,uri)}.getOrNull()
            if(media!=null){
                cutLocalMediaKey(media.authority,media.pathSegments)?.let{return it}
                return media.normalizeScheme().toString()
            }
        }
        val document=runCatching{
            if(DocumentsContract.isDocumentUri(this,uri))
                DocumentsContract.buildDocumentUri(checkNotNull(uri.authority),DocumentsContract.getDocumentId(uri))
            else null
        }.getOrNull()
        return (document?:uri).normalizeScheme().toString()
    }
    private fun importVideos(uris:List<Uri>){
        val state=model.now
        if(state.screen in setOf(CutScreen.QUEUE,CutScreen.REVIEW)||batch.running||state.importing||pickingDir||uris.isEmpty())return
        val raw=uris.filter{it.scheme=="content"}
        val slots=(96-state.clips.size).coerceAtLeast(0)
        val initialImport=state.clips.isEmpty()
        if(initialImport&&raw.isEmpty())return
        val batch=++importRun
        val importStart=SystemClock.elapsedRealtime()
        model.edit{it.copy(importing=true,imported=0,toImport=0,importSummary=null)}
        lifecycleScope.launch{
            try{
                val plan=withContext(Dispatchers.IO){
                    val previous=state.clips.mapTo(mutableSetOf()){it.importIdentity?:importIdentity(it.uri)}
                    val identities=mutableMapOf<Uri,String>()
                    cutPlanImports(previous,raw.map{uri->identities.getOrPut(uri){importIdentity(uri)} to uri},slots)
                }
                model.edit{it.copy(toImport=plan.attempts.size)}
                val result=mutableListOf<CutInput>()
                for((index,entry) in plan.attempts.withIndex()){
                    val (identity,uri)=entry
                    withContext(Dispatchers.IO){
                        runCatching{contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
                        runCatching{readInput(uri).copy(importIdentity=identity)}.getOrNull()
                    }?.let(result::add)
                    model.edit{it.copy(imported=index+1)}
                }
                if(initialImport&&result.isNotEmpty())
                    delay((300L-(SystemClock.elapsedRealtime()-importStart)).coerceAtLeast(0L))
                val summary=if(initialImport)null else plan.summary(batch,result.size,uris.size-raw.size)
                val guideSeen=uiPrefs.getBoolean(importGuideKey,false)
                model.edit{
                    it.withImportedClips(result,guideSeen).copy(importing=false,importSummary=summary)
                }
                if(result.isNotEmpty())warm()
                if(summary!=null)lifecycleScope.launch{
                    delay(3400L)
                    model.edit{if(it.importSummary?.batch==batch)it.copy(importSummary=null) else it}
                }
            }finally{if(batch==importRun)model.edit{it.copy(importing=false)}}
        }
    }
    internal fun markImportGuideShown(){
        if(!uiPrefs.getBoolean(importGuideKey,false))uiPrefs.edit().putBoolean(importGuideKey,true).apply()
    }
    internal fun dismissImportGuide(){
        markImportGuideShown()
        model.edit{it.copy(importGuide=false)}
    }
    internal fun updateSystemBarTone(light:Boolean){
        androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply{
            isAppearanceLightStatusBars=light
            isAppearanceLightNavigationBars=light
        }
    }
    internal fun setTone(tone:CutTone){
        if(model.now.tone==tone)return
        uiPrefs.edit().putString("tone",tone.name).apply()
        model.edit{it.copy(tone=tone)}
    }
    internal fun import(gallerySource:Boolean){
        if(model.now.screen==CutScreen.QUEUE||batch.running||model.now.importing||picking||pickingDir)return
        picking=true
        try{if(gallerySource)gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
            else files.launch(arrayOf("video/*"))}
        catch(_:ActivityNotFoundException){picking=false;model.edit{it.copy(error="无法打开系统视频选择器。")}}
    }
    internal fun chooseDir(){
        if(pickingDir||batch.running)return
        pickingDir=true
        try{folders.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION))}
        catch(_:ActivityNotFoundException){pickingDir=false;model.edit{it.copy(error="无法打开文件夹选择器。")}}
    }
    internal fun resetDir()=setDir(CutDir())
    internal fun buttonDown()=haptics.buttonDown()
    internal fun tick(segment:Boolean=false){if(segment)haptics.adjustTick() else haptics.click()}
    internal fun exportTicks(count:Int){if(count>0)haptics.exportHaptic(count)}
    internal fun timelinePosition(clipId:String):Long? =
        model.now.current?.takeIf{it.id==clipId&&model.now.mounted}?.let{
            reverseHold?.takeIf{hold->hold.clipId==it.id}?.positionMs
                ?:reverseTargetMs?:if(preview.isEnded(generation))it.durationMs else preview.position(generation)
        }
    internal fun timelineSpeed():Double=preview.playbackSpeed(generation)
    internal fun timelineAdvancing():Boolean = !reverseEditPlaying&&preview.isAdvancing(generation)
    private fun stopReverse(precise:Boolean=true):Long?{
        val s=model.now
        val target=reverseTargetMs?:reverseHold?.positionMs
        reverseTargetMs=null
        reverseEditPlaying=false
        reverseJob?.cancel()
        reverseJob=null
        reverseHold=null
        reverseResumeTicket=null
        reverseShown=null
        val c=s.current
        if(target==null||c==null)return null
        model.edit{it.copy(reversePlaying=false,playing=false,position=it.position+(c.id to target))}
        if(precise)seekTo(target,false)
        return target
    }
    /** Freeze the actual displayed frame; the regular player still holds its old texture. */
    private fun freezeReverse(c:CutInput,atStart:Boolean=false,terminalMs:Long=0L):Boolean{
        val frame=reverseShown?:return false
        val position=if(atStart)terminalMs else (frame.ptsUs/1_000L).coerceIn(0L,c.durationMs)
        reverseTargetMs=null
        reverseEditPlaying=false
        if(!atStart)reverseJob?.cancel()
        reverseJob=null
        reverseResumeTicket=null
        reverseHold=ReverseHold(c.id,position)
        model.edit{it.copy(reversePlaying=false,playing=false,position=it.position+(c.id to position))}
        return true
    }
    private fun resumeFromReverse(c:CutInput,targetMs:Long?=null,onReady:()->Unit={preview.control(generation,"play",0.0,0)}):Boolean{
        if(model.now.reversePlaying||reverseEditPlaying)freezeReverse(c)
        val hold=reverseHold?.takeIf{it.clipId==c.id}?:return false
        if(reverseResumeTicket!=null)return true
        val token=generation
        val ticket=++seek
        requestedSeek=ticket
        reverseResumeTicket=ticket
        preview.control(token,"seek",(targetMs?:hold.positionMs)/1000.0,ticket,afterSeekFrame={
            // Only the current transition can expose the regular player's texture.
            if(generation==token&&requestedSeek==ticket&&reverseResumeTicket==ticket&&reverseHold===hold){
                reverseResumeTicket=null
                reverseHold=null
                reverseShown=null
                onReady()
            }
        })
        return true
    }
    private fun finishReverseAtStart(c:CutInput){
        if(!freezeReverse(c,atStart=true)){
            stopReverse(precise=false)
            seekTo(0L,false)
        }
    }
    private fun transportAvailable(s:CutUiState):Boolean =
        s.current!=null&&s.screen !in setOf(CutScreen.QUEUE,CutScreen.REVIEW)&&!s.stopping&&!batch.running
    internal fun startReverse(){
        val s=model.now
        val c=s.current?:return
        if(!transportAvailable(s)||s.reversePlaying||s.editTool==CutTool.TRIM)return
        if(reverseEditPlaying){pauseTransport(false);return}
        val edit=s.edits[c.id]?.normalized(c.durationMs*1000L)?:CutClipEdit()
        val start=edit.startUs/1000
        val limitUs=(edit.endUs?:c.durationMs*1000L)-1L
        val from=(timelinePosition(c.id)?:s.position[c.id]?:0L).coerceIn(start,maxOf(start,limitUs/1000))
        mount()
        preview.control(generation,"pause",0.0,0)
        if(from<=start){seekTo(start,false);return}
        scrubbing=false
        reverseResumeTicket=null
        reverseHold=null
        reverseTargetMs=from
        val token=generation
        model.edit{it.copy(playing=false,reversePlaying=true,position=it.position+(c.id to from),error="")}
        reverseJob=lifecycleScope.launch{
            try{
                val refreshHz=window.decorView.display?.refreshRate?.toDouble()?:60.0
                cutPlayReverse(this@CutActivity,c.uri,from,c.fps,refreshHz,minimumUs=edit.startUs,
                    startUs=(from*1_000L+999L).coerceAtMost(limitUs)){frame->
                    if(token==generation&&model.now.reversePlaying&&model.now.current?.id==c.id){
                        reverseTargetMs=(frame.ptsUs/1_000L).coerceIn(0L,c.durationMs)
                        reverseShown=frame
                    }
                }
                if(token==generation&&model.now.reversePlaying){
                    if(start==0L)finishReverseAtStart(c) else if(!freezeReverse(c,atStart=true,terminalMs=start)){
                        stopReverse(precise=false)
                        seekTo(start,false)
                    }
                }
            }catch(cancelled:CancellationException){throw cancelled}
            catch(_:Exception){
                if(token==generation&&model.now.reversePlaying){
                    stopReverse()
                    model.edit{it.copy(error="此视频无法逐帧倒放，仍可正常播放或导出。")}
                }
            }
        }
    }
    internal fun pauseTransport(gesture:Boolean=true){
        if(!transportAvailable(model.now))return
        if(gesture)tick()
        preview.clearTrimStop()
        reverseResumeTicket=null
        val c=model.now.current?:return
        if(reverseHold!=null||freezeReverse(c)||stopReverse()==null)preview.control(generation,"pause",0.0,0)
    }
    internal fun forward(gesture:Boolean=true){
        val s=model.now
        val c=s.current?:return
        if(!transportAvailable(s))return
        if(gesture)tick()
        if(s.editTool==CutTool.TRIM||s.edits[c.id]?.needsVideoEdit==true){trimPlayback(c.id);return}
        if(resumeFromReverse(c))return
        val position=reverseTargetMs?:timelinePosition(c.id)?:s.position[c.id]?:0L
        val atEnd=cutTransportAtEnd(preview.isEnded(generation),position,c.durationMs)
        if(atEnd){
            stopReverse(precise=false)
            playNextFromStart()
        }else{
            stopReverse()
            mount()
            preview.control(generation,"play",0.0,0)
        }
    }
    internal fun beginScrub(clipId:String,frameAccurate:Boolean=false){
        val s=model.now
        if(s.current?.id!=clipId||s.screen==CutScreen.QUEUE||s.stopping||batch.running)return
        stopReverse()
        mount()
        preview.control(generation,"pause",0.0,0)
        scrubbing=true
        preview.startScrub(generation)
    }
    internal fun previewScrub(clipId:String,position:Long,fast:Boolean=false){
        if(scrubbing&&model.now.current?.id==clipId)seekTo(position,true,fast=fast)
    }
    internal fun finishScrub(clipId:String,position:Long,endFrameMs:Long?=null){
        if(!scrubbing||model.now.current?.id!=clipId)return
        seekTo(position,false,endFrameMs)
    }
    internal fun seekPreviewFrame(clipId:String,positionMs:Long,endFrameMs:Long?=null){
        val s=model.now
        if(s.current?.id!=clipId||s.screen==CutScreen.QUEUE||s.stopping||batch.running)return
        mount()
        preview.control(generation,"pause",0.0,0)
        seekTo(positionMs,false,endFrameMs)
    }
    internal fun go(screen:CutScreen,settled:Boolean=false){
        if(model.now.screen==screen)return
        if(settled)tick()
        if(screen==CutScreen.SETUP){model.edit{
            val from=if(it.editTool!=null)toolOrigin else it.screen
            it.copy(returnScreen=from.takeIf{route->route in setOf(CutScreen.FILM,CutScreen.DETAILS)}?:CutScreen.DECK,
                screen=screen,editTool=null,error="")
        };applyToolSpeed()}
        else model.edit{it.copy(screen=screen)}
    }
    internal fun back():Boolean{
        if(fullscreen){setFullscreen(false);return true}
        val s=model.now
        if(s.editTool!=null){closeTool();return true}
        when(s.screen){
            CutScreen.REVIEW->reopenQueueSettings()
            CutScreen.QUEUE->if(s.queue?.phase==CutQueuePhase.RUNNING)cancel()
            CutScreen.SETUP->go(s.returnScreen)
            CutScreen.DETAILS,CutScreen.FILM->go(CutScreen.DECK)
            CutScreen.DECK->if(s.mounted)closePlayer() else return false
            CutScreen.EMPTY->return false
        }
        return true
    }
    private fun closePlayer(){
        stopReverse(precise=false)
        if(model.now.mounted)preview.close(generation)
        generation++;requestedSeek=0;scrubbing=false;trimStopPositionMs=null
        model.edit{it.copy(playing=false,reversePlaying=false,mounted=false)}
    }
    private fun warm(){
        val s=model.now;val c=s.current?:return
        if(s.clips.size<2||!foreground)return
        val n=s.clips.size
        preview.warm(c,listOf(s.clips[(s.focus+n-1)%n],s.clips[(s.focus+1)%n]))
    }
    internal fun removePoolClips(ids:Set<String>){
        val s=model.now
        if(s.screen!=CutScreen.FILM||s.editTool!=null||s.stopping||batch.running||s.importing)return
        if(ids.none{id->s.clips.any{it.id==id}})return
        val currentRemoved=s.current?.id in ids
        if(currentRemoved)closePlayer()
        model.edit{it.withRemovedPoolClips(ids)}
        if(currentRemoved&&s.mounted&&model.now.current!=null)mount()
        warm()
    }
    internal fun selectClip(id:String){
        val s=model.now
        if(s.screen!=CutScreen.FILM||s.editTool!=null)return
        select(s.clips.indexOfFirst{it.id==id},play=true)
    }
    internal fun select(index:Int,play:Boolean=false){
        val s=model.now
        if(index !in s.clips.indices)return
        val changed=index!=s.focus
        if(changed){
            closePlayer();model.edit{it.copy(focus=index)};warm()
            if(s.mounted||model.now.position[s.clips[index].id]?.let{it>0}==true)mount()
        }
        if(play&&!model.now.playing&&transportAvailable(model.now)){
            val current=model.now.current?:return
            if(model.now.edits[current.id]?.needsVideoEdit==true){trimPlayback(current.id);return}
            if(resumeFromReverse(current))return
            val position=reverseTargetMs?:timelinePosition(current.id)?:model.now.position[current.id]?:0L
            val restart=cutTransportAtEnd(preview.isEnded(generation),position,current.durationMs)
            stopReverse(precise=!restart)
            if(restart)seekTo(0L,false) else mount()
            preview.control(generation,"play",0.0,0)
        }
    }
    internal fun shift(delta:Int,play:Boolean=false){
        val s=model.now;val n=s.clips.size
        if(n>1){tick();select((s.focus+n+delta)%n,play)}
    }
    private fun mount(){
        val s=model.now;val c=s.current?:return
        if(s.screen==CutScreen.QUEUE||s.mounted||s.stopping||batch.running)return
        model.edit{it.copy(mounted=true)}
        preview.setMuted(generation,s.previewMuted)
        preview.open(c,generation,s.position[c.id]?:0)
        applyToolSpeed()
    }
    internal fun togglePreviewMute(){
        val muted=!model.now.previewMuted
        model.edit{it.copy(previewMuted=muted)}
        preview.setMuted(generation,muted)
    }
    internal fun previewBypass(enabled:Boolean){preview.setColorBypass(enabled)}
    internal fun toggle(gesture:Boolean=true){
        if(model.now.playing||model.now.reversePlaying||reverseResumeTicket!=null)pauseTransport(gesture) else forward(gesture)
    }
    private var trimStopPositionMs:Long?=null
    internal fun seekTo(position:Long,quick:Boolean,endFrameMs:Long?=null,fast:Boolean=false){
        trimStopPositionMs=null
        preview.clearTrimStop()
        if(!quick){stopReverse(precise=false);scrubbing=false}
        val c=model.now.current?:return
        if(model.now.screen==CutScreen.QUEUE||model.now.stopping||batch.running)return
        mount()
        requestedSeek=++seek
        val ms=position.coerceIn(0,c.durationMs)
        if(!quick)model.edit{it.copy(position=it.position+(c.id to ms))}
        val atEnd=!quick&&ms==c.durationMs&&ms>0L
        val terminalFrame=if(atEnd)endFrameMs?.takeIf{it in 0 until ms}?:((ms-1).coerceAtLeast(0L)) else null
        preview.control(generation,if(quick)"seek-sync" else "seek",
            (terminalFrame?:ms)/1000.0,seek,visualEndMs=ms.takeIf{atEnd},fast=fast)
    }
    private fun playNextFromStart(){
        val s=model.now
        if(s.clips.isEmpty())return
        val index=(s.focus+1)%s.clips.size
        val next=s.clips[index]
        if(index!=s.focus){
            closePlayer()
            model.edit{it.copy(focus=index,position=it.position+(next.id to 0L))}
            warm()
            mount()
        }else{
            // The same item can restart without releasing its texture or decoder.
            mount()
            seekTo(0L,false)
        }
        preview.control(generation,"play",0.0,0)
    }
    private fun previewEvent(e:CutPreviewEvent){
        if(e.generation!=generation||!model.now.mounted)return
        val c=model.now.current?:return
        if(e.error){closePlayer();model.edit{it.copy(error="此视频无法预览，仍可尝试导出。")};return}
        if(scrubbing||model.now.reversePlaying||reverseEditPlaying||reverseHold?.clipId==c.id)return
        val ended=preview.isEnded(generation)
        val position=if(ended)c.durationMs else e.position.coerceIn(0,c.durationMs)
        model.edit{it.copy(playing=e.playing,position=if(ended||e.seek>=requestedSeek)it.position+(c.id to position) else it.position)}
    }
    internal suspend fun timeline(c:CutInput):List<ByteArray?> = withContext(Dispatchers.IO){
        val r=MediaMetadataRetriever()
        try{
            r.setDataSource(this@CutActivity,c.uri)
            val scale=minOf(1.0,256.0/maxOf(c.width,c.height));val w=(c.width*scale).toInt().coerceAtLeast(2);val h=(c.height*scale).toInt().coerceAtLeast(2)
            List(8){i->
                ensureActive()
                if(i==0)c.preview else runCatching{r.getScaledFrameAtTime(c.durationMs*1000*i/8,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,w,h)}
                    .getOrNull()?.let{ b->try{ByteArrayOutputStream().apply{b.compress(Bitmap.CompressFormat.JPEG,83,this)}.toByteArray()}finally{b.recycle()} }
            }
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){emptyList()}finally{runCatching{r.release()}}
    }
    internal fun addToQueue(){
        val s=model.now
        if(s.screen!=CutScreen.SETUP||s.stopping||s.importing||picking||pickingDir||batch.running||!s.canStageExport)return
        stopReverse()
        preview.pause()
        model.edit{it.copy(screen=CutScreen.REVIEW,staged=s.clips.map{c->ExportEstimator.effective(s,c)},error="")}
    }
    internal fun reopenQueueSettings(){
        if(model.now.screen==CutScreen.REVIEW){model.edit{it.copy(screen=CutScreen.SETUP,staged=emptyList())}}
    }
    private fun applyToolSpeed(){
        val s=model.now
        val edit=s.current?.id?.let{s.edits[it]}?:CutClipEdit()
        preview.setEditSpeed(generation,edit.effectiveSpeed,edit.keepPitch)
    }
    internal fun setClipEdit(clipId:String,edit:CutClipEdit){
        val s=model.now
        val c=s.clips.firstOrNull{it.id==clipId}?:return
        val next=edit.normalized(c.durationMs*1000L)
        val old=s.edits[clipId]?:CutClipEdit()
        if(old==next)return
        if(s.current?.id==clipId&&(old.effectiveReverse!=next.effectiveReverse||reverseEditPlaying))pauseTransport(false)
        model.edit{it.copy(edits=if(next==CutClipEdit())it.edits-clipId else it.edits+(clipId to next))}
        if(s.current?.id==clipId)applyToolSpeed()
    }
    internal fun commitTrimEdit(clipId:String,edit:CutClipEdit,targetUs:Long){
        val s=model.now
        val c=s.current?.takeIf{it.id==clipId}?:return
        if(s.editTool!=CutTool.TRIM||!transportAvailable(s))return
        pauseTransport(false)
        val next=edit.normalized(c.durationMs*1000L)
        setClipEdit(clipId,next)
        trimStopPositionMs=null
        seekPreviewFrame(clipId,targetUs.coerceIn(next.startUs,(next.endUs?:c.durationMs*1000L)-1L)/1000L)
        val targetMs=targetUs/1000
        if(targetUs>next.startUs)trimStopPositionMs=targetMs
    }
    internal fun trimBrowse(clipId:String,positionUs:Long,settled:Boolean){
        val s=model.now
        if(s.editTool!=CutTool.TRIM||s.current?.id!=clipId)return
        if(!scrubbing)beginScrub(clipId,true)
        val target=positionUs.coerceAtLeast(0L)/1000
        if(settled)finishScrub(clipId,target) else previewScrub(clipId,target)
    }
    internal fun trimPlayback(clipId:String,lastFrameUs:Long?=null){
        val s=model.now
        val c=s.current?.takeIf{it.id==clipId}?:return
        if(!transportAvailable(s))return
        if(s.playing||s.reversePlaying||reverseEditPlaying){pauseTransport(false);return}
        if(c.durationMs<=0L)return
        mount()
        val edit=(s.edits[clipId]?:CutClipEdit()).normalized(c.durationMs*1000L)
        val start=edit.startUs/1000
        val endUs=edit.endUs?:c.durationMs*1000L
        val end=((endUs+999)/1000).coerceAtLeast(start+1)
        val position=timelinePosition(clipId)?:s.position[clipId]?:0L
        val last=(lastFrameUs?.div(1000)?:(endUs-1)/1000).coerceIn(start,end-1)
        if(edit.effectiveReverse){
            val exactPosition=reverseShown?.ptsUs?.takeIf{it/1_000L==position}?:position*1_000L+999L
            val targetUs=if(position !in start until end||position<=start)
                lastFrameUs?.takeIf{it in edit.startUs until endUs}?:endUs-1L else exactPosition.coerceAtMost(endUs-1L)
            playReversedEdit(c,edit,targetUs)
            return
        }
        val restart=position !in start until end||position>=last||trimStopPositionMs==position||
            (reverseHold==null&&preview.isEnded(generation))
        trimStopPositionMs=null
        val token=generation
        fun playSelection(){
            if(generation!=token||model.now.current?.id!=clipId)return
            applyToolSpeed()
            if(edit.endUs!=null)preview.stopAtTrimEnd(token,end-1){
                if(generation==token&&model.now.current?.id==clipId){
                    seekTo(last,false)
                    trimStopPositionMs=last
                }
            }
            preview.control(token,"play",0.0,0)
        }
        if(resumeFromReverse(c,start.takeIf{restart},::playSelection))return
        if(restart)seekTo(start,false)
        playSelection()
    }
    private fun playReversedEdit(c:CutInput,edit:CutClipEdit,fromUs:Long){
        preview.control(generation,"pause",0.0,0)
        preview.clearTrimStop()
        reverseJob?.cancel()
        reverseResumeTicket=null
        reverseHold=null
        reverseTargetMs=fromUs/1000
        reverseEditPlaying=true
        val token=generation
        model.edit{it.copy(playing=true,reversePlaying=false,position=it.position+(c.id to fromUs/1000),error="")}
        reverseJob=lifecycleScope.launch{
            try{
                val hz=window.decorView.display?.refreshRate?.toDouble()?:60.0
                cutPlayReverse(this@CutActivity,c.uri,fromUs/1_000L,c.fps,hz,
                    minimumUs=edit.startUs,speed=edit.effectiveSpeed.toDouble(),startUs=fromUs){ frame->
                    if(token==generation&&reverseEditPlaying&&model.now.current?.id==c.id){
                        reverseTargetMs=frame.ptsUs/1_000L
                        reverseShown=frame
                    }
                }
                if(token==generation&&reverseEditPlaying){
                    if(!freezeReverse(c,atStart=true,terminalMs=edit.startUs/1000)){
                        stopReverse(precise=false)
                        seekTo(edit.startUs/1000,false)
                    }
                }
            }catch(e:CancellationException){throw e}
            catch(_:Exception){
                if(token==generation&&reverseEditPlaying){
                    if(!freezeReverse(c))stopReverse()
                    model.edit{it.copy(error="此视频暂不能实时倒序预览，可继续调整选区或尝试导出。")}
                }
            }
        }
    }
    internal fun openTool(tool:CutTool){
        val s=model.now
        if(s.screen !in setOf(CutScreen.DECK,CutScreen.FILM,CutScreen.DETAILS))return
        if(s.editTool==null)toolOrigin=s.screen
        model.edit{it.copy(screen=CutScreen.FILM,editTool=tool)}
        applyToolSpeed()
    }
    internal fun closeTool(){
        if(model.now.editTool!=null){
            model.edit{it.copy(screen=toolOrigin,editTool=null)}
            applyToolSpeed()
        }
    }
    internal fun start(){
        val s=model.now
        if(s.screen!=CutScreen.REVIEW||s.stopping||s.importing||picking||pickingDir||batch.running||s.clips.isEmpty())return
        closePlayer();preview.clearWarm()
        val tasks=s.staged.ifEmpty{return}
        val id=++run
        model.edit{it.copy(screen=CutScreen.QUEUE,queue=CutQueue(id,tasks),staged=emptyList(),error="")}
        batch.start(tasks,id)
    }
    internal fun decide(choice:String){model.now.queue?.let{batch.decide(choice,it.id)}}
    internal fun finishQueue(){
        if(model.now.queue?.phase!=CutQueuePhase.RESULT)return
        closePlayer()
        preview.clearWarm()
        model.edit(CutUiState::finishExportSession)
    }
    internal fun cancel(){model.now.queue?.takeIf{it.phase==CutQueuePhase.RUNNING}?.let{
        model.edit{it.copy(screen=CutScreen.SETUP,stopping=true)};batch.cancel(it.id)
    }}
    private fun batchEvent(e:CutBatchEvent){if(!isDestroyed)runOnUiThread{
        if(isDestroyed)return@runOnUiThread
        val before=model.now
        if(before.queue?.id!=e.run||before.queue.phase==CutQueuePhase.RESULT||
            (before.stopping&&e !is CutBatchEvent.Finished))return@runOnUiThread
        model.edit{cutApplyBatchEvent(it,e)}
        when(e){
            is CutBatchEvent.Failed,is CutBatchEvent.Notice->haptics.result(false)
            is CutBatchEvent.Finished->if(!e.cancelled&&!before.stopping){
                if(e.message.isNotBlank()||e.skipped.isNotEmpty())haptics.result(false)
                else haptics.result(true)
            }
            else->Unit
        }
        if((e is CutBatchEvent.Finished||e is CutBatchEvent.Notice)&&model.now.screen==CutScreen.SETUP){
            val c=model.now.current
            if(c!=null&&(model.now.position[c.id]?:0)>0)mount()
            warm()
        }
    }}
    override fun onStart(){super.onStart();foreground=true;warm()}
    override fun onStop(){
        nativePreviewPull?.takeIf{it.owned&&!it.rejected}?.let{previewTouchBridge?.end?.invoke(0f,false)}
        nativePreviewPull=null
        foreground=false;haptics.clear();stopReverse();scrubbing=false;preview.pause();super.onStop()}
    override fun onDestroy(){stopReverse(precise=false);preview.release();batch.cancel();super.onDestroy()}
}
