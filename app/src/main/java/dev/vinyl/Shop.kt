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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.pager.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import com.kyant.backdrop.backdrops.*
import androidx.compose.ui.semantics.*
import kotlinx.coroutines.flow.*
import kotlin.math.*

@Composable fun Shop(page:String) {
    val m=vm.current
    when(page){
        "Vinyl"->if(!m.on("Walk around"))Shelves() else if(!m.entered&&m.on("Show entrance",true))Entrance() else Floor()
        "Directory"->Directory()
        "Crate"->Crate()
        "Deck"->Deck()
    }
}
@Composable private fun Entrance(){
    val m=vm.current
    val touch=feedback()
    Box(Modifier.fillMaxSize()){
        Image(painterResource(R.drawable.studio),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
        val bottom=if(wide())142.dp else if(m.current==null)141.dp else 203.dp
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(0f to Color.Transparent,.48f to Base)).padding(24.dp,42.dp,24.dp,bottom)){
            Text("Vinyl",fontSize=35.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1).sp)
            Text("${countLabel(m.records.size,"album")} in your collection",color=Sub)
            Spacer(Modifier.height(16.dp))
            Button({touch.play(Touch.Lift);m.entered=true},Modifier.fillMaxWidth().height(54.dp)){Text("Enter Vinyl")}
        }
    }
}
@Composable private fun Directory(){
    val m=vm.current
    var q by rememberSaveable{mutableStateOf("")}
    val matches=remember(m.records,q){
        if(q.isBlank())m.records else m.records.filter{r->
            r.name.contains(q,true)||r.artist.contains(q,true)||r.tracks.any{it.title.contains(q,true)}
        }
    }
    WalnutWall()
    Column(Modifier.safeDrawingPadding().imePadding()){
        Title("Find a record")
        Field(q,"Album, artist or song"){q=it}
        LazyColumn{
            if(matches.isEmpty())item{Empty("No matching records")}
            items(matches,key={it.id}){r->
                Row(Modifier.fillMaxWidth().press{m.find(r.first)}.padding(20.dp,7.dp),verticalAlignment=Alignment.CenterVertically){
                    Art(r.first.art,Modifier.size(54.dp))
                    Names(r.name,r.artist,Modifier.padding(horizontal=13.dp).weight(1f))
                    Icon(I.ChevronRight,null,tint=Sub)
                }
            }
        }
    }
}
private val shelfNames=listOf("New in","All records","Favourites","Turntable")
@Composable private fun Floor(){
    val m=vm.current
    val walk=remember{Walker(m)}
    val room=rememberLayerBackdrop()
    val haptic=feedback()
    val carrying=m.hand
    val reduced=m.on("Reduce motion")
    val entrance=remember{Animatable(if(reduced)1f else 0f)}
    LaunchedEffect(Unit){
        if(!reduced)entrance.animateTo(1f,tween(650,easing=LinearOutSlowInEasing))
    }
    val bottom=when{wide()->132.dp;m.current==null->94.dp;else->166.dp}
    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom=if(wide())bottom else 0.dp)){
        val h=maxHeight
        val w=minOf(maxWidth,h*.72f)
        val aspect=w/h
        val side=(maxWidth-w)*.5f
        val target=walk.target
        LaunchedEffect(target){
            if(target==null)return@LaunchedEffect
            walk.walk(target,aspect,m)
            if(m.route!="Vinyl")return@LaunchedEffect
            val end=target.shelf
            if(end>=0){
                haptic.play(Touch.Step)
                if(!reduced)delay(120)
            }
            walk.target=null
            when(end){
                3->if(m.hand!=null||m.current!=null)m.go("Deck")else m.issue="Choose a sleeve from a crate first."
                in 0..2->{
                    m.shelf=shelfNames[end]
                    m.crate=when(end){
                        0->m.records.take(24)
                        2->m.records.filter{r->r.tracks.any{it.favourite}}
                        else->m.records.sortedBy{it.artist.lowercase()}
                    }
                    m.crateSelection=null
                    m.crateStart=0
                    m.go("Crate")
                }
            }
        }
        fun tap(stop:Stop){haptic.play();walk.target=stop}
        if(side>0.dp)Image(painterResource(R.drawable.room),null,Modifier.fillMaxSize().blur(27.dp).alpha(.45f),contentScale=ContentScale.Crop)
        Box(Modifier.width(w).height(h).align(Alignment.Center).clipToBounds().graphicsLayer{
            scaleX=1+(1-entrance.value)*.14f;scaleY=scaleX
        }){
            Image(painterResource(R.drawable.room),null,Modifier.fillMaxSize().layerBackdrop(room).pointerInput(carrying){
                detectTapGestures{p->
                    val xx=p.x/size.width;val yy=p.y/size.height
                    val stop=when{
                        yy<.39f&&xx>.47f ->stands[3]
                        xx<.36f&&yy>.64f->stands[2]
                        xx<.36f->stands[0]
                        xx>.69f->stands[1]
                        else->aisle(xx,yy)
                    }
                    tap(stop)
                }
            },contentScale=ContentScale.FillBounds)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(.74f),.2f to Color.Transparent,.77f to Color.Transparent,1f to Color.Black.copy(.72f))))
            if(target!=null&&!reduced)Canvas(Modifier.fillMaxSize()){
                val pt=Offset(target.x*size.width,target.y*size.height)
                drawCircle(Ivory.copy(.28f),16.dp.toPx(),pt)
                drawCircle(Ivory.copy(.76f),5.dp.toPx(),pt)
            }
            Listener(walk,carrying,Modifier.fillMaxSize())
            val anchors=listOf(.02f to .41f,.68f to .46f,.02f to .645f,.595f to .165f)
            if(!wide())anchors.forEachIndexed{i,(a,b)->
                if(carrying==null||i==3)Box(Modifier.offset(w*a,h*b)){
                    Marker(room,i,carrying!=null,target?.shelf==i){walk.target=stands[i]}
                }
            }
        }
        if(wide()){
            Column(Modifier.align(Alignment.CenterStart).padding(10.dp)){
                Btn(I.Search,"Find a record"){m.go("Directory")}
                repeat(3){i->Marker(room,i,false,target?.shelf==i){walk.target=stands[i]}}
            }
            Box(Modifier.align(Alignment.CenterEnd).padding(8.dp)){Marker(room,3,carrying!=null,target?.shelf==3){walk.target=stands[3]}}
        }else Box(Modifier.statusBarsPadding()){Title("Vinyl",false){
            Btn(I.Search,"Find a record",mod=Modifier.liquid(room,30)){m.go("Directory")}
        }}
        if(carrying!=null)Row(Modifier.align(Alignment.BottomCenter).padding(bottom=if(wide())12.dp else bottom+15.dp).widthIn(max=259.dp).liquid(room,32).padding(7.dp),verticalAlignment=Alignment.CenterVertically){
            Art(carrying.art,Modifier.size(43.dp))
            Names(if(m.whole)carrying.album else carrying.title,"In hand",Modifier.weight(1f).padding(horizontal=11.dp),15)
            Btn(I.Close,"Return record"){walk.target=null;m.hand=null}
        }
    }
}
@Composable private fun Marker(room:LayerBackdrop,i:Int,held:Boolean,selected:Boolean,onClick:()->Unit){
    val lit=selected||held
    val bg by animateColorAsState(if(lit)Accent else Color.Transparent)
    val ink=if(lit)Base else Ivory
    Box(Modifier.heightIn(min=48.dp).press(action=onClick),contentAlignment=Alignment.Center){
        Row(Modifier.liquid(room,30).background(bg,CircleShape).padding(12.dp,9.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)){
            if(i==3)Icon(I.Album,null,Modifier.size(16.dp),tint=ink)
            Text(if(held)"Play here" else shelfNames[i],fontWeight=FontWeight.SemiBold,fontSize=13.sp,lineHeight=16.sp,color=ink)
        }
    }
}

@Composable private fun Crate(){
    val m=vm.current
    val list=m.crate
    val haptic=feedback()
    val reduced=m.on("Reduce motion")
    val scope=rememberCoroutineScope()
    val quick=!m.on("Walk around")
    var reverse by rememberSaveable(m.crateSelection){mutableStateOf(false)}
    LaunchedEffect(m.crateSelection){if(quick){if(!reduced)delay(110);reverse=true}}
    var lifting by remember{mutableStateOf<Track?>(null)}
    val lift=remember{Animatable(0f)}
    var entire by remember{mutableStateOf(false)}
    val angle by animateFloatAsState(if(reverse)180f else 0f,tween(if(reduced)0 else 500,easing=FastOutSlowInEasing))
    BackHandler((reverse&&!quick)||lifting!=null){if(lifting==null)reverse=false}
    fun take(t:Track,all:Boolean){
        if(lifting!=null)return
        haptic.play(Touch.Lift)
        entire=all
        lifting=t
        reverse=false
    }
    LaunchedEffect(lifting){
        val t=lifting?:return@LaunchedEffect
        if(!reduced){
            if(angle>0f)delay(385)
            lift.animateTo(1f,tween(480,easing=FastOutSlowInEasing))
        }
        haptic.play(Touch.Confirm)
        m.pick(t,entire)
    }
    if(list.isEmpty()){
        Column(Modifier.safeDrawingPadding()){
            Title(m.shelf)
            Empty("This crate is empty.","All records"){m.crate=m.records;m.shelf="All records"}
        };return
    }
    val pager=key(m.shelf,m.crateSelection){
        rememberPagerState(initialPage=m.crateStart.coerceIn(list.indices)){list.size}
    }
    val record=list[pager.currentPage.coerceIn(list.indices)]
    LaunchedEffect(pager){
        snapshotFlow{pager.currentPage}.drop(1).collect{m.crateStart=it;haptic.play(Touch.Step)}
    }
    val vertical=!wide()
    Box(Modifier.fillMaxSize()){
        WalnutWall()
        Box(Modifier.fillMaxSize().background(Color.Black.copy(.32f)))
        Column(Modifier.safeDrawingPadding().fillMaxSize()){
            Title(m.shelf){Btn(I.Search,"Find a record"){m.go("Directory")}}
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()){
                val span=if(vertical)maxWidth else maxWidth*.55f
                val side=minOf(span*(if(quick).87f else .81f),maxHeight*.78f)
                val space=(maxHeight-side)/2
                val rim=RoundedCornerShape(6.dp)
                val dps=LocalDensity.current
                val width=with(dps){side.toPx()}
                val browse=!reverse&&lifting==null
                VerticalPager(pager,contentPadding=PaddingValues(vertical=space),pageSize=PageSize.Fixed(side),
                    pageSpacing=-side*.71f,beyondViewportPageCount=2,userScrollEnabled=browse,
                    horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.width(span).fillMaxHeight()){i->
                    val r=list[i]
                    val selected=i==pager.currentPage
                    val d=(i-pager.currentPage)-pager.currentPageOffsetFraction
                    val a=abs(d)
                    Box(Modifier.size(side).zIndex(-a).graphicsLayer{
                        cameraDistance=width*.20f
                        transformOrigin=TransformOrigin(.5f,.5f)
                        val close=if(selected)angle/180 else 0f
                        rotationX=if(reduced)0f else -d.coerceIn(-1f,1f)*37f
                        rotationY=if(selected)if(angle>90)angle-180 else angle else 0f
                        rotationZ=if(selected)lift.value*-11 else 0f
                        translationY=if(selected)-lift.value*width*.51f else 0f
                        scaleX=if(reduced)1f else (1f-a*.11f+close*.085f-lift.value*.35f).coerceIn(.5f,1.1f)
                        scaleY=scaleX
                        alpha=if(selected)(1-lift.value*lift.value) else ((1-a*.28f)*(1-angle/180)).coerceIn(0f,1f)
                    }.shadow(18.dp,rim).clip(rim).background(Smoke)){
                        if(selected&&angle>=90){
                            Art(r.first.art,Modifier.fillMaxSize().alpha(.24f),1)
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(.78f),Color.Black.copy(.40f),Color.Black.copy(.87f)))))
                            Column(Modifier.fillMaxSize().padding(vertical=9.dp)){
                                Row(Modifier.padding(start=16.dp),verticalAlignment=Alignment.CenterVertically){
                                    Art(r.first.art,Modifier.size(39.dp))
                                    Names(r.name,r.artist,Modifier.weight(1f).padding(start=10.dp),17)
                                    Btn(I.Flip,"Show artwork"){reverse=false}
                                }
                                HorizontalDivider(color=Ivory.copy(.18f),modifier=Modifier.padding(vertical=7.dp))
                                LazyColumn(Modifier.weight(1f)){
                                    itemsIndexed(r.tracks){j,t->
                                        Row(Modifier.fillMaxWidth().press{take(t,false)}.heightIn(min=49.dp).padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
                                            Text((j+1).toString(),Modifier.width(26.dp),color=Sub,fontSize=13.sp)
                                            Text(t.title,Modifier.weight(1f),fontSize=15.sp,maxLines=2,overflow=TextOverflow.Ellipsis)
                                            Text(clock(t.seconds*1000L),color=Sub,fontSize=12.sp)
                                            Icon(if(m.on("Walk around"))I.Add else I.PlayArrow,null,Modifier.padding(start=6.dp).size(18.dp))
                                        }
                                    }
                                }
                                HorizontalDivider(color=Ivory.copy(.18f),modifier=Modifier.padding(vertical=7.dp))
                                Row(Modifier.fillMaxWidth().padding(horizontal=14.dp),verticalAlignment=Alignment.CenterVertically){
                                    Icon(I.Album,null,Modifier.size(16.dp))
                                    val info=listOfNotNull(r.first.year.takeIf{it>0}?.toString(),r.first.genre,r.first.codec.uppercase())
                                    Text(info.joinToString("  ·  "),Modifier.weight(1f).padding(start=7.dp),fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                                    Text(clock(r.tracks.sumOf{it.seconds.toLong()}*1000),fontSize=12.sp)
                                }
                            }
                        }else{
                            Art(r.first.art,Modifier.fillMaxSize().paperWear(r).clickable(enabled=browse){
                                if(selected){haptic.play(Touch.Lift);reverse=true}
                                else scope.launch{pager.animateScrollToPage(i)}
                            },4,r.name)
                            Box(Modifier.fillMaxSize().border(1.dp,Color.White.copy(.2f),rim)
                                .background(Brush.horizontalGradient(0f to Color.Black.copy(.27f),.012f to Color.White.copy(.22f),.024f to Color.Transparent,.92f to Color.Transparent,1f to Color.Black.copy(.1f))))
                            if(a>0)Box(Modifier.fillMaxSize().background(Color.Black.copy((a*.48f).coerceAtMost(.84f))))
                        }
                    }
                }
                if(!vertical)Box(Modifier.align(Alignment.CenterEnd).width(maxWidth*.45f)){
                    CrateActions(record,pager,reverse,{reverse=!reverse}){if(!pager.isScrollInProgress)take(record.first,true)}
                }
            }
            if(vertical)CrateActions(record,pager,reverse,{reverse=!reverse}){if(!pager.isScrollInProgress)take(record.first,true)}
        }
    }
}
@Composable private fun CrateActions(r:Record,pager:PagerState,reverse:Boolean,flip:()->Unit,take:()->Unit){
    val scope=rememberCoroutineScope()
    val h=feedback()
    Column(Modifier.fillMaxWidth().padding(20.dp,10.dp,20.dp,19.dp),horizontalAlignment=Alignment.CenterHorizontally){
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            if(!reverse)Btn(I.KeyboardArrowUp,"Previous sleeve",if(pager.canScrollBackward)Ivory else Sub.copy(.3f)){
                if(pager.canScrollBackward)scope.launch{pager.animateScrollToPage(pager.currentPage-1)}
            }
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){
                Text(r.name,fontSize=23.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.7).sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(r.artist,color=Sub,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            if(!reverse)Btn(I.KeyboardArrowDown,"Next sleeve",if(pager.canScrollForward)Ivory else Sub.copy(.3f)){
                if(pager.canScrollForward)scope.launch{pager.animateScrollToPage(pager.currentPage+1)}
            }
        }
        Text(if(reverse)if(vm.current.on("Walk around"))"Tap a song to take it" else "Tap a song to play it" else "${pager.currentPage+1} of ${pager.pageCount}  ·  ${if(pager.pageCount>1)"Swipe up to browse" else "Tap to flip"}",color=Sub,fontSize=13.sp)
        Row(Modifier.fillMaxWidth().padding(top=15.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            OutlinedButton({h.play(Touch.Lift);flip()},Modifier.weight(1f).height(50.dp),enabled=!pager.isScrollInProgress){Text(if(reverse)"Artwork" else "Tracklist")}
            Button(take,Modifier.weight(1.2f).height(50.dp),enabled=!pager.isScrollInProgress){Text(if(vm.current.on("Walk around"))"Take record" else "Play record")}
        }
    }
}

// The counter is the default shop. Keep the optional walking view independent
// so detours to the deck never erase the selected crate or sleeve.
// A stable daily crate. Prioritise previously played albums that have
// fallen out of rotation, then fill any space from the rest of the library.
internal fun rediscover(records:List<Record>,history:List<Listen>,day:Long):List<Record>{
    val last=history.groupBy{it.song}.mapValues{(_,rows)->rows.maxOf{it.time}}
    return records.shuffled(kotlin.random.Random(day)).sortedBy{r->
        r.tracks.maxOfOrNull{last[it.id]?:0L}?.takeIf{it>0L}
            ?:if(r.tracks.any{it.plays>0})0L else Long.MAX_VALUE
    }.take(24)
}

@Composable private fun Shelves(){
    val m=vm.current
    val reduced=m.on("Reduce motion")
    val h=feedback()
    val scope=rememberCoroutineScope()
    val room=rememberLayerBackdrop()
    val wide=wide()
    val options=remember(m.records){
        listOf("All records","Rediscover","New in","Favourites")+
            m.records.map{it.first.genre}.filter{it.isNotBlank()}.distinct().sorted().filterNot{it in shelfNames||it=="Rediscover"}
    }
    var selected by rememberSaveable(m.shelf){mutableStateOf(m.shelf.takeIf{it in options}?:"All records")}
    val history by produceState<List<Listen>?>(null,m.app.space){
        value=m.app.db.history()
    }
    val day=remember{java.time.LocalDate.now().toEpochDay()}
    val records=remember(m.records,selected,history,day){
        when(selected){
            "All records"->m.records
            "Rediscover"->rediscover(m.records,history.orEmpty(),day)
            "New in"->m.records.take(24)
            "Favourites"->m.records.filter{r->r.tracks.any{it.favourite}}
            else->m.records.filter{it.first.genre==selected}
        }
    }
    val pager=key(selected,m.crateSelection){
        val idx=records.indexOfFirst{it.id==m.crateSelection}.coerceAtLeast(0)
        rememberPagerState(initialPage=idx){records.size}
    }
    LaunchedEffect(pager){snapshotFlow{pager.currentPage}.drop(1).collect{h.play(Touch.Step)}}
    val record=records.getOrNull(pager.currentPage)
    val dock=if(m.current!=null)if(wide)125.dp else 165.dp else if(wide)69.dp else 95.dp
    Box(Modifier.fillMaxSize()){
        Box(Modifier.fillMaxSize().layerBackdrop(room)){
            WalnutWall()
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom=dock).verticalScroll(rememberScrollState())){
            Row(Modifier.fillMaxWidth().padding(20.dp,10.dp),verticalAlignment=Alignment.CenterVertically){
                Column(Modifier.weight(1f)){
                    Text("Vinyl",fontSize=33.sp,lineHeight=38.sp,letterSpacing=(-1.2).sp,fontWeight=FontWeight.Bold)
                    Text(countLabel(records.size,"record"),fontSize=14.sp,color=Ivory.copy(.8f))
                }
                if(m.current!=null)Btn(I.Album,"Open turntable",mod=Modifier.shelfGlass(room)){m.hand=null;m.go("Deck")}
                Spacer(Modifier.width(9.dp))
                Btn(I.Search,"Find an album",mod=Modifier.shelfGlass(room)){m.go("Directory")}
            }
            LazyRow(
                horizontalArrangement=Arrangement.spacedBy(8.dp),contentPadding=PaddingValues(horizontal=20.dp,vertical=6.dp)){
                items(options,key={it}){name->
                    val active=name==selected
                    Row(Modifier.heightIn(min=48.dp).shelfGlass(room,active)
                        .semantics{this.selected=active}.press{
                            if(!active){m.crateSelection=null;m.shelf=name;selected=name}
                        }.padding(horizontal=16.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
                        AnimatedVisibility(active,enter=if(reduced)EnterTransition.None else expandHorizontally()+fadeIn(),
                            exit=if(reduced)ExitTransition.None else shrinkHorizontally()+fadeOut()){
                            Icon(I.Check,null,Modifier.padding(end=5.dp).size(16.dp),tint=Ivory)
                        }
                        Text(name,color=Ivory,fontSize=14.sp,fontWeight=FontWeight.SemiBold,
                            style=LocalTextStyle.current.copy(shadow=Shadow(Color.Black.copy(.74f),Offset(0f,1f),5f)))
                    }
                }
            }
            if(record==null){
                Empty(if(selected=="Favourites")"Star songs to collect their records here." else "This crate is empty.","All records"){selected="All records"}
                return@Column
            }
            val index=pager.currentPage
            fun flip(){
                if(pager.isScrollInProgress)return
                m.crate=records;m.crateStart=index;m.shelf=selected
                m.crateSelection=record.id;m.go("Crate")
            }
            BoxWithConstraints(Modifier.fillMaxWidth()){
                val side=minOf(maxWidth*.71f,if(wide)226.dp else 333.dp)
                val space=(maxWidth-side)/2
                RecordLedge(Modifier.padding(top=side+30.dp))
                HorizontalPager(pager,contentPadding=PaddingValues(horizontal=space),pageSize=PageSize.Fixed(side),
                    beyondViewportPageCount=1,pageSpacing=12.dp,modifier=Modifier.fillMaxWidth().height(side+55.dp)){i->
                    val r=records[i]
                    val d=(i-pager.currentPage)-pager.currentPageOffsetFraction
                    val depth=abs(d).coerceIn(0f,1f)
                    Box(Modifier.size(side).graphicsLayer{
                        cameraDistance=16*density
                        transformOrigin=TransformOrigin(.5f,1f)
                        scaleY=1-depth*.15f;scaleX=scaleY
                        rotationY=if(reduced)0f else -d.coerceIn(-1f,1f)*16f
                        translationX=-d.coerceIn(-1f,1f)*size.width*.095f
                        translationY=6.dp.toPx()
                    }.shadow(14.dp,RoundedCornerShape(4.dp)).press(Touch.Lift){
                        if(i==index)flip() else scope.launch{pager.animateScrollToPage(i)}
                    }){
                        Art(r.first.art,Modifier.fillMaxSize().paperWear(r),4,r.name)
                        Box(Modifier.matchParentSize().border(1.dp,Ivory.copy(.32f),RoundedCornerShape(4.dp))
                            .background(Brush.horizontalGradient(0f to Color.Black.copy(.27f),.014f to Ivory.copy(.29f),
                                .025f to Color.Black.copy(.1f),.044f to Color.Transparent,.96f to Color.Transparent,1f to Color.Black.copy(.15f)))
                            .background(Color.Black.copy(depth*.39f)))
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal=22.dp,vertical=12.dp),horizontalAlignment=Alignment.CenterHorizontally){
                Text(record.name,fontWeight=FontWeight.Bold,fontSize=25.sp,letterSpacing=(-.8).sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                Text(record.artist,color=Ivory.copy(.81f),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=16.sp)
                Text(listOfNotNull(record.first.year.takeIf{it>0}?.toString(),countLabel(record.tracks.size,"track"),
                    clock(record.tracks.sumOf{it.seconds.toLong()}*1000)).joinToString("   ·   "),color=Sub,fontSize=13.sp,modifier=Modifier.padding(top=6.dp))
                Row(Modifier.fillMaxWidth().padding(vertical=16.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    val glassColors=ButtonDefaults.buttonColors(containerColor=Color.Transparent,contentColor=Ivory)
                    Button({h.play(Touch.Lift);flip()},Modifier.weight(1f).height(52.dp).shelfGlass(room),
                        colors=glassColors,contentPadding=PaddingValues(horizontal=8.dp)){
                        Icon(I.Flip,null,Modifier.size(18.dp));Spacer(Modifier.width(7.dp));Text("Tracks")
                    }
                    Button({if(!pager.isScrollInProgress){h.play(Touch.Lift);m.pick(record.first,true)}},
                        Modifier.weight(1.3f).height(52.dp).shelfGlass(room,true),
                        colors=glassColors,contentPadding=PaddingValues(horizontal=8.dp)){
                        Icon(I.PlayArrow,null);Spacer(Modifier.width(5.dp));Text("Play record")
                    }
                }
                if(records.size>1)Text("Swipe to browse   ·   ${index+1} of ${records.size}",color=Ivory.copy(.72f),fontSize=13.sp)
            }
        }
    }
}
