package dev.vinyl

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProviderTest {
    private val song=Track("id","First Light","Ada; Leo","Night","al","a","art","pop",190,"flac",44100,16,0,1,1,1984,"",0)
    @Test fun collectionQualityUsesEveryTrack(){
        val lossless=song.copy(rate=48000,bits=16)
        val hifi=lossless.copy(bits=24)
        assertEquals("Lossless",qualityTitle(listOf(lossless)))
        assertEquals("Hi-Res Lossless",qualityTitle(listOf(hifi)))
        assertEquals("Hi-Res Lossless",qualityTitle(listOf(hifi.copy(rate=44100))))
        assertEquals("Lossless",qualityTitle(listOf(lossless.copy(rate=96000))))
        assertEquals("High Quality",qualityTitle(listOf(hifi.copy(codec="aac",kbps=320))))
        assertEquals("Lossless",qualityTitle(listOf(hifi,lossless)))
        assertEquals("Mixed quality",qualityTitle(listOf(lossless,song.copy(codec="mp3",kbps=320))))
        assertTrue(lossless.quality.endsWith("48 kHz"))
    }
    @Test fun enhancedLyrics(){
        val cue=parseLrc("[00:01.00][00:03.00]<00:01.00>red <00:01.50>sky").last()
        assertEquals("red sky",cue.line)
        assertEquals(Word(3500,4,7),cue.words.last())
    }
    @Test fun syllablesAndMixedText(){
        val xml="""<tt><body><p begin="00:00:01.25"><span begin="1.25s">one</span> &amp; <span begin="2300ms">two</span></p></body></tt>"""
        val row=parseTtml(xml).single()
        assertEquals("one & two",row.line)
        assertEquals(1250L,row.start)
        assertEquals(Word(2300,6,9),row.words.last())
        val result=LyricsMatch(listOf(row),"Unison","v","user","author")
        assertEquals(result,LyricsMatch.decode(result.encode()))
        assertTrue(runCatching{parseTtml("<!DOCTYPE tt><tt/>")}.isFailure)
    }
    @Test fun qrcXml(){
        val row=parseQrc("""<QrcInfos><Lyric_1 LyricContent="[1234,1000]text(1234,1000)"/></QrcInfos>""").single()
        assertEquals("text",row.line)
        assertEquals(Word(1234,0,4),row.words.single())
    }
    @Test fun matchDurationArtistAndVersion(){
        val data=JSONObject().put("trackName",song.title).put("artistName","Ada").put("duration",191.3)
        assertTrue(matchesRecording(song,data))
        assertFalse(matchesRecording(song,data.put("duration",201)))
        assertFalse(matchesRecording(song,data.put("duration",190).put("artistName","Another")))
        assertFalse(matchesRecording(song,data.put("artistName","Ada").put("trackName","First Light (Live)")))
    }
    @Test fun ageAndProfile(){
        assertEquals(0f,sleeveAge(0,2026),0f)
        assertEquals(0f,sleeveAge(2026,2026),0f)
        assertTrue(sleeveAge(1981,2026)>sleeveAge(2000,2026))
        assertEquals("Good morning",greeting(11))
        assertEquals("Good afternoon",greeting(12))
        assertEquals("Good evening",greeting(18))
        assertEquals("Alex",displayName("","alex.b@example.org"))
        assertEquals("Alex B",displayName(" Alex B ","other"))
    }
    @Test fun serverIdentity(){
        val s=Server("https://example.org/music/","alex","a",false,false)
        assertEquals(s.identity,s.copy(secret="b").identity)
        assertNotEquals(s.identity,s.copy(user="b").identity)
        assertNotEquals(s.identity,s.copy(url="https://example.org/other").identity)
        assertNotEquals(s.copy(key=true).identity,s.copy(key=true,secret="b").identity)
    }

    @Test fun yrcKeepsSyllableOffsets(){
        val cue=parseYrc("[1000,900](1000,450,0)red (1450,450,0)sky").single()
        assertEquals(Cue(1000,"red sky",listOf(Word(1000,0,4),Word(1450,4,7))),cue)
    }
}
