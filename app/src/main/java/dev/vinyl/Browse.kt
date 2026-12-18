package dev.vinyl

import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.saveable.rememberSaveable
import java.time.*
import androidx.media3.common.Player
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

@Composable fun Field(value:String,hint:String,mod:Modifier=Modifier,onChange:(String)->Unit){
    OutlinedTextField(value,onChange,mod.fillMaxWidth().padding(horizontal=20.dp,vertical=7.dp),placeholder={Text(hint)},
        leadingIcon={Icon(I.Search,null)},singleLine=true,shape=RoundedCornerShape(24.dp),
        trailingIcon={if(value.isNotEmpty())Btn(I.Close,"Clear"){onChange("")}})
}
@Composable fun TrackRow(t:Track,list:List<Track>,i:Int,number:Boolean=false,select:(()->Unit)?=null){
    val m=vm.current
    val h=feedback()
    fun menu(){m.actions=t;m.sheet="Track"}
    Row(Modifier.fillMaxWidth().combinedClickable(onClick={h.play();select?.invoke()?:run{m.play(list,i)}},onLongClick={h.play(Touch.Lift);menu()})
        .padding(start=21.dp,end=7.dp).heightIn(min=65.dp),verticalAlignment=Alignment.CenterVertically){
        if(number)Text((i+1).toString(),Modifier.width(if(list.size>99)32.dp else 22.dp),color=Sub)
        else Art(t.art,Modifier.size(47.dp))
        if(m.current?.id==t.id)Icon(I.GraphicEq,"Playing",Modifier.padding(start=5.dp).size(18.dp),tint=Accent)
        if(number)Column(Modifier.weight(1f).padding(horizontal=8.dp,vertical=9.dp)){
            Text(t.title,fontWeight=FontWeight.SemiBold,fontSize=16.sp,lineHeight=21.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
            Text(t.artist,Modifier.padding(top=3.dp),color=Sub,fontSize=13.sp,lineHeight=18.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        }else Names(t.title,t.artist,Modifier.weight(1f).padding(horizontal=10.dp))
        if(m.liked(t))Icon(I.Favorite,null,Modifier.size(15.dp),tint=Accent)
        if(number)Text(clock(t.seconds*1000L),Modifier.padding(start=8.dp),fontSize=13.sp,color=Sub)
        Btn(I.MoreHoriz,"More for "+t.title){menu()}
    }
}
@Composable fun Browse(page:String,arg:String){
    val m=vm.current
    val isAlbum=page=="Album"
    val artist=page=="Artist"
    val playlist=page=="Playlist"
    val grid=page=="Albums"||page=="Genre"
    val search=page=="Search"
    val fav=page=="Favourites"
    val album=if(isAlbum)m.records.find{it.id==arg} else null
    LaunchedEffect(album?.id){if(album!=null)m.checkAudio(album.tracks)}
    val mix=m.playlists.find{it.id==arg}
    var q by rememberSaveable{mutableStateOf("")}
    var az by rememberSaveable{mutableStateOf(false)}
    val filtered=remember(m.songs,page,arg,q,m.selected){
        when{
            playlist->m.selected
            isAlbum->album?.tracks.orEmpty()
            artist->m.songs.filter{it.artist==arg||it.albumArtist==arg}.sortedByDescending{it.plays}
            fav->m.songs.filter{it.favourite}
            page=="Genre"->m.songs.filter{it.genre==arg}
            page=="Songs"&&q.startsWith("format:",true)->{
                val format=q.substringAfter(':').trim().lowercase()
                m.songs.filter{it.codec.equals(format,true)||(format=="m4a"&&it.needsProbe())}
                    .sortedBy{it.title.lowercase()}
            }
            page=="Songs"->m.songs.filter{it.title.contains(q,true)}.sortedBy{it.title.lowercase()}
            q.isNotBlank()->m.songs.filter{it.title.contains(q,true)||it.artist.contains(q,true)||it.album.contains(q,true)}
            else->m.songs
        }
    }
    val albums=remember(filtered,az){filtered.distinctBy{it.albumId}.map{m.album(it)}.let{r->if(az)r.sortedBy{it.name.lowercase()} else r}}
    val artists=remember(filtered){filtered.distinctBy{it.artist}.sortedBy{it.artist.lowercase()}}
    val state=rememberLazyListState()
    val indexed=page=="Songs"&&filtered.size>15
    val pad=PaddingValues(end=if(indexed)33.dp else 0.dp,bottom=212.dp)
    val gridState=rememberLazyGridState()
    val columns=if(m.on("Dense"))3 else 2
    val shuffleLayer=if(page=="Songs"||page=="Albums")rememberLayerBackdrop() else null
    if(m.on("Artwork colours",true)){
        Box(if(shuffleLayer!=null)Modifier.fillMaxSize().layerBackdrop(shuffleLayer) else Modifier.fillMaxSize()){
            val reduced=m.on("Reduce motion")
            if(album!=null)ArtworkField(album.first.art,reduced)
            else if(grid&&albums.isNotEmpty()){
                val first=gridState.firstVisibleItemIndex.coerceIn(albums.indices)
                var anchor by remember(albums){mutableIntStateOf(first)}
                LaunchedEffect(first,gridState.isScrollInProgress,albums){
                    if(!gridState.isScrollInProgress){delay(160);anchor=first}
                }
                val right=albums.getOrNull(anchor+columns-1)?:albums.getOrNull(anchor+1)
                ArtworkField(albums[anchor].first.art,reduced,right?.first?.art)
            }else{
                // Keep the palette stable while typing, scrolling, or waiting for art.
                val recent=remember(m.records){m.records.asSequence().map{it.first.art}
                    .filter{it.isNotBlank()}.distinct().take(2).toList()}
                val feature=if(artist||playlist||fav)filtered.firstOrNull{it.art.isNotBlank()}?.art else null
                val cover=feature?:m.current?.art?.takeIf{it.isNotBlank()}?:recent.firstOrNull()
                val other=recent.firstOrNull{it!=cover}
                Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(
                    Color(0xff443947),Color(0xff322e39),Color(0xff211e24)))))
                if(cover!=null)ArtworkField(cover,reduced,other)
            }
        }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()){
        Title(when{artist||page=="Genre"->arg;isAlbum->"Album";playlist->mix?.name?:"Playlist";else->page},page !in tabs){
            if(grid){
                Btn(I.SortByAlpha,"Toggle alphabetical",if(az)Accent else Ivory){az=!az}
                Btn(I.GridView,"Grid size"){m.set("Dense",!m.on("Dense"))}
            }
            if(grid||page=="Library")Btn(I.ViewCarousel,"Cover Flow"){m.go("Flow")}
        }
        val searchFocus=remember{FocusRequester()}
        val keyboard=LocalSoftwareKeyboardController.current
        if(search&&m.focusSearch)LaunchedEffect(Unit){
            searchFocus.requestFocus()
            withFrameNanos{}
            keyboard?.show()
            m.focusSearch=false
        }
        if(page in listOf("Search","Albums","Songs","Artists"))Field(q,when{
            search->"Artists, albums and songs"
            page=="Songs"->"Song title or format:alac"
            else->"Filter "+page.lowercase()
        },if(search)Modifier.focusRequester(searchFocus) else Modifier){q=it}
        if(shuffleLayer!=null&&filtered.isNotEmpty()){
            LibraryShuffle(shuffleLayer,if(grid)albums.size else filtered.size,grid,q.isNotBlank()){
                m.shuffleAll(if(grid)albums.flatMap{it.tracks} else filtered,grid)
            }
        }
        if(grid){
            if(albums.isEmpty())Empty("No matching records")
            LazyVerticalGrid(GridCells.Fixed(columns),state=gridState,contentPadding=PaddingValues(20.dp,12.dp,20.dp,210.dp),
                horizontalArrangement=Arrangement.spacedBy(14.dp),verticalArrangement=Arrangement.spacedBy(19.dp)){
                items(albums,key={it.id}){AlbumCard(it,Modifier.fillMaxWidth())}
            }
        }else Box{
            LazyColumn(Modifier.fillMaxSize(),state,contentPadding=pad){
                if(page=="Library"){
                    val rows=listOf("Albums" to I.Album,"Artists" to I.Person,"Songs" to I.MusicNote,"Genres" to I.Category,
                        "Playlists" to I.PlaylistPlay,"Favourites" to I.Favorite,"History" to I.History,"Settings" to I.Settings)
                    items(rows){(label,icon)->RowAction(label,icon,when(label){
                        "Albums"->"${countLabel(albums.size,"record")}";"Songs"->"${countLabel(filtered.size,"track")}";"Artists"->"${countLabel(artists.size,"artist")}"
                        "Playlists"->"${countLabel(m.playlists.size,"playlist")}";else->""}){m.go(label)}}
                    if(albums.isNotEmpty())item{Rail("Recently added",albums)}
                }else if(search&&q.isBlank()){
                    if(m.recent.isEmpty())item{Empty("Search your collection")}
                    else{item{Heading("Recent searches")};items(m.recent){s->RowAction(s,I.History){q=s}}}
                }else if(page=="Genres"){
                    items(filtered.distinctBy{it.genre}.sortedBy{it.genre}){t->
                        Row(Modifier.fillMaxWidth().clickable{m.go("Genre/"+t.genre)}.padding(18.dp,6.dp),verticalAlignment=Alignment.CenterVertically){
                            Art(t.art,Modifier.size(64.dp));Text(t.genre,Modifier.padding(16.dp),fontSize=21.sp,fontWeight=FontWeight.Bold)
                        }
                    }
                }else if(page=="Playlists"){
                    if(m.playlists.isEmpty())item{Empty("No playlists on this server")}
                    items(m.playlists){p->RowAction(p.name,I.QueueMusic,"${countLabel(p.count,"song")}"){m.playlist(p)}}
                }else if(page=="History"){
                    if(m.history.isEmpty())item{Empty("Your listening history will appear here.")}
                    m.history.groupBy{Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDate()}.forEach{(date,log)->
                        item{Heading(date.toString())}
                        val tracks=log.mapNotNull{m.app.tracks[it.song]}
                        itemsIndexed(tracks){i,t->TrackRow(t,tracks,i)}
                    }
                }else if(playlist&&m.busy.isNotEmpty())item{LinearProgressIndicator(Modifier.fillMaxWidth())}
                else if(filtered.isEmpty())item{Empty(if(fav)"Favourite a song to collect it here." else "No songs found",if(playlist)"Retry" else ""){if(mix!=null){m.back();m.playlist(mix)}}}
                else{
                    if(isAlbum||artist||playlist)item{
                        val t=filtered.first()
                        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally){
                            Art(if(playlist)mix?.art?:t.art else t.art,Modifier.padding(vertical=12.dp).size(231.dp),if(artist)140 else 10)
                            if(!artist){
                                Text(if(playlist)mix?.name.orEmpty() else t.album,Modifier.fillMaxWidth().padding(horizontal=22.dp),
                                    style=LocalTextStyle.current.copy(lineBreak=LineBreak.Heading),textAlign=TextAlign.Center,
                                    fontSize=25.sp,lineHeight=30.sp,letterSpacing=(-.65).sp,fontWeight=FontWeight.Bold)
                                if(!playlist)Text(t.albumArtist,Modifier.padding(start=22.dp,end=22.dp,top=6.dp).clickable{m.go("Artist/"+t.albumArtist)},
                                    textAlign=TextAlign.Center,fontSize=17.sp,lineHeight=23.sp,color=Ivory.copy(.89f))
                            }
                            if(isAlbum||playlist)CollectionQuality(filtered)
                            else Text(countLabel(filtered.size,"song"),color=Sub,fontSize=14.sp)
                            Row(Modifier.fillMaxWidth().padding(start=23.dp,end=19.dp,top=3.dp,bottom=18.dp),
                                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                                Button({m.controller?.shuffleModeEnabled=false;m.play(filtered)},Modifier.weight(1f).height(48.dp),contentPadding=PaddingValues(horizontal=10.dp)){
                                    Icon(I.PlayArrow,null);Spacer(Modifier.width(5.dp));Text("Play")
                                }
                                if(filtered.size>1)FilledTonalButton({m.shuffleAll(filtered)},Modifier.weight(1f).height(48.dp),
                                    colors=ButtonDefaults.filledTonalButtonColors(containerColor=Ivory.copy(.18f),contentColor=Ivory),
                                    contentPadding=PaddingValues(horizontal=8.dp)){
                                    Icon(I.Shuffle,null);Spacer(Modifier.width(5.dp));Text("Shuffle")
                                }
                                QueueMenu(filtered)
                            }
                        }
                    }
                    if(artist||search||fav)item{Rail(if(artist)"Discography" else "Albums",albums)}
                    if(search||fav||page=="Artists"){
                        if(search||fav)item{Heading("Artists")}
                        items(if(search)artists.take(6)else artists){t->
                            Row(Modifier.fillMaxWidth().clickable{if(search)m.rememberSearch(q);m.go("Artist/"+t.artist)}.padding(20.dp,7.dp),verticalAlignment=Alignment.CenterVertically){
                                Art(t.art,Modifier.size(52.dp),40)
                                Names(t.artist,"",Modifier.padding(start=14.dp))
                            }
                        }
                    }
                    if(page!="Artists"){
                        if(artist||search||fav)item{Heading(if(artist)"Popular tracks" else "Songs")}
                        itemsIndexed(filtered){i,t->TrackRow(t,filtered,i,isAlbum,if(search){{m.rememberSearch(q);m.play(filtered,i)}}else null)}
                    }
                }
            }
            if(indexed){
                val dock=if(m.current!=null)if(wide())125.dp else 162.dp else if(wide())69.dp else 90.dp
                SongIndex(filtered,state,Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                    .navigationBarsPadding().padding(top=6.dp,bottom=dock))
            }
        }
    }
}
@Composable private fun QueueMenu(tracks:List<Track>){
    val m=vm.current
    var menu by remember{mutableStateOf(false)}
    Box{
        Btn(I.PlaylistAdd,"Queue actions"){menu=true}
        DropdownMenu(menu,{menu=false}){
            DropdownMenuItem({Text("Play next")},{menu=false;m.enqueue(tracks,true)},
                leadingIcon={Icon(I.PlaylistPlay,null)})
            DropdownMenuItem({Text("Add to queue")},{menu=false;m.enqueue(tracks)},
                leadingIcon={Icon(I.PlaylistAdd,null)})
        }
    }
}

@Composable fun Queue(mod:Modifier=Modifier){
    val m=vm.current
    val p=m.controller?:return
    val queue=m.queue
    val current=m.index
    val order=remember(queue,current,m.shuffle,p.currentTimeline){
        val timeline=p.currentTimeline
        if(m.shuffle&&timeline.windowCount==queue.size&&current in queue.indices){
            generateSequence(current){i->timeline.getNextWindowIndex(i,Player.REPEAT_MODE_OFF,true).takeIf{it in queue.indices}}
                .take(queue.size).drop(1).toList()
        }else queue.indices.filter{it>current}
    }
    val earlier=remember(queue,current,m.shuffle,p.currentTimeline){
        val timeline=p.currentTimeline
        if(m.shuffle&&timeline.windowCount==queue.size&&current in queue.indices){
            generateSequence(current){i->timeline.getPreviousWindowIndex(i,Player.REPEAT_MODE_OFF,true).takeIf{it in queue.indices}}
                .take(queue.size).drop(1).toList()
        }else queue.indices.filter{it<current}.reversed()
    }
    val minutes=remember(order,queue){order.sumOf{queue[it].seconds.toLong()}/60}
    val suggestions=remember(queue,m.records){
        val albums=queue.map{it.albumId}.toHashSet()
        m.records.asSequence().filter{it.id !in albums}.take(9).toList()
    }
    var clear by remember{mutableStateOf(false)}
    if(clear)AlertDialog(onDismissRequest={clear=false},title={Text("Clear upcoming songs?")},
        text={Text(if(m.on(AUTOPLAY))"The current song will keep playing. Autoplay will turn off."
            else "The current song will keep playing.")},confirmButton={TextButton({
            if(m.on(AUTOPLAY))m.set(AUTOPLAY,false)
            for(range in removalRanges(order))p.removeMediaItems(range.first,range.last+1)
            clear=false
        }){Text("Clear")}},dismissButton={TextButton({clear=false}){Text("Cancel")}})
    Column(mod.fillMaxWidth()){
        Row(Modifier.fillMaxWidth().padding(vertical=9.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){
                Text("Up next",fontWeight=FontWeight.Bold,fontSize=27.sp,letterSpacing=(-.8).sp)
                Text(if(order.isEmpty())(if(m.on(AUTOPLAY))"Autoplay on" else "End of queue") else countLabel(order.size,"song")+"  ·  "+queueDuration(minutes),
                    color=Ivory.copy(.7f),fontSize=13.sp)
            }
            IconToggleButton(checked=m.on(AUTOPLAY),onCheckedChange={m.set(AUTOPLAY,it)}){
                Icon(I.AllInclusive,AUTOPLAY,Modifier.background(Ivory.copy(if(m.on(AUTOPLAY)).94f else .09f),
                    CircleShape).padding(7.dp).size(23.dp),tint=if(m.on(AUTOPLAY))Base else Ivory)
            }
            if(order.isNotEmpty())TextButton({clear=true}){Text("Clear")}
        }
        val queueState=rememberLazyListState()
        // The recommendation can arrive one timeline update after the skip.
        // Reveal it instead of leaving the suggestions row anchored at the top.
        LaunchedEffect(current,order.isEmpty()){queueState.scrollToItem(0)}
        LazyColumn(Modifier.fillMaxSize().queueEdges(queueState),state=queueState,contentPadding=PaddingValues(bottom=12.dp)){
            itemsIndexed(order){position,i->
                val song=queue[i]
                val automatic=i< p.mediaItemCount&&p.getMediaItemAt(i).mediaMetadata.extras?.getBoolean(AUTOPLAY)==true
                var menu by remember(song.id,i){mutableStateOf(false)}
                Row(Modifier.fillMaxWidth().press{p.seekToDefaultPosition(i);p.play()}.padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                    Art(song.art,Modifier.size(48.dp),7)
                    Names(song.title,song.artist,Modifier.weight(1f).padding(horizontal=12.dp))
                    if(automatic)Icon(I.AllInclusive,"Autoplay suggestion",Modifier.padding(end=7.dp).size(17.dp),tint=Ivory.copy(.76f))
                    Text(clock(song.seconds*1000L),color=Ivory.copy(.74f),fontSize=13.sp)
                    Box{
                        Btn(I.MoreHoriz,"Queue actions for "+song.title){menu=true}
                        DropdownMenu(menu,{menu=false}){
                            if(position>0||automatic)DropdownMenuItem({Text("Play next")},{menu=false;m.enqueue(listOf(song),true,i)})
                            if(automatic)DropdownMenuItem({Text("Add to queue")},{menu=false;m.enqueue(listOf(song),false,i)})
                            if(!m.shuffle){
                                if(position>1)DropdownMenuItem({Text("Move up")},{menu=false;p.moveMediaItem(i,i-1)})
                                if(position<order.lastIndex)DropdownMenuItem({Text("Move down")},{menu=false;p.moveMediaItem(i,i+1)})
                            }
                            DropdownMenuItem({Text("Remove from queue")},{menu=false;p.removeMediaItem(i)})
                        }
                    }
                }
            }
            if(order.size<=AUTOPLAY_COUNT&&suggestions.isNotEmpty()){
                item(key="suggestions"){QueueSuggestions(suggestions)}
            }
            if(earlier.isNotEmpty()){
                item{Text("Earlier",Modifier.padding(top=20.dp,bottom=7.dp),fontWeight=FontWeight.Bold,fontSize=19.sp)}
                items(earlier){i->
                    val song=queue[i]
                    Row(Modifier.fillMaxWidth().press{p.seekToDefaultPosition(i);p.play()}.padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically){
                        Art(song.art,Modifier.size(42.dp))
                        Names(song.title,song.artist,Modifier.weight(1f).padding(horizontal=12.dp))
                        QueueMenu(listOf(song))
                        Btn(I.Close,"Remove "+song.title){p.removeMediaItem(i)}
                    }
                }
            }
        }
    }
}
