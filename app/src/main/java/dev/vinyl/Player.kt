package dev.vinyl

import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import androidx.media3.common.Player
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import android.content.Intent
import java.text.SimpleDateFormat
import java.util.Date

fun clock(ms:Long)="${ms/60000}:${((ms/1000)%60).toString().padStart(2,'0')}"
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Seek(){
    val m=vm.current
    var drag by remember(m.current?.id){mutableStateOf<Float?>(null)}
    val duration=m.duration.coerceAtLeast(1L)
    val ratio=drag?:(m.position.toFloat()/duration).coerceIn(0f,1f)
    Column{
        Slider(ratio,{drag=it},Modifier.height(32.dp),onValueChangeFinished={drag?.let{m.controller?.seekTo((it*duration).toLong())};drag=null},
            // Reserve the thumb's touch geometry for Slider, then paint both parts
            // on a shared axis to avoid independent rounding at odd pixel sizes.
            thumb={Spacer(Modifier.size(12.dp))},
            track={
                Canvas(Modifier.fillMaxWidth().height(16.dp)){
                    val rtl=layoutDirection==LayoutDirection.Rtl
                    val start=Offset(if(rtl)size.width else 0f,center.y)
                    val end=Offset(size.width-start.x,center.y)
                    val dot=Offset(start.x+(end.x-start.x)*ratio,center.y)
                    val width=5.dp.toPx()
                    drawLine(Ivory.copy(.24f),start,end,width,StrokeCap.Round)
                    drawLine(Accent,start,dot,width,StrokeCap.Round)
                    drawCircle(Accent,6.dp.toPx(),dot)
                }
            })
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
            Text(clock((duration*ratio).toLong()),color=Ivory.copy(.8f),fontSize=12.sp)
            Text("−"+clock((duration*(1-ratio)).toLong()),color=Ivory.copy(.8f),fontSize=12.sp)
        }
    }
}
@Composable internal fun PlaybackButton(side:Int,glyph:Int,showBuffering:Boolean=false){
    val m=vm.current
    val reduced=m.on("Reduce motion")
    val playing=m.isPlaying
    val buffering=showBuffering&&m.buffering&&playing
    var loading by remember{mutableStateOf(false)}
    LaunchedEffect(buffering){
        if(buffering)delay(220)
        loading=buffering
    }
    Box(Modifier.size(side.dp).clip(CircleShape).press{m.toggle()},contentAlignment=Alignment.Center){
        Crossfade(if(loading&&buffering)2 else if(playing)1 else 0,animationSpec=tween(if(reduced)0 else 145)){mode->
            Box(Modifier.size(glyph.dp),contentAlignment=Alignment.Center){
                if(mode==2)CircularProgressIndicator(Modifier.size(26.dp))
                else Icon(if(mode==1)I.Pause else I.PlayArrow,if(mode==1)"Pause" else "Play",Modifier.fillMaxSize(),tint=Accent)
            }
        }
    }
}

@Composable fun Transport(compact:Boolean=false){
    val m=vm.current
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
        if(!compact)Btn(I.Shuffle,"Shuffle",if(m.shuffle)Accent else Sub,21){m.controller?.shuffleModeEnabled=!m.shuffle}
        Btn(I.FastRewind,"Previous",size=37){m.skip(-1)}
        PlaybackButton(if(compact)48 else 70,if(compact)34 else 51,true)
        Btn(I.FastForward,"Next",size=37){m.skip(1)}
        if(!compact)Btn(if(m.repeatMode==Player.REPEAT_MODE_ONE)I.RepeatOne else I.Repeat,"Repeat",if(m.repeatMode==0)Sub else Accent,22){
            m.controller?.repeatMode=when(m.repeatMode){0->2;2->1;else->0}
        }
    }
}
@Composable fun outputIcon(signal:Signal):ImageVector{
    val drawable=remember(signal.kind,signal.device){deviceDrawable(signal.kind,signal.device)}
    if(drawable!=null)return ImageVector.vectorResource(drawable)
    return when(signal.kind){
        OutputKind.Phone->I.PhoneAndroid
        OutputKind.Bluetooth->I.BluetoothAudio
        OutputKind.Speaker->I.Speaker
        OutputKind.Display->I.Tv
        else->I.VolumeUp
    }
}
@Composable private fun PlayerTool(page:String,icon:ImageVector){
    val m=vm.current
    val selected=m.route==page
    val amount by animateFloatAsState(if(selected)1f else 0f,if(m.on("Reduce motion"))snap() else tween(245))
    Box(Modifier.size(48.dp).press{
        when{
            selected->m.back()
            m.route=="Player"->m.go(page)
            else->m.route=page
        }
    },contentAlignment=Alignment.Center){
        Box(Modifier.size(39.dp).background(Ivory.copy(.18f*amount),RoundedCornerShape(13.dp)))
        Icon(icon,page,Modifier.size(25.dp),tint=Ivory)
    }
}
@Composable fun Tools(){
    val m=vm.current
    val sig by AudioState.signal.collectAsState()
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
        PlayerTool("Lyrics",I.Lyrics)
        Box(Modifier.weight(1f),contentAlignment=Alignment.Center){
        Row(Modifier.heightIn(min=48.dp).press{m.sheet="Output"}.padding(horizontal=10.dp),
            verticalAlignment=Alignment.CenterVertically){
            Icon(outputIcon(sig),null,Modifier.size(23.dp),tint=Ivory.copy(.94f))
            Text(sig.device,Modifier.weight(1f,fill=false).padding(start=7.dp),color=Ivory.copy(.9f),fontSize=13.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            HapticsIndicator(separated=true)
        }
        }
        PlayerTool("Queue",I.QueueMusic)
    }
}
// Keep measured player and lyric panes across toggles. Unplaced panes
// have no hit targets and do not render behind the active pane.
@Composable private fun PlayerPane(show:Boolean,retain:Boolean,reduced:Boolean,body:@Composable ColumnScope.()->Unit){
    val opacity=animateFloatAsState(if(show)1f else 0f,when{
        reduced->snap()
        show->tween(210,delayMillis=95)
        else->tween(125)
    })
    val fading by remember{derivedStateOf{opacity.value>0f}}
    if(!retain&&!show&&!fading)return
    val accessibility=if(show)Modifier else Modifier.clearAndSetSemantics{}
    Column(Modifier.fillMaxSize().then(accessibility).layout{measurable,constraints->
        val pane=measurable.measure(constraints)
        layout(pane.width,pane.height){
            if(show||fading)pane.placeWithLayer(0,0){
                compositingStrategy=CompositingStrategy.ModulateAlpha
                alpha=opacity.value
            }
        }
    },content=body)
}

@Composable internal fun Now(page:String,bounds:PlayerBounds,progress:()->Float){
    val details=page!="Player"
    val m=vm.current
    val t=m.current
    if(t==null){LaunchedEffect(Unit){m.back()};return}
    val land=wide()
    val colors=m.on("Artwork colours",true)
    val reduced=m.on("Reduce motion")
    Box(Modifier.fillMaxSize()){
        if(colors){
            ArtworkField(t.art,reduced)
            val shade by animateFloatAsState(if(details).22f else 0f,if(reduced)snap() else tween(430))
            Box(Modifier.fillMaxSize().drawBehind{if(shade>0f)drawRect(Color.Black.copy(shade))})
        }
        if(land){
            Row(Modifier.revealControls(progress).safeDrawingPadding().padding(15.dp),horizontalArrangement=Arrangement.spacedBy(19.dp)){
                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                    PlayingCover(t.art,Modifier.weight(1f).aspectRatio(1f),6)
                    Names(t.title,t.artist)
                    Transport(true);Tools()
                }
                Column(Modifier.weight(1f).fillMaxHeight()){
                    Crossfade(page,Modifier.weight(1f),animationSpec=tween(if(reduced)0 else 300)){mode->
                        when(mode){
                            "Queue"->Queue()
                            "Lyrics"->Lyrics(t,Modifier.fillMaxSize())
                            else->Column(Modifier.verticalScroll(rememberScrollState())){TrackName(t)}
                        }
                    }
                    Seek()
                }
            }
            Btn(I.Close,"Back",mod=Modifier.safeDrawingPadding()){m.back()}
            Btn(I.MoreHoriz,"Track options",mod=Modifier.align(Alignment.TopEnd).safeDrawingPadding()){m.actions=t;m.sheet="Track"}
        }else Column(Modifier.safeDrawingPadding().padding(horizontal=25.dp,vertical=8.dp)){
            val slots=remember{CoverSlots()}
            Box(Modifier.weight(1f).fillMaxWidth()){
                var ready by remember{mutableStateOf(false)}
                LaunchedEffect(bounds){
                    snapshotFlow{bounds.amount}.first{it>=1f}
                    withFrameNanos{}
                    ready=true
                }
                for(mode in playerPages)key(mode){
                    val retain=mode=="Player"||(mode=="Lyrics"&&ready&&m.liveText!=null)
                    PlayerPane(mode==page,retain,reduced){
                        Row(Modifier.fillMaxWidth().height(54.dp).revealControls(progress),verticalAlignment=Alignment.CenterVertically){
                            Btn(I.KeyboardArrowDown,"Close",size=29){m.back()}
                            if(mode=="Player"){
                                Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                                    Text("PLAYING FROM",color=Ivory.copy(.79f),fontSize=10.sp,letterSpacing=1.6.sp)
                                    Text(t.album,fontSize=15.sp,fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis)
                                }
                            }else{
                                Box(Modifier.size(49.dp).onGloballyPositioned{slots.small=it.boundsInRoot()}.press{m.back()})
                                Names(t.title,t.artist,Modifier.weight(1f).padding(start=12.dp))
                            }
                            Btn(I.MoreHoriz,"Track options"){m.actions=t;m.sheet="Track"}
                        }
                        when(mode){
                            "Lyrics"->Lyrics(t,Modifier.weight(1f).padding(vertical=16.dp))
                            "Queue"->Queue(Modifier.weight(1f).padding(top=12.dp,bottom=8.dp))
                            else->{
                                Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){
                                    Box(Modifier.aspectRatio(1f).onGloballyPositioned{slots.large=it.boundsInRoot()})
                                }
                                Column(Modifier.revealControls(progress)){TrackName(t)}
                                Spacer(Modifier.height(11.dp))
                            }
                        }
                    }
                }
                MovingCover(t.art,slots,bounds,progress,details,m.isPlaying,reduced)
            }
            Column(Modifier.fillMaxWidth().revealControls(progress)){
                Seek()
                Spacer(Modifier.height(21.dp))
                Transport()
                Spacer(Modifier.height(24.dp))
                Tools()
            }
        }
    }
}
@Composable private fun FavouriteButton(track:Track)=key(track.id){
    val m=vm.current
    val reduced=m.on("Reduce motion")
    val touch=feedback()
    val liked=m.liked(track)
    val interaction=remember{MutableInteractionSource()}
    val pressed by interaction.collectIsPressedAsState()
    val pulse=remember{Animatable(1f)}
    var wasLiked by remember{mutableStateOf(liked)}
    LaunchedEffect(liked,reduced){
        val changed=wasLiked!=liked
        wasLiked=liked
        if(reduced||!changed)pulse.snapTo(1f)
        else{
            pulse.snapTo(0f)
            pulse.animateTo(1f,tween(if(liked)360 else 200,easing=LinearEasing))
        }
    }
    IconButton(interactionSource=interaction,onClick={touch.play(if(liked)Touch.Select else Touch.Confirm);m.star(track)},
        modifier=Modifier.size(48.dp).drawBehind{
            val p=pulse.value
            if(liked&&p<1f){
                val radius=(11f+15f*p).dp.toPx()
                drawCircle(Accent.copy(.4f*(1f-p)),radius,style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                repeat(8){i->
                    val angle=i*Math.PI/4+.2
                    val distance=radius*(if(i%2==0)1.1f else .94f)
                    drawCircle(if(i%2==0)Ivory.copy(1f-p) else Color(0xffffb09b).copy(1f-p),
                        (2.1f*(1f-p)).dp.toPx(),center+Offset(kotlin.math.cos(angle).toFloat(),kotlin.math.sin(angle).toFloat())*distance)
                }
            }
        }){
        Icon(if(liked)I.Favorite else I.FavoriteBorder,
            if(liked)"Remove favourite" else "Favourite",
            Modifier.size(28.dp).graphicsLayer{
                val p=pulse.value
                val wave=kotlin.math.sin(p*Math.PI*3).toFloat()*(1f-p)
                scaleX=if(pressed&&!reduced).9f else 1f+wave*(if(liked).35f else -.19f)
                scaleY=scaleX
                rotationZ=-8f*wave
            },tint=if(liked)lerp(Color(0xffff907f),Accent,pulse.value) else Accent)
    }
}
@Composable fun TrackName(t:Track){
    val m=vm.current
    Row(verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){
            Text(t.title,fontSize=29.sp,lineHeight=41.sp,letterSpacing=(-1.5).sp,fontWeight=FontWeight.Bold,maxLines=2,overflow=TextOverflow.Ellipsis)
            Text(t.artist,Modifier.clickable{m.go("Artist/"+t.artist)},color=Ivory.copy(.83f),fontSize=19.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
        }
        FavouriteButton(t)
    }
    QualityLabel(t)
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Sheets(name:String){
    val m=vm.current
    val t=if(name in listOf("Track","Track information","Album actions"))m.actions else m.current
    val sig by AudioState.signal.collectAsState()
    val c=LocalContext.current
    ModalBottomSheet({m.sheet=""},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),contentColor=Ivory,containerColor=Color(0xff202020)){
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom=18.dp)){
            if(t!=null&&name!="Source quality")Row(Modifier.padding(19.dp,7.dp),verticalAlignment=Alignment.CenterVertically){
                Art(t.art,Modifier.size(55.dp))
                if(name=="Album actions")Names(t.album,t.albumArtist,Modifier.padding(start=12.dp))
                else Names(t.title,t.artist,Modifier.padding(start=12.dp))
            }
            if(name !in listOf("Track","Album actions","Signal path","Source quality"))Heading(name)
            when(name){
                "Album actions"->if(t!=null){
                    val tracks=m.album(t).tracks
                    val count=countLabel(tracks.size,"song")
                    RowAction("Play next",I.PlaylistPlay,count){m.enqueue(tracks,true);m.sheet=""}
                    RowAction("Add to queue",I.PlaylistAdd,count){m.enqueue(tracks);m.sheet=""}
                    RowAction("Go to album",I.Album){m.go("Album/"+t.albumId)}
                    RowAction("Find in Vinyl",I.Album){m.find(t)}
                }
                "Track"->if(t!=null){
                    RowAction("Play next",I.PlaylistPlay){m.enqueue(t,true);m.sheet=""}
                    RowAction("Add to queue",I.PlaylistAdd){m.enqueue(t);m.sheet=""}
                    if(t.id==m.current?.id)MusicHapticsControl()
                    LyricSync(t)
                    if(t.id==m.current?.id&&m.route=="Lyrics")RowAction("Lyrics providers",I.LibraryMusic,
                        m.lyricMatch?.source.orEmpty().ifEmpty{"Choose sources"}){m.go("Lyric settings")}
                    RowAction(if(m.liked(t))"Remove favourite" else "Favourite",I.Favorite){m.star(t);m.sheet=""}
                    RowAction("Go to album",I.Album){m.sheet="";m.go("Album/"+t.albumId)}
                    RowAction("Go to artist",I.Person){m.sheet="";m.go("Artist/"+t.artist)}
                    RowAction("Find in Vinyl",I.Album){m.find(t)}
                    RowAction("Track information",I.Info){m.sheet="Track information"}
                    RowAction("Sleep timer",I.Bedtime){m.sheet="Timer"}
                }
                "Timer"->{
                    if(AudioState.until>0)Text("Stopping at "+SimpleDateFormat("HH:mm").format(Date(AudioState.until)),Modifier.padding(20.dp))
                    listOf(15,30,45,60,-1,0).forEach{mins->RowAction(when(mins){0->"Cancel timer";-1->"End of track";else->"$mins minutes"},I.Timer){
                        AudioState.service?.timer(mins);m.sheet=""
                    }}
                }
                "Track information"->if(t!=null)Text("${t.album} · ${t.genre}\n${t.quality}\n${t.kbps} kbps · ${clock(t.seconds*1000L)}\nDisc ${t.disc} · Track ${t.number}",Modifier.padding(20.dp))
                "Output"->{
                    RowAction(sig.device,outputIcon(sig),"Open system output controls"){
                        runCatching{
                            if(Build.VERSION.SDK_INT<34||!MediaRouter2.getInstance(c).showSystemOutputSwitcher())
                                c.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
                        }.onFailure{m.issue="Use Android media output controls."}
                        m.sheet=""
                    }
                    RowAction("Signal path",I.GraphicEq){m.sheet="Signal path"}
                }
                "Signal path"->SignalPath(t,sig)
                "Source quality"->CollectionDetails()
            }
        }
    }
}
