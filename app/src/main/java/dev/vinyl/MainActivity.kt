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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import android.os.Bundle
import com.kyant.backdrop.backdrops.*
import android.content.res.Configuration
import androidx.activity.*
import androidx.activity.compose.*
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import coil3.compose.AsyncImage

internal const val OPEN_PLAYER="dev.vinyl.studio.OPEN_PLAYER"
class MainActivity:ComponentActivity(){
    private var requested by mutableStateOf(false)
    override fun onNewIntent(intent:android.content.Intent){
        super.onNewIntent(intent)
        if(intent.action==OPEN_PLAYER)requested=true
    }
    override fun onCreate(savedInstanceState:Bundle?){
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle=SystemBarStyle.dark(0),navigationBarStyle=SystemBarStyle.dark(0))
        requested=savedInstanceState==null&&intent.action==OPEN_PLAYER
        setContent {
            val m=viewModel<Music>()
            LaunchedEffect(requested,m.route,m.controller,m.current?.id){
                if(requested&&m.route!="Launch"&&m.controller!=null){
                    requested=false
                    if(m.current!=null&&m.route !in playerPages)m.go("Player")
                }
            }
            VinylApp(m)
        }
    }
}

val Accent=Color(0xFFF5F1E9)
val Base=Color(0xFF080808)
val Smoke=Color(0xFF232323)
val Sub=Color(0xFFD9D5D3)
val Ivory=Color(0xFFFAF9F7)
val vm=staticCompositionLocalOf<Music>{error("No library")}
val I=Icons.Rounded
fun countLabel(n:Int,noun:String) = "$n $noun" + if(n==1) "" else "s"
val tabs=listOf("Home","Library","Vinyl","Search")
val playerPages=setOf("Player","Lyrics","Queue")
val floating=listOf("Welcome","Launch","Connect","Preferences","Flow","Deck","Crate","Sleeve","Reverse","Directory")
@Composable fun wide()=LocalConfiguration.current.orientation==Configuration.ORIENTATION_LANDSCAPE
@Composable fun VinylApp(m:Music){
    val bg=if(m.on("Pure black"))Color.Black else Base
    val landscape=wide()
    val glassLayer=rememberLayerBackdrop()
    val key=m.route.substringBefore('/')
    LaunchedEffect(landscape){
        if(landscape&&m.on("Rotate to Cover Flow",true)&&m.records.isNotEmpty()&&key in listOf("Home","Albums","Library","Player")){
            m.go("Flow")
        }else if(!landscape&&key=="Flow"&&m.trail.isNotEmpty())m.back()
    }
    BackHandler(m.sheet!=""||m.trail.isNotEmpty()||key !in listOf("Launch","Welcome","Home")){m.back()}
    val states=key(m.app.space){rememberSaveableStateHolder()}
    CompositionLocalProvider(vm provides m, LocalContentColor provides Ivory){
        MaterialTheme(colorScheme=darkColorScheme(primary=Accent,onPrimary=Base,primaryContainer=Smoke,onPrimaryContainer=Ivory,secondaryContainer=Smoke,onSecondaryContainer=Ivory,background=bg,surface=Base,onSurface=Ivory,surfaceContainer=Smoke)){
            Box(Modifier.fillMaxSize().background(bg)){
                // Player panes float above the exact same browsing composition, including its
                // scrolling, loaded art, glass layers and navigation state.
                val player=key in playerPages
                val route=if(player)m.trail.lastOrNull{it !in playerPages}?:"Home" else m.route
                val base=route.substringBefore('/')
                val dock=base !in floating
                val glassTone=if(dock)dockTint(m.current?.art?:m.records.firstOrNull()?.first?.art) else Smoke
                val bounds=remember(route,landscape){PlayerBounds()}
                val covered by remember(bounds){derivedStateOf{bounds.amount>=1f}}
                val art=rememberPlayingArt(m.current?.art)
                CompositionLocalProvider(LocalPlayingArt provides art){
                    // Keep the browsing layout and scroll position, but skip drawing its
                    // glass and album artwork behind a fully opaque player.
                    Box(Modifier.fillMaxSize().drawWithContent{if(!covered)drawContent()}
                        .then(if(player)Modifier.clearAndSetSemantics{} else Modifier)){
                        Box(if(dock)Modifier.fillMaxSize().layerBackdrop(glassLayer) else Modifier.fillMaxSize()){
                            states.SaveableStateProvider(route){ ShowRoute(base){
                                when(base){
                                    "Launch","Welcome","Connect","Preferences" -> Entry(base)
                                    "Home" -> Home(glassTone)
                                    "Profile" -> Profile()
                                    "Flow" -> CoverFlow()
                                    "Vinyl","Deck","Crate","Sleeve","Reverse","Directory" -> Shop(base)
                                    "Settings","Server","Audio","Appearance","Lyric settings","Vinyl settings","Storage","About" -> Preferences(base)
                                    else -> Browse(base,route.substringAfter('/',""))
                                }
                            }}
                        }
                        if(dock)Box(Modifier.align(Alignment.BottomCenter)){Dock(glassLayer,glassTone,bounds,route)}
                    }
                    key(route){PlayerOverlay(if(player)key else null,bounds,glassTone)}
                }
                val playbackError by AudioState.error.collectAsState()
                val message=m.issue.ifEmpty{playbackError}
                if(message.isNotEmpty())Surface(color=Color(0xff462d27),shape=RoundedCornerShape(18.dp),modifier=Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp)){
                    Row(Modifier.padding(start=16.dp),verticalAlignment=Alignment.CenterVertically){
                        Text(message,Modifier.weight(1f),fontSize=14.sp)
                        if(playbackError.isNotEmpty())TextButton({m.toggle()}){Text("Retry")}
                        Btn(I.Close,"Dismiss"){m.issue="";AudioState.error.value=""}
                    }
                }
                if(message.isEmpty()&&m.queueNotice.isNotEmpty()){
                    Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp,8.dp)
                        .background(Color(0xee252324),CircleShape).padding(16.dp,11.dp),
                        horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                        Icon(I.Check,null,Modifier.size(18.dp),tint=Ivory)
                        Text(m.queueNotice,color=Ivory,fontSize=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
                if(m.sheet.isNotEmpty())Sheets(m.sheet)
            }
        }
    }
}
@Composable fun Btn(icon:ImageVector,desc:String,tint:Color=Ivory,size:Int=24,mod:Modifier=Modifier,click:()->Unit){
    val touch=feedback()
    IconButton({touch.play();click()},mod.size(48.dp)){ Icon(icon,desc,Modifier.size(size.dp),tint) }
}
@Composable fun Art(id:String?,mod:Modifier=Modifier,round:Int=6,description:String?=null){
    val app=vm.current.app
    val data by produceState<Any?>(null,id){
        value=null
        value=withContext(Dispatchers.IO){id?.let{runCatching{app.artwork(it)}.getOrNull()}}
    }
    Box(mod.clip(RoundedCornerShape(round.dp)).background(Smoke),contentAlignment=Alignment.Center){
        if(data==null)Icon(I.Album,null,tint=Sub)
        else AsyncImage(data,description,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
    }
}
@Composable fun Names(title:String,subtitle:String,mod:Modifier=Modifier,size:Int=16){
    Column(mod){
        Text(title,fontSize=size.sp,lineHeight=(size+4).sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis,letterSpacing=(-.4).sp)
        if(subtitle.isNotBlank())Text(subtitle,fontSize=(size*.83f).coerceIn(12f,18f).sp,color=Sub,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}
@Composable fun Title(name:String,back:Boolean=true,action:@Composable RowScope.()->Unit={}){
    val m=vm.current
    Row(Modifier.fillMaxWidth().padding(start=if(back)2.dp else 22.dp,end=12.dp).heightIn(min=64.dp),verticalAlignment=Alignment.CenterVertically){
        if(back)Btn(I.ArrowBack,"Back"){m.back()}
        Text(name,Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=if(back)27.sp else 37.sp,letterSpacing=(-1.4).sp,lineHeight=41.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
        action()
    }
}
@Composable fun Heading(text:String,click:(()->Unit)?=null){
    Row(Modifier.padding(horizontal=22.dp).padding(top=23.dp,bottom=12.dp).then(if(click!=null)Modifier.press{click()} else Modifier),verticalAlignment=Alignment.CenterVertically){
        Text(text,fontSize=22.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.7).sp)
        if(click!=null)Icon(I.ChevronRight,null,tint=Sub)
    }
}
@Composable fun RowAction(title:String,icon:ImageVector,detail:String="",click:()->Unit){
    Row(Modifier.fillMaxWidth().press(action=click).padding(horizontal=22.dp).heightIn(min=62.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Icon(icon,null,tint=Accent)
        Names(title,detail,Modifier.weight(1f),17)
        Icon(I.ChevronRight,null,tint=Sub)
    }
}
@Composable fun Empty(text:String,action:String="",click:()->Unit={}){
    Column(Modifier.fillMaxWidth().padding(28.dp),horizontalAlignment=Alignment.CenterHorizontally){
        Icon(I.Album,null,Modifier.size(42.dp),tint=Sub)
        Text(text,Modifier.padding(12.dp),textAlign=TextAlign.Center,color=Sub)
        if(action.isNotBlank())Button(click){Text(action)}
    }
}
@Composable fun Dock(layer:LayerBackdrop,tone:Color,bounds:PlayerBounds,route:String){
    val m=vm.current
    val t=m.current
    val landscape=wide()
    val touch=feedback()
    val labelStyle=LocalTextStyle.current.copy(shadow=Shadow(Color.Black.copy(.89f),androidx.compose.ui.geometry.Offset(0f,1.5f),5.5f))
    Column(Modifier.navigationBarsPadding().padding(horizontal=14.dp,vertical=9.dp),verticalArrangement=Arrangement.spacedBy(7.dp)){
        if(t!=null){
            Box(Modifier.fillMaxWidth().onGloballyPositioned{bounds.bar=it.boundsInRoot()}.liquid(layer,26,tone).swipeToOpen(bounds).clickable(interactionSource=null,indication=null){touch.play();m.go("Player")}.pointerInput(Unit){
                var distance=0f
                detectHorizontalDragGestures(onDragStart={distance=0f},onDragEnd={if(kotlin.math.abs(distance)>75.dp.toPx())m.skip(if(distance<0)1 else -1)}){_,dx->distance+=dx}
            }){
                // Local contrast follows the controls, leaving the bevel transparent.
                Row(Modifier.background(Brush.horizontalGradient(
                    0f to Color.Transparent,.13f to tone.copy(.17f),
                    .21f to tone.copy(.46f),.61f to tone.copy(.44f),
                    .92f to tone.copy(.18f),1f to Color.Transparent))
                    .padding(start=16.dp,end=6.dp).height(if(landscape)48.dp else 50.dp),
                    verticalAlignment=Alignment.CenterVertically){
                    PlayingCover(t.art,Modifier.size(35.dp).onGloballyPositioned{bounds.thumb=it.boundsInRoot()},7)
                    Column(Modifier.weight(1f).padding(start=10.dp,end=4.dp)){
                        Text(t.title,style=labelStyle,color=Color.White,fontWeight=FontWeight.Bold,fontSize=15.sp,
                            lineHeight=18.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                        Text(t.artist,style=labelStyle,color=Ivory,fontWeight=FontWeight.Medium,
                            fontSize=13.sp,lineHeight=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                    HapticsIndicator()
                    PlaybackButton(48,26)
                    Btn(I.SkipNext,"Next",size=27){m.skip(1)}
                }
            }
        }
        Box(Modifier.fillMaxWidth().liquid(layer,38,tone).padding(5.dp)){
            val tab=when{
                route in tabs->tabs.indexOf(route)
                m.trail.firstOrNull() in tabs->tabs.indexOf(m.trail.first())
                else->1
            }
            val location by animateFloatAsState(tab.toFloat(),if(m.on("Reduce motion"))snap()else spring(.72f,360f))
            Box(Modifier.fillMaxWidth(.25f).height(if(landscape)42.dp else 59.dp)
                .graphicsLayer{
                    translationX=size.width*location
                    scaleX=1f+(.1f*kotlin.math.sin(Math.PI*location).toFloat()).let{kotlin.math.abs(it)}
                }.liquid(layer,30,tone).background(Ivory.copy(.15f),CircleShape)
                .border(1.dp,Ivory.copy(.48f),CircleShape))
            Row(Modifier.fillMaxWidth()){
            tabs.forEachIndexed{i,name->
                val active=tab==i
                val tint by animateColorAsState(if(active)Color.White else Ivory.copy(.95f))
                val select by animateFloatAsState(if(active)1f else 0f,if(m.on("Reduce motion"))snap() else spring(.7f,450f))
                Column(Modifier.weight(1f).clip(RoundedCornerShape(32.dp))
                    .press{m.tapTab(name)}.height(if(landscape)42.dp else 59.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                    Icon(listOf(I.Home,I.LibraryMusic,I.Album,I.Search)[i],name,Modifier.graphicsLayer{scaleX=.95f+.1f*select;scaleY=scaleX},tint=tint)
                    if(!landscape)Text(name,color=tint,fontWeight=if(active)FontWeight.Bold else FontWeight.SemiBold,fontSize=13.sp,lineHeight=17.sp,
                        style=labelStyle)
                
                }
            }
        }
    }
    }
}
@Composable fun Home(glassTone:Color){
    val m=vm.current
    val rec=m.records
    val feature=m.current?:rec.firstOrNull()?.first
    val top=WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
    val backdrop=rememberLayerBackdrop()
    Box(Modifier.fillMaxSize().layerBackdrop(backdrop)){
    if(feature!=null&&m.on("Artwork colours",true))ArtworkField(feature.art,m.on("Reduce motion"))
    val list=rememberLazyListState()
    LaunchedEffect(m.homeRefresh){
        if(m.homeRefresh>0){
            if(m.on("Reduce motion"))list.scrollToItem(0) else list.animateScrollToItem(0)
        }
    }
    // Inset the greeting at rest while allowing the artwork to scroll under the status bar.
    LazyColumn(Modifier.fillMaxSize(),state=list,contentPadding=PaddingValues(top=top,bottom=212.dp)){
        item{
            Column{
                Greeting()
                if(feature!=null)Column(Modifier.padding(horizontal=23.dp,vertical=10.dp)){
                    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max=300.dp).press{m.go("Album/"+feature.albumId)}){
                        val side=minOf(maxWidth*.655f,300.dp)
                        Platter(Modifier.align(Alignment.CenterEnd).size(side*.98f),m.isPlaying&&!m.on("Reduce motion"))
                        Art(feature.art,Modifier.size(side).shadow(14.dp,RoundedCornerShape(10.dp)),10)
                    }
                    Spacer(Modifier.height(13.dp))
                    Row(verticalAlignment=Alignment.CenterVertically){
                        Column(Modifier.weight(1f).press{m.go("Album/"+feature.albumId)}){
                            Row(verticalAlignment=Alignment.CenterVertically){
                                Icon(I.GraphicEq,null,Modifier.size(16.dp))
                                Text(if(m.current==null)" FROM YOUR LIBRARY" else " CONTINUE LISTENING",fontSize=11.sp,fontWeight=FontWeight.Bold,letterSpacing=1.5.sp)
                            }
                            Names(feature.album,feature.artist,size=21)
                        }
                        Btn(if(m.isPlaying)I.Pause else I.PlayArrow,"Play album",Base,23,Modifier.background(Accent,CircleShape)){
                            if(m.current!=null)m.toggle()else m.play(m.album(feature).tracks)
                        }
                    }
                }
            }
        }
        if(rec.isEmpty())item{Empty("No albums in this library.","Server settings"){m.go("Server")}}
        else if(rec.size>1){
            item{Rail("Recently added",remember(rec,feature?.albumId){rec.filterNot{it.id==feature?.albumId}})}
            item{Spacer(Modifier.height(22.dp));Rail("On repeat",remember(rec){rec.sortedByDescending{r->r.tracks.sumOf{it.plays}}})}
            item{Rail("Rediscover",remember(rec,m.homeRefresh){rec.shuffled()})}
        }
    }
    }
    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.TopEnd){
        Row(Modifier.padding(top=top+13.dp,end=15.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)){
            val button=Modifier.liquid(backdrop,26,glassTone).background(Ivory.copy(.065f))
            Btn(I.History,"History",mod=button){m.go("History")}
            Btn(I.Settings,"Settings",mod=button){m.go("Settings")}
            Box(button.size(48.dp).press{m.go("Profile")},contentAlignment=Alignment.Center){
                Portrait(42.dp)
            }
        }
    }
}
@Composable fun Rail(title:String,albums:List<Record>){
    val m=vm.current
    Heading(title){m.go("Albums")}
    LazyRow(contentPadding=PaddingValues(horizontal=22.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
        items(albums.take(18),key={it.id}){r->AlbumCard(r,Modifier.width(162.dp))}
    }
}
@Composable fun AlbumCard(r:Record,mod:Modifier){
    val m=vm.current
    val h=feedback()
    Column(mod.combinedClickable(onClick={h.play();m.go("Album/"+r.id)},onLongClick={h.play(Touch.Lift);m.actions=r.first;m.sheet="Album actions"})){
        Art(r.first.art,Modifier.fillMaxWidth().aspectRatio(1f))
        Names(r.name,r.artist,Modifier.padding(top=9.dp))
    }
}
