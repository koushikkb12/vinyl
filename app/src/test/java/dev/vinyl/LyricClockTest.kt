package dev.vinyl

import org.junit.Assert.*
import org.junit.Test

class LyricClockTest{
    private val lines=listOf(Cue(127,"first"),Cue(1975,"next"),Cue(4100,"last"))
    @Test fun followsTheExactCueBoundary(){
        assertEquals(-1,cueIndex(lines,126,0))
        assertEquals(0,cueIndex(lines,127,0))
        assertEquals(0,cueIndex(lines,1974,0))
        assertEquals(1,cueIndex(lines,1975,0))
        assertEquals(1,cueIndex(lines,2000,0))
    }
    @Test fun tappingAndHighlightingUseTheSameSongOffset(){
        for(offset in listOf(-100L,0L,100L)){
            val at=cueSeekTime(lines[1],offset)
            assertEquals(1975L-offset,at)
            assertEquals(1,cueIndex(lines,at,offset))
            assertEquals(0,cueIndex(lines,at-1,offset))
        }
        assertEquals(0L,cueSeekTime(lines[0],250))
    }
}

class FrameTimingTest{
    @Test fun interpolatesChunkedPlaybackPositionsAndHoldsWhenPaused(){
        val clock=LyricClock()
        fun sample(ms:Long,pos:Long,running:Boolean=true)=clock.sample(ms*1_000_000L,pos,running)
        assertEquals(5000L,sample(0,5000))
        for(frame in 1L..59L)assertEquals(5000L+16*frame,sample(16*frame,5000))
        assertEquals(6000L,sample(1000,6000))
        assertEquals(6000L,sample(1016,6000,false))
        assertEquals(6000L,sample(1280,6000,false))
        assertEquals(4200L,sample(1296,4200))
        assertEquals(58000L,sample(1312,58000))
        assertEquals(58000L,sample(1850,58000))
    }
    @Test fun sweepUsesTheWholeWordAndEndsAtTheNextCue(){
        val positions=(0L..1000L step 16).map{wordProgress(it,0,1000,1800)}
        assertTrue(positions.zipWithNext().all{(a,b)->b>a})
        assertEquals(.5f,wordProgress(500,0,1000,1800),.001f)
        assertEquals(1f,wordProgress(900,600,null,900),0f)
        assertEquals(0f,wordProgress(125,600,null,900),0f)
        assertEquals(1f,wordProgress(2400,600,null,99999),0f)
    }
}
