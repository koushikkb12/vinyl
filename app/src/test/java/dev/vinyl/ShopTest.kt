package dev.vinyl

import org.junit.Assert.*
import org.junit.Test

class ShopTest {
    @Test fun freeWalkStaysInsideAisle(){
        for(x in -3..13) for(y in -3..13) {
            val foot=aisle(x/10f,y/10f)
            assertTrue(foot.y in .455f.. .828f)
            assertTrue(foot.x in .425f.. .626f)
            if(foot.y>.68f)assertTrue(foot.x>=.45f)
            assertEquals(-1,foot.shelf)
        }
    }
    @Test fun stepsMatchDistanceAndLandAtDestinations(){
        val origin=Stop(.5f,.69f)
        val short=Stride(origin,stands[1],.46f)
        val long=Stride(origin,stands[3],.46f)
        assertTrue(long.steps>short.steps)
        assertTrue(long.time(false)>short.time(false))
        assertTrue(long.time(false)>long.time(true))
        assertEquals(0,Stride(origin,origin,.46f).time(false))
        for(stop in stands){
            val path=Stride(origin,stop,.46f)
            assertEquals(stop.x,path.at(1f).x,.0001f)
            assertEquals(stop.y,path.at(1f).y,.0001f)
        }
    }
    @Test fun retargetStartsAtCurrentFootPosition(){
        val first=Stride(stands[2],stands[1],.47f)
        val mid=first.at(.43f)
        val next=Stride(mid,stands[3],.47f)
        assertEquals(mid,next.at(0f))
    }
    @Test fun dailyCrateBringsBackOlderFamiliarRecords(){
        val records=(0..35).map{Record(listOf(demoTracks().first().copy(albumId="r$it",id="s$it",plays=if(it<32)1 else 0)))}
        val history=listOf(Listen(song="s1",time=10000),Listen(song="s3",time=12000))
        val picks=rediscover(records,history,22L)
        assertEquals(24,picks.distinctBy{it.id}.size)
        assertTrue(picks.none{it.id in listOf("r1","r3")||it.first.plays==0})
        assertEquals(picks,rediscover(records,history,22L))
        assertNotEquals(picks,rediscover(records,history,23L))
        assertTrue(rediscover(emptyList(),emptyList(),0L).isEmpty())
    }
}
