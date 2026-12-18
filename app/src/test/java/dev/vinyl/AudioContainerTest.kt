package dev.vinyl

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class AudioContainerTest {
    private fun box(type:String,data:ByteArray)=ByteBuffer.allocate(8+data.size)
        .putInt(8+data.size).put(type.toByteArray()).put(data).array()

    private fun inspect(bytes:ByteArray)=inspectMp4(bytes.size.toLong()){at,n->
        if(at<0||at+n>bytes.size)null else bytes.copyOfRange(at.toInt(),at.toInt()+n)
    }

    @Test fun anM4aFileWithAacAndMisleadingTextIsNotAlac(){
        val desc=box("esds",ByteArray(4)+byteArrayOf(4,2,0x40,0x15))
        val entry=box("mp4a",ByteArray(28)+desc)
        val file=listOf("stbl","minf","mdia","trak","moov").fold(
            box("stsd",ByteArray(8)+entry)){payload,type->box(type,payload)}
        assertEquals(AudioInfo("aac"),inspect(box("free","alac".toByteArray())+file))
    }

    @Test fun rejectInvalidCookiesAndBoxes(){
        assertNull(AlacConfig.parse(ByteArray(23)))
        assertNull(AlacConfig.parse(ByteArray(24)))
        assertNull(inspect(box("alac",ByteArray(28))))
        assertNull(inspect(box("moov",ByteArray(50)).copyOf(10)))
        assertNull(inspect(byteArrayOf(0,0,0,1)+"moov".toByteArray()))
    }

    @Test fun sourceTierUsesTheVerifiedDepth(){
        assertEquals(Tier.HIRES,tier("alac",48000,0,24))
        assertEquals(Tier.LOSSLESS,tier("alac",44100,0,16))
        assertEquals(Tier.UNKNOWN,tier("m4a",48000,0,24))
    }
}
