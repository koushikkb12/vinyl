package dev.vinyl

import android.graphics.Bitmap
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*
import coil3.compose.rememberAsyncImagePainter
import kotlinx.coroutines.*
import kotlin.math.*

internal class PlayingArt(val id:String,val painter:Painter,val background:Bitmap?)
internal val LocalPlayingArt=compositionLocalOf<PlayingArt?>{null}

// The thumbnail and expanded cover use the same decoded image. Keep the colour
// field warm for the lifetime of the track, even while the player is closed.
@Composable internal fun rememberPlayingArt(id:String?):PlayingArt?{
    if(id==null)return null
    val m=vm.current
    val app=m.app
    val colors=m.on("Artwork colours",true)
    return key(app.space,id){
        val source by produceState<Any?>(null){
            value=withContext(Dispatchers.IO){runCatching{app.artwork(id)}.getOrNull()}
        }
        val painter=rememberAsyncImagePainter(source)
        val background by produceState<Bitmap?>(null,colors,source){
            value=if(colors&&source!=null)withContext(Dispatchers.IO){runCatching{field(app,id,null)}.getOrNull()}else null
        }
        remember(painter,background,source){if(source!=null)PlayingArt(id,painter,background)else null}
    }
}

@Composable internal fun PlayingCover(id:String,modifier:Modifier,round:Int){
    val art=LocalPlayingArt.current
    if(art?.id==id)Image(art.painter,null,modifier.clip(RoundedCornerShape(round.dp)).background(Smoke),contentScale=ContentScale.Crop)
    else Art(id,modifier,round)
}

@Composable internal fun HapticsIndicator(separated:Boolean=false){
    val active by AudioState.hapticsActive.collectAsState()
    val reduced=vm.current.on("Reduce motion")
    AnimatedVisibility(active,enter=fadeIn(tween(if(reduced)0 else 140)),exit=fadeOut(tween(if(reduced)0 else 120))){
        Row(verticalAlignment=Alignment.CenterVertically){
            if(separated)Box(Modifier.padding(start=11.dp,end=6.dp).width(1.dp).height(14.dp).background(Ivory.copy(.32f)))
            Icon(I.Vibration,"Music Haptics active",Modifier.padding(horizontal=4.dp).size(18.dp),tint=Ivory)
        }
    }
}

class PlayerBounds {
    var bar by mutableStateOf(Rect.Zero)
    var thumb by mutableStateOf(Rect.Zero)
    var amount by mutableFloatStateOf(0f)
    var opening by mutableStateOf(false)
    var pulled=0f
    fun pull(delta:Float){
        pulled=(pulled-delta).coerceIn(0f,bar.top.coerceAtLeast(1f))
        amount=pulled/bar.top.coerceAtLeast(1f)
    }
}

@Composable internal fun Modifier.swipeToOpen(bounds:PlayerBounds):Modifier{
    val m=vm.current
    val density=LocalDensity.current.density
    val state=rememberDraggableState{dy->if(bounds.opening)bounds.pull(dy)}
    return draggable(state,Orientation.Vertical,
        onDragStarted={bounds.pulled=0f;bounds.opening=true},
        onDragStopped={velocity->
            val commit=dismissPlayer(bounds.pulled,-velocity,bounds.bar.top,density)
            bounds.opening=false
            if(commit&&m.current!=null&&m.route !in playerPages)m.go("Player")
        })
}

internal fun dismissPlayer(distance:Float,velocity:Float,height:Float,density:Float):Boolean{
    if(height<=0f||velocity< -650f*density)return false
    return distance>=min(114f*density,height*.24f)||(distance>14f*density&&velocity>850f*density)
}

@Composable internal fun PlayerOverlay(page:String?,bounds:PlayerBounds,tone:Color){
    val m=vm.current
    val reduced=m.on("Reduce motion")
    val open=page!=null

    var dragging by remember{mutableStateOf(false)}
    var height by remember{mutableFloatStateOf(1f)}
    var pulled by remember{mutableFloatStateOf(0f)}
    val density=LocalDensity.current.density
    val visible by remember(bounds){derivedStateOf{bounds.amount>0f}}
    LaunchedEffect(open,dragging,bounds.opening,reduced,bounds){
        if(bounds.opening)return@LaunchedEffect
        if(open&&dragging)return@LaunchedEffect
        val end=if(open)1f else 0f
        if(reduced||bounds.amount==end){bounds.amount=end;return@LaunchedEffect}
        val ms=if(open)425 else 355
        animate(bounds.amount,end,animationSpec=tween((ms*sqrt(abs(end-bounds.amount))).roundToInt().coerceAtLeast(110),
            easing=if(open)FastOutSlowInEasing else CubicBezierEasing(.26f,.04f,.22f,1f))){v,_->bounds.amount=v}
    }
    if(!open&&(!visible||reduced))return
    if(m.current==null){
        LaunchedEffect(page){if(open)m.back()}
        return
    }
    val progress={if(reduced)if(open)1f else 0f else bounds.amount}
    val dragState=rememberDraggableState{dy->
        pulled=(pulled+dy).coerceAtLeast(0f)
        if(!reduced)bounds.amount=(bounds.amount-dy/(bounds.bar.top.takeIf{it>0f}?:height)).coerceIn(.025f,1f)
    }
    val modal=Modifier.fillMaxSize().onSizeChanged{height=it.height.toFloat().coerceAtLeast(1f)}
        .pointerInput(open){
            if(open)awaitEachGesture{awaitFirstDown(requireUnconsumed=false)}
            else awaitPointerEventScope{
                while(true)awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach{it.consume()}
            }
        }
        .draggable(dragState,Orientation.Vertical,enabled=page=="Player",
            onDragStarted={pulled=0f;dragging=true},
            onDragStopped={velocity->
                dragging=false
                if(m.route=="Player"&&dismissPlayer(pulled,velocity,height,density))m.back()
            })
    // Only the surface is clipped. No stretching of the glyphs or the cover.
    Box(modal.graphicsLayer{alpha=(progress()*4.5f).coerceIn(0f,1f)}.drawWithCache{
        val path=Path()
        val full=Rect(Offset.Zero,size)
        onDrawWithContent{
            val p=progress()
            val bar=bounds.bar
            if(p>=1f)drawContent() else{
                val from=if(bar.isEmpty)Rect(0f,size.height*.9f,size.width,size.height) else bar
                val radius=from.height*.5f*(1f-p)
                path.reset()
                path.addRoundRect(RoundRect(lerp(from,full,p),CornerRadius(radius)))
                clipPath(path){this@onDrawWithContent.drawContent()}
            }
        }
    }.background(if(m.on("Artwork colours",true))tone else if(m.on("Pure black"))Color.Black else Base)){
        Now(page?:"Player",bounds,progress)
    }
}

// Read progress only from graphics layers. Lists, text layout and Coil do not
// need recomposition on each animation frame.
internal fun Modifier.revealControls(progress:()->Float)=graphicsLayer{
    val p=progress()
    alpha=((p-.54f)/.46f).coerceIn(0f,1f)
    translationY=(1f-p)*54.dp.toPx()
}

// Keep a single cover moving between three measured slots. A paused cover
// starts and ends at its visible size, even if a gesture reverses in flight.
internal class CoverSlots {
    var large by mutableStateOf(Rect.Zero)
    var small by mutableStateOf(Rect.Zero)
}

internal fun coverFrame(large:Rect,small:Rect,thumb:Rect,scale:Float,detail:Float,open:Float):Rect{
    val paused=if(large.isEmpty)small else large.deflate(large.width*(1f-scale)*.5f)
    val pane=if(small.isEmpty)paused else lerp(paused,small,detail)
    return if(thumb.isEmpty)pane else lerp(thumb,pane,open)
}

@Composable internal fun MovingCover(art:String,slots:CoverSlots,bounds:PlayerBounds,
    progress:()->Float,details:Boolean,playing:Boolean,reduced:Boolean){
    var origin by remember{mutableStateOf(Offset.Unspecified)}
    val detail by animateFloatAsState(if(details)1f else 0f,
        if(reduced)snap() else tween(360,easing=CubicBezierEasing(.24f,.04f,.18f,1f)))
    val scale by animateFloatAsState(if(playing||reduced)1f else .91f,
        if(reduced)snap() else tween(330,easing=FastOutSlowInEasing))
    Box(Modifier.aspectRatio(1f).onGloballyPositioned{origin=it.positionInRoot()}){
        Box(Modifier.fillMaxSize().graphicsLayer{
            val frame=coverFrame(slots.large,slots.small,bounds.thumb,scale,detail,progress())
            if(frame.isEmpty||!origin.isSpecified||size.width==0f)alpha=0f
            else{
                alpha=1f
                transformOrigin=TransformOrigin(0f,0f)
                scaleX=frame.width/size.width
                scaleY=scaleX
                translationX=frame.left-origin.x
                translationY=frame.top-origin.y
                shadowElevation=16.dp.toPx()
                shape=RoundedCornerShape((10.dp.toPx()/scaleX.coerceAtLeast(.1f)).coerceAtMost(size.width*.14f))
                clip=true
            }
        }){
            Crossfade(art,animationSpec=tween(if(reduced)0 else 280)){id->
                PlayingCover(id,Modifier.fillMaxSize(),0)
            }
        }
    }
}
