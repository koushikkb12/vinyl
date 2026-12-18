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
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import androidx.compose.foundation.pager.*
import kotlinx.coroutines.flow.drop
import kotlin.math.*
@Composable fun CoverFlow(){
    val m=vm.current
    val host=LocalContext.current as? MainActivity
    DisposableEffect(Unit){
        val bar=if(android.os.Build.VERSION.SDK_INT>=30)host?.window?.insetsController else null
        if(android.os.Build.VERSION.SDK_INT>=30)bar?.hide(android.view.WindowInsets.Type.statusBars())
        onDispose{if(android.os.Build.VERSION.SDK_INT>=30)bar?.show(android.view.WindowInsets.Type.statusBars())}
    }
    var back by remember{mutableStateOf(false)}
    var search by remember{mutableStateOf(false)}
    var query by remember{mutableStateOf("")}
    val records=remember(m.records,query){m.records.filter{it.name.contains(query,true)||it.artist.contains(query,true)}}
    val loops=if(records.size>=3)101 else 1
    val pager=key(query){
        rememberPagerState(initialPage=records.size*(loops/2)+records.indexOfFirst{it.id==m.current?.albumId}.coerceAtLeast(0)){records.size*loops}
    }
    val h=feedback()
    LaunchedEffect(pager){snapshotFlow{pager.currentPage}.drop(1).collect{h.play(Touch.Step)}}
    val angle by animateFloatAsState(if(back)180f else 0f,tween(if(m.on("Reduce motion"))0 else 420))
    val scope=rememberCoroutineScope()
    val portrait=!wide()
    Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(),horizontalAlignment=Alignment.CenterHorizontally){
        Row(Modifier.fillMaxWidth().padding(horizontal=20.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
            Btn(I.Close,"Close albums"){if(back)back=false else m.back()}
            if(search)Field(query,"Find albums",Modifier.weight(1f)){query=it;back=false}
            else Text("Albums",fontWeight=FontWeight.SemiBold)
            Btn(I.Search,"Search albums"){search=!search;if(!search)query=""}
        }
        val record=records.getOrNull(pager.currentPage%records.size.coerceAtLeast(1))
        if(records.isEmpty()){Empty("No matching records");return@Column}
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()){
            val side=minOf(maxHeight*.84f,maxWidth*(if(portrait).62f else .26f))
            val gutter=(maxWidth-side)/2
            HorizontalPager(pager,contentPadding=PaddingValues(horizontal=gutter),pageSize=PageSize.Fixed(side),
                pageSpacing=-side*.22f,beyondViewportPageCount=2,userScrollEnabled=!back,modifier=Modifier.fillMaxSize()){i->
                val d=i-pager.currentPage-pager.currentPageOffsetFraction
                val level=abs(d).coerceIn(0f,1f)
                val r=records[i%records.size]
                val selected=i==pager.currentPage
                Column(Modifier.width(side).zIndex(-abs(d)).graphicsLayer{
                    cameraDistance=78f
                    rotationY=if(selected&&angle>0)if(angle<90)angle else angle-180 else -d.coerceIn(-1f,1f)*49
                    translationX=d.coerceIn(-1f,1f)*size.width*.15f
                    scaleY=1-level*.16f;scaleX=scaleY;alpha=(1f-abs(d)*.15f).coerceIn(.3f,1f)
                    transformOrigin=TransformOrigin(.5f,.425f)
                }){
                    if(selected&&angle>90){
                        LazyColumn(Modifier.size(side).glass(6)){
                            item{TextButton({back=false}){Text("‹  "+r.name)}}
                            itemsIndexed(r.tracks){j,t->TrackRow(t,r.tracks,j,true){m.play(r.tracks,j);back=false}}
                        }
                    }else{
                        Art(r.first.art,Modifier.size(side).press{
                            if(selected)back=true else scope.launch{pager.animateScrollToPage(i)}
                        },4,r.name)
                        Box(Modifier.fillMaxWidth().height(side*.17f).clipToBounds()){
                            Art(r.first.art,Modifier.requiredSize(side).align(Alignment.TopCenter).wrapContentSize(Alignment.TopCenter,unbounded=true)
                                .graphicsLayer{scaleY=-1f;translationY=-size.height*.415f;alpha=.33f},4)
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color.Black))))
                        }
                    }
                }
            }
        }
        if(record!=null){
            Row(Modifier.widthIn(max=365.dp).fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Btn(if(m.liked(record.first))I.Favorite else I.FavoriteBorder,"Favourite"){m.star(record.first)}
                Column(Modifier.weight(1f).press{back=!back},horizontalAlignment=Alignment.CenterHorizontally){
                    Text(record.name,fontWeight=FontWeight.Bold,maxLines=1,fontSize=20.sp)
                    Text(record.artist,color=Sub,fontSize=14.sp,maxLines=1)
                }
                Btn(I.QueueMusic,"Show songs"){back=!back}
            }
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
                Btn(I.FastRewind,"Previous"){m.skip(-1)}
                Btn(if(m.isPlaying&&m.current?.albumId==record.id)I.Pause else I.PlayArrow,"Play album",size=30){
                    if(m.current?.albumId==record.id)m.toggle()else m.play(record.tracks)
                }
                Btn(I.FastForward,"Next"){m.skip(1)}
                if(m.current!=null)Btn(I.Lyrics,"Lyrics"){m.go("Player");m.go("Lyrics")}
            }
        }
    }
}
