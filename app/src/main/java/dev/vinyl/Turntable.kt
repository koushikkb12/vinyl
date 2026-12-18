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
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

@Composable fun Platter(mod:Modifier,spin:Boolean,art:String?=null){
    val speed by animateFloatAsState(if(spin)1f else 0f,tween(if(spin)660 else 420))
    var angle by remember{mutableFloatStateOf(0f)}
    LaunchedEffect(spin){
        var last=withFrameNanos{it}
        while(isActive&&(spin||speed>0)){
            withFrameNanos{now->
                // A gentle 2.4-second visual rotation, independent of the playback clock.
                angle=(angle+speed*((now-last)/1_000_000f)*.15f)%360f
                last=now
            }
        }
    }
    Box(mod.aspectRatio(1f),contentAlignment=Alignment.Center){
        Canvas(Modifier.matchParentSize().drawWithCache{
            val radius=size.minDimension/2
            val stops=listOf(0xff171619,0xff484746,0xff070608,0xff232323,0xff0a0909,0xff424040,0xff090909,0xff262626,0xff171619).map{Color(it)}
            val shine=Brush.sweepGradient(stops)
            onDrawBehind{
                drawCircle(shine)
                for(i in 34..99)drawCircle(Color.White.copy(if(i%8==0).18f else .09f),radius*i/100,style=Stroke(.45.dp.toPx()))
                drawCircle(Color(0xffe57642),radius*.31f)
                rotate(angle){
                    drawCircle(Color.White.copy(.65f),radius*.016f,center+Offset(0f,radius*.21f))
                    drawArc(Ivory.copy(.18f),12f,19f,false,style=Stroke(.8.dp.toPx()))
                }
            }
        }){}
        if(art!=null)Art(art,Modifier.fillMaxSize(.30f).graphicsLayer{rotationZ=angle}.clip(CircleShape))
        Box(Modifier.size(6.dp).background(Color.Black,CircleShape))
    }
}
@Composable fun Deck(){
    val m=vm.current
    val haptic=feedback()
    val incoming=remember{m.hand}
    val t=m.hand?:m.current
    if(t==null){LaunchedEffect(Unit){m.back()};return}
    val animate=!m.on("Reduce motion")&&m.on("Animate turntable",true)
    val load=remember{Animatable(if(incoming==null)1f else 0f)}
    val needle=remember{Animatable(if(incoming==null&&m.isPlaying)1f else 0f)}
    val running=m.isPlaying&&m.hand==null
    LaunchedEffect(Unit){
        if(incoming!=null){
            load.animateTo(1f,tween(if(animate)1140 else 0,easing=LinearEasing))
            haptic.play(Touch.Step)
            needle.animateTo(1f,tween(if(animate)680 else 0))
            if(m.route=="Deck"&&m.hand==incoming){
                haptic.play(Touch.Confirm)
                m.play(if(m.whole)m.album(incoming).tracks else listOf(incoming))
                m.hand=null
            }
        }
    }
    LaunchedEffect(running,m.hand){
        if(m.hand==null)needle.animateTo(if(running)1f else 0f,tween(if(animate)500 else 0))
    }
    Box(Modifier.fillMaxSize()){
        WalnutWall()
        Box(Modifier.fillMaxSize().background(Color.Black.copy(.30f)))
        Column(Modifier.safeDrawingPadding().fillMaxSize().verticalScroll(rememberScrollState())){
            Title("Turntable")
            BoxWithConstraints(Modifier.align(Alignment.CenterHorizontally).padding(16.dp).widthIn(max=450.dp).fillMaxWidth().aspectRatio(1.05f)
                .shadow(17.dp,RoundedCornerShape(15.dp)).clip(RoundedCornerShape(15.dp))
                .background(Brush.linearGradient(listOf(Color(0xff754626),Color(0xff28150e),Color(0xff854f2b))))){
                val w=maxWidth
                Canvas(Modifier.fillMaxSize().drawWithCache{
                    val rng=kotlin.random.Random(42)
                    val veins=List(250){rng.nextFloat()*size.height to rng.nextFloat()*.16f}
                    val metal=Brush.linearGradient(listOf(Color(0xffded8cb),Color(0xff625d58),Color(0xffccc5bb),Color(0xff4a433e)))
                    onDrawBehind{
                        for((y,a)in veins)drawLine(Base.copy(a),Offset(0f,y),Offset(size.width,y-2f),1.2.dp.toPx())
                        drawRoundRect(Color.White.copy(.25f),cornerRadius=CornerRadius(15.dp.toPx()),style=Stroke(2.dp.toPx()))
                        val pivot=Offset(size.width*.4375f,size.height*.48f)
                        drawCircle(Color.Black.copy(.56f),size.width*.414f,pivot+Offset(0f,5.dp.toPx()))
                        drawCircle(metal,size.width*.414f,pivot)
                        drawCircle(Color(0xff121211),size.width*.393f,pivot)
                        for(i in 1..5)drawCircle(Smoke,size.width*.064f*i,pivot,style=Stroke(1.dp.toPx()))
                        drawCircle(metal,4.dp.toPx(),pivot)
                        drawCircle(metal,size.width*.047f,Offset(size.width*.90f,size.height*.865f))
                        drawCircle(Smoke,size.width*.039f,Offset(size.width*.90f,size.height*.865f))
                        drawCircle(if(running)Color(0xffffb578)else Sub,3.dp.toPx(),Offset(size.width*.814f,size.height*.866f))
                    }
                }){}
                Platter(Modifier.offset(w*.0525f,w*(.48f/1.05f-.385f)).size(w*.77f).graphicsLayer{
                    val u=load.value
                    val extract=FastOutSlowInEasing.transform((u/.66f).coerceIn(0f,1f))
                    val settle=FastOutSlowInEasing.transform(((u-.64f)/.36f).coerceIn(0f,1f))
                    translationX=size.width*(extract-1f)*.39f
                    translationY=size.height*(-.08f*(1-settle)+.24f*(1-extract))
                    scaleX=1+.09f*(1-settle);scaleY=scaleX
                },animate&&(running||m.hand!=null&&load.value>=1f),t.art)
                if(load.value<1f)Art(t.art,Modifier.size(w*.86f).graphicsLayer{
                    val u=FastOutSlowInEasing.transform((load.value/.72f).coerceIn(0f,1f))
                    translationX=-size.width*(.32f+u*.88f);translationY=size.height*(.16f+.15f*u);rotationZ=-u*15
                }.shadow(14.dp).paperWear(m.album(t)),2)
                Tonearm(needle.value)
                Text("33 ⅓   •   STEREO",Modifier.align(Alignment.BottomStart).padding(18.dp),fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.35.sp)
            }
            Column(Modifier.padding(22.dp)){
                TrackName(t)
                if(m.hand==null){Seek();Transport();TextButton({m.go("Player")}){Text("Now playing")}}
                else Text(if(load.value<1f)"Placing the record…" else "Lowering the needle…",color=Sub)
            }
        }
    }
}
@Composable private fun Tonearm(lower:Float){
    val m=vm.current
    Canvas(Modifier.fillMaxSize()){
        val pivot=Offset(size.width*.904f,size.height*.139f)
        val playhead=(m.position.toFloat()/m.duration.coerceAtLeast(1)).coerceIn(0f,1f)
        val steel=Brush.linearGradient(listOf(Color(0xffeee6da),Color(0xff64605b),Color(0xffded6c9)),pivot-Offset(20.dp.toPx(),0f),pivot+Offset(16.dp.toPx(),0f))
        rotate(lower*(21+if(m.hand==null)playhead*20 else 0f),pivot){
            val tip=pivot+Offset(0f,size.height*.528f)
            drawLine(Color.Black.copy(.5f),pivot,tip+Offset(5.dp.toPx(),7.dp.toPx()),11.dp.toPx())
            drawLine(Color(0xff28221e),pivot,tip,8.dp.toPx())
            drawLine(Color.LightGray,pivot,tip,5.dp.toPx())
            drawLine(Color.White,pivot-Offset(1.dp.toPx(),0f),tip-Offset(1.dp.toPx(),0f),1.dp.toPx())
            drawCircle(steel,16.dp.toPx(),pivot)
            drawCircle(Color(0xff171515),11.dp.toPx(),pivot)
            drawCircle(Sub,4.dp.toPx(),pivot)
            drawRoundRect(Color(0xff24201c),tip-Offset(9.dp.toPx(),21.dp.toPx()),Size(18.dp.toPx(),32.dp.toPx()),CornerRadius(3.dp.toPx()))
            drawLine(Color(0xffedb27b),tip-Offset(8.dp.toPx(),0f),tip+Offset(8.dp.toPx(),0f),4.dp.toPx())
        }
    }
}
