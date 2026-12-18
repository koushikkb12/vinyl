package dev.vinyl

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class LibraryControlsTest{
    @Test fun clearBatchesShuffledRunsWithoutRemovingEarlierTracks(){
        val list=(0..8).toMutableList()
        val ranges=removalRanges(listOf(6,4,0,3,7,5))
        assertEquals(listOf(3..7,0..0),ranges)
        ranges.forEach{list.subList(it.first,it.last+1).clear()}
        assertEquals(listOf(1,2,8),list)
        assertEquals("71 hr 7 min",queueDuration(4267))
        assertEquals("1 hr",queueDuration(60))
    }
    private val songs=(0..23).map{i->Track("$i","Song $i","Band","Record ${i/3}","r${i/3}","a","art","pop",190,"flac",44100,16,0,1+i%3,1,1984,"",0)}
    @Test fun shuffleSongsIncludesEveryTrackExactlyOnce(){
        val indices=shuffledIndices(songs,false,Random(9))
        assertEquals(songs.indices.toList(),indices.sorted())
        assertFalse(indices.toList()==indices.sorted())
        assertTrue(shuffledIndices(emptyList(),false).isEmpty())
    }
    @Test fun albumsStayTogetherAndInTrackOrder(){
        val tracks=shuffledIndices(songs,true,Random(3)).map{songs[it]}
        assertEquals(songs.size,tracks.distinct().size)
        assertNotEquals(songs,tracks)
        for(group in tracks.chunked(3)){
            assertEquals(1,group.distinctBy{it.albumId}.size)
            assertEquals(listOf(1,2,3),group.map{it.number})
        }
    }
    @Test fun indexGroupsNumbersAndUsesFirstSongOfEachLetter(){
        val listed=listOf("24 Carat","34+35","A","Apple","blue","Z","അംശം").map{songs[0].copy(title=it)}
        assertEquals(listOf("#" to 0,"A" to 2,"B" to 4,"Z" to 5,"അ" to 6),songSections(listed))
    }
}
