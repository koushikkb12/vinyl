package dev.vinyl

import androidx.media3.common.C
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

class BeatTrackerTest {
    private val rate=48000
    private fun signal(type:Int,volume:Float=.6f):ByteBuffer{
        val pcm=ByteBuffer.allocate(4+rate*4).order(ByteOrder.LITTLE_ENDIAN)
        pcm.putInt(123)
        repeat(rate){frame->
            val v=if(frame%(rate/2)<rate/12)(sin(frame*2*PI*80/rate)*volume).toFloat() else 0f
            when(type){
                C.ENCODING_PCM_16BIT->pcm.putShort((v*32767).toInt().toShort())
                C.ENCODING_PCM_24BIT->{pcm.put(0);pcm.putShort((v*32767).toInt().toShort())}
                C.ENCODING_PCM_32BIT->pcm.putInt((v*Int.MAX_VALUE).toInt())
                C.ENCODING_PCM_FLOAT->pcm.putFloat(v)
            }
        }
        pcm.flip();pcm.position(4)
        return pcm
    }
    @Test fun locksAfterFourBassHitsWithoutModifyingAudio(){
        for(codec in listOf(C.ENCODING_PCM_16BIT,C.ENCODING_PCM_24BIT,C.ENCODING_PCM_32BIT,C.ENCODING_PCM_FLOAT)){
            val tracker=BeatTracker()
            val b=signal(codec)
            val original=b.array().copyOf()
            val limit=b.limit()
            tracker.read(b,100000,rate,1,codec)
            tracker.read(b,1100000,rate,1,codec)
            tracker.read(b,2100000,rate,1,codec)
            assertEquals(4,b.position())
            assertEquals(limit,b.limit())
            assertArrayEquals(original,b.array())
            val hits=(0..3000 step 5).filter{tracker.due(it*1000L)>0}
            assertEquals(3,hits.size)
            assertTrue(hits[0] in 1585..1620&&hits[1] in 2085..2120&&hits[2] in 2585..2620)
        }
    }
    @Test fun silenceDoesNotVibrate(){
        val tracker=BeatTracker()
        tracker.read(signal(C.ENCODING_PCM_FLOAT,0f),0,rate,1,C.ENCODING_PCM_FLOAT)
        for(i in 0..1000)assertEquals(0f,tracker.due(i*1000L),0f)
    }
    @Test fun staleHitsAndSeeksAreDiscarded(){
        val tracker=BeatTracker()
        tracker.read(signal(C.ENCODING_PCM_16BIT),0,rate,1,C.ENCODING_PCM_16BIT)
        assertEquals(0f,tracker.due(200000),0f)
        tracker.reset()
        assertEquals(0f,tracker.due(500000),0f)
        tracker.read(signal(C.ENCODING_PCM_16BIT),0,rate,1,C.ENCODING_PCM_16BIT)
        assertEquals(0f,tracker.due(0),0f)
        tracker.read(signal(C.ENCODING_PCM_16BIT),1000000,rate,1,C.ENCODING_PCM_16BIT)
        assertTrue(tracker.due(1500000)>0f)
    }
    @Test fun ignoresIsolatedAndOffBeatAttacks(){
        val grid=BeatGrid()
        for(hit in listOf(0L,179000L,520000L,764000L))assertFalse(grid.accepts(hit))
        grid.reset()
        assertFalse(grid.accepts(0));assertFalse(grid.accepts(500000))
        assertFalse(grid.accepts(1000000));assertFalse(grid.accepts(1210000))
        assertTrue(grid.accepts(1510000));assertTrue(grid.accepts(2500000))
        assertFalse(grid.accepts(5100000))
    }
    @Test fun weakAttacksCanOnlyMaintainAnExistingRhythm(){
        val grid=BeatGrid()
        repeat(5){assertFalse(grid.accepts(it*500000L,false))}
        repeat(3){assertFalse(grid.accepts(3000000L+it*500000L))}
        assertTrue(grid.accepts(4500000))
        assertFalse(grid.accepts(4780000,false))
        assertTrue(grid.accepts(5010000,false))
        assertFalse(grid.accepts(7000000,false))
    }
}
