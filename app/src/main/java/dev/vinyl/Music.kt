package dev.vinyl

import android.app.Application
import android.content.ComponentName
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.datastore.preferences.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import java.io.IOException

// Keep the most recent tap visible while writes finish in order. A failed
// write falls back to the last confirmed state without undoing a newer tap.
internal class FavouriteEdits{
    private class Edit(val liked:Boolean)
    private val pending=mutableStateMapOf<String,Edit>()
    fun clear()=pending.clear()
    fun liked(track:Track)=pending[track.id]?.liked?:track.favourite
    suspend fun toggle(track:Track,save:suspend (Boolean)->Unit){
        val edit=Edit(!liked(track))
        pending[track.id]=edit
        try{save(edit.liked)}
        finally{if(pending[track.id]===edit)pending.remove(track.id)}
    }
}

class Music(application:Application):AndroidViewModel(application) {
    val app=application as Vinyl
    var route by mutableStateOf("Launch")
    var trail by mutableStateOf(listOf<String>())
    var busy by mutableStateOf("")
    var issue by mutableStateOf("")
    var songs by mutableStateOf(emptyList<Track>())
    var records by mutableStateOf(emptyList<Record>())
    var playlists by mutableStateOf(emptyList<Mix>())
    var selected by mutableStateOf(emptyList<Track>())
    var history by mutableStateOf(emptyList<Listen>())
    var account by mutableStateOf("")
    var savedServers by mutableStateOf(emptyList<Server>())
        private set
    private var original=""
    private fun spaceFor(server:Server)=if(server.identity==original)"" else server.identity
    private fun saveOthers(others:List<Server>){
        app.vault.put("savedServers",if(others.isEmpty())"" else Json.encodeToString(others.map{it.encode()}))
    }
    fun forget(server:Server){
        if(server !in savedServers||busy.isNotEmpty())return
        busy="Removing server…"
        viewModelScope.launch{
            try{
                val rest=savedServers-server
                withContext(Dispatchers.IO){
                    app.removeLibrary(spaceFor(server))
                    saveOthers(rest)
                }
                savedServers=rest
            }catch(e:Exception){issue="Could not remove the saved server."}
            finally{busy=""}
        }
    }
    val demo get()=account=="demo"
    var config by mutableStateOf(mapOf<String,String>())
    var current by mutableStateOf<Track?>(null)
    var queue by mutableStateOf(listOf<Track>())
    var index by mutableIntStateOf(-1)
    var isPlaying by mutableStateOf(false)
    var shuffle by mutableStateOf(false)
    var repeatMode by mutableIntStateOf(0)
    var buffering by mutableStateOf(false)
    var position by mutableLongStateOf(0)
    var duration by mutableLongStateOf(0)
    var actions by mutableStateOf<Track?>(null)
    var sheet by mutableStateOf("")
    var hand by mutableStateOf<Track?>(null)
    var whole by mutableStateOf(true)
    var crate by mutableStateOf(listOf<Record>())
    var crateStart by mutableIntStateOf(0)
    var shelf by mutableStateOf("All records")
    var selectedRecord by mutableStateOf<Record?>(null)
    var footX=.50f
    var footY=.70f
    var facingLeft=false
    var crateSelection by mutableStateOf<String?>(null)
    var entered by mutableStateOf(false)
    var recent by mutableStateOf(listOf<String>())
    var sync:Job?=null
    private var lyricLoad:Job?=null
    var liveText by mutableStateOf<Pair<String,List<Cue>>?>(null)
    var lyricMatch by mutableStateOf<LyricsMatch?>(null)
    fun prepareLyrics(track:Track?){
        lyricLoad?.cancel()
        liveText=null;lyricMatch=null
        if(track==null)return
        lyricLoad=viewModelScope.launch{
            val found=runCatching{cues(track)}.getOrDefault(LyricsMatch(emptyList(),""))
            ensureActive()
            lyricMatch=found
            val plain=found.rows
            ensureActive()
            liveText=track.id to plain
            if(plain.isNotEmpty()&&plain.all{it.start<0}&&on("Auto timing")&&modelFile(app).exists()){
                val result=runCatching{align(app,track,plain)}.getOrNull()
                ensureActive()
                if(!result.isNullOrEmpty())liveText=track.id to result
            }
        }
    }
    private val session=MediaController.Builder(app,SessionToken(app,ComponentName(app,ListeningService::class.java))).buildAsync()
    var controller by mutableStateOf<MediaController?>(null)
    private var byId=emptyMap<String,Record>()
    private val playerListener=object: Player.Listener {
        override fun onEvents(player:Player,events:Player.Events){
            snapshot(player,events.contains(Player.EVENT_TIMELINE_CHANGED))
        }
    }
    private val probing=mutableSetOf<String>()
    private val probeSlots=kotlinx.coroutines.sync.Semaphore(2)
    fun checkAudio(tracks:List<Track>){
        val client=app.api?:return
        for(t in tracks){
            if(!t.needsProbe()||!probing.add(t.id))continue
            viewModelScope.launch{
                try{
                    val info=probeSlots.withPermit{
                        if(client!==app.api)return@launch
                        withContext(Dispatchers.IO){client.probe(t)}
                    }?:return@launch
                    if(client!==app.api)return@launch
                    val old=app.tracks[t.id]?:return@launch
                    val bits=if(info.codec=="aac")0 else info.bits
                    val rate=info.rate.takeIf{it>0}?:old.rate
                    app.db.updateAudio(t.id,info.codec,bits,rate)
                    if(client!==app.api)return@launch
                    val updated=app.tracks[t.id]?.copy(codec=info.codec,bits=bits,rate=rate)?:return@launch
                    fun List<Track>.patched()=map{if(it.id==t.id)updated else it}
                    val album=Record(album(updated).tracks.patched())
                    app.tracks=app.tracks+(updated.id to updated)
                    byId=byId+(album.id to album)
                    records=records.map{if(it.id==album.id)album else it}
                    songs=songs.patched()
                    if(current?.id==t.id)current=updated
                    queue=queue.patched();selected=selected.patched()
                }catch(e:CancellationException){throw e}
                catch(_:Exception){ /* Leave ambiguous containers unlabelled while offline. */ }
                finally{probing.remove(t.id)}
            }
        }
    }
    fun snapshot(p:Player,items:Boolean=false){
        val old=current?.id
        current=app.tracks[p.currentMediaItem?.mediaId]
        if(current?.id!=old){prepareLyrics(current);current?.let{checkAudio(listOf(it))}}
        if(items)queue=List(p.mediaItemCount){app.tracks[p.getMediaItemAt(it).mediaId]}.filterNotNull()
        index=p.currentMediaItemIndex
        isPlaying=p.playWhenReady&&p.playbackState!=Player.STATE_ENDED&&p.playerError==null
        buffering=p.playbackState==Player.STATE_BUFFERING
        shuffle=p.shuffleModeEnabled
        repeatMode=p.repeatMode
        duration=p.duration.takeIf{it>0}?:((current?.seconds?:0)*1000L)
        position=p.currentPosition.coerceAtLeast(0)
    }
    init{
        viewModelScope.launch{
            app.favouriteChanges.collect{updated->
                if(app.tracks[updated.id]?.favourite==updated.favourite){
                    fun List<Track>.patch()=map{if(it.id==updated.id)it.copy(favourite=updated.favourite) else it}
                    songs=songs.patch()
                    queue=queue.patch()
                    selected=selected.patch()
                    if(current?.id==updated.id)current=app.tracks[updated.id]
                    if(actions?.id==updated.id)actions=app.tracks[updated.id]
                    val album=byId[updated.albumId]?:return@collect
                    val record=Record(album.tracks.patch())
                    byId=byId+(record.id to record)
                    records=records.map{if(it.id==record.id)record else it}
                }
            }
        }
        session.addListener({
            runCatching { session.get() }.onSuccess{
                controller=it;it.addListener(playerListener);snapshot(it,true)
                if(demo&&songs.isNotEmpty()&&it.mediaItemCount==0)play(songs,auto=false)
            }.onFailure{issue="Player service unavailable. Restart Vinyl."}
        },app.mainExecutor)
        viewModelScope.launch{
            while(isActive){controller?.let{position=it.currentPosition.coerceAtLeast(0)};delay(if(isPlaying)100 else 500)}
        }
        viewModelScope.launch{
            val prefs=app.preferences.data.first()
            config=prefs.asMap().mapKeys{it.key.name}.mapValues{it.value.toString()}
            app.strict=on("Strict USB")
            recent=runCatching{Json.decodeFromString<List<String>>(value("recent","[]"))}.getOrDefault(emptyList())
            val stored=withContext(Dispatchers.IO){app.vault.read("server")}
            val previous=withContext(Dispatchers.IO){
                original=app.vault.read("originalLibrary")?:stored?.takeIf{it!="demo"}?.let{data->
                    runCatching{Server.decode(data).identity}.getOrNull()
                }.orEmpty().ifEmpty{"demo"}.also{app.vault.put("originalLibrary",it)}
                runCatching{Json.decodeFromString<List<String>>(app.vault.read("savedServers")?:"[]").map{Server.decode(it)}}.getOrDefault(emptyList())
            }
            savedServers=previous
            delay(420)
            if(stored=="demo")openDemo(false)
            else if(stored!=null){
                runCatching {
                    val server=Server.decode(stored)
                    savedServers=previous.filterNot{it.identity==server.identity}
                    app.space=spaceFor(server)
                    app.api=Navidrome(server)
                    account=server.url
                    library(app.db.tracks(),app.db.mixes())
                    root("Home")
                    if(songs.isEmpty())connect(server,false)
                }.onFailure{root("Welcome");issue="Reconnect to your server."}
            }else root("Welcome")
        }
    }
    fun value(k:String,default:String="")=config[k]?:default
    fun on(k:String,default:Boolean=false)=value(k,default.toString()).toBoolean()
    fun set(k:String,v:Any){
        config=config+(k to v.toString())
        viewModelScope.launch{app.preferences.edit{it[stringPreferencesKey(k)]=v.toString()}}
        if(k=="Strict USB"){app.strict=v==true;controller?.pause();controller?.stop();AudioState.error.value=""}
        if(k.startsWith("lyrics.")||k in listOf("Online lyrics","Prefer Musixmatch","Auto timing","Additional sources","Prefer word timing"))prepareLyrics(current)
    }
    fun rememberSearch(q:String){
        if(q.isBlank())return
        recent=(listOf(q)+recent).distinct().take(7)
        set("recent",Json.encodeToString(recent))
    }
    var homeRefresh by mutableIntStateOf(0)
        private set
    var focusSearch by mutableStateOf(false)
    private var lastRefresh=-60000L
    fun tapTab(name:String){
        focusSearch=name=="Search"&&route=="Search"
        root(name)
        if(name!="Home")return
        homeRefresh++
        val client=app.api?:return
        val now=android.os.SystemClock.elapsedRealtime()
        if(now-lastRefresh<30000||busy.isNotEmpty()||sync?.isActive==true)return
        lastRefresh=now
        sync=viewModelScope.launch{
            try{
                val before=app.tracks
                val (tracks,mixes)=withContext(Dispatchers.IO){client.all{ensureActive()}}
                if(client!==app.api)return@launch
                val updated=tracks.map{t->
                    val old=app.tracks[t.id]?:return@map t
                    val known=t.needsProbe()&&!old.needsProbe()&&old.size==t.size&&old.size>0
                    t.copy(codec=if(known)old.codec else t.codec,bits=if(known)old.bits else t.bits,
                        rate=if(known)old.rate else t.rate,
                        favourite=if(before[t.id]?.favourite!=old.favourite)old.favourite else t.favourite)
                }
                app.db.replace(updated,mixes)
                if(client===app.api)library(updated,mixes)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){if(client===app.api)issue="Couldn’t refresh Home. Showing your saved library."}
        }
    }
    fun root(path:String){trail=emptyList();route=path;sheet="";issue=""}
    fun go(path:String){
        if(route==path)return
        if(path=="History")viewModelScope.launch{
            val db=app.db
            val rows=db.history()
            if(db===app.db)history=rows
        }
        trail=trail+route;route=path;sheet="";issue=""
    }
    fun back(){
        if(sheet!=""){sheet="";return}
        if(route=="Deck"&&!on("Walk around"))hand=null
        if(busy!=""&&route in listOf("Connect","Profile","Welcome")){sync?.cancel();return}
        route=trail.lastOrNull()?:if(account.isEmpty())"Welcome" else "Home"
        trail=trail.dropLast(1);issue=""
    }
    fun album(t:Track)=byId[t.albumId]?:Record(listOf(t))
    fun pick(t:Track,album:Boolean){
        hand=t;whole=album;root("Vinyl");if(!on("Walk around"))go("Deck")
    }
    fun find(t:Track){
        entered=true;crate=records;shelf="All records";crateSelection=t.albumId
        crateStart=records.indexOfFirst{it.id==t.albumId}.coerceAtLeast(0)
        root("Vinyl");go("Crate")
    }
    suspend fun library(tracks:List<Track>,mixes:List<Mix>){
        val pair=withContext(Dispatchers.Default){
            tracks.associateBy{it.id} to tracks.groupBy{it.albumId}.mapValues{(_,list)->
                Record(list.sortedWith(compareBy({it.disc},{it.number})))
            }
        }
        app.tracks=pair.first;byId=pair.second
        songs=tracks;records=byId.values.toList();playlists=mixes
        controller?.let{snapshot(it,true)}
    }
    fun openDemo(first:Boolean=true){
        viewModelScope.launch{
            app.api=null;account="demo"
            app.space=if(original=="demo")"" else "demo"
            val tracks=demoTracks()
            val mixes=listOf(Mix("demo","After sunset",5,tracks[0].art))
            if(first){app.db.replace(tracks,mixes);withContext(Dispatchers.IO){app.vault.put("server","demo")}}
            library(app.db.tracks(),mixes)
            root("Home")
            if(controller?.mediaItemCount==0) play(songs,auto=false)
        }
    }
    fun connect(server:Server,first:Boolean){
        if(busy.isNotEmpty())return
        sync=viewModelScope.launch{
            busy="Checking connection…";issue=""
            val client=Navidrome(server)
            try{
                val (tracks,mixes)=withContext(Dispatchers.IO){
                    client.request("ping")
                    client.all {count->ensureActive();busy="Syncing · $count songs"}
                }
                ensureActive()
                val old=app.api?.server
                val switching=account.isNotEmpty()&&old?.identity!=server.identity
                val others=(listOfNotNull(old)+savedServers).distinctBy{it.identity}.filterNot{it.identity==server.identity}
                val space=spaceFor(server)
                // Never swap the active library on a failed or cancelled connection.
                withContext(NonCancellable){
                    app.libraryFor(space).replace(tracks,mixes)
                    withContext(Dispatchers.IO){
                        saveOthers(others)
                        app.vault.put("server",server.encode())
                    }
                    if(switching){
                        resetSession()
                        recent=emptyList();set("recent","[]")
                    }
                    app.space=space
                    app.api=client;account=server.url;savedServers=others
                    library(tracks,mixes)
                    if(first)root(if(switching||old!=null)"Home" else "Preferences")
                }
            }catch(ex:CancellationException){throw ex}
            catch(ex:Exception){issue=safeError(ex)}
            finally{busy=""}
        }
    }
    private fun resetSession(){
        favourites.clear()
        prepareLyrics(null);controller?.stop();controller?.clearMediaItems();AudioState.error.value=""
        current=null;queue=emptyList();hand=null;entered=false;history=emptyList()
        crate=emptyList();crateSelection=null;crateStart=0;shelf="All records"
        selected=emptyList();actions=null;selectedRecord=null
        AudioState.originals.clear()
        AudioState.service?.timer(0)
    }
    fun disconnect(){
        viewModelScope.launch{
            sync?.cancelAndJoin()
            resetSession()
            app.api=null;account=""
            value("Profile photo").takeIf{it.isNotBlank()}?.let{
                runCatching{app.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(it),android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)}
            }
            library(emptyList(),emptyList())
            app.db.clearTracks();app.db.clearMixes();app.db.clearHistory();app.db.clearText()
            app.preferences.edit{it.clear()};config=emptyMap();recent=emptyList();app.strict=false
            withContext(Dispatchers.IO){saveOthers(savedServers);app.vault.put("server","");app.vault.put("provider","");app.vault.put("betterKey","");app.vault.put("paxKey","");app.artDir.deleteRecursively()}
            root("Welcome")
        }
    }
    fun playlist(m:Mix){
        go("Playlist/"+m.id);selected=emptyList()
        viewModelScope.launch{
            busy="Opening playlist…"
            try{
                selected=withContext(Dispatchers.IO){
                    app.api?.request("getPlaylist","id" to m.id)?.getJSONObject("playlist")?.optJSONArray("entry")
                        ?.objects()?.mapNotNull{app.tracks[it.str("id")]}?:songs
                }
            }catch(e:Exception){issue=safeError(e)}finally{busy=""}
        }
    }
    private val favourites=FavouriteEdits()
    fun liked(t:Track)=favourites.liked(t)
    fun star(t:Track){
        viewModelScope.launch{
            try{favourites.toggle(app.tracks[t.id]?:t){app.toggleFavourite(t.id,it)}}
            catch(e:CancellationException){throw e}
            catch(e:Exception){issue=safeError(e)}
        }
    }
    fun shuffleAll(tracks:List<Track>,albums:Boolean=false){
        val engine=AudioState.service?.engine
        if(engine==null){issue="Player is still connecting.";return}
        engine.shuffleAll(app,tracks,albums)
    }
    fun play(list:List<Track>,start:Int=0,auto:Boolean=true){
        if(list.isEmpty())return
        val p=controller?:return
        AudioState.error.value=""
        p.setMediaItems(list.map{it.media(app)},start.coerceIn(list.indices),0L)
        if(auto){p.prepare();p.play()}else p.pause()
        snapshot(p,true)
    }
    fun toggle(){
        val p=controller?:return
        if(isPlaying)p.pause() else{
            AudioState.error.value=""
            if(p.playbackState==Player.STATE_ENDED)p.seekTo(0,0)
            if(p.playbackState==Player.STATE_IDLE)p.prepare()
            p.play()
        }
    }
    fun skip(delta:Int){controller?.run{if(delta>0)seekToNextMediaItem() else seekToPrevious()}}
    var queueNotice by mutableStateOf("")
        private set
    private var noticeJob:Job?=null
    fun enqueue(t:Track,next:Boolean=false)=enqueue(listOf(t),next)
    fun enqueue(tracks:List<Track>,next:Boolean=false,moveFrom:Int?=null){
        if(tracks.isEmpty())return
        val service=AudioState.service
        if(service==null){issue="Player is still connecting.";return}
        val player=service.engine
        if(moveFrom!=null){
            if(moveFrom !in 0 until player.mediaItemCount||moveFrom==player.currentMediaItemIndex||
                player.getMediaItemAt(moveFrom).mediaId!=tracks.first().id)return
            player.removeMediaItem(moveFrom)
        }
        val empty=player.mediaItemCount==0
        service.continuation.enqueue(player,tracks,next)
        if(empty){player.pause();player.prepare()}
        noticeJob?.cancel()
        queueNotice=when{
            empty->"Added to queue"
            next->"Playing next"
            else->"Added to queue"
        }+" · "+if(tracks.size==1)tracks.first().title else countLabel(tracks.size,"song")
        noticeJob=viewModelScope.launch{delay(1800);queueNotice=""}
    }
    override fun onCleared(){controller?.removeListener(playerListener);MediaController.releaseFuture(session)}
}
fun safeError(e:Throwable):String=when(e){
    is java.net.UnknownHostException ->"Server unavailable. Check your address and network."
    is javax.net.ssl.SSLException ->"Certificate or TLS error. Check the server certificate."
    is java.net.SocketTimeoutException ->"Connection timed out."
    is IOException ->e.message?.takeIf{it.startsWith("HTTP ")||it.startsWith("Sign-in")||it.startsWith("This account")}?: "Connection failed. Check your network and server."
    else ->"Could not load data. Check your Navidrome URL and settings."
}
