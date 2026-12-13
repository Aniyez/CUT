package compressedge.joshattic.us

/** Bridges trusted Android media URI aliases without comparing display names or file contents. */
internal fun cutLocalMediaKey(authority:String?,parts:List<String>,matchPrimaryPicker:Boolean=false):String?{
    fun key(volume:String,value:String):String?{
        val id=value.toLongOrNull()?.takeIf{it>=0L}?:return null
        val bucket=when(volume){
            "external","external_primary"->"external"
            "internal"->"internal"
            else->return null
        }
        return "local-media:$bucket:$id"
    }
    if(authority=="com.android.providers.media.documents"&&parts.size==2&&parts[0]=="document"){
        val id=parts[1].takeIf{it.startsWith("video:")}?.substringAfter(':')?:return null
        return key("external",id)
    }
    if(authority!="media")return null
    if(parts.size==4&&(parts[1]=="video"&&parts[2]=="media"))return key(parts[0],parts[3])
    if(matchPrimaryPicker&&parts.size==5&&parts[0]=="picker"&&parts[1]=="0"&&
        parts[2]=="com.android.providers.media.photopicker"&&parts[3]=="media")return key("external",parts[4])
    return null
}

internal data class CutImportPlan<T>(val attempts:List<Pair<String,T>>,val duplicates:Int,val overCapacity:Int)

internal fun <T> cutPlanImports(existing:Set<String>,candidates:List<Pair<String,T>>,available:Int):CutImportPlan<T>{
    val seen=existing.toMutableSet()
    val attempts=mutableListOf<Pair<String,T>>()
    var duplicates=0
    var overCapacity=0
    for(candidate in candidates){
        if(!seen.add(candidate.first))duplicates++
        else if(attempts.size<available)attempts+=candidate
        else overCapacity++
    }
    return CutImportPlan(attempts,duplicates,overCapacity)
}

internal fun <T> cutUniqueImports(existing:Set<String>,candidates:List<Pair<String,T>>,available:Int):List<Pair<String,T>> =
    cutPlanImports(existing,candidates,available).attempts

internal data class CutImportSummary(val batch:Int,val success:Int,val failed:Int,val duplicated:Int)
internal fun CutImportPlan<*>.summary(batch:Int,success:Int,unsupported:Int)=
    CutImportSummary(batch,success,attempts.size-success+overCapacity+unsupported,duplicates)
