package dev.vinyl

import org.junit.Assert.*
import org.junit.Test
import androidx.compose.ui.geometry.Rect

class PlayerOverlayTest {
    @Test fun upwardDragTracksTheFingerInBothDirections(){
        val bounds=PlayerBounds()
        bounds.bar=androidx.compose.ui.geometry.Rect(0f,2000f,1080f,2200f)
        bounds.pull(-500f)
        assertEquals(.25f,bounds.amount,0.0001f)
        bounds.pull(250f)
        assertEquals(.125f,bounds.amount,0.0001f)
        bounds.pull(500f)
        assertEquals(0f,bounds.amount,0f)
        bounds.pull(-3000f)
        assertEquals(1f,bounds.amount,0f)
    }
    @Test fun smallPullReturnsToThePlayer(){
        assertFalse(dismissPlayer(48f,0f,800f,1f))
        assertFalse(dismissPlayer(2f,1250f,800f,1f))
        assertFalse(dismissPlayer(150f,-900f,800f,1f))
    }
    @Test fun swipeOrFlickDismissesAtDifferentDensities(){
        for(d in listOf(1f,2f,3.5f)){
            assertTrue(dismissPlayer(130f*d,0f,900f*d,d))
            assertTrue(dismissPlayer(30f*d,1100f*d,900f*d,d))
            assertTrue(dismissPlayer(86f*d,0f,340f*d,d))
        }
    }
    @Test fun pausedCoverMovesContinuouslyToHeaderWithoutExpanding(){
        val large=Rect(10f,40f,410f,440f)
        val header=Rect(50f,20f,99f,69f)
        val thumb=Rect(24f,580f,59f,615f)
        fun frame(detail:Float,open:Float=1f)=coverFrame(large,header,thumb,.91f,detail,open)
        assertEquals(364f,frame(0f).width,.01f)
        assertEquals(thumb,frame(0f,0f))
        assertEquals(49f,frame(1f).width,.001f)
        for(i in 1..100)assertTrue(frame(i/100f).width<frame((i-1)/100f).width)
    }
}
