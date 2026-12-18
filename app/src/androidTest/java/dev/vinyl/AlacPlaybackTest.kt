package dev.vinyl

import android.content.Context
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class AlacPlaybackTest {
    @Test fun stereo16()=verify(16,44100)
    @Test fun stereo24()=verify(24,48000)

    private fun verify(bits:Int,hz:Int){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val app=instrumentation.targetContext.applicationContext as Vinyl
        val assets=instrumentation.context.assets
        val file=File(app.cacheDir,"test-$bits.m4a")
        assets.open("stereo-$bits.m4a").use{input->file.outputStream().use{input.copyTo(it)}}
        val bytes=file.readBytes()
        val inspected=inspectMp4(bytes.size.toLong()){at,len->
            bytes.copyOfRange(at.toInt(),at.toInt()+len)
        }
        assertEquals(AudioInfo("alac",bits,hz),inspected)
        val expected=assets.open("stereo-$bits.sha256").bufferedReader().use{it.readText().trim()}
        val sha=MessageDigest.getInstance("SHA-256")
        val end=CountDownLatch(1)
        var problem:PlaybackException?=null
        lateinit var player:ExoPlayer
        lateinit var factory:Output
        instrumentation.runOnMainSync{
            factory=object:Output(app){
                override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink{
                    val sink=super.buildAudioSink(context,enableFloatOutput,enableAudioTrackPlaybackParams)
                    return object:ForwardingAudioSink(sink){
                        override fun handleBuffer(buffer:ByteBuffer,presentationTimeUs:Long,encodedAccessUnitCount:Int):Boolean{
                            val before=buffer.asReadOnlyBuffer()
                            val accepted=super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
                            before.limit(buffer.position())
                            sha.update(before)
                            return accepted
                        }
                    }
                }
            }
            player=ExoPlayer.Builder(app,factory).build()
            player.volume=0f
            player.addListener(object:Player.Listener{
                override fun onPlaybackStateChanged(state:Int){if(state==Player.STATE_ENDED)end.countDown()}
                override fun onPlayerError(error:PlaybackException){problem=error;end.countDown()}
            })
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            player.prepare();player.play()
        }
        try{
            assertTrue("Decoder timed out",end.await(12,TimeUnit.SECONDS))
            problem?.let{throw it}
            assertEquals(hz,factory.hz)
            assertEquals(bits,depth(factory.encoding))
            assertEquals(expected,sha.digest().joinToString(""){"%02x".format(it)})
        }finally{
            instrumentation.runOnMainSync{player.release();factory.haptics.close()}
            file.delete()
        }
    }
}
