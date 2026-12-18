package dev.vinyl

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.*
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch

class MediaControlsTest{
    @Test fun notificationCommandsAndPreviousWorkWithDemoTracks(){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext.applicationContext as Vinyl
        check(app.packageName.endsWith(".debug")&&app.api==null)
        val tracks=demoTracks()
        app.tracks=tracks.associateBy{it.id}
        runBlocking{app.db.replace(tracks,emptyList())}
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
        lateinit var engine:ExoPlayer
        lateinit var session:MediaSession
        lateinit var future:ListenableFuture<MediaController>
        instrumentation.runOnMainSync{
            engine=ExoPlayer.Builder(app).build()
            engine.volume=0f
            engine.setMediaItems(tracks.map{it.media(app)},1,0L)
            session=MediaSession.Builder(app,VinylPlayer(engine,app,scope))
                .setCallback(MediaControls(app,scope)).setMediaButtonPreferences(mediaButtons(false,false)).build()
            future=MediaController.Builder(app,session.token).buildAsync()
        }
        try{
            val controller=future.get(8,TimeUnit.SECONDS)
            fun runAction(i:Int){
                lateinit var result:ListenableFuture<SessionResult>
                instrumentation.runOnMainSync{
                    val cmd=requireNotNull(mediaButtons(false,false)[i].sessionCommand)
                    result=controller.sendCustomCommand(cmd,Bundle.EMPTY)
                }
                assertEquals(SessionResult.RESULT_SUCCESS,result.get(6,TimeUnit.SECONDS).resultCode)
            }
            runAction(0)
            assertTrue(app.tracks.getValue(tracks[1].id).favourite)
            assertTrue(runBlocking{app.db.tracks().first{it.id==tracks[1].id}.favourite})
            runAction(0)
            assertFalse(app.tracks.getValue(tracks[1].id).favourite)
            runAction(1)
            instrumentation.runOnMainSync{assertTrue(engine.shuffleModeEnabled)}
            runAction(1)
            instrumentation.runOnMainSync{
                assertFalse(engine.shuffleModeEnabled)
                engine.seekTo(15000)
                session.player.seekToPrevious()
                assertEquals(0,engine.currentMediaItemIndex)
                engine.shuffleAll(app,tracks,false)
                engine.pause()
                assertEquals(tracks.size,engine.mediaItemCount)
                assertFalse(engine.hasPreviousMediaItem())
                engine.shuffleModeEnabled=false
                engine.setMediaItem(tracks[0].media(app))
            }
            runBlocking{
                for(i in 0..2)app.db.log(Listen(song=tracks[i].id,time=10000L-i))
            }
            for(i in 1..2){
                val moved=CountDownLatch(1)
                val listener=object:Player.Listener{
                    override fun onMediaItemTransition(item:MediaItem?,reason:Int){
                        if(item?.mediaId==tracks[i].id)moved.countDown()
                    }
                }
                instrumentation.runOnMainSync{
                    engine.addListener(listener)
                    session.player.seekToPrevious()
                }
                assertTrue("Previous should walk back through history",moved.await(5,TimeUnit.SECONDS))
                instrumentation.runOnMainSync{
                    engine.removeListener(listener)
                    assertEquals(i+1,engine.mediaItemCount)
                }
            }
        }finally{
            instrumentation.runOnMainSync{
                MediaController.releaseFuture(future)
                scope.cancel()
                session.release()
                engine.release()
            }
        }
    }
}
