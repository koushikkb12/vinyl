package dev.vinyl

import java.io.StringReader
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import kotlin.math.roundToLong

private fun stamp(value:String?):Long?{
    if(value.isNullOrBlank())return null
    val v=value.trim()
    val ms=when{
        v.endsWith("ms")->v.dropLast(2).toDoubleOrNull()
        v.endsWith('s')->v.dropLast(1).toDoubleOrNull()?.times(1000)
        else->v.split(':').fold(0.0){total,n->total*60+(n.toDoubleOrNull()?:return null)}*1000
    }
    return ms?.takeIf{it.isFinite()&&it in 0.0..86400000.0}?.roundToLong()
}

private val rowStamp=Regex("""\[(\d{1,4}):(\d{2})(?:[.:](\d{1,6}))?]""")
private val wordStamp=Regex("""<(\d{1,4}:\d{2}(?:\.\d{1,6})?)>""")
private val shift=Regex("""\[offset:([+-]?\d{1,8})]""",RegexOption.IGNORE_CASE)
fun parseLrc(text:String):List<Cue>{
    val offset=shift.find(text)?.groupValues?.get(1)?.toLongOrNull()?:0
    val rows=mutableListOf<Cue>()
    for(raw in text.lineSequence()){
        val stamps=rowStamp.findAll(raw).take(16).map{
            val (_,min,sec,f)=it.groupValues
            (min.toLong()*60000+sec.toLong()*1000+f.padEnd(3,'0').take(3).toLong()+offset).coerceAtLeast(0)
        }.toList()
        if(stamps.isEmpty())continue
        val body=rowStamp.replace(raw,"").trim()
        val words=mutableListOf<Word>()
        val line=StringBuilder()
        var last=0
        var start:Long?=null
        fun append(end:Int){
            val pos=line.length
            line.append(body,last,end)
            start?.let{if(line.length>pos)words.add(Word(it+offset,pos,line.length))}
        }
        for(marker in wordStamp.findAll(body)){
            append(marker.range.first)
            start=stamp(marker.groupValues[1])
            last=marker.range.last+1
        }
        append(body.length)
        for(at in stamps)rows.add(Cue(at,line.toString().ifBlank{"•••"},words.map{it.copy(start=(it.start+at-stamps.first()).coerceAtLeast(0))}))
    }
    return rows.sortedBy{it.start}
}

// Never permit external declarations in a remote lyric document.
private fun readXml(xml:String,handler:DefaultHandler){
    require(xml.length<=1_500_000 && !xml.contains("<!DOCTYPE",true) && !xml.contains("<!ENTITY",true))
    val reader=SAXParserFactory.newInstance().newSAXParser().xmlReader
    reader.setEntityResolver{_,_->throw IllegalArgumentException("External entity")}
    reader.contentHandler=handler
    reader.parse(InputSource(StringReader(xml)))
}
fun parseTtml(xml:String):List<Cue>{
    val rows=mutableListOf<Cue>()
    readXml(xml,object:DefaultHandler(){
        var inside=false
        var start:Long?=null
        val line=StringBuilder()
        val words=mutableListOf<Word>()
        val spans=mutableListOf<Pair<Long?,Int>>()
        override fun startElement(uri:String?,local:String?,name:String,a:Attributes){
            when(name.substringAfter(':')){
                "p"->{inside=true;line.clear();spans.clear();words.clear();start=stamp(a.getValue("begin"))}
                "span"->if(inside)spans.add(stamp(a.getValue("begin")) to line.length)
                "br"->if(inside)line.append('\n')
            }
        }
        override fun characters(ch:CharArray,start:Int,length:Int){
            if(inside)line.append(ch,start,length)
        }
        override fun endElement(uri:String?,local:String?,name:String){
            if(!inside)return
            when(name.substringAfter(':')){
                "span"->if(spans.isNotEmpty()){
                    val (at,from)=spans.removeAt(spans.lastIndex)
                    if(at!=null&&line.length>from&&words.lastOrNull()?.let{it.to>from}!=true)
                        words.add(Word(at,from,line.length))
                }
                "p"->{
                    inside=false
                    val at=start?:words.firstOrNull()?.start?:return
                    if(line.isNotBlank())rows.add(Cue(at,line.toString(),words.toList()))
                }
            }
        }
    })
    return rows.sortedBy{it.start}
}

fun parseQrc(xml:String):List<Cue>{
    var payload=xml
    if(xml.trimStart().startsWith("<")){
        readXml(xml,object:DefaultHandler(){
            override fun startElement(uri:String?,local:String?,name:String,a:Attributes){
                if(name=="Lyric_1")payload=a.getValue("LyricContent").orEmpty()
            }
        })
    }
    val lines=Regex("""\[(\d{1,9}),\d+]""").findAll(payload).toList()
    val times=Regex("""\((\d{1,9}),\d+\)""")
    return lines.mapIndexedNotNull{i,m->
        val s=payload.substring(m.range.last+1,lines.getOrNull(i+1)?.range?.first?:payload.length)
        val line=StringBuilder()
        val words=mutableListOf<Word>()
        var cursor=0
        for(mark in times.findAll(s)){
            val from=line.length
            line.append(s,cursor,mark.range.first)
            if(line.length>from)words.add(Word(mark.groupValues[1].toLong(),from,line.length))
            cursor=mark.range.last+1
        }
        if(line.isBlank())null else Cue(m.groupValues[1].toLong(),line.toString(),words)
    }.sortedBy{it.start}
}

// NetEase YRC timestamps precede a syllable, unlike QQ's QRC suffixes.
internal fun parseYrc(text:String):List<Cue>{
    val lineStamp=Regex("""^\[(\d{1,9}),\d+]""")
    val wordStamp=Regex("""\((\d{1,9}),\d+,\d+\)""")
    return text.lineSequence().mapNotNull{line->
        val start=lineStamp.find(line)?.groupValues?.get(1)?.toLong()?:return@mapNotNull null
        val markers=wordStamp.findAll(line).toList()
        val body=StringBuilder()
        val words=mutableListOf<Word>()
        for((i,mark) in markers.withIndex()){
            val from=body.length
            body.append(line,mark.range.last+1,markers.getOrNull(i+1)?.range?.first?:line.length)
            if(body.length>from)words.add(Word(mark.groupValues[1].toLong(),from,body.length))
        }
        if(body.isBlank())null else Cue(start,body.toString(),words)
    }.sortedBy{it.start}.toList()
}
