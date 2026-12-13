package compressedge.joshattic.us

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

internal object CutOutputName {
    const val DEFAULT = "@name"
    private val tokens = Regex("@(?:YYYY|MM|dd|HH|mm|name|codec|res|ratio|fps|Mbps|audio|duration|seq|shotdate|timecode|compressed)")
    private val unsafe = Regex("[\\\\/:*?\"<>|\\p{Cntrl}\\u202A-\\u202E\\u2066-\\u2069]")

    data class Values(
        val sourceName: String, val codec: String, val width: Int, val height: Int,
        val fps: Double, val videoBps: Long, val audio: String, val durationMs: Long,
        val index: Int, val date: LocalDateTime, val capturedAt:Long?=null, val timecode:String?=null
    )

    const val DEFAULT_SEPARATOR = "_"
    const val MAX_CUSTOM_NAME = 180
    const val MAX_SEPARATOR = 4

    private fun limitSeparator(value: String): String =
        value.codePoints().limit(MAX_SEPARATOR.toLong()).toArray()
            .joinToString("") { String(Character.toChars(it)) }

    fun cleanSeparator(value: String): String = limitSeparator(unsafe.replace(value, "_"))

    fun hasIllegalSeparatorChars(value: String): Boolean = unsafe.containsMatchIn(value)

    fun separatorInput(value: String): String = limitSeparator(unsafe.replace(value, ""))

    fun sourceStem(name: String): String = name.substringBeforeLast('.').ifBlank { "Video" }

    fun customStem(text: String, extension: String): String? {
        val input = text.trim()
        val suffix = ".$extension"
        val entered = if (input.endsWith(suffix, ignoreCase = true)) input.dropLast(suffix.length) else input
        return unsafe.replace(entered, "_").trim(' ', '.').takeIf { it.isNotBlank() }
    }

    fun stem(pattern: String, v: Values, customName: String? = null, separator: String = DEFAULT_SEPARATOR): String {
        fun pad(n: Int) = n.toString().padStart(2, '0')
        fun decimal(n: Double) = String.format(Locale.ROOT, "%.1f", n)
        fun gcd(a: Int, b: Int): Int = if (b == 0) a.coerceAtLeast(1) else gcd(b, a % b)
        val duration = (v.durationMs.coerceAtLeast(0) / 1000).toInt()
        val d = gcd(v.width, v.height)
        val hasSize = v.width > 0 && v.height > 0
        val shotDate=v.capturedAt?.takeIf{it>0}?.let{epoch->
            LocalDateTime.ofInstant(Instant.ofEpochMilli(epoch),ZoneId.systemDefault()).toLocalDate().toString()
        }
        val values = mapOf(
            "@YYYY" to v.date.year.toString(), "@MM" to pad(v.date.monthValue), "@dd" to pad(v.date.dayOfMonth),
            "@HH" to pad(v.date.hour), "@mm" to pad(v.date.minute),
            "@name" to (customName ?: sourceStem(v.sourceName)),
            "@codec" to v.codec, "@res" to if (hasSize) "${v.width}x${v.height}" else "unknown",
            "@ratio" to if (hasSize) "${v.width / d}x${v.height / d}" else "unknown",
            "@fps" to if (v.fps > 0) decimal(v.fps).removeSuffix(".0") + "fps" else "unknown",
            "@Mbps" to if (v.videoBps > 0) decimal(v.videoBps / 1e6) + "Mbps" else "unknown",
            "@audio" to v.audio, "@duration" to pad(duration / 60) + "m" + pad(duration % 60) + "s",
            "@seq" to pad(v.index + 1),
            "@compressed" to CutNameTag.COMPRESSED.label,
            "@shotdate" to shotDate,
            "@timecode" to v.timecode?.takeIf{it.isNotBlank()}?.replace(':','-')?.replace(';','-')
        )
        // Drop absent whole-slot metadata and duplicate known chips before adding separators.
        // A literal segment containing a token is not itself a chip, so preserve its text.
        val chipRules=CutNameTag.entries.associateBy{it.rule}
        val seen=mutableSetOf<CutNameTag>()
        val expanded = pattern.take(240).trim().ifBlank { DEFAULT }.split('_')
            .filter { part -> chipRules[part]?.let{seen.add(it)}!=false }
            .filterNot { values.containsKey(it) && values[it] == null }
            .joinToString(cleanSeparator(separator)) { part -> CutNameLiteral.decode(part) ?: tokens.replace(part) { values[it.value].orEmpty() } }
        val clean = unsafe.replace(expanded, "_").trim().replace(Regex("(?i)\\.mp4$"), "").trim(' ', '.')
        return buildString {
            var used = 0
            for (cp in clean.codePoints().toArray()) {
                val chars = String(Character.toChars(cp))
                val size = chars.toByteArray(Charsets.UTF_8).size
                if (used + size > 180) break
                append(chars)
                used += size
            }
        }.trimEnd(' ', '.').ifBlank { "CUT" }
    }

    fun available(stem: String, existing: Collection<String>,extension:String="mp4"): String {
        val names = existing.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        var suffix = 0
        while (true) {
            val candidate = if (suffix == 0) "$stem.$extension" else "${stem}_$suffix.$extension"
            if (candidate.lowercase(Locale.ROOT) !in names) return candidate
            suffix++
        }
    }
}

internal enum class CutNameTag(val rule:String,val label:String){
    SOURCE("@name","原文件名"), DATE("@YYYY-@MM-@dd","导出日期"), TIME("@HH-@mm","导出时间"),
    RES("@res","分辨率"), FPS("@fps","帧率"), RATE("@Mbps","视频码率"), CODEC("@codec","编码"),
    COMPRESSED("@compressed","压缩"), RATIO("@ratio","画幅"), AUDIO("@audio","音频状态"), LENGTH("@duration","时长"), SEQ("@seq","序号"),
    SHOT_DATE("@shotdate","拍摄日期"), TIMECODE("@timecode","起始时间码")
}

internal data class CutNameDraft(
    val prefix:String="",val tags:List<CutNameTag> = listOf(CutNameTag.SOURCE),val suffix:String=""
){
    fun pattern():String = (listOf(prefix.trim())+tags.map{it.rule}+suffix.trim())
        .filter{it.isNotEmpty()}.joinToString("_").ifBlank{CutOutputName.DEFAULT}

    fun move(tag:CutNameTag,slot:Int):CutNameDraft {
        val old=tags.indexOf(tag)
        val next=tags.filterNot{it==tag}.toMutableList()
        val slotAfterRemoval=slot-if(old>=0&&old<slot)1 else 0
        next.add(slotAfterRemoval.coerceIn(0,next.size),tag)
        return copy(tags=next)
    }

    fun remove(tag:CutNameTag)=copy(tags=tags.filterNot{it==tag})

    companion object{
        fun from(rule:String):CutNameDraft{
            val sections=rule.split("_")
            val tagged=sections.mapIndexedNotNull{index,part->CutNameTag.entries.firstOrNull{it.rule==part}?.let{index to it}}
            if(tagged.isEmpty())return if(rule.isBlank())CutNameDraft() else CutNameDraft(tags=emptyList(),prefix=rule)
            return CutNameDraft(prefix=sections.take(tagged.first().first).joinToString("_"),
                tags=tagged.map{it.second}.distinct(),suffix=sections.drop(tagged.last().first+1).joinToString("_"))
        }
    }
}

/** Escapes custom text before saving it into the underscore-separated legacy rule. */
internal object CutNameLiteral {
    private val key = Regex("""~([a-f0-9]{8}):(.*)""")
    fun encode(text:String,id:String=java.util.UUID.randomUUID().toString().take(8)):String =
        "~$id:"+text.trim().replace("%","%25").replace("_","%5F")
    fun decode(part:String):String? = key.matchEntire(part)?.groupValues?.get(2)
        ?.replace("%5F","_")?.replace("%25","%")
}

/** Source stays fixed in the middle; tokens retain their order around literal text. */
internal data class CutNameArrangement(val prefix:String="",val suffix:String=""){
    fun pattern():String {
        val seen=mutableSetOf<CutNameTag>()
        fun clean(side:String)=side.trim().trim('_').split('_').filter { part->
            val tag=tagsByRule[part]
            tag==null||(tag!=CutNameTag.SOURCE&&seen.add(tag))
        }.joinToString("_")
        return join(clean(prefix),CutOutputName.DEFAULT,clean(suffix))
    }

    fun atoms(left:Boolean):List<String> = parts(if(left)prefix else suffix).filter{it.isNotBlank()}

    fun replaceAtom(old:String,new:String?):CutNameArrangement {
        fun change(side:String)=parts(side).mapNotNull{if(it==old)new else it}.joinToString("_")
        return copy(prefix=change(prefix),suffix=change(suffix))
    }

    fun moveAtom(atom:String,left:Boolean,slot:Int):CutNameArrangement {
        if(atom==CutOutputName.DEFAULT)return this
        val current=atoms(left).indexOf(atom)
        val corrected=slot-if(current>=0&&current<slot)1 else 0
        val removed=replaceAtom(atom,null)
        val items=removed.atoms(left).toMutableList()
        items.add(corrected.coerceIn(0,items.size),atom)
        return if(left)removed.copy(prefix=items.joinToString("_")) else removed.copy(suffix=items.joinToString("_"))
    }

    fun used():Set<CutNameTag> = (parts(prefix)+parts(suffix)).mapNotNull{tagsByRule[it]}
        .filterNot{it==CutNameTag.SOURCE}.toSet()

    fun tags(left:Boolean):List<CutNameTag> = parts(if(left)prefix else suffix)
        .mapNotNull{tagsByRule[it]}.filterNot{it==CutNameTag.SOURCE}

    fun literal(left:Boolean)=parts(if(left)prefix else suffix)
        .filterNot{tagsByRule.containsKey(it)}.joinToString("_")

    fun type(left:Boolean,value:String):CutNameArrangement {
        // The editable text is one literal field; existing tag order remains unchanged.
        val current=parts(if(left)prefix else suffix)
        val next=mutableListOf<String>();var replaced=false
        current.forEach{part->
            if(tagsByRule.containsKey(part))next.add(part)
            else if(!replaced){next.add(value);replaced=true}
        }
        if(!replaced)next.add(0,value)
        // Known token codes typed in the free-text box are treated as tags and deduplicated.
        val result=if(left)copy(prefix=next.joinToString("_")) else copy(suffix=next.joinToString("_"))
        val canonical=from(result.pattern())
        return if(result.used()==canonical.used()&&value.none{it=='@'})result else canonical
    }

    fun append(tag:CutNameTag,left:Boolean)=move(tag,left,tags(left).size)

    fun move(tag:CutNameTag,left:Boolean,slot:Int):CutNameArrangement {
        if(tag==CutNameTag.SOURCE)return this
        val current=tags(left).indexOf(tag)
        val slotAfterRemoval=slot-if(current>=0&&current<slot)1 else 0
        val removed=remove(tag)
        val remaining=parts((if(left)removed.prefix else removed.suffix).trim('_')).toMutableList()
        val tokenIndices=remaining.indices.filter{tagsByRule.containsKey(remaining[it])}
        val insertAt=tokenIndices.getOrNull(slotAfterRemoval.coerceAtLeast(0))?:remaining.size
        remaining.add(insertAt,tag.rule)
        return if(left)removed.copy(prefix=remaining.joinToString("_")) else removed.copy(suffix=remaining.joinToString("_"))
    }

    fun remove(tag:CutNameTag)=if(tag==CutNameTag.SOURCE)this else copy(
        prefix=parts(prefix).filterNot{it==tag.rule}.joinToString("_"),
        suffix=parts(suffix).filterNot{it==tag.rule}.joinToString("_"))

    companion object {
        private val tagsByRule=CutNameTag.entries.associateBy{it.rule}
        private fun parts(s:String)=if(s.isEmpty()) emptyList() else s.split('_')
        private fun join(vararg parts:String):String=parts.map{it.trim().trim('_').trim()}
            .filter{it.isNotEmpty()}.joinToString("_")

        fun from(rule:String):CutNameArrangement {
            val pieces=parts(rule)
            val source=pieces.indexOf(CutOutputName.DEFAULT)
            val seen=mutableSetOf<CutNameTag>()
            fun dedup(input:List<String>)=input.filter{part->
                val tag=tagsByRule[part]
                tag==null||(tag!=CutNameTag.SOURCE&&seen.add(tag))
            }.joinToString("_").trim('_')
            return if(source<0)CutNameArrangement(prefix=dedup(pieces))
                else CutNameArrangement(dedup(pieces.take(source)),dedup(pieces.drop(source+1)))
        }

        fun label(part:String)=parts(part).joinToString("_"){piece->tagsByRule[piece]?.label?:piece}
    }
}
