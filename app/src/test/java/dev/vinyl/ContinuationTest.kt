package dev.vinyl

import androidx.media3.common.C
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

class ContinuationTest {
    private val a=Track("a","One","Artist","Record","album","","","Jazz",180,"flac",44100,16,0,1,1,2000,"",0)
    private val b=a.copy(id="b",number=2)
    private val c=a.copy(id="c",albumId="other",artist="Band")
    @Test fun consecutiveTracksAndShortClipsStayGapless(){
        assertEquals(0L,mixDuration(a,b,0f))
        assertEquals(0L,mixDuration(a,c.copy(seconds=12),.04f))
        assertEquals(0L,mixDuration(a,a,.04f))
    }
    @Test fun quietOutrosAllowALongerOverlap(){
        assertEquals(5300L,mixDuration(a,c,.01f))
        assertEquals(1800L,mixDuration(a,c,.25f))
        assertEquals(2500L,mixDuration(a,c.copy(seconds=20),0f))
    }
    @Test fun audioMeasurementIsReadOnlyAndOptIn(){
        val view=ByteBuffer.allocate(96004).order(ByteOrder.LITTLE_ENDIAN)
        view.putInt(42)
        repeat(48000){view.putShort(16384)}
        view.flip();view.position(4)
        val meter=MixMeter()
        val before=view.array().copyOf()
        meter.observe(view,C.ENCODING_PCM_16BIT,1,48000)
        assertEquals(0f,meter.rms,0f)
        meter.enabled=true
        meter.observe(view,C.ENCODING_PCM_16BIT,1,48000)
        assertTrue(meter.rms in .45f.. .50f)
        assertArrayEquals(before,view.array())
        assertEquals(4,view.position())
        meter.reset()
        assertEquals(0f,meter.rms,0f)
    }
    @Test fun autoplayAvoidsDuplicatesAndExhaustedQueuesStillContinue(){
        val all=listOf(a,b,c)
        assertNull(autoplayChoice(a,listOf(a),setOf("a"),listOf("a")))
        assertEquals(c,autoplayChoice(a,all,setOf("a","b"),listOf("a")))
        assertEquals(c,autoplayChoice(a,all,setOf("a","b","c"),listOf("b")))
        repeat(10){assertNotEquals(a,autoplayChoice(a,all,emptySet(),emptyList(),Random(it)))}
    }
}
