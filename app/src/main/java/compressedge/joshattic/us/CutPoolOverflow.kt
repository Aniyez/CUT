package compressedge.joshattic.us

/** Evaluate only the media rows; the count footer may never be its own reason to scroll. */
internal fun cutPoolNeedsCountFooter(
    clips:Int, columns:Int, rowHeightPx:Int, viewportHeightPx:Int, paddingPx:Int, spacingPx:Int
):Boolean {
    if(clips<2||columns<=0||rowHeightPx<=0||viewportHeightPx<=0)return false
    val rows=(clips.toLong()+columns-1L)/columns
    val contentHeight=rows*rowHeightPx+(rows-1L)*spacingPx+2L*paddingPx
    return contentHeight>viewportHeightPx
}

internal enum class CutPoolHeaderArrangement { INLINE, RAIL_BELOW, VIEW_AND_RAIL_BELOW }

internal enum class CutPoolSelectionAction { NONE, SELECT_ALL, REMOVE }

internal fun cutPoolSelectionAction(selecting:Boolean,hasSelected:Boolean):CutPoolSelectionAction=when{
    !selecting->CutPoolSelectionAction.NONE
    hasSelected->CutPoolSelectionAction.REMOVE
    else->CutPoolSelectionAction.SELECT_ALL
}

/** The optional rail yields space first; the right-side exit and confirmation never shrink. */
internal fun cutPoolHeaderArrangement(available:Float,view:Float,actions:Float,minRail:Float,gaps:Float):
    CutPoolHeaderArrangement = when{
    available>=view+actions+minRail+gaps->CutPoolHeaderArrangement.INLINE
    available>=view+actions+4f->CutPoolHeaderArrangement.RAIL_BELOW
    else->CutPoolHeaderArrangement.VIEW_AND_RAIL_BELOW
}
