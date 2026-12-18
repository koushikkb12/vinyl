package dev.vinyl

import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import android.os.SystemClock

class ContinuationDeviceTest{
    @Test fun skipFromSingleTrackWithoutWaitingForPlayback(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext.applicationContext as Vinyl
        check(app.packageName.endsWith(".debug")&&app.api==null)
        val tracks=demoTracks()
        app.tracks=tracks.associateBy{it.id}
        instrumentation.runOnMainSync{
            val player=ExoPlayer.Builder(app).build()
            val autoplay=AutoplayQueue(app)
            try{
                player.volume=0f
                for(shuffle in listOf(false,true)){
                    player.setMediaItem(tracks.first().media(app))
                    player.prepare()
                    player.shuffleModeEnabled=shuffle
                    repeat(3){
                        val before=player.currentMediaItem!!.mediaId
                        autoplay.update(player,true)
                        autoplay.update(player,true)
                        assertEquals(0L,player.currentPosition)
                        assertTrue(player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM))
                        assertEquals(player.currentMediaItemIndex+tracks.size,player.mediaItemCount)
                        assertEquals(tracks.size,(player.currentMediaItemIndex until player.mediaItemCount)
                            .map{player.getMediaItemAt(it).mediaId}.distinct().size)
                        player.seekToNextMediaItem()
                        assertNotEquals(before,player.currentMediaItem!!.mediaId)
                    }
                }
                player.shuffleModeEnabled=false
                autoplay.update(player,true)
                player.removeMediaItem(player.nextMediaItemIndex)
                autoplay.update(player,true)
                assertTrue(player.hasNextMediaItem())
                val manual=tracks.first{it.id!=player.getMediaItemAt(player.nextMediaItemIndex).mediaId}
                autoplay.enqueue(player,listOf(manual),false)
                autoplay.update(player,true)
                autoplay.update(player,false)
                assertEquals(manual.id,player.getMediaItemAt(player.nextMediaItemIndex).mediaId)
                player.seekToNextMediaItem()
                autoplay.update(player,true)
                player.repeatMode=Player.REPEAT_MODE_ONE
                autoplay.update(player,true)
                assertEquals(player.currentMediaItemIndex+1,player.mediaItemCount)
                assertEquals(manual.id,player.currentMediaItem!!.mediaId)
            }finally{player.release()}
        }
    }

    @Test fun fiveSuggestionsYieldToPlayNextAndManualQueueEvenWhenShuffled(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext.applicationContext as Vinyl
        check(app.packageName.endsWith(".debug")&&app.api==null)
        val demo=demoTracks()
        val library=demo+(1..5).map{demo.first().copy(id="extra-$it")}
        app.tracks=library.associateBy{it.id}
        instrumentation.runOnMainSync{
            val p=ExoPlayer.Builder(app).build()
            val auto=AutoplayQueue(app)
            try{
                for(shuffle in listOf(false,true)){
                    p.setMediaItem(demo[0].media(app))
                    p.shuffleModeEnabled=shuffle
                    auto.update(p,true)
                    assertEquals(6,p.mediaItemCount)
                    val picked=app.tracks.getValue(p.getMediaItemAt(3).mediaId)
                    val album=demo.filter{it!=picked&&it!=demo[0]}.take(2)
                    auto.enqueue(p,listOf(picked),false)
                    auto.enqueue(p,album,true)
                    auto.update(p,true)
                    assertEquals(demo[0].id,p.currentMediaItem!!.mediaId)
                    assertEquals(1,(0 until p.mediaItemCount).count{p.getMediaItemAt(it).mediaId==picked.id})
                    auto.update(p,false)
                    assertEquals(4,p.mediaItemCount)
                    for(t in album+picked){
                        p.seekToNextMediaItem()
                        assertEquals(t.id,p.currentMediaItem!!.mediaId)
                    }
                    assertFalse(p.hasNextMediaItem())
                    auto.update(p,true)
                    assertEquals(9,p.mediaItemCount)
                    p.seekToNextMediaItem()
                    auto.update(p,true)
                    assertEquals(10,p.mediaItemCount)
                }
            }finally{p.release()}
        }
    }

    @Test fun autoplayThenMixInTheSameSession(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext.applicationContext as Vinyl
        check(app.packageName.endsWith(".debug")&&app.api==null)
        val tracks=demoTracks()
        app.tracks=tracks.associateBy{it.id}
        lateinit var active:Deck
        lateinit var session:MediaSession
        lateinit var mixer:AutoMixer
        val autoplay=AutoplayQueue(app)
        fun makeDeck(staging:Boolean):Deck{
            val output=Output(app).also{it.staging=staging}
            val p=ExoPlayer.Builder(app,output).build()
            p.volume=0f
            return Deck(p,output)
        }
        fun waitFor(check:()->Boolean){
            val deadline=SystemClock.elapsedRealtime()+9000
            while(SystemClock.elapsedRealtime()<deadline){
                var done=false
                instrumentation.runOnMainSync{done=check()}
                if(done)return
                SystemClock.sleep(20)
            }
            fail("Playback did not reach expected state")
        }
        instrumentation.runOnMainSync{
            active=makeDeck(false)
            session=MediaSession.Builder(app,active.player).build()
            mixer=AutoMixer(app,{makeDeck(true)}){next->
                active=next
                next.output.staging=false
                session.setPlayer(next.player)
            }
            active.player.apply{
                setMediaItem(tracks.first().media(app),41000L)
                shuffleModeEnabled=true
                prepare();play()
            }
        }
        try{
            waitFor{active.player.isPlaying}
            instrumentation.runOnMainSync{
                val p=active.player
                autoplay.update(p,false)
                assertEquals(1,p.mediaItemCount)
                autoplay.update(p,true)
                assertEquals(tracks.size,p.mediaItemCount)
                assertEquals(1,p.nextMediaItemIndex)
                autoplay.update(p,false)
                assertEquals(1,p.mediaItemCount)
                autoplay.update(p,true)
                assertEquals(tracks.size,p.mediaItemCount)
                app.strict=true
                mixer.update(active,true)
                assertFalse(active.output.meter.enabled)
                app.strict=false
                mixer.update(active,false)
                assertFalse(active.output.meter.enabled)
            }
            waitFor{mixer.update(active,true);mixer.mixing}
            instrumentation.runOnMainSync{
                assertSame(active.player,session.player)
                assertEquals(1,active.player.currentMediaItemIndex)
                assertTrue(active.player.shuffleModeEnabled)
                assertTrue(AudioState.mixing.value)
                assertEquals(Player.STATE_READY,active.player.playbackState)
            }
            waitFor{mixer.update(active,true);active.player.currentPosition>350}
            instrumentation.runOnMainSync{
                assertTrue(mixer.mixing)
                active.player.pause()
                mixer.update(active,true)
                assertFalse(mixer.mixing)
                assertEquals(0f,active.player.volume,0f)
            }
        }finally{
            instrumentation.runOnMainSync{
                app.strict=false
                mixer.cancel(active)
                session.release()
                active.release()
            }
        }
    }
}
