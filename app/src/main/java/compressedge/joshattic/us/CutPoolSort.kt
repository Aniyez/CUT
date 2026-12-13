package compressedge.joshattic.us

internal enum class CutPoolSort(val label:String,val accessibleLabel:String) {
    IMPORT("导入","按导入顺序"),
    DURATION("时长","按时长，从长到短"),
    SIZE("大小","按文件大小，从大到小")
}

/** Sorting only changes presentation. Kotlin's stable sort keeps import order for ties. */
internal fun <T> cutPoolPresentationOrder(
    input:List<T>, sort:CutPoolSort, duration:(T)->Long, bytes:(T)->Long
):List<T> = when(sort){
    CutPoolSort.IMPORT->input
    CutPoolSort.DURATION->input.sortedByDescending(duration)
    CutPoolSort.SIZE->input.sortedByDescending(bytes)
}
