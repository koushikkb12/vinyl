package dev.vinyl

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class FavouriteEditsTest{
    @Test fun likeShowsBeforeSaveAndRollsBackOnFailure()=runBlocking{
        val song=demoTracks().first{!it.favourite}
        val edits=FavouriteEdits()
        try{
            edits.toggle(song){value->
                assertTrue(value)
                assertTrue(edits.liked(song))
                throw IOException("offline")
            }
            fail("Expected save error")
        }catch(_:IOException){}
        assertFalse(edits.liked(song))
    }

    @Test fun slowFirstSaveDoesNotUndoSecondTap()=runBlocking{
        var song=demoTracks().first{!it.favourite}
        val edits=FavouriteEdits()
        val saving=CompletableDeferred<Unit>()
        val first=launch(start=CoroutineStart.UNDISPATCHED){
            edits.toggle(song){value->
                saving.await()
                song=song.copy(favourite=value)
            }
        }
        assertTrue(edits.liked(song))
        edits.toggle(song){value->
            assertFalse(value)
            saving.complete(Unit)
            first.join()
            assertTrue(song.favourite)
            assertFalse(edits.liked(song))
            song=song.copy(favourite=value)
        }
        assertFalse(edits.liked(song))
    }
}
