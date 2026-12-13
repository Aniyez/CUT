package compressedge.joshattic.us

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class DataBubble { CAPTURE, GPS }

@Composable
internal fun CutDataControls(a:CutActivity,s:CutUiState) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var bubble by remember { mutableStateOf<DataBubble?>(null) }
    val config=s.config
    val foldPress=rememberCutPress()

    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(1.dp)){
        Row(Modifier.fillMaxWidth().heightIn(min=CutExportRowHeight)
            .cutTouch(foldPress){expanded=!expanded;bubble=null},
            verticalAlignment=Alignment.CenterVertically){
            Text("数据",Modifier.cutTextMotion(foldPress),color=cutTextInk(CutInk,foldPress),fontSize=13.sp)
            Spacer(Modifier.weight(1f))
            Box(Modifier.width(CutExportAccessoryWidth),contentAlignment=Alignment.Center){
                CutIcon(if(expanded)CutGlyph.Up else CutGlyph.Chevron,Modifier.size(16.dp),CutSecondary)
            }
        }
        if(expanded){
            val hasGps=remember(s.clips){s.clips.any{!it.location.isNullOrBlank()}}
            val tracks=remember(s.clips){cutExplicitDataTracks(s.clips.flatMap{it.extraTracks})}
            Column(Modifier.fillMaxWidth().padding(bottom=2.dp),
                verticalArrangement=Arrangement.spacedBy(1.dp)){
                CutMetaToggle(config.keepCaptureTime,label="拍摄时间"){value->
                    a.model.edit{it.copy(config=it.config.copy(keepCaptureTime=value))}
                    bubble=DataBubble.CAPTURE
                }
                if(bubble==DataBubble.CAPTURE) CutDataHint(
                    if(config.keepCaptureTime) (if(config.container==CutContainer.MP4)"导出文件将保留原拍摄时间。" else "保存到系统相册时，保留相册中的拍摄时间。") else "导出文件的拍摄时间将改为导出时间。"
                )
                if(hasGps&&config.container==CutContainer.MP4){
                    CutMetaToggle(config.keepGps,label="拍摄位置（GPS）"){value->
                            a.model.edit{it.copy(config=it.config.copy(keepGps=value))}
                        bubble=DataBubble.GPS
                    }
                    if(bubble==DataBubble.GPS) CutDataHint(
                        if(config.keepGps) "导出文件将包含原拍摄位置。" else "导出文件不保留拍摄位置。"
                    )
                }
                tracks.forEach { track ->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                        CutMetaToggle(false,label=track.label,enabled=false){}
                        Text("暂不支持保留",color=CutSecondary,fontSize=11.sp)
                    }
                }
            }
        }
    }
}
@Composable
private fun CutDataHint(message:String){
    Text(message,Modifier.background(LocalCutPalette.current.raised,RoundedCornerShape(7.dp))
        .padding(horizontal=8.dp,vertical=5.dp),color=CutInk,fontSize=11.sp)
}
