package compressedge.joshattic.us

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp

internal val CutBottomBarHeight=48.dp

internal fun cutBarFlank(width:Dp):Dp=(width*.235f).coerceAtMost(120.dp)

internal fun cutToolAt(x:Float,width:Float,upDistance:Float,threshold:Float):CutTool?{
    if(!x.isFinite()||width<=0f||x<0f||x>width||upDistance<threshold)return null
    return CutTool.entries[(x/width*CutTool.entries.size).toInt().coerceIn(0,CutTool.entries.lastIndex)]
}

@Composable
internal fun CutToolTrayTrigger(modifier:Modifier,expanded:Boolean,onToggle:()->Unit,
                                onFlick:(CutTool)->Unit,onAim:(CutTool?,Boolean)->Unit){
    val flick by rememberUpdatedState(onFlick)
    val aim by rememberUpdatedState(onAim)
    val palette=LocalCutPalette.current
    Box(modifier.fillMaxHeight().pointerInput(Unit){
        var downAt=Offset.Zero
        var tool:CutTool?=null
        val threshold=32.dp.toPx()
        detectDragGestures(orientationLock=null,
            onDragStart={down,_,_->downAt=down.position;tool=null;aim(null,true)},
            onDragCancel={aim(null,false)},onDragEnd={aim(null,false);tool?.let(flick)}){change,_->
            change.consume()
            val point=change.position
            tool=cutToolAt(point.x,size.width.toFloat(),downAt.y-point.y,threshold)
                ?.takeIf{point.y<=0f}
            aim(tool,true)
        }
    }.semantics{contentDescription=if(expanded)"收起工具" else "编辑工具"}
        .cutButtonHaptic().clickable(interactionSource=null,indication=null,role=Role.Button,onClick=onToggle),
        contentAlignment=Alignment.Center){
        if(expanded)CutIcon(CutGlyph.Stop,Modifier.size(24.dp),palette.ink)
        else CutIcon(CutGlyph.Grid,Modifier.size(23.dp),palette.ink)
    }
}

@Composable
internal fun CutToolTray(modifier:Modifier,shown:Boolean,aimed:CutTool?,onSelect:(CutTool)->Unit){
    val progress=animateFloatAsState(if(shown)1f else 0f,tween(200,easing=FastOutSlowInEasing),label="tool tray")
    if(!shown&&progress.value<=.001f)return
    val cornerRadius=24.dp
    val palette=LocalCutPalette.current
    val shape=RoundedCornerShape(cornerRadius)
    BoxWithConstraints(modifier){
        // This is the same inset as the trigger so the four direct-flick zones align
        // with the centers of the expanded buttons at every viewport width.
        val middle=(maxWidth-cutBarFlank(maxWidth)*2).coerceAtLeast(1.dp)
        val cell=middle/CutTool.entries.size
        val glyph=minOf(18.dp,(cell-4.dp).coerceAtLeast(1.dp))
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom=CutBottomBarHeight+8.dp)
            .width(middle).graphicsLayer{
                val v=progress.value
                translationY=10.dp.toPx()*(1f-v)
                alpha=v
            }.shadow(elevation=16.dp,shape=shape,clip=false)
            .clip(shape).background((if(palette.accent==CutSelectionOrange)palette.popover else Color(0xFF22252D)).copy(alpha=.92f)).cutTopRimLight(cornerRadius),
            verticalAlignment=Alignment.CenterVertically){
            CutTool.entries.forEach{tool->
                val ink=if(aimed==tool)palette.accentInk else palette.ink
                Box(Modifier.weight(1f).height(48.dp)
                    .semantics(mergeDescendants=true){contentDescription=tool.label}
                    .cutButtonHaptic(shown)
                    .clickable(interactionSource=null,indication=null,enabled=shown,role=Role.Button){onSelect(tool)},
                    contentAlignment=Alignment.Center){
                    Column(Modifier.fillMaxWidth().padding(horizontal=2.dp)
                        .background(if(aimed==tool)palette.accent else Color.Transparent,RoundedCornerShape(17.dp))
                        .padding(vertical=5.dp),horizontalAlignment=Alignment.CenterHorizontally,
                        verticalArrangement=Arrangement.spacedBy(2.dp)){
                        CutToolIcon(tool,Modifier.size(glyph),ink)
                        if(cell>=22.dp)Text(tool.label,color=ink,fontSize=10.sp,lineHeight=12.sp,
                            maxLines=1,softWrap=false)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CutToolIcon(tool:CutTool,modifier:Modifier=Modifier,color:Color=CutInk){
    Canvas(modifier){
        val u=size.width/24
        val v=size.height/24
        fun pt(x:Float,y:Float)=Offset(x*u,y*v)
        val stroke=1.5.dp.toPx()
        fun line(x:Float,y:Float,ex:Float,ey:Float)=drawLine(color,pt(x,y),pt(ex,ey),stroke,StrokeCap.Round)
        fun ring(x:Float,y:Float,r:Float)=drawCircle(color,r*u,pt(x,y),style=Stroke(stroke))
        when(tool){
            CutTool.TRIM->{ring(6f,6f,2.5f);ring(6f,18f,2.5f);line(8f,8f,20f,18f);line(8f,16f,20f,6f)}
            CutTool.TRANSFORM->{
                drawRect(color,pt(3f,7f),Size(18*u,10*v),style=Stroke(stroke))
                drawRect(color,pt(8f,3f),Size(8*u,18*v),style=Stroke(stroke,
                    pathEffect=PathEffect.dashPathEffect(floatArrayOf(2.5f*u,2f*u))))
            }
            CutTool.COLOR->{
                ring(12f,12f,9f)
                listOf(pt(8f,10f),pt(12f,7f),pt(16f,9f),pt(17f,13f)).forEach{drawCircle(color,1.25f*u,it)}
                drawCircle(color,1.7f*u,pt(10f,16f))
            }
            CutTool.AUDIO->{
                line(10f,17f,10f,5f);line(10f,5f,18f,3.5f);line(18f,3.5f,18f,14.5f)
                drawOval(color,pt(4f,15f),Size(6*u,4*v));drawOval(color,pt(12f,13f),Size(6*u,4*v))
            }
        }
    }
}
