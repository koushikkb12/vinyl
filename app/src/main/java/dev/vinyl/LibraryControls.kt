package dev.vinyl

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import com.kyant.backdrop.backdrops.LayerBackdrop

@Composable internal fun LibraryShuffle(layer:LayerBackdrop,count:Int,albums:Boolean,filtered:Boolean,play:()->Unit){
    Row(Modifier.fillMaxWidth().padding(horizontal=21.dp,vertical=4.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
        Text(countLabel(count,if(albums)"album" else "song"),fontSize=14.sp,color=Sub,modifier=Modifier.weight(1f))
        Row(Modifier.heightIn(min=46.dp).clearGlass(layer).background(Ivory.copy(.095f))
            .press(Touch.Confirm,play).padding(horizontal=17.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
            Icon(I.Shuffle,null,Modifier.size(20.dp),tint=Color.White)
            Text(if(filtered)"Shuffle results" else "Shuffle all",color=Color.White,fontSize=15.sp,
                fontWeight=FontWeight.SemiBold,style=LocalTextStyle.current.copy(
                    shadow=Shadow(Color.Black.copy(.52f),androidx.compose.ui.geometry.Offset(0f,1f),5f)))
        }
    }
}

internal fun songSections(songs:List<Track>):List<Pair<String,Int>>{
    val sections=linkedMapOf<String,Int>()
    songs.forEachIndexed{i,t->
        val letter=t.title.firstOrNull()?.takeIf{it.isLetter()}?.uppercase() ?:"#"
        sections.putIfAbsent(letter,i)
    }
    return sections.toList()
}

@Composable internal fun SongIndex(songs:List<Track>,state:LazyListState,mod:Modifier){
    val sections=remember(songs){songSections(songs)}
    if(sections.size<2)return
    val scope=rememberCoroutineScope()
    val touch=feedback()
    var pressed by remember(sections){mutableIntStateOf(-1)}
    val active by remember(state,sections){derivedStateOf{
        sections.indexOfLast{it.second<=state.firstVisibleItemIndex}
    }}
    fun jump(i:Int){
        if(i!=pressed){
            touch.play(Touch.Step)
            scope.launch{state.scrollToItem(sections[i].second)}
        }
    }
    BoxWithConstraints(mod.width(33.dp),contentAlignment=Alignment.Center){
        val line=with(LocalDensity.current){15.sp.toDp()}
        val capacity=(maxHeight/line).toInt().coerceIn(2,sections.size)
        val shown=remember(capacity,sections){List(capacity){it*sections.lastIndex/(capacity-1)}}
        // A drag can reach every section even when only some labels fit.
        Column(Modifier.fillMaxWidth().height(minOf(line*capacity,maxHeight))
            .pointerInput(sections){
                awaitEachGesture{
                    val down=awaitFirstDown()
                    fun move(y:Float){
                        val index=(y*sections.size/size.height.coerceAtLeast(1)).toInt().coerceIn(sections.indices)
                        jump(index);pressed=index
                    }
                    down.consume()
                    try{
                        move(down.position.y)
                        do{
                            val event=awaitPointerEvent()
                            val finger=event.changes.firstOrNull{it.id==down.id}?:break
                            if(finger.pressed)move(finger.position.y)
                            finger.consume()
                        }while(finger.pressed)
                    }finally{pressed=-1}
                }
            },horizontalAlignment=Alignment.CenterHorizontally){
            shown.forEach{i->
                val letter=sections[i].first
                val selected=i==if(pressed>=0)pressed else active
                Box(Modifier.weight(1f).fillMaxWidth().semantics{
                    onClick("Jump to $letter"){jump(i);true}
                },contentAlignment=Alignment.Center){
                    Text(letter,fontWeight=if(selected)FontWeight.Bold else FontWeight.Medium,
                        color=Ivory.copy(if(selected)1f else .76f),fontSize=11.sp,lineHeight=13.sp,maxLines=1)
                }
            }
        }
        if(pressed in sections.indices)Box(Modifier.offset(x=(-50).dp).size(46.dp).glass(24),contentAlignment=Alignment.Center){
            Text(sections[pressed].first,fontWeight=FontWeight.Bold,fontSize=22.sp)
        }
    }
}

@Composable internal fun QueueSuggestions(suggestions:List<Record>){
    val m=vm.current
    BoxWithConstraints(Modifier.fillMaxWidth()){
        val columns=if(maxWidth>=306.dp)3 else 2
        val pages=suggestions.chunked(columns)
        val pager=rememberPagerState{pages.size}
        Column{
            Row(Modifier.fillMaxWidth().padding(top=16.dp,bottom=12.dp),verticalAlignment=Alignment.CenterVertically){
                Text("Add from your library",Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=19.sp)
                if(pages.size>1)Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    repeat(pages.size){i->Box(Modifier.size(5.dp).background(Ivory.copy(if(i==pager.currentPage)1f else .32f),CircleShape))}
                }
            }
            HorizontalPager(pager,modifier=Modifier.fillMaxWidth(),pageSpacing=14.dp){page->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                    repeat(columns){i->
                        val song=pages[page].getOrNull(i)?.first
                        if(song==null)Spacer(Modifier.weight(1f))
                        else Column(Modifier.weight(1f).press(Touch.Confirm){m.enqueue(song)}){
                            Box{
                                Art(song.art,Modifier.fillMaxWidth().aspectRatio(1f),9)
                                Icon(I.Add,"Add "+song.title,Modifier.align(Alignment.BottomEnd).padding(6.dp)
                                    .background(Base.copy(.63f),CircleShape).padding(4.dp).size(19.dp),tint=Ivory)
                            }
                            Names(song.title,song.artist,Modifier.fillMaxWidth().padding(top=7.dp),14)
                        }
                    }
                }
            }
        }
    }
}

internal fun queueDuration(minutes:Long)=when{
    minutes<1->"Under a minute"
    minutes<60->"$minutes min"
    minutes%60==0L->"${minutes/60} hr"
    else->"${minutes/60} hr ${minutes%60} min"
}

// Remove contiguous runs from the end, preserving current and previously played items.
internal fun removalRanges(indices:List<Int>):List<IntRange>{
    val ranges=mutableListOf<IntRange>()
    for(i in indices.sortedDescending()){
        val last=ranges.lastOrNull()
        if(last!=null&&i==last.first-1)ranges[ranges.lastIndex]=i..last.last
        else ranges.add(i..i)
    }
    return ranges
}

internal fun Modifier.queueEdges(state:LazyListState)=graphicsLayer{
    compositingStrategy=CompositingStrategy.Offscreen
}.drawWithCache{
    val edge=(25.dp.toPx()/size.height.coerceAtLeast(1f)).coerceAtMost(.18f)
    val mask=Brush.verticalGradient(
        0f to if(state.canScrollBackward)Color.Transparent else Color.Black,
        edge to Color.Black,1f-edge to Color.Black,
        1f to if(state.canScrollForward)Color.Transparent else Color.Black)
    onDrawWithContent{
        drawContent()
        drawRect(mask,blendMode=BlendMode.DstIn)
    }
}
