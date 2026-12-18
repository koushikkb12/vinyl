package dev.vinyl

import android.os.Bundle
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.*
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

// Keep the queue in its original order so disabling shuffle restores it.
// Starting at the first shuffled index leaves every other song reachable.
internal fun shuffledIndices(tracks:List<Track>,albums:Boolean,random:Random=Random.Default):IntArray{
    if(!albums)return tracks.indices.shuffled(random).toIntArray()
    return tracks.indices.groupBy{tracks[it].albumId}.values.shuffled(random).flatten().toIntArray()
}

internal fun ExoPlayer.shuffleAll(app:Vinyl,tracks:List<Track>,albums:Boolean){
    if(tracks.isEmpty())return
    val order=shuffledIndices(tracks,albums)
    AudioState.error.value=""
    setMediaItems(tracks.map{it.media(app)},order.first(),0L)
    setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order,Random.nextLong()))
    shuffleModeEnabled=true
    prepare()
    play()
}

internal suspend fun Vinyl.toggleFavourite(id:String,desired:Boolean?=null){
    val client=api
    val catalogue=db
    favouriteLock.withLock{
        if(client!==api||catalogue!==db)return
        val saved=tracks[id]?.favourite?:return
        val newValue=desired?:!saved
        if(newValue==saved)return
        withContext(Dispatchers.IO){
            client?.request(if(newValue)"star" else "unstar","id" to id)
        }
        if(client!==api||catalogue!==db)return
        catalogue.star(id,newValue)
        if(client!==api||catalogue!==db)return
        val updated=tracks[id]?.copy(favourite=newValue)?:return
        tracks=tracks+(id to updated)
        favouriteChanges.emit(updated)
    }
}

private val like by lazy{SessionCommand("dev.vinyl.FAVOURITE",Bundle.EMPTY)}
private val mix by lazy{SessionCommand("dev.vinyl.SHUFFLE",Bundle.EMPTY)}
internal fun mediaButtons(favourite:Boolean,shuffle:Boolean)=listOf(
    CommandButton.Builder(if(favourite)CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
        .setDisplayName(if(favourite)"Unlike" else "Like").setSessionCommand(like)
        .setSlots(CommandButton.SLOT_OVERFLOW).build(),
    CommandButton.Builder(if(shuffle)CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
        .setDisplayName(if(shuffle)"Turn off shuffle" else "Shuffle").setSessionCommand(mix)
        .setSlots(CommandButton.SLOT_OVERFLOW).build()
)

internal class MediaControls(private val app:Vinyl,private val scope:CoroutineScope):MediaSession.Callback{
    override fun onConnectAsync(session:MediaSession,controller:MediaSession.ControllerInfo):ListenableFuture<MediaSession.ConnectionResult>{
        if(!session.isMediaNotificationController(controller)&&!controller.isTrusted&&controller.packageName!=app.packageName)
            return super.onConnectAsync(session,controller)
        val allowed=MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(like).add(mix).build()
        return Futures.immediateFuture(MediaSession.ConnectionResult.AcceptedResultBuilder(session,controller)
            .setAvailableSessionCommands(allowed).build())
    }
    override fun onCustomCommand(session:MediaSession,controller:MediaSession.ControllerInfo,
        customCommand:SessionCommand,args:Bundle):ListenableFuture<SessionResult>{
        val player=session.player
        when(customCommand.customAction){
            mix.customAction->{
                player.shuffleModeEnabled=!player.shuffleModeEnabled
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            like.customAction->{
                val id=player.currentMediaItem?.mediaId
                    ?:return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_INVALID_STATE))
                val result=SettableFuture.create<SessionResult>()
                scope.launch{
                    try{
                        app.toggleFavourite(id)
                        result.set(SessionResult(SessionResult.RESULT_SUCCESS))
                    }catch(e:CancellationException){throw e}
                    catch(e:Exception){
                        AudioState.error.value=safeError(e)
                        result.set(SessionResult(SessionResult.RESULT_ERROR_IO))
                    }
                }.invokeOnCompletion{if(it!=null)result.cancel(false)}
                return result
            }
            else->return super.onCustomCommand(session,controller,customCommand,args)
        }
    }
}

// System and in-app controls share queue navigation, including single-song starts.
internal class VinylPlayer(private val exo:ExoPlayer,private val app:Vinyl,
    private val scope:CoroutineScope):ForwardingPlayer(exo){
    private var lookup:Job?=null
    override fun seekToPreviousMediaItem()=seekToPrevious()
    override fun seekToPrevious(){
        lookup?.cancel()
        if(exo.hasPreviousMediaItem()){
            exo.seekToPreviousMediaItem()
            return
        }
        val item=exo.currentMediaItem?:return
        val db=app.db
        val index=exo.currentMediaItemIndex
        lookup=scope.launch{
            val rows=db.history()
            if(db!==app.db||exo.currentMediaItem?.mediaId!=item.mediaId||index!=exo.currentMediaItemIndex)return@launch
            // Going back logs another listen. Skip queued songs so repeatedly
            // pressing Previous doesn't alternate between the same two tracks.
            val queued=(0 until exo.mediaItemCount).mapTo(hashSetOf()){exo.getMediaItemAt(it).mediaId}
            val previous=rows.firstNotNullOfOrNull{row->
                if(row.song !in queued)app.tracks[row.song] else null
            }
            if(previous==null)exo.seekTo(0L)
            else{
                exo.addMediaItem(index,previous.media(app))
                exo.seekToDefaultPosition(index)
            }
        }
    }
}
