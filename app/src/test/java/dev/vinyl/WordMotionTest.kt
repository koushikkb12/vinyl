package dev.vinyl

import org.junit.Assert.*
import org.junit.Test

class WordMotionTest{
    @Test fun focusPassesBetweenWordsOnThePlayerClock(){
        val times=listOf(150L,600L,1100L)
        assertEquals(0f,wordFocus(149,times,0),0f)
        assertEquals(1f,wordFocus(600,times,0),0f)
        assertEquals(.5f,wordFocus(670,times,0),.001f)
        assertEquals(.5f,wordFocus(670,times,1),.001f)
        assertEquals(1f,wordFocus(750,times,1),0f)
        assertEquals(0f,wordFocus(750,times,0),0f)
        assertEquals(1f,wordFocus(1500,times,2),0f)
        assertEquals(1f,wordFocus(500,times,0),0f)
    }
    @Test fun rapidWordsAndMissingTiming(){
        val times=listOf(120L,200L,275L)
        assertEquals(1f,wordFocus(175,times,0),.001f)
        assertEquals(1f,wordFocus(250,times,1),.001f)
        assertTrue(lyricRuns(Cue(0,"Untimed")).isEmpty())
        assertTrue(lyricRuns(Cue(0,"bad",listOf(Word(0,-1,42)))).isEmpty())
    }
    @Test fun preservesTamilGraphemesAndSpaces(){
        val line="நீ என் இசை"
        val words=listOf(Word(100,0,2),Word(110,1,2),Word(400,2,6),Word(820,7,line.length))
        val runs=lyricRuns(Cue(100,line,words))
        assertEquals(listOf("நீ ","என் ","இசை"),runs.map{line.substring(it.from,it.to)})
        assertEquals(listOf(100L,400L,820L),runs.map{it.start})
    }
}
