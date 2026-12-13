@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package compressedge.joshattic.us

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.rememberTextMeasurer
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max

private val commonNameTags=listOf(CutNameTag.RES,CutNameTag.FPS,CutNameTag.CODEC,CutNameTag.RATE,CutNameTag.COMPRESSED)

private val nameBubble=RoundedCornerShape(8.dp)
private val namePanelShape=RoundedCornerShape(10.dp)
private val nameChipSurface:Color @Composable @ReadOnlyComposable get()=LocalCutPalette.current.raised

private fun nameChipText(tag:CutNameTag)=if(tag==CutNameTag.RATE)"码率" else tag.label

private val chipGap=6.dp
internal data class CutWrapCell(val ordinal:Int,val x:Float,val y:Float)
internal data class CutWrapSlot(val prefix:Boolean,val index:Int)

/** Convert the nearest *visual* row into a single insertion boundary in filename order. */
internal fun cutWrapSlot(cells:List<CutWrapCell>,x:Float,y:Float,prefixCount:Int,suffixCount:Int,affixInputs:Boolean=true):CutWrapSlot{
    val sourceAt=prefixCount+if(affixInputs)1 else 0
    val rows=cells.groupBy{it.y}.values
    val row=rows.minByOrNull{abs(it.first().y-y)}?.sortedBy{it.ordinal}
    val boundary=row?.firstOrNull{x<it.x}?.ordinal?:row?.lastOrNull()?.ordinal?.plus(1)?:sourceAt+1
    return if(boundary<=sourceAt)CutWrapSlot(true,(boundary-if(affixInputs)1 else 0).coerceIn(0,prefixCount))
        else CutWrapSlot(false,(boundary-sourceAt-if(affixInputs)2 else 1).coerceIn(0,suffixCount))
}
/** Only reserve the end button when the real chip widths exceed the available row. */
internal fun cutNameFirstRowCount(width:Int,chips:List<Int>,gap:Int,moreWidth:Int):Int {
    fun occupied(count:Int)=chips.take(count).sum()+gap*(count-1).coerceAtLeast(0)
    if(occupied(chips.size)<=width)return chips.size
    // The expanded/collapsed end button uses the same width. The weighted spacer
    // contributes the two arrangement gaps between the chips and that end button.
    val room=width-moreWidth-gap*2
    return (1..chips.size).takeWhile{occupied(it)<=room}.size
}

internal fun cutNameSeparatorWidth(row:Int,label:Int,value:Int,reserve:Int):Int =
    maxOf(label,value).coerceAtMost((row-reserve).coerceAtLeast(0))

private data class CutDraggedChip(val atom:String,val label:String,val screenPoint:Offset,val grip:Offset,val fromSlot:Boolean)
internal enum class CutDropIntent { PLACE, RETURN, KEEP }

internal fun cutDropIntent(fromSlot:Boolean,hitsAssembly:Boolean,hitsPool:Boolean):CutDropIntent = when{
    hitsAssembly->CutDropIntent.PLACE
    fromSlot&&hitsPool->CutDropIntent.RETURN
    else->CutDropIntent.KEEP
}

private fun LayoutCoordinates.nameBoundsOnScreen():Rect?{
    if(!isAttached)return null
    val upper=localToScreen(Offset.Zero)
    val lower=localToScreen(Offset(size.width.toFloat(),size.height.toFloat()))
    if(!upper.x.isFinite()||!upper.y.isFinite()||!lower.x.isFinite()||!lower.y.isFinite())return null
    return Rect(upper,lower)
}

@Composable
internal fun CutNameEditor(rule:String,preview:String,sourceName:String,customName:String?,separator:String,
    expanded:Boolean,onExpandedChange:(Boolean)->Unit,
    onCustomName:(String?)->Unit,onSeparator:(String)->Unit,dragContact:(Boolean)->Unit,
    showCaptureDate:Boolean=true,showTimecode:Boolean=false,below:@Composable ()->Unit={},onChange:(String)->Unit){
    var draft by remember{mutableStateOf(CutNameArrangement.from(rule))}
    var editName by remember{mutableStateOf(false)}
    var editSeparator by remember{mutableStateOf(false)}
    var separatorWarningPulse by remember{mutableIntStateOf(0)}
    var showSeparatorWarning by remember{mutableStateOf(false)}
    LaunchedEffect(editSeparator,separatorWarningPulse){
        showSeparatorWarning=editSeparator&&separatorWarningPulse>0
        if(showSeparatorWarning){
            delay(2200)
            showSeparatorWarning=false
        }
    }
    val sourceStem=CutOutputName.sourceStem(sourceName)
    var returned by remember{mutableStateOf<List<CutNameTag>>(emptyList())}
    var lastReturned by remember{mutableStateOf<Pair<CutNameTag,Int>?>(null)}
    var editing by remember{mutableStateOf<String?>(null)}
    val returnAlpha=remember{Animatable(1f)}
    val animation=remember{MutableTransitionState(false)}
    var drag by remember{mutableStateOf<CutDraggedChip?>(null)}
    var pool by remember{mutableStateOf<LayoutCoordinates?>(null)}
    var poolPopup by remember{mutableStateOf<LayoutCoordinates?>(null)}
    var assembly by remember{mutableStateOf<LayoutCoordinates?>(null)}
    val cellBounds=remember{mutableMapOf<String,LayoutCoordinates>()}
    val density=LocalDensity.current
    val measurer=rememberTextMeasurer()
    val focus=LocalFocusManager.current
    val previewPress=rememberCutPress()
    val sourcePress=rememberCutPress()
    val separatorPress=rememberCutPress()
    fun editBase(){
        focus.clearFocus()
        onExpandedChange(false)
        editName=true
    }
    var host by remember{mutableStateOf<LayoutCoordinates?>(null)}
    var trayOrigin by remember{mutableStateOf(Offset.Zero)}
    val toggleSize=28.dp
    var rowWidth by remember{mutableIntStateOf(0)}
    var expandedWidth by remember{mutableIntStateOf(0)}
    val available=((commonNameTags+CutNameTag.entries).distinct()-returned.toSet()+returned).filterNot{tag->
        tag==CutNameTag.SOURCE||tag in draft.used()||
            (tag==CutNameTag.SHOT_DATE&&!showCaptureDate)||(tag==CutNameTag.TIMECODE&&!showTimecode)
    }
    fun chipWidth(label:String)=measurer.measure(label,style=TextStyle(fontSize=11.sp),maxLines=1).size.width+
        with(density){12.dp.roundToPx()}
    val gapPx=with(density){chipGap.roundToPx()}
    val room=(rowWidth-gapPx*2).coerceAtLeast(0)
    val moreWidth=with(density){toggleSize.roundToPx()}
    fun firstCount(tags:List<CutNameTag>)=
        cutNameFirstRowCount(room,tags.map{chipWidth(nameChipText(it))},gapPx,moreWidth)
    val count=firstCount(available)
    val first=available.take(count)
    val hasOverflow=rowWidth>0&&count<available.size
    animation.targetState=expanded&&hasOverflow
    val popupVisible=animation.currentState||animation.targetState||!animation.isIdle
    LaunchedEffect(hasOverflow){if(!hasOverflow)onExpandedChange(false)}
    LaunchedEffect(lastReturned){
        if(lastReturned!=null){
            returnAlpha.snapTo(0f)
            delay(100)
            returnAlpha.animateTo(1f,tween(250))
        }
    }

    fun update(next:CutNameArrangement):Boolean{
        if(next.pattern().length>240)return false
        draft=next
        onChange(next.pattern())
        return true
    }
    fun insert(atom:String,left:Boolean,slot:Int=draft.atoms(left).size){
        update(draft.moveAtom(atom,left,slot))
    }
    fun handleMove(atom:String,label:String,fromSlot:Boolean,point:Offset?,grip:Offset){
        drag=point?.let{CutDraggedChip(atom,label,it,grip,fromSlot)}
    }
    fun hitsPool(point:Offset):Boolean =
        pool?.nameBoundsOnScreen()?.contains(point)==true||
            popupVisible&&poolPopup?.nameBoundsOnScreen()?.contains(point)==true

    fun handleDrop(atom:String,point:Offset,fromSlot:Boolean){
        val target=assembly?.nameBoundsOnScreen()?:return
        when(cutDropIntent(fromSlot,target.contains(point),hitsPool(point))){
            CutDropIntent.PLACE->{
                val prefix=draft.atoms(true);val suffix=draft.atoms(false)
                val sequence=prefix+CutOutputName.DEFAULT+suffix
                val cells=sequence.mapIndexedNotNull{i,key->cellBounds[key]?.nameBoundsOnScreen()?.let{
                    CutWrapCell(i,it.center.x,it.center.y)
                }}
                val slot=cutWrapSlot(cells,point.x,point.y,prefix.size,suffix.size,false)
                insert(atom,slot.prefix,slot.index)
            }
            CutDropIntent.RETURN->{update(draft.replaceAtom(atom,null))}
            CutDropIntent.KEEP->Unit
        }
    }
    fun commit(atom:String,value:String){
        val text=value.replace('\n',' ').replace('\r',' ').trim()
        val oldLiteral=CutNameLiteral.decode(atom)?:atom.takeUnless{part->CutNameTag.entries.any{it.rule==part}}
        if(text.isBlank()||text==oldLiteral){editing=null;return}
        if(update(draft.replaceAtom(atom,CutNameLiteral.encode(text)))){
            val tag=CutNameTag.entries.firstOrNull{it.rule==atom}
            if(tag!=null){
                returned=returned.filterNot{it==tag}+tag
                lastReturned=tag to ((lastReturned?.second?:0)+1)
                val withReturned=available+tag
                if(firstCount(withReturned)<withReturned.size)onExpandedChange(true)
            }
            editing=null
        }else editing=null
    }
    val drawSelected:@Composable (String)->Unit={atom->
        val dynamic=CutNameTag.entries.firstOrNull{it.rule==atom}
        val label=dynamic?.let(::nameChipText)?:CutNameLiteral.decode(atom)?:atom
        Box(Modifier.height(28.dp).onGloballyPositioned{cellBounds[atom]=it},contentAlignment=Alignment.Center){
            if(editing==atom){
                CutInlineNameEdit(dynamic?.let(::nameChipText).orEmpty(),
                    if(dynamic==null)label else "",
                    onFinish={value->commit(atom,value)},onCancel={editing=null})
            }else CutNameChip(atom,label,Modifier.alpha(if(drag?.atom==atom).35f else 1f),
                tap={onExpandedChange(false);editing=atom},contact=dragContact,
                move={p,grip->handleMove(atom,label,true,p,grip)},drop={p->handleDrop(atom,p,true)},fromSlot=true)
        }
    }
    val drawChip:@Composable (CutNameTag)->Unit={tag->
        val label=nameChipText(tag)
        val alpha=when{
            drag?.atom==tag.rule->.35f
            tag==lastReturned?.first->returnAlpha.value
            else->1f
        }
        CutNameChip(tag.rule,label,Modifier.alpha(alpha),
            tap={focus.clearFocus();insert(tag.rule,false)},contact=dragContact,
            move={p,grip->handleMove(tag.rule,label,false,p,grip)},drop={p->handleDrop(tag.rule,p,false)})
    }

    Box(Modifier.fillMaxWidth().onGloballyPositioned{coord->
        host=coord
    }){
        Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Group {
                Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(chipGap)){
                    if(editName){
                        CutNameValueField(customName?:sourceStem, "文件名（不含两侧标签）",
                            CutOutputName.MAX_CUSTOM_NAME, Modifier.fillMaxWidth().padding(chipGap),
                            onValue={onCustomName(it.takeUnless{value->value==sourceStem})},
                            onFinish={editName=false})
                    }else Text(preview,Modifier.fillMaxWidth().cutTouch(previewPress,onClick=::editBase)
                        .semantics{contentDescription="编辑文件名，当前预览：$preview"}.padding(chipGap)
                        .cutTextMotion(previewPress),
                        color=cutTextInk(CutInk,previewPress),fontSize=13.sp,lineHeight=18.sp,softWrap=true)
                    CutNameDivider()
                    val targeted=drag?.screenPoint?.let{assembly?.nameBoundsOnScreen()?.contains(it)}==true
                    FlowRow(Modifier.fillMaxWidth().onGloballyPositioned{assembly=it}
                        .then(if(targeted)Modifier.border(1.dp,CutSecondary,namePanelShape) else Modifier)
                        .padding(chipGap),
                        horizontalArrangement=Arrangement.spacedBy(chipGap,Alignment.CenterHorizontally),
                        verticalArrangement=Arrangement.spacedBy(chipGap)){
                        val atoms=draft.atoms(true)+CutOutputName.DEFAULT+draft.atoms(false)
                        atoms.forEachIndexed{index,atom->key(atom,index){
                            Row(verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(chipGap)){
                                if(index>0&&separator.isNotEmpty()){
                                    Text(separator,color=CutSecondary,fontSize=11.sp,maxLines=1,
                                        modifier=Modifier.semantics{contentDescription="分隔符 $separator"})
                                }
                                if(atom==CutOutputName.DEFAULT){
                                    Box(Modifier.height(28.dp).onGloballyPositioned{cellBounds[atom]=it},
                                        contentAlignment=Alignment.Center){
                                        NameBubble(if(customName==null)CutNameTag.SOURCE.label else "自定义",
                                            Modifier.cutTouch(sourcePress,onClick=::editBase),source=true,custom=customName!=null,
                                            press=sourcePress)
                                    }
                                }else drawSelected(atom)
                            }
                        }}
                    }

                    CutNameDivider()
                    BoxWithConstraints(Modifier.fillMaxWidth().height(40.dp)
                        .onSizeChanged{expandedWidth=it.width}
                        .onGloballyPositioned{coord->
                            host?.takeIf{it.isAttached}?.let{trayOrigin=it.localPositionOf(coord,Offset.Zero)}
                        }.padding(start=chipGap)){
                        val value=separator.ifEmpty{"无"}
                        val valueStyle=TextStyle(fontSize=12.sp,lineHeight=13.sp)
                        val labelStyle=TextStyle(fontSize=9.sp,lineHeight=10.sp)
                        val separatorWidth=with(density){
                            val labelWidth=measurer.measure("分隔符",style=labelStyle,maxLines=1).size.width
                            val dotsReserve=if(available.isNotEmpty()||drag?.fromSlot==true)moreWidth+gapPx*2 else 0
                            val firstChip=available.firstOrNull()?.let{chipWidth(nameChipText(it))}
                            val combinedReserve=firstChip?.let{dotsReserve+it+gapPx*2}?:dotsReserve
                            val reserved=if(constraints.maxWidth>=labelWidth+combinedReserve)combinedReserve else dotsReserve
                            cutNameSeparatorWidth(constraints.maxWidth,labelWidth,
                                measurer.measure(value,style=valueStyle,maxLines=1,softWrap=false).size.width+2.dp.roundToPx(),
                                reserved).toDp()
                        }
                        Row(Modifier.fillMaxSize(),verticalAlignment=Alignment.CenterVertically){
                            val separatorTap=if(editSeparator)Modifier else Modifier.cutTouch(separatorPress){
                                focus.clearFocus();onExpandedChange(false);separatorWarningPulse=0;editSeparator=true
                            }.semantics{contentDescription="编辑分隔符，当前 ${separator.ifEmpty{"无"}}"}
                            Column(Modifier.width(separatorWidth).fillMaxHeight().then(separatorTap),
                                horizontalAlignment=Alignment.Start,verticalArrangement=Arrangement.Center){
                                Text("分隔符",modifier=if(editSeparator)Modifier else Modifier.cutTextMotion(separatorPress),
                                    style=labelStyle,color=if(editSeparator)CutSecondary else cutTextInk(CutSecondary,separatorPress),
                                    maxLines=1)
                                if(editSeparator) CutNameValueField(separator,"分隔符",CutOutputName.MAX_SEPARATOR,
                                    Modifier.fillMaxWidth(),style=valueStyle,filter={candidate->
                                        if(CutOutputName.hasIllegalSeparatorChars(candidate))separatorWarningPulse++
                                        CutOutputName.separatorInput(candidate)
                                    },onValue=onSeparator,
                                    onFinish={editSeparator=false})
                                else Text(value,Modifier.fillMaxWidth().cutTextMotion(separatorPress),
                                    color=cutTextInk(CutInk,separatorPress),style=valueStyle,
                                    maxLines=1,overflow=TextOverflow.Ellipsis)
                                Spacer(Modifier.fillMaxWidth().height(1.dp).background(LocalCutPalette.current.outline))
                            }
                            Box(Modifier.weight(1f).height(40.dp)
                                .onSizeChanged{rowWidth=it.width}
                                .onGloballyPositioned{pool=it}
                                .then(if(drag?.fromSlot==true&&drag?.screenPoint?.let(::hitsPool)==true)
                                    Modifier.border(1.dp,CutSecondary,namePanelShape) else Modifier),
                                contentAlignment=Alignment.TopStart){
                                Box(Modifier.padding(chipGap).then(if(popupVisible)Modifier.clearAndSetSemantics{} else Modifier)){
                                    if(available.isEmpty())Box(Modifier.fillMaxWidth().height(28.dp),contentAlignment=Alignment.Center){
                                        if(drag?.fromSlot==true)Text("拖回标签池",color=CutSecondary,fontSize=11.sp)
                                    }else NameTrayFirstRow(first,false,hasOverflow,
                                        onExpanded={focus.clearFocus();onExpandedChange(true)},drawChip=drawChip)
                                }
                            }
                        }
                    }
                }
            }
            below()
        }
        // The expanded palette is an overlay in the same Compose hierarchy as the
        // assembly area. A drag never crosses an Android Popup window boundary.
        if(popupVisible){
            val panelWidth=with(density){expandedWidth.toDp()}
            AnimatedVisibility(animation,
                modifier=Modifier.zIndex(1f).offset{IntOffset(trayOrigin.x.roundToInt(),trayOrigin.y.roundToInt())},
                enter=fadeIn(tween(165)),exit=fadeOut(tween(130))){
                Column(Modifier.width(panelWidth).shadow(8.dp,namePanelShape,clip=false)
                    .clip(namePanelShape).background(LocalCutPalette.current.popover)
                    .border(1.dp,if(drag?.fromSlot==true&&drag?.screenPoint?.let(::hitsPool)==true)
                        CutSecondary else LocalCutPalette.current.outline,namePanelShape)
                    .onGloballyPositioned{poolPopup=it}.padding(chipGap)){
                    NameTrayFirstRow(first,true,hasOverflow,onExpanded={onExpandedChange(false)},drawChip=drawChip)
                    FlowRow(Modifier.fillMaxWidth().padding(top=chipGap),
                        horizontalArrangement=Arrangement.spacedBy(chipGap),
                        verticalArrangement=Arrangement.spacedBy(chipGap)){
                        available.drop(first.size).forEach{tag->key(tag){drawChip(tag)}}
                    }
                }
            }
        }
        AnimatedVisibility(editSeparator&&showSeparatorWarning,
            modifier=Modifier.zIndex(3f).offset{
                IntOffset(trayOrigin.x.roundToInt()+gapPx,trayOrigin.y.roundToInt())
            }.graphicsLayer{translationY=-size.height-4.dp.toPx()},
            enter=fadeIn(tween(100)),exit=fadeOut(tween(120))){
            val paint=LocalCutPalette.current
            Column(Modifier.widthIn(max=244.dp).shadow(5.dp,nameBubble)
                .background(paint.popover,nameBubble).border(1.dp,paint.outline,nameBubble)
                .semantics{liveRegion=LiveRegionMode.Polite}.padding(horizontal=9.dp,vertical=6.dp)){
                Text("文件名不能包含下列任何字符：",color=CutInk,fontSize=11.sp,lineHeight=15.sp)
                Text("""\ / : * ? " < > |""",color=CutInk,fontSize=12.sp,lineHeight=15.sp)
            }
        }
        val chip=drag
        if(chip!=null)NameBubble(chip.label,Modifier.zIndex(2f).offset{
            val origin=host?.takeIf{it.isAttached}?.localToScreen(Offset.Zero)
            val topLeft=if(origin!=null)chip.screenPoint-origin-chip.grip else Offset.Zero
            if(topLeft.x.isFinite()&&topLeft.y.isFinite())IntOffset(topLeft.x.roundToInt(),topLeft.y.roundToInt())
            else IntOffset.Zero
        }.shadow(5.dp,nameBubble,clip=false).clearAndSetSemantics{})
    }
}

@Composable
private fun CutNameDivider(){
    val line=LocalCutPalette.current.outline
    Canvas(Modifier.fillMaxWidth().padding(horizontal=chipGap).height(1.dp)){
        drawLine(line,Offset(0f,size.height/2f),Offset(size.width,size.height/2f),
            strokeWidth=1.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(),4.dp.toPx())))
    }
}

@Composable
private fun NameTrayFirstRow(tags:List<CutNameTag>,expanded:Boolean,showToggle:Boolean,onExpanded:()->Unit,
    drawChip:@Composable (CutNameTag)->Unit){
    Row(Modifier.fillMaxWidth().height(28.dp),
        horizontalArrangement=if(tags.isEmpty())Arrangement.End else Arrangement.spacedBy(chipGap),
        verticalAlignment=Alignment.CenterVertically){
        tags.forEach{tag->key(tag){drawChip(tag)}}
        if(showToggle){
            if(tags.isNotEmpty())Spacer(Modifier.weight(1f))
            val press=rememberCutPress()
            val dots=cutTextInk(CutInk,press)
            Box(Modifier.size(28.dp).clip(nameBubble).background(nameChipSurface).cutTouch(press,onClick=onExpanded)
                .semantics{contentDescription=if(expanded)"收起标签" else "更多标签"},
                contentAlignment=Alignment.Center){
                Canvas(Modifier.size(16.dp,10.dp)){
                    for(i in -1..1)drawCircle(dots,1.25.dp.toPx(),
                        Offset(size.width/2f+i*4.25.dp.toPx(),size.height/2f))
                }
            }
        }
    }
}

/** Update the export config as text is typed, so Export cannot use a stale name. */
@Composable
private fun CutNameValueField(initial:String,label:String,limit:Int,modifier:Modifier,
    onValue:(String)->Unit,onFinish:()->Unit,style:TextStyle=TextStyle(fontSize=13.sp),filter:((String)->String)?=null){
    var input by remember{mutableStateOf(initial)}
    var hadFocus by remember{mutableStateOf(false)}
    val requester=remember{FocusRequester()}
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=LocalFocusManager.current
    LaunchedEffect(Unit){requester.requestFocus();keyboard?.show()}
    BasicTextField(input,onValueChange={
        val single=filter?.invoke(it)?:it.filterNot{c->c=='\r'||c=='\n'}
        if(single.codePointCount(0,single.length)<=limit){input=single;onValue(single)}
    },singleLine=true,textStyle=style.copy(color=CutInk),cursorBrush=SolidColor(CutInk),
        keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),
        keyboardActions=KeyboardActions(onDone={focus.clearFocus();keyboard?.hide()}),
        modifier=modifier.cutInspectorField(hadFocus).padding(horizontal=6.dp,vertical=3.dp)
            .focusRequester(requester).onFocusChanged{
            if(it.isFocused)hadFocus=true else if(hadFocus)onFinish()
        }.semantics{contentDescription=label})
}

@Composable
private fun CutInlineNameEdit(hint:String,initial:String,onFinish:(String)->Unit,onCancel:()->Unit){
    var value by remember{mutableStateOf(initial)}
    var hadFocus by remember{mutableStateOf(false)}
    var finished by remember{mutableStateOf(false)}
    val requester=remember{FocusRequester()}
    val keyboard=LocalSoftwareKeyboardController.current
    val focus=LocalFocusManager.current
    fun finish(cancel:Boolean=false,clear:Boolean=true){
        if(finished)return
        finished=true
        if(cancel)onCancel() else onFinish(value)
        if(clear){focus.clearFocus();keyboard?.hide()}
    }
    LaunchedEffect(Unit){requester.requestFocus();keyboard?.show()}
    val cancelPress=rememberCutPress()
    val confirmPress=rememberCutPress()
    Row(Modifier.height(28.dp).cutInspectorField(hadFocus).padding(horizontal=5.dp),verticalAlignment=Alignment.CenterVertically){
        BasicTextField(value,onValueChange={if(it.length<=48)value=it},singleLine=true,
            textStyle=TextStyle(color=CutInk,fontSize=12.sp),cursorBrush=SolidColor(CutInk),
            keyboardOptions=KeyboardOptions(imeAction=ImeAction.Done),keyboardActions=KeyboardActions(onDone={finish()}),
            modifier=Modifier.width(74.dp).focusRequester(requester).onFocusChanged{
                if(it.isFocused)hadFocus=true else if(hadFocus)finish(clear=false)
            }.semantics{contentDescription="自定义标签文字"},
            decorationBox={content->Box(contentAlignment=Alignment.CenterStart){
                if(value.isEmpty())Text(hint,color=CutSecondary,fontSize=11.sp,maxLines=1)
                content()
            }})
        Text("×",Modifier.cutTouch(cancelPress){finish(true)}
            .padding(horizontal=4.dp).semantics{contentDescription="取消标签编辑"}.cutTextMotion(cancelPress),
            fontSize=13.sp,color=cutTextInk(CutSecondary,cancelPress))
        Text("✓",Modifier.cutTouch(confirmPress){finish()}
            .padding(horizontal=4.dp).semantics{contentDescription="确认标签文字"}.cutTextMotion(confirmPress),
            fontSize=12.sp,color=cutTextInk(CutInk,confirmPress))
    }
}

@Composable
private fun NameBubble(label:String,modifier:Modifier=Modifier,source:Boolean=false,custom:Boolean=false,
                       press:CutPressState?=null){
    Box(modifier.height(28.dp).clip(nameBubble).background(if(custom)Color(0xfff1c4c7) else if(source)Color(0xffbedcc3) else nameChipSurface)
        .padding(horizontal=6.dp),contentAlignment=Alignment.Center){
        val ink=if(custom)Color(0xff542529) else if(source)Color(0xff183624) else CutInk
        Text(label,modifier=if(press==null)Modifier else Modifier.cutTextMotion(press),
            color=if(press==null)ink else cutTextInk(ink,press,onLightSurface=source||custom),
            fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

@Composable
private fun CutNameChip(key:String,label:String,modifier:Modifier,tap:()->Unit,move:(Offset?,Offset)->Unit,
    drop:(Offset)->Unit,fromSlot:Boolean=false,contact:(Boolean)->Unit){
    var coords by remember{mutableStateOf<LayoutCoordinates?>(null)}
    val moveNow by rememberUpdatedState(move)
    val contactNow by rememberUpdatedState(contact)
    val dropNow by rememberUpdatedState(drop)
    val press=rememberCutPress()
    NameBubble(label,modifier
        .onGloballyPositioned{coords=it}
        .pointerInput(key){
            awaitEachGesture{
                val first=awaitFirstDown(requireUnconsumed=false,pass=PointerEventPass.Initial)
                var claimed=false
                var point:Offset?=null
                fun onScreen(local:Offset)=coords?.takeIf{it.isAttached}?.localToScreen(local)
                    ?.takeIf{it.x.isFinite()&&it.y.isFinite()}
                val grip=coords?.takeIf{it.isAttached}?.let{layout->
                    val origin=layout.localToScreen(Offset.Zero)
                    val touched=layout.localToScreen(first.position)
                    (touched-origin).takeIf{it.x.isFinite()&&it.y.isFinite()}
                } ?: first.position
                // Tell the surrounding setup drawer on DOWN, before its Initial-pass observer
                // can claim the first vertical movement as a swipe to dismiss the drawer.
                contactNow(true)
                try{
                    while(true){
                        val event=awaitPointerEvent(PointerEventPass.Initial)
                        if(event.changes.any{it.id!=first.id&&it.pressed})break
                        val c=event.changes.firstOrNull{it.id==first.id}?:break
                        if(!c.pressed){
                            if(claimed){c.consume();(onScreen(c.position)?:point)?.let{dropNow(it)}}
                            break
                        }
                        val delta=c.position-first.position
                        if(!claimed){
                            if(c.isConsumed)break
                            if(max(abs(delta.x),abs(delta.y))<viewConfiguration.touchSlop)continue
                            claimed=true
                        }
                        c.consume()
                        point=onScreen(c.position)
                        moveNow(point,grip)
                    }
                }finally{
                    if(claimed)moveNow(null,grip)
                    contactNow(false)
                }
            }
        }.clip(nameBubble).cutTouch(press,onClick=tap)
            .semantics{contentDescription=if(fromSlot)"编辑 $label" else "添加 $label"},press=press)
}
