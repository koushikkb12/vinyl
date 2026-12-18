package dev.vinyl

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.*
import android.net.Uri
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.Timeline
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.audio.*
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.common.Format
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.*
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.datastore.preferences.core.stringPreferencesKey
import java.util.concurrent.ConcurrentHashMap

fun Track.media(app:Vinyl,automatic:Boolean=false):MediaItem {
    val local=demo && app.api==null
    val uri=if(local)"android.resource://${app.packageName}/${resource()}"
        else "https://vinyl.invalid/track/${Uri.encode(id)}"
    val picture=Uri.Builder().scheme("vinyl-art").authority("cover").appendPath(id).build()
    return MediaItem.Builder().setMediaId(id).setUri(uri).setMediaMetadata(MediaMetadata.Builder()
        .setTitle(title).setArtist(artist).setAlbumArtist(albumArtist).setAlbumTitle(album)
        .setTrackNumber(number.takeIf{it>0}).setDurationMs(seconds.takeIf{it>0}?.times(1000L))
        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setIsPlayable(true).setIsBrowsable(false)
        .apply{if(automatic)setExtras(android.os.Bundle().apply{putBoolean(AUTOPLAY,true)})}
        .setArtworkUri(picture).build()).build()
}

enum class OutputKind { Phone, Headphones, WiredBuds, WirelessBuds, Usb, Bluetooth, Speaker, Display, Other }
fun outputKind(type:Int):OutputKind=when(type){
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE,
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE->OutputKind.Phone
    AudioDeviceInfo.TYPE_WIRED_HEADSET,AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_BLE_HEADSET,AudioDeviceInfo.TYPE_USB_HEADSET->OutputKind.Headphones
    AudioDeviceInfo.TYPE_USB_DEVICE,AudioDeviceInfo.TYPE_USB_ACCESSORY->OutputKind.Usb
    AudioDeviceInfo.TYPE_BLE_SPEAKER->OutputKind.Speaker
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_BROADCAST->OutputKind.Bluetooth
    AudioDeviceInfo.TYPE_HDMI,AudioDeviceInfo.TYPE_HDMI_ARC,AudioDeviceInfo.TYPE_HDMI_EARC->OutputKind.Display
    else->OutputKind.Other
}
data class Signal(
    val song:String?=null, val device:String="Android output", val kind:OutputKind=OutputKind.Other,
    val verified:Boolean=false, val exact:Boolean=false, val wireless:Boolean=false,
    val mime:String?=null, val bits:Int?=null, val rate:Int=0,
    val decoderRate:Int=0, val encoding:Int=0, val channels:Int=0,
    val trackRate:Int=0, val outputEncoding:Int=0, val musicRate:Int=0
)
object AudioState {
    val signal=MutableStateFlow(Signal())
    val mixing=MutableStateFlow(false)
    val hapticsActive=MutableStateFlow(false)
    val error=MutableStateFlow("")
    val originals=ConcurrentHashMap.newKeySet<String>()
    var service:ListeningService?=null
    var until=0L
    var stopAtEnd=false
}

fun originalResponse(size:Long,actual:Long,range:String?,mime:String):Boolean {
    if(size<=0||!(mime.startsWith("audio/")||mime=="application/octet-stream"||mime=="application/ogg"))return false
    return (range?.substringAfterLast('/')?.toLongOrNull()?:actual)==size
}

private fun source(app:Vinyl):DefaultMediaSourceFactory{
    // Session metadata, logs and playlists only ever see opaque local identifiers.
    val net=http.newBuilder().addInterceptor { chain->
        val request=chain.request()
        if(request.url.host!="vinyl.invalid")throw IOException("Unrecognised source")
        val id=request.url.pathSegments.last()
        val track=app.tracks[id]?:throw IOException("Missing track")
        val url=app.api?.server?.endpoint("stream","id" to id,"format" to "raw")?:throw IOException("Disconnected")
        val response=chain.proceed(request.newBuilder().url(url).build())
        val mime=response.body.contentType()?.toString()?.substringBefore(';').orEmpty()
        if(response.isSuccessful && originalResponse(track.size,response.body.contentLength(),response.header("Content-Range"),mime))
            AudioState.originals.add(id)
        else{
            AudioState.originals.remove(id)
            if(app.strict||mime.contains("json")||mime.contains("xml")||mime.startsWith("text/")){
                response.close();throw IOException("Cannot verify source")
            }
        }
        response
    }.build()
    return DefaultMediaSourceFactory(DefaultDataSource.Factory(app,OkHttpDataSource.Factory(net)))
}
fun depth(encoding:Int)=when(encoding){
    AudioFormat.ENCODING_PCM_16BIT->16
    AudioFormat.ENCODING_PCM_24BIT_PACKED->24
    AudioFormat.ENCODING_PCM_32BIT->32
    else->0
}
// Media3's FLAC initialization data starts with fLaC and the 34-byte
// STREAMINFO block. Never infer precision from a file extension or bitrate.
internal fun flacBits(data:ByteArray?):Int?{
    if(data==null || data.size<42 || data[0]!=102.toByte() || data[1]!=76.toByte() ||
        data[2]!=97.toByte() || data[3]!=67.toByte() || data[4].toInt() and 127!=0 ||
        data[5].toInt()!=0 || data[6].toInt()!=0 || data[7].toInt()!=34)return null
    return 1+((data[20].toInt() and 1) shl 4)+((data[21].toInt() and 255) ushr 4)
}
private fun Format.integerFlac() = sampleMimeType=="audio/flac" && flacBits(initializationData.firstOrNull())==16

internal open class Output(val app:Vinyl):DefaultRenderersFactory(app){
    override fun buildAudioRenderers(context:Context,extensionRendererMode:Int,selector:MediaCodecSelector,
        fallback:Boolean,sink:AudioSink,handler:android.os.Handler,listener:AudioRendererEventListener,
        out:ArrayList<Renderer>){
        out.add(AlacRenderer(handler,listener,sink))
        out.add(object:MediaCodecAudioRenderer(context,codecAdapterFactory,selector,fallback,handler,listener,sink){
            override fun getMediaFormat(format:Format,mime:String,maxInputSize:Int,rate:Float):MediaFormat{
                val config=super.getMediaFormat(format,mime,maxInputSize,rate)
                if(format.integerFlac())config.setInteger(MediaFormat.KEY_PCM_ENCODING,AudioFormat.ENCODING_PCM_16BIT)
                return config
            }
            override fun canReuseCodec(info:MediaCodecInfo,old:Format,new:Format,canReuse:Boolean):DecoderReuseEvaluation{
                if(old.integerFlac()!=new.integerFlac())return DecoderReuseEvaluation(info.name,old,new,
                    DecoderReuseEvaluation.REUSE_RESULT_NO,DecoderReuseEvaluation.DISCARD_REASON_AUDIO_ENCODING_CHANGED)
                return super.canReuseCodec(info,old,new,canReuse)
            }
        })
    }
    val haptics=MusicHaptics(app)
    val meter=MixMeter()
    @Volatile var staging=false
    val am=app.getSystemService(AudioManager::class.java)
    val attr=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    @Volatile var track:AudioTrack?=null
    @Volatile var usb:AudioDeviceInfo?=null
    @Volatile var directActive=false
    @Volatile var encoding=0
    @Volatile var hz=0
    @Volatile var id=""
    fun clear(){
        val d=usb
        usb=null
        if(d!=null&&Build.VERSION.SDK_INT>=34)runCatching{am.clearPreferredMixerAttributes(attr,d)}
    }
    fun ready():Boolean{
        val d=usb?:return false
        if(Build.VERSION.SDK_INT<34)return false
        return runCatching{
            val m=am.getPreferredMixerAttributes(attr,d)
            m?.mixerBehavior==AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                m.format.sampleRate==hz&&m.format.encoding==encoding &&
                am.getAudioDevicesForAttributes(attr).singleOrNull()?.id==d.id
        }.getOrDefault(false)
    }
    fun refresh(song:String?,input:Format?){
        val out=track?.takeIf{it.state==AudioTrack.STATE_INITIALIZED}
        val route=out?.routedDevice
        // A paused track can report no routedDevice. The intended media route
        // is useful for the icon but never evidence for bit-perfect playback.
        val display=route?:if(Build.VERSION.SDK_INT>=33)
            runCatching{am.getAudioDevicesForAttributes(attr).singleOrNull()}.getOrNull() else null
        val device=outputRoute(display?.type?:AudioDeviceInfo.TYPE_UNKNOWN,display?.productName?.toString().orEmpty(),Build.MODEL)
        val src=song?.let{app.tracks[it]}
        val original=src!=null&&((app.api==null&&src.demo)||src.id in AudioState.originals)
        val active=id==song&&original&&directActive&&route!=null&&route.id==usb?.id&&out.sampleRate==hz&&out.audioFormat==encoding&&
            out.playState==AudioTrack.PLAYSTATE_PLAYING&&ready()
        // AudioTrack.sampleRate describes our input. Android reports its music
        // stream rate separately. Neither proves the DAC's final clock.
        val native=if(out==null||active)0 else runCatching{
            AudioTrack.getNativeOutputSampleRate(AudioManager.STREAM_MUSIC)
        }.getOrDefault(0)
        AudioState.signal.value=Signal(
            song=song,device=device.name,kind=device.kind,
            verified=original,exact=active,wireless=device.wireless,
            mime=input?.sampleMimeType,bits=if(input?.sampleMimeType=="audio/flac")
                flacBits(input.initializationData.firstOrNull()) else if(input?.sampleMimeType=="audio/alac")AlacRenderer.config(input)?.bits else null,
            rate=input?.sampleRate?:0,decoderRate=if(out!=null)hz else 0,
            encoding=encoding,channels=out?.channelCount?:0,trackRate=out?.sampleRate?:0,
            outputEncoding=out?.audioFormat?:0,musicRate=native)
    }
    override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink {
        val provider=DefaultAudioSink.AudioTrackProvider { config,attrs,session,ctx ->
            val t=DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config,attrs,session,ctx)
            track=t
            usb?.let{t.preferredDevice=it}
            t
        }
        val sink=DefaultAudioSink.Builder(context).setEnableFloatOutput(true)
            .setAudioTrackProvider(provider).build()
        return object:ForwardingAudioSink(sink) {
            var current:androidx.media3.common.Format?=null
            private var direct:AudioTrack?=null
            private var running=false
            private var origin=AudioSink.CURRENT_POSITION_NOT_SET
            private var bytes=0L
            private var drained=false
            private var gain=1f
            private var retrying=false

            private fun resetBeats(){
                retrying=false
                haptics.reset()
                meter.reset()
            }

            private fun closeDirect(){
                directActive=false
                direct?.let{t->
                    if(track===t)track=null
                    t.release()
                }
                direct=null
                origin=AudioSink.CURRENT_POSITION_NOT_SET
                bytes=0
                drained=false
                clear()
            }
            private fun createDirect(device:AudioDeviceInfo):AudioTrack?{
                val stereo=AudioFormat.CHANNEL_OUT_STEREO
                val min=AudioTrack.getMinBufferSize(hz,stereo,encoding)
                if(min<=0)return null
                val format=AudioFormat.Builder().setSampleRate(hz).setEncoding(encoding).setChannelMask(stereo).build()
                val t=runCatching{AudioTrack.Builder().setAudioAttributes(attr).setAudioFormat(format)
                    .setBufferSizeInBytes(min*4).setTransferMode(AudioTrack.MODE_STREAM).build()}.getOrNull()?:return null
                if(t.state!=AudioTrack.STATE_INITIALIZED||!t.setPreferredDevice(device)||t.sampleRate!=hz||
                    t.audioFormat!=encoding||!ready()){
                    t.release()
                    return null
                }
                return t
            }
            override fun configure(config:AudioSink.AudioSinkConfig){
                val f=config.format
                resetBeats()
                current=f
                closeDirect()
                encoding=f.pcmEncoding;hz=f.sampleRate
                id=runCatching{
                    val tl=config.timeline!!
                    val period=tl.getPeriodByUid(config.mediaPeriodId!!.periodUid,Timeline.Period())
                    tl.getWindow(period.windowIndex,Timeline.Window()).mediaItem.mediaId
                }.getOrDefault("")
                val s=app.tracks[id]
                val exactSource=when{
                    f.codecs=="alac"->f.sampleMimeType=="audio/raw"&&depth(encoding) in listOf(16,24,32)
                    s!=null&&s.codec.lowercase() in listOf("flac","wav")->s.bits==depth(encoding)&&s.bits>0&&s.rate==hz
                    else->false
                }
                if(!staging&&Build.VERSION.SDK_INT>=34&&s!=null&&exactSource&&f.channelCount==2&&
                    (id in AudioState.originals||(s.demo&&app.api==null))){
                    runCatching{
                        val device=am.getAudioDevicesForAttributes(attr).single()
                        val mixer=am.getSupportedMixerAttributes(device).first{
                            it.mixerBehavior==AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                                it.format.encoding==encoding&&it.format.sampleRate==hz&&
                                it.format.channelMask==AudioFormat.CHANNEL_OUT_STEREO
                        }
                        if(am.setPreferredMixerAttributes(attr,device,mixer))usb=device
                    }
                }
                // Bypass DefaultAudioSink's integer-to-float conversion only on a
                // matching stereo USB route. The decoder must already emit exact PCM.
                val out=usb?.let{createDirect(it)}
                if(out!=null){
                    super.flush()
                    direct=out;track=out;directActive=true
                    if(running)out.play()
                }else{
                    clear()
                    if(app.strict)throw AudioSink.ConfigurationException("Exact USB route unavailable",f)
                    super.configure(config)
                }
            }
            override fun play(){
                running=true
                direct?.play()?:super.play()
            }
            override fun pause(){
                running=false
                direct?.pause()?:super.pause()
            }
            override fun setVolume(volume:Float){
                gain=volume
                super.setVolume(volume)
            }
            override fun handleBuffer(buffer:ByteBuffer,presentationTimeUs:Long,encodedAccessUnitCount:Int):Boolean{
                // Partial AudioTrack writes retry the same input. Analyse each buffer once.
                if(!retrying)current?.let{format->
                    meter.observe(buffer,encoding,format.channelCount,hz)
                    haptics.observe(buffer,presentationTimeUs,hz,format.channelCount,encoding)
                }
                val accepted=writeAudio(buffer,presentationTimeUs,encodedAccessUnitCount)
                retrying=!accepted
                return accepted
            }
            private fun writeAudio(buffer:ByteBuffer,presentationTimeUs:Long,encodedAccessUnitCount:Int):Boolean{
                val t=direct
                if(t==null&&!app.strict)return super.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
                if(t==null||gain!=1f||!ready()||t.routedDevice?.let{it.id!=usb?.id}==true){
                    directActive=false
                    throw AudioSink.WriteException(AudioTrack.ERROR_INVALID_OPERATION,current!!,false)
                }
                if(origin==AudioSink.CURRENT_POSITION_NOT_SET)origin=presentationTimeUs
                val written=t.write(buffer,buffer.remaining(),AudioTrack.WRITE_NON_BLOCKING)
                if(written<0)throw AudioSink.WriteException(written,current!!,false)
                bytes+=written
                return !buffer.hasRemaining()
            }
            private fun played(t:AudioTrack)=t.playbackHeadPosition.toLong() and 0xffffffffL
            override fun getCurrentPositionUs(sourceEnded:Boolean):Long{
                val t=direct
                val at=if(t==null)super.getCurrentPositionUs(sourceEnded)
                    else if(origin==AudioSink.CURRENT_POSITION_NOT_SET)origin else origin+played(t)*1000000L/hz
                if(running)haptics.advance(at)
                return at
            }
            override fun hasPendingData():Boolean{
                val t=direct?:return super.hasPendingData()
                return played(t)*(depth(encoding)/8)*2<bytes
            }
            override fun playToEndOfStream(){
                if(direct!=null)drained=true else super.playToEndOfStream()
            }
            override fun isEnded()=if(direct!=null)drained&&!hasPendingData() else super.isEnded()
            override fun flush(){
                resetBeats()
                val t=direct
                if(t==null)super.flush() else {
                    t.pause();t.flush();bytes=0;drained=false
                    origin=AudioSink.CURRENT_POSITION_NOT_SET
                    if(running)t.play()
                }
            }
            override fun reset(){resetBeats();closeDirect();running=false;track=null;super.reset()}
            override fun release(){resetBeats();closeDirect();track=null;super.release()}
        }
    }
}

class ListeningService:MediaSessionService(){
    private lateinit var session:MediaSession
    private val app get()=application as Vinyl
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private lateinit var active:Deck
    private lateinit var mixer:AutoMixer
    private lateinit var listener:Player.Listener
    val engine get()=active.player
    private val output get()=active.output
    private var autoplay=false
    internal val continuation by lazy{AutoplayQueue(app)}
    private var automix=false
    private var haptics=false
    private var level=2
    private var shift=0

    private fun deck(staging:Boolean):Deck{
        val factory=Output(app).also{it.staging=staging}
        val player=ExoPlayer.Builder(this,factory).setMediaSourceFactory(source(app)).build()
        player.setHandleAudioBecomingNoisy(true)
        player.setAudioAttributes(androidx.media3.common.AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),!staging)
        return Deck(player,factory)
    }
    private fun updateButtons(){
        val favourite=app.tracks[engine.currentMediaItem?.mediaId]?.favourite==true
        session.setMediaButtonPreferences(mediaButtons(favourite,engine.shuffleModeEnabled))
    }
    private fun promote(deck:Deck){
        engine.removeListener(listener)
        output.haptics.close()
        active=deck
        output.staging=false
        output.haptics.settings(haptics,level,shift)
        session.setPlayer(VinylPlayer(engine,app,scope))
        engine.addListener(listener)
        listener.onMediaItemTransition(engine.currentMediaItem,Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        listener.onIsPlayingChanged(engine.isPlaying)
        output.refresh(engine.currentMediaItem?.mediaId,engine.audioFormat)
    }
    fun timer(minutes:Int){
        AudioState.stopAtEnd=minutes<0
        AudioState.until=if(minutes>0)System.currentTimeMillis()+minutes*60000L else 0
        engine.setPauseAtEndOfMediaItems(minutes<0)
    }
    override fun onCreate(){
        super.onCreate()
        active=deck(false)
        fun refreshNext()=continuation.update(engine,autoplay&&!AudioState.stopAtEnd)
        mixer=AutoMixer(app,{deck(true)},::promote)
        scope.launch{
            app.preferences.data.collect{prefs->
                fun pref(key:String)=prefs[stringPreferencesKey(key)]
                haptics=pref(MUSIC_HAPTICS).toBoolean()
                level=pref(HAPTIC_STRENGTH)?.toIntOrNull()?:2
                shift=pref(HAPTIC_SHIFT)?.toIntOrNull()?:0
                autoplay=pref(AUTOPLAY).toBoolean()
                refreshNext()
                automix=pref(AUTOMIX).toBoolean()
                if(!automix||app.strict)mixer.cancel(active)
                output.haptics.settings(haptics,level,shift)
            }
        }
        setMediaNotificationProvider(DefaultMediaNotificationProvider(this).apply{setSmallIcon(R.drawable.ic_vinyl_media)})
        session=MediaSession.Builder(this,VinylPlayer(engine,app,scope))
            .setCallback(MediaControls(app,scope))
            .setMediaButtonPreferences(mediaButtons(false,false))
            .setBitmapLoader(CacheBitmapLoader(SystemArtwork(app,scope)))
            .setSessionActivity(PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
                .setAction(OPEN_PLAYER).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build()
        AudioState.service=this
        scope.launch{app.favouriteChanges.collect{if(engine.currentMediaItem?.mediaId==it.id)updateButtons()}}
        listener=object:Player.Listener{
            override fun onEvents(player:Player,events:Player.Events){
                if(autoplay&&events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION,Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED,Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)){
                    // Finish the playlist edit (including shuffle order) before publishing Next.
                    scope.launch(Dispatchers.Main){refreshNext()}
                }
            }
            override fun onPositionDiscontinuity(oldPosition:Player.PositionInfo,newPosition:Player.PositionInfo,reason:Int){
                mixer.cancel(active)
            }
            override fun onTimelineChanged(timeline:Timeline,reason:Int){
                if(reason==Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED&&!mixer.mixing)mixer.cancel(active)
            }
            var last:String?=null
            override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){last=null;record();updateButtons()}
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled:Boolean){mixer.cancel(active);updateButtons()}
            override fun onRepeatModeChanged(repeatMode:Int){mixer.cancel(active)}
            override fun onIsPlayingChanged(isPlaying:Boolean){
                if(!isPlaying&&mixer.mixing)mixer.cancel(active)
                output.haptics.playing(isPlaying);record()
            }
            override fun onPlayWhenReadyChanged(playWhenReady:Boolean,reason:Int){
                if(!playWhenReady&&AudioState.stopAtEnd&&reason==Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)timer(0)
            }
            private fun record(){
                val song=engine.currentMediaItem?.mediaId?:return
                if(engine.isPlaying&&last!=song){
                    last=song
                    scope.launch {app.db.log(Listen(song=song))}
                }
            }
            override fun onPlayerError(error:PlaybackException){
                AudioState.error.value=if(app.strict)"Strict playback needs a verified original and matching USB output."
                    else "Playback failed · "+error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_',' ')
            }
        }
        engine.addListener(listener)
        scope.launch{
            while(isActive){
                // Sync can finish without a player event. Avoid walking a live queue every mixer tick.
                if(autoplay&&(AudioState.stopAtEnd||!engine.hasNextMediaItem()))refreshNext()
                delay(mixer.update(active,automix))
            }
        }
        scope.launch{
            while(isActive){
                if(AudioState.until in 1..System.currentTimeMillis()){engine.pause();timer(0)}
                output.refresh(engine.currentMediaItem?.mediaId,engine.audioFormat)
                delay(if(engine.isPlaying)500 else 1600)
            }
        }
    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo)=session
    override fun onDestroy(){
        scope.cancel()
        AudioState.service=null
        AudioState.signal.value=Signal()
        engine.removeListener(listener)
        mixer.cancel(active)
        session.release()
        active.release()
        super.onDestroy()
    }
}
