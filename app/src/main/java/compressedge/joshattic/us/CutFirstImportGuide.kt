package compressedge.joshattic.us

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
internal fun CutFirstImportGuide(
    modifier:Modifier,hasMultipleClips:Boolean,onShown:()->Unit,onDismiss:()->Unit
){
    var ready by remember{mutableStateOf(false)}
    val markShown by rememberUpdatedState(onShown)
    LaunchedEffect(Unit){
        delay(340) // Show the guide once the first batch of cards has landed.
        ready=true
        markShown()
    }
    AnimatedVisibility(ready,modifier,enter=fadeIn()){
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.70f))
            .cutButtonHaptic().clickable(interactionSource=null,indication=null,onClickLabel="关闭操作指引",
                role=Role.Button,onClick=onDismiss)){
            BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()){
                val wide=maxWidth>maxHeight
                val textWidth=minOf(194.dp,maxWidth*.43f)
                val labelSize=if(wide)19.sp else 23.sp
                val orange=Color(0xffff9572)
                val footerHintWidth=minOf(maxWidth*.46f,208.dp)
                val exportTipY=(maxHeight-26.dp).coerceAtLeast(0.dp)
                val exportStartY=maxHeight*.83f
                val exportFlank=cutBarFlank(maxWidth)
                Canvas(Modifier.matchParentSize()){
                    fun at(x:Float,y:Float)=Offset(x*size.width,y*size.height)
                    val exportStart=Offset(size.width*.92f,exportStartY.toPx())
                    val exportTip=Offset(size.width-exportFlank.toPx()/2f,exportTipY.toPx())
                    drawGuideArrow(at(.50f,.055f),at(.50f,.208f),Color.White)
                    drawGuideArrow(at(.42f,.420f),at(.145f,.420f),Color.White)
                    drawGuideArrow(at(.58f,.420f),at(.855f,.420f),Color.White)
                    drawGuideArrow(at(.50f,.767f),at(.50f,.611f),Color.White)
                    drawGuideArrow(exportStart,exportTip,orange)
                }
                fun labelAt(center:Float,y:Dp,width:Dp=textWidth)=Modifier
                    .offset(x=(maxWidth*center-width/2).coerceIn(0.dp,maxWidth-width),y=y)
                    .width(width)
                Text("下滑看详情",labelAt(.5f,maxHeight*.228f),color=Color.White,fontSize=labelSize,
                    lineHeight=labelSize*1.16f,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                Text("左滑 · 下一条",labelAt(.20f,maxHeight*.447f),color=Color.White,fontSize=labelSize,
                    lineHeight=labelSize*1.16f,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                Text("右滑 · 上一条",labelAt(.80f,maxHeight*.447f),color=Color.White,fontSize=labelSize,
                    lineHeight=labelSize*1.16f,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                if(!hasMultipleClips)Text("导入多条素材后可切换",labelAt(.5f,maxHeight*.506f,maxWidth*.60f),
                    color=Color.White.copy(alpha=.80f),fontSize=14.sp,textAlign=TextAlign.Center)
                Text("上滑打开媒体池",labelAt(.5f,maxHeight*.555f,maxWidth*.63f),color=Color.White,
                    fontSize=labelSize,lineHeight=labelSize*1.16f,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
                Text("点此导出",labelAt(.68f,maxHeight-66.dp,maxWidth*.28f),
                    color=orange,fontSize=labelSize,lineHeight=labelSize*1.16f,fontWeight=FontWeight.Bold,
                    textAlign=TextAlign.Center)
                Text("轻点任意位置关闭",labelAt(.265f,maxHeight-41.dp,footerHintWidth),
                    color=Color.White.copy(alpha=.88f),fontSize=14.sp,textAlign=TextAlign.Center)
            }
        }
    }
}

private fun DrawScope.drawGuideArrow(start:Offset,end:Offset,color:Color){
    val vector=end-start
    val length=vector.getDistance()
    if(length<=0f)return
    val unit=vector/length
    val side=Offset(-unit.y,unit.x)
    val head=minOf(22.dp.toPx(),length*.38f)
    val shoulder=end-unit*head
    val wing=side*(head*.58f)
    val stroke=minOf(5.dp.toPx(),length*.13f)
    drawLine(color,start,end,stroke,StrokeCap.Round)
    drawLine(color,shoulder+wing,end,stroke,StrokeCap.Round)
    drawLine(color,shoulder-wing,end,stroke,StrokeCap.Round)
}
