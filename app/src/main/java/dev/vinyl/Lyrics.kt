package dev.vinyl

import androidx.compose.runtime.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.DragInteraction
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
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import androidx.compose.ui.text.*
import org.json.*
import android.net.Uri

data class Word(val start:Long,val from:Int,val to:Int)
data class Cue(val start:Long,val line:String,val words:List<Word> = emptyList(),val translation:String="")
fun parseServer(obj:JSONObject,lang:String):List<Cue>{
    val all=obj.optJSONObject("lyricsList")?.optJSONArray("structuredLyrics").objects()
    val tracks=all.filter{it.str("kind","main")=="main"}
    val primary=tracks.firstOrNull{it.str("lang")==lang&&it.optBoolean("synced")}?:tracks.firstOrNull{it.optBoolean("synced")}?:tracks.firstOrNull()?:return emptyList()
    val translations=all.filter{it.str("kind")=="translation"}
    val translated=(translations.firstOrNull{it.str("lang")==lang}?:translations.firstOrNull())?.optJSONArray("line").objects().associateBy{it.optLong("start",-2)}
    val cueLines=primary.optJSONArray("cueLine").objects().associateBy{it.optInt("index")}
    return primary.optJSONArray("line").objects().mapIndexed{i,v->
        val at=v.optLong("start",-1)
        val cue=cueLines[i]
        val line=cue?.str("value",v.str("value"))?:v.str("value")
        val b=line.toByteArray()
        val words=cue?.optJSONArray("cue").objects().mapNotNull{w->
            val from=w.optInt("byteStart",-1);val to=w.optInt("byteEnd",-1)+1
            if(from<0||to<=from||to>b.size)null else Word(w.optLong("start")+primary.optLong("offset"),b.decodeToString(0,from).length,b.decodeToString(0,to).length)
        }
        Cue(if(at>=0)at+primary.optLong("offset")else -1,line.ifBlank{"•••"},words,translated[at]?.str("value").orEmpty())
    }
}
fun List<Cue>.pack()=JSONArray(map{c->JSONArray(listOf(c.start,c.line,c.translation,JSONArray(c.words.map{JSONArray(listOf(it.start,it.from,it.to))}))) }).toString()
fun unpack(data:String)=JSONArray(data).run{List(length()){i->
    getJSONArray(i).run{Cue(getLong(0),getString(1),getJSONArray(3).run{List(length()){j->
        getJSONArray(j).run{Word(getLong(0),getInt(1),getInt(2))}
    }},getString(2))}
}}
fun demoLines()=listOf("There's a space between the signs","Where the city lets us breathe","We move in slow motion","Like light across the water","Stay until the colours run","From the edges of the sky","•••","We move in slow motion","Like light across the water","•••").mapIndexed{i,str->
    val start=i*4700L
    Cue(start,str,Regex("\\S+").findAll(str).mapIndexed{j,m->Word(start+j*550L,m.range.first,m.range.last+1)}.toList())
}
private fun Modifier.lyricEdges()=graphicsLayer{
    compositingStrategy=CompositingStrategy.Offscreen
}.drawWithCache{
    // Mask only the scrolling text. The artwork remains visible through the fade.
    val mask=Brush.verticalGradient(
        0f to Color.Transparent, .04f to Color.Black.copy(.13f),
        .11f to Color.Black.copy(.77f), .16f to Color.Black,
        .82f to Color.Black, .88f to Color.Black.copy(.78f),
        .96f to Color.Black.copy(.13f), 1f to Color.Transparent)
    onDrawWithContent{
        drawContent()
        drawRect(mask,blendMode=BlendMode.DstIn)
    }
}

private fun Music.lyricKey(t:Track)="shift"+app.space+t.id
private fun Music.lyricOffset(t:Track)=value(lyricKey(t),"0").toLongOrNull()?:0L

@Composable fun LyricSync(t:Track){
    val m=vm.current
    if(m.current?.id!=t.id || m.liveText?.takeIf{it.first==t.id}?.second?.any{it.start>=0}!=true)return
    val offset=m.lyricOffset(t)
    Row(Modifier.fillMaxWidth().padding(start=22.dp,end=10.dp).heightIn(min=62.dp),
        verticalAlignment=Alignment.CenterVertically){
        Icon(I.Lyrics,null,tint=Accent)
        Text("Lyrics sync",Modifier.weight(1f).padding(horizontal=14.dp),fontWeight=FontWeight.SemiBold,fontSize=17.sp)
        Btn(I.Remove,"Delay lyrics by 100 milliseconds"){m.set(m.lyricKey(t),offset-100)}
        Text((if(offset>0)"+" else "")+"$offset ms",fontSize=14.sp,textAlign=TextAlign.Center,
            modifier=Modifier.widthIn(min=64.dp))
        Btn(I.Add,"Advance lyrics by 100 milliseconds"){m.set(m.lyricKey(t),offset+100)}
    }
}

internal fun cueIndex(lines:List<Cue>,position:Long,offset:Long):Int =
    lines.indexOfLast{it.start>=0&&it.start<=position+offset}

internal fun cueSeekTime(cue:Cue,offset:Long)=(cue.start-offset).coerceAtLeast(0L)

// Some output routes report their position in chunks. Interpolate between
// samples on the display clock, keeping pause, stalls and seeks authoritative.
internal class LyricClock{
    private var frame=-1L
    private var latest=-1L
    private var time=0L
    private var displayed=0.0
    fun sample(nanos:Long,position:Long,playing:Boolean):Long{
        val predicted=displayed+(nanos-frame)/1_000_000.0
        if(!playing||frame<0||position<latest||nanos-frame>250_000_000L||
            (position!=latest&&kotlin.math.abs(position-predicted)>90)){
            displayed=position.toDouble()
            time=nanos
        }else if(position!=latest){
            // Correct small decoder jitter over several frames.
            displayed=maxOf(displayed,predicted+(position-predicted)*.24)
            time=nanos
        }else if(nanos-time<=1_000_000_000L){
            displayed=predicted
        }
        latest=position
        frame=nanos
        return displayed.toLong()
    }
}

@Composable fun Lyrics(t:Track,mod:Modifier){
    val m=vm.current
    val h=feedback()
    val reduced=m.on("Reduce motion")
    val focusOrigin=TransformOrigin(if(LocalLayoutDirection.current==LayoutDirection.Rtl)1f else 0f,.5f)
    val lines=m.liveText?.takeIf{it.first==t.id}?.second
    val offset=m.lyricOffset(t)
    var manual by remember(t.id){mutableStateOf(false)}
    Box(mod.fillMaxWidth(),contentAlignment=Alignment.Center){
        if(lines==null)CircularProgressIndicator()
        else if(lines.isEmpty())Empty("No lyrics found","Retry"){m.prepareLyrics(t)}
        else {
            val timed=remember(lines){lines.any{it.start>=0}}
            val frameClock=remember(t.id){mutableLongStateOf(m.position)}
            var clock by frameClock
            val list=key(t.id){rememberLazyListState(initialFirstVisibleItemIndex=
                remember(t.id,lines){cueIndex(lines,clock,offset).coerceAtLeast(0)})}
            var tap by remember(t.id){mutableIntStateOf(0)}
            val playing=m.isPlaying
            // Only the visible timed lyrics need frame-level accuracy. Keep the
            // rest of the UI on the inexpensive progress-update interval.
            LaunchedEffect(t.id,lines,offset,playing,m.route){
                if(!timed)return@LaunchedEffect
                if(m.route!="Lyrics"){
                    // Prepare only new lines while the pane is hidden, never animate words.
                    snapshotFlow{cueIndex(lines,m.position,offset)}.collect{clock=m.position}
                    return@LaunchedEffect
                }
                if(!playing){
                    snapshotFlow{m.position}.collect{clock=it}
                }else{
                    val sync=LyricClock()
                    while(isActive){
                        withFrameNanos{time->
                            val engine=AudioState.service?.engine
                            if(engine!=null&&engine.currentMediaItem?.mediaId==t.id){
                                clock=sync.sample(time,engine.currentPosition.coerceAtLeast(0),engine.isPlaying)
                            }else clock=m.position
                        }
                    }
                }
            }
            val active by remember(t.id,lines,offset){derivedStateOf{cueIndex(lines,clock,offset)}}
            LaunchedEffect(list){
                list.interactionSource.interactions.collect{if(it is DragInteraction.Start)manual=true}
            }
            LaunchedEffect(manual,manual&&list.isScrollInProgress){
                if(manual&&!list.isScrollInProgress){delay(3500);manual=false}
            }
            LaunchedEffect(t.id,active,manual,reduced,tap){
                if(!manual&&active>=0){
                    val row=list.layoutInfo.visibleItemsInfo.firstOrNull{it.index==active}
                    if(reduced||row==null||m.route!="Lyrics")list.requestScrollToItem(active)
                    else if(row.offset!=0)list.animateScrollBy(row.offset.toFloat(),tween(390,easing=CubicBezierEasing(.22f,.08f,.18f,1f)))
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize()){
                val inset=if(timed)maxHeight*.32f else maxHeight*.16f
                LazyColumn(Modifier.fillMaxSize().lyricEdges(),
                    state=list,contentPadding=PaddingValues(top=inset,bottom=if(timed)maxHeight*.62f else maxHeight*.18f)){
                    itemsIndexed(lines){i,c->
                        val chosen=i==active
                        val intensity=animateFloatAsState(
                            if(chosen||!timed)1f else 0f,if(reduced)snap() else tween(335,easing=LinearOutSlowInEasing))
                        // Lay out at full size so changing focus never rewraps a line.
                        Column(Modifier.fillMaxWidth().graphicsLayer{
                            transformOrigin=focusOrigin
                            compositingStrategy=CompositingStrategy.ModulateAlpha
                            alpha=.42f+.58f*intensity.value
                            scaleX=if(reduced)1f else .79f+.21f*intensity.value
                            scaleY=scaleX
                        }.clickable(interactionSource=null,indication=null,enabled=c.start>=0){
                            val target=cueSeekTime(c,offset)
                            val engine=AudioState.service?.engine
                            if(engine!=null&&engine.currentMediaItem?.mediaId==t.id)engine.seekTo(target)
                            else if(m.current?.id==t.id)m.controller?.seekTo(target)
                            else return@clickable
                            m.position=target;clock=target;manual=false;tap++
                            h.play(Touch.Step)
                        }.padding(vertical=10.dp)){
                            LyricLine(c,timed,chosen,reduced,intensity,frameClock,offset,lines.getOrNull(i+1)?.start)
                            if(m.on("Show translations",true)&&c.translation.isNotEmpty())Text(c.translation,color=Ivory)
                        }
                    }
                    val credit=m.lyricMatch
                    if(credit!=null&&credit.video.isNotBlank())item{
                        val handler=LocalUriHandler.current
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                            TextButton({handler.openUri("https://unison.betterlyrics.org/song/"+Uri.encode(credit.video))}){Text("Lyrics from Unison")}
                            TextButton({handler.openUri("https://unison.betterlyrics.org/curator/"+Uri.encode(credit.submitter))}){Text(credit.author)}
                        }
                    }
                }
            }
        }
    }
}
