package dev.vinyl

import java.nio.ByteBuffer
import okhttp3.Request

internal data class AlacConfig(val atom:ByteArray,val rate:Int,val bits:Int,val channels:Int,val maxFrameBytes:Int){
    companion object{
        // Media3 gives the 24-byte magic cookie. FFmpeg needs the complete atom.
        @JvmStatic fun parse(bytes:ByteArray):AlacConfig?{
            val offset=when{
                bytes.size>=36&&bytes.decodeToString(4,8)=="alac"->12
                bytes.size==28->4
                bytes.size>=24->0
                else->return null
            }
            val atom=ByteBuffer.allocate(36).putInt(36).putInt(0x616c6163).putInt(0)
                .put(bytes,offset,24)
            val frames=atom.getInt(12)
            val bits=atom.get(17).toInt() and 255
            val channels=atom.get(21).toInt() and 255
            val rate=atom.getInt(32)
            if(frames !in 1..65536||channels !in 1..8||bits !in listOf(16,20,24,32)||rate !in 8000..768000)return null
            return AlacConfig(atom.array(),rate,bits,channels,frames*channels*((bits+7)/8))
        }
    }
}

internal data class AudioInfo(val codec:String,val bits:Int=0,val rate:Int=0)
internal fun Track.needsProbe()=codec.lowercase() in listOf("m4a","mp4","audio/mp4","audio/x-m4a")||
    (codec.equals("alac",true)&&(bits==0||rate==0))

// Walk MP4 box headers, including extended sizes, so a large mdat or a cover
// can be skipped by range. Never guess ALAC from the container or bitrate.
internal fun inspectMp4(size:Long,read:(Long,Int)->ByteArray?):AudioInfo?{
    var budget=256
    fun scan(start:Long,end:Long,depth:Int):AudioInfo?{
        if(depth>9)return null
        var pos=start
        while(end-pos>=8&&budget-- > 0){
            val header=read(pos,8)?:return null
            val len=ByteBuffer.wrap(header).int.toLong() and 0xffffffffL
            val kind=header.decodeToString(4,8)
            val length=when(len){
                0L->end-pos
                1L->ByteBuffer.wrap(read(pos+8,8)?:return null).long
                else->len
            }
            val prefix=if(len==1L)16 else 8
            if(length<prefix||length>end-pos)return null
            val at=pos+prefix
            val next=pos+length
            when(kind){
                "moov","trak","mdia","minf","stbl","stsd"->{
                    val skip=if(kind=="stsd")8 else 0
                    scan(at+skip,next,depth+1)?.let{return it}
                }
                "alac"->if(depth==6&&length>=prefix+28){
                    val v=ByteBuffer.wrap(read(at+8,2)?:return null).short.toInt()
                    scan(at+when(v){1->44;2->64;else->28},next,depth+1)?.let{return it}
                }else if(depth==7&&next-at>=28){
                    val conf=AlacConfig.parse(read(at+4,24)?:return null)?:return null
                    return AudioInfo("alac",conf.bits,conf.rate)
                }
                "mp4a"->if(depth==6&&next-at>=28){
                    // Confirm MPEG-4 AAC using the DecoderConfigDescriptor object type.
                    val data=read(at,minOf(512L,next-at).toInt())?:return null
                    val esds=data.toString(Charsets.ISO_8859_1).indexOf("esds",28)
                    if(esds>=0)for(i in esds+8 until data.size-2){
                        if(data[i].toInt()!=4)continue
                        var k=i+1
                        while(k<data.lastIndex&&k-i<5&&data[k].toInt()<0)k++
                        if(k<data.lastIndex&&data[k+1].toInt()==0x40)return AudioInfo("aac")
                    }
                }
            }
            pos=next
        }
        return null
    }
    return scan(0,size.takeIf{it>0}?:Long.MAX_VALUE,0)
}

internal fun Navidrome.probe(t:Track):AudioInfo?{
    val endpoint=server.endpoint("stream","id" to t.id,"format" to "raw")
    var block=byteArrayOf()
    var base=-1L
    var requests=0
    return inspectMp4(t.size){offset,length->
        if(offset<base||offset-base>block.size-length){
            if(++requests>5||offset>Long.MAX_VALUE-32768)return@inspectMp4 null
            val req=Request.Builder().url(endpoint).header("Range","bytes=$offset-${offset+32767}")
                .header("Accept-Encoding","identity").build()
            http.newCall(req).execute().use{r->
                if(!r.isSuccessful||offset>0&&(r.code!=206||r.header("Content-Range")?.startsWith("bytes $offset-")!=true))
                    return@inspectMp4 null
                val stream=r.body.source()
                stream.request(32768)
                block=stream.readByteArray(minOf(32768L,stream.buffer.size))
                base=offset
            }
        }
        val index=(offset-base).toInt()
        if(index<0||index>block.size-length)null else block.copyOfRange(index,index+length)
    }
}
