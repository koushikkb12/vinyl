package dev.vinyl

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.random.Random

internal const val AUTOPLAY="Autoplay"
internal const val AUTOMIX="AutoMix"

// Keep the recommendation local. Prefer a different album and a similar genre,
// and rotate away from recent suggestions when the entire library is queued.
internal fun autoplayChoice(current:Track,library:Collection<Track>,queued:Set<String>,
                            recent:List<String>,random:Random=Random.Default,blocked:Set<String> = emptySet()):Track?{
    val alternatives=library.filter{it.id!=current.id&&it.id !in blocked}
    val fresh=alternatives.filterNot{it.id in queued}
    val pool=if(fresh.isNotEmpty())fresh else {
        val avoid=recent.takeLast(min(24,(alternatives.size-1).coerceAtLeast(0))).toSet()
        alternatives.filterNot{it.id in avoid}
    }
    fun rank(t:Track):Int{
        val sameGenre=current.genre.isNotBlank()&&current.genre!="Other"&&current.genre.equals(t.genre,true)
        return (if(t.albumId!=current.albumId)5 else 0)+(if(sameGenre)3 else 0)+
            (if(t.artist==current.artist)2 else 0)+(if(t.favourite)1 else 0)
    }
    return pool.sortedByDescending(::rank).take(6).randomOrNull(random)
}

internal const val AUTOPLAY_COUNT=5

// Capture the actual listening order before editing a shuffled playlist.
// Media3 otherwise inserts new songs at random, even for Play next.
private fun ExoPlayer.playOrder():List<Int>{
    if(!shuffleModeEnabled)return (0 until mediaItemCount).toList()
    val timeline=currentTimeline
    return generateSequence(timeline.getFirstWindowIndex(true)){index->
        timeline.getNextWindowIndex(index,Player.REPEAT_MODE_OFF,true)
    }.takeWhile{it!=C.INDEX_UNSET}.toList()
}

private fun ExoPlayer.insertOrdered(index:Int,items:List<MediaItem>,order:List<Int>,position:Int){
    if(items.isEmpty())return
    addMediaItems(index,items)
    if(!shuffleModeEnabled)return
    val updated=order.mapTo(arrayListOf()){if(it>=index)it+items.size else it}
    updated.addAll(position,(index until index+items.size).toList())
    setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(updated.toIntArray(),Random.nextLong()))
}

internal class AutoplayQueue(private val app:Vinyl){
    private val recent=ArrayDeque<String>()
    private var space=app.space
    // Identical tracks can also be added by hand. Only withdraw our own items.
    private val pending=java.util.Collections.newSetFromMap(java.util.IdentityHashMap<MediaItem,Boolean>())
    private fun automatic(player:ExoPlayer,index:Int)=player.getMediaItemAt(index) in pending

    fun enqueue(player:ExoPlayer,tracks:List<Track>,next:Boolean){
        if(tracks.isEmpty())return
        val ids=tracks.mapTo(hashSetOf()){it.id}
        val order=player.playOrder()
        val after=order.indexOf(player.currentMediaItemIndex)+1
        val upcoming=order.drop(after)
        val duplicates=upcoming.filter{automatic(player,it)&&player.getMediaItemAt(it).mediaId in ids}
        val firstAuto=upcoming.firstOrNull{automatic(player,it)}
        val index=if(next)afterIndex(player) else firstAuto?:player.mediaItemCount
        val position=if(next)after else firstAuto?.let{order.indexOf(it)}?:order.size
        player.insertOrdered(index,tracks.map{it.media(app)},order,position)
        for(i in duplicates.sortedDescending()){
            val moved=if(i>=index)i+tracks.size else i
            pending.remove(player.getMediaItemAt(moved))
            player.removeMediaItem(moved)
        }
    }

    private fun afterIndex(player:ExoPlayer)=(player.currentMediaItemIndex+1).coerceIn(0,player.mediaItemCount)

    fun update(player:ExoPlayer,enabled:Boolean){
        if(space!=app.space){
            recent.clear();space=app.space;pending.clear()
        }
        val allowed=enabled&&player.repeatMode==Player.REPEAT_MODE_OFF
        if(pending.isEmpty()&&(!allowed||player.hasNextMediaItem()))return
        val current=player.currentMediaItem?:run{pending.clear();return}
        // Look only at the unplayed part of the queue, even on large shuffled albums.
        val timeline=player.currentTimeline
        val upcoming=generateSequence(player.currentMediaItemIndex){i->
            timeline.getNextWindowIndex(i,Player.REPEAT_MODE_OFF,player.shuffleModeEnabled)
        }.takeWhile{it!=C.INDEX_UNSET}.drop(1).toList()
        val auto=upcoming.filter{automatic(player,it)}
        pending.clear()
        if(!allowed){
            for(range in removalRanges(auto))player.removeMediaItems(range.first,range.last+1)
            return
        }
        auto.forEach{pending.add(player.getMediaItemAt(it))}
        // Do not change an album or user queue until its last song is reached.
        if(auto.size!=upcoming.size||auto.size>=AUTOPLAY_COUNT)return
        val library=app.tracks
        if(library.size<2||auto.size>=library.size-1)return
        val song=library[current.mediaId]?:return
        val blocked=pending.mapTo(hashSetOf()){it.mediaId}
        blocked.add(song.id)
        val size=player.mediaItemCount
        val queued=(0 until size).mapTo(hashSetOf()){player.getMediaItemAt(it).mediaId}
        if(recent.lastOrNull()!=song.id)recent.addLast(song.id)
        while(recent.size>32)recent.removeFirst()
        val additions=mutableListOf<MediaItem>()
        while(auto.size+additions.size<AUTOPLAY_COUNT&&blocked.size<library.size){
            val choice=autoplayChoice(song,library.values,queued,recent.toList(),blocked=blocked)?:break
            blocked.add(choice.id)
            queued.add(choice.id)
            additions.add(choice.media(app,automatic=true))
        }
        if(additions.isEmpty())return
        player.insertOrdered(size,additions,if(player.shuffleModeEnabled)player.playOrder() else emptyList(),size)
        for(i in size until player.mediaItemCount)pending.add(player.getMediaItemAt(i))
    }
}

// Read sparse samples from a duplicate view of decoded PCM. No buffer writes.
internal class MixMeter {
    @Volatile var enabled=false
    @Volatile var rms=0f
        private set
    fun reset(){rms=0f}
    fun observe(buffer:ByteBuffer,encoding:Int,channels:Int,rate:Int){
        if(!enabled||rate<=0||channels<=0)return
        val width=when(encoding){
            C.ENCODING_PCM_16BIT->2
            C.ENCODING_PCM_24BIT->3
            C.ENCODING_PCM_32BIT,C.ENCODING_PCM_FLOAT->4
            else->return
        }
        val view=buffer.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
        val frames=view.remaining()/(channels*width)
        var energy=0f
        var n=0
        for(frame in 0 until frames step 8)for(c in 0 until min(channels,2)){
            val at=view.position()+(frame*channels+c)*width
            val v=if(encoding==C.ENCODING_PCM_FLOAT)view.getFloat(at) else view.getShort(at+width-2)/32768f
            if(v.isFinite()){energy+=v*v;n++}
        }
        if(n>0)rms+=(sqrt(energy/n)-rms)*(1f-exp(-frames/(rate*.38f)))
    }
}

internal fun mixDuration(outgoing:Track,incoming:Track,level:Float):Long{
    if(outgoing.id==incoming.id||min(outgoing.seconds,incoming.seconds)<20)return 0
    if(outgoing.albumId.isNotBlank()&&outgoing.albumId==incoming.albumId&&
        ((outgoing.disc==incoming.disc&&incoming.number==outgoing.number+1)||
          (incoming.disc==outgoing.disc+1&&incoming.number==1)))return 0
    val loudness=((level-.025f)/.18f).coerceIn(0f,1f)
    return (5300-3500*loudness).roundToLong().coerceAtMost(125L*min(outgoing.seconds,incoming.seconds))
}

internal data class Deck(val player:ExoPlayer,val output:Output){
    fun release(){player.release();output.clear();output.haptics.close()}
}

// Only the active deck belongs to the MediaSession. A silent deck prepares
// the actual next queue item, then takes over once at the start of the overlap.
internal class AutoMixer(private val app:Vinyl,private val create:()->Deck,
                         private val promote:(Deck)->Unit){
    private var staged:Deck?=null
    private var outgoing:Deck?=null
    private var from:MediaItem?=null
    private var to:MediaItem?=null
    private var span=0L
    private var gain=1f
    private var failed:MediaItem?=null
    val mixing get()=outgoing!=null
    fun cancel(active:Deck){
        staged?.release();staged=null
        if(mixing){
            outgoing?.release();outgoing=null
            active.player.volume=gain
            AudioState.mixing.value=false
        }
        from=null;to=null
    }
    fun update(active:Deck,enabled:Boolean):Long{
        val p=active.player
        val allowed=enabled&&!app.strict&&!active.output.directActive&&p.repeatMode!=Player.REPEAT_MODE_ONE&&
            !AudioState.stopAtEnd&&p.playbackParameters.speed==1f
        active.output.meter.enabled=allowed
        if(!allowed||!p.isPlaying){
            if(mixing||staged!=null)cancel(active)
            return 250
        }
        val tail=outgoing
        if(tail!=null){
            val fraction=(p.currentPosition.toFloat()/span).coerceIn(0f,1f)
            if(!tail.player.isPlaying||fraction>=1f||p.currentMediaItem!=to){
                cancel(active)
                return 200
            }
            val angle=fraction*PI/2
            tail.player.volume=gain*cos(angle).toFloat()
            p.volume=gain*sin(angle).toFloat()
            return 20
        }
        val left=p.duration-p.currentPosition
        val next=p.nextMediaItemIndex
        if(left !in 450L..10500L||next==C.INDEX_UNSET||p.duration<20000||p.currentMediaItem===failed){
            if(staged!=null)cancel(active)
            return 200
        }
        val current=p.currentMediaItem?:return 200
        val target=p.getMediaItemAt(next)
        val a=app.tracks[current.mediaId]?:return 200
        val b=app.tracks[target.mediaId]?:return 200
        val duration=mixDuration(a,b,active.output.meter.rms)
        if(duration==0L){if(staged!=null)cancel(active);return 200}
        if(staged!=null&&(current!==from||target!==to||staged?.player?.currentMediaItemIndex!=next))cancel(active)
        if(staged==null){
            val deck=create()
            staged=deck;from=current;to=target
            deck.player.apply{
                volume=0f
                setMediaItems(List(p.mediaItemCount){p.getMediaItemAt(it)},next,0L)
                setShuffleOrder(p.shuffleOrder)
                shuffleModeEnabled=p.shuffleModeEnabled
                repeatMode=p.repeatMode
                prepare()
            }
            return 100
        }
        val ready=staged?:return 100
        val incoming=ready.player
        if(incoming.playerError!=null){failed=current;cancel(active);return 250}
        if(left>duration||incoming.playbackState!=Player.STATE_READY)return 60
        if(ready.output.directActive||p.mediaItemCount!=incoming.mediaItemCount||
            (0 until p.mediaItemCount).any{p.getMediaItemAt(it)!=incoming.getMediaItemAt(it)}){
            cancel(active);return 200
        }
        gain=p.volume
        span=(left-130).coerceAtLeast(300L)
        staged=null
        outgoing=active
        AudioState.mixing.value=true
        p.setPauseAtEndOfMediaItems(true)
        p.setAudioAttributes(p.audioAttributes,false)
        incoming.setAudioAttributes(p.audioAttributes,true)
        incoming.play()
        promote(ready)
        return 20
    }
}
