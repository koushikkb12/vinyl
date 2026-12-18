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
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.imageResource
import java.io.File
import kotlin.math.*

data class Stop(val x:Float,val y:Float,val shelf:Int=-1)
val stands=listOf(Stop(.431f,.569f,0),Stop(.589f,.608f,1),Stop(.456f,.788f,2),Stop(.636f,.456f,3))

// Coordinates describe the player's feet, never the centre of a sprite.
fun aisle(x:Float,y:Float):Stop{
    val depth=y.coerceIn(.455f,.828f)
    val left=if(depth>.68f).45f else .426f
    val right=(.625f-(depth-.46f)*.22f).coerceIn(.55f,.625f)
    return Stop(x.coerceIn(left,right),depth)
}

class Stride(private val from:Stop,val to:Stop,val aspect:Float){
    private val dx=(to.x-from.x)*aspect
    private val dy=to.y-from.y
    val length=hypot(dx,dy)
    val steps=if(length<.012f)0 else max(1,(length/.055f).roundToInt())
    val bearing=if(length>0)Offset(dx/length,dy/length)else Offset.Zero
    fun time(fast:Boolean)=if(steps==0)0 else (steps*if(fast)172 else 270).coerceIn(250,2200)
    fun at(u:Float):Stop{
        val bow=sin(u*PI).toFloat()*(.52f-(from.x+to.x)*.5f)*min(.5f,length*4)
        return Stop(from.x+(to.x-from.x)*u+bow,from.y+(to.y-from.y)*u)
    }
}

class Walker(m:Music){
    var feet by mutableStateOf(Stop(m.footX,m.footY))
    var direction by mutableStateOf(Offset.Zero)
    var left by mutableStateOf(m.facingLeft)
    var cycle by mutableFloatStateOf(0f)
    var weight by mutableFloatStateOf(0f)
    var target by mutableStateOf<Stop?>(null)
    suspend fun walk(to:Stop,aspect:Float,m:Music){
        val stride=Stride(feet,to,aspect)
        direction=stride.bearing
        left=when{
            to.shelf==3||to.shelf==1->false
            to.shelf==0||to.shelf==2->true
            abs(direction.x)>.08f->direction.x<0
            else->left
        }
        val duration=if(m.on("Reduce motion"))0 else stride.time(m.on("Fast walking"))
        if(duration>0){
            animate(0f,1f,animationSpec=tween(duration,easing=CubicBezierEasing(.22f,.13f,.72f,.96f))){u,_->
                feet=stride.at(u)
                cycle=u*stride.steps*PI.toFloat()
                weight=min(1f,min(u,1-u)*stride.steps*2.7f)
            }
        }
        feet=to
        weight=0f
        m.footX=to.x;m.footY=to.y;m.facingLeft=left
    }
}

@Composable fun sleeveBitmap(id:String?):ImageBitmap?{
    val app=vm.current.app
    return produceState<ImageBitmap?>(null,id){
        value=null
        if(id!=null)value=withContext(Dispatchers.IO){
            runCatching{
                val opts=BitmapFactory.Options().apply{inSampleSize=4;inScaled=false}
                when(val source=app.artwork(id)){
                    is File->BitmapFactory.decodeFile(source.path,opts)
                    is Int->BitmapFactory.decodeResource(app.resources,source,opts)
                    else->null
                }?.asImageBitmap()
            }.getOrNull()
        }
    }.value
}

// Draw in the sprite sheet's design space. The hem hides the articulated hip
// joints and the original thumb is composited in front of the current jacket.
@Composable fun Listener(walk:Walker,carry:Track?,mod:Modifier){
    val body=ImageBitmap.imageResource(R.drawable.listener)
    val cover=sleeveBitmap(carry?.art)
    val reduced=vm.current.on("Reduce motion")
    val pickup=remember(carry?.id){Animatable(if(reduced||carry==null)1f else 0f)}
    LaunchedEffect(carry){if(carry!=null&&!reduced)pickup.animateTo(1f,tween(440))}
    Canvas(mod){
        val feet=walk.feet
        val scale=size.height*(.162f+.165f*feet.y)/850f
        val facing=if(walk.left)-1f else 1f
        val weight=walk.weight
        val phase=walk.cycle
        val bob=9*weight*abs(sin(phase))
        val lean=8f*weight*sin(phase)
        val center=Offset(size.width*feet.x,size.height*feet.y)
        withTransform({
            translate(center.x,center.y)
            scale(scale*facing,scale,Offset.Zero)
            translate(-222f,-844f)
        }){
            drawOval(Brush.radialGradient(listOf(Color.Black.copy(.51f),Color.Transparent),Offset(221f,804f),175f),
                Offset(45f,746f),Size(350f,122f))
            // The legs share the original denim, cuffs and shoes. Rotate
            // each rigid segment at its own joint and overlap the knee.
            if(weight<.003f){
                val baseCol=if(carry==null)0 else 1331
                drawImage(body,IntOffset(baseCol,456),IntSize(443,422),IntOffset(0,456),IntSize(443,422))
            }else{
                leg(body,-1,phase,weight,walk.direction,facing)
                leg(body,1,phase,weight,walk.direction,facing)
            }
            val holding=carry!=null
            translate(lean,-bob+if(holding)(1-pickup.value)*18 else 0f){
                rotate(if(holding)(1-pickup.value)*9f else -lean*.22f,Offset(220f,459f)){
                    val column=if(holding)1331 else 0
                    fun torso(){
                        drawImage(body,IntOffset(column,0),IntSize(443,563),IntOffset.Zero,IntSize(443,563),filterQuality=FilterQuality.Medium)
                    }
                    val silhouette=Path().apply{
                        moveTo(0f,0f);lineTo(443f,0f);lineTo(443f,552f)
                        lineTo(291f,552f);lineTo(291f,473f);lineTo(210f,486f)
                        lineTo(198f,548f);lineTo(124f,556f);lineTo(0f,520f);close()
                    }
                    clipPath(silhouette){torso()}
                    if(holding&&cover!=null){
                        val face=Path().apply{
                            moveTo(292f,196f);lineTo(407f,238f);lineTo(367f,350f);lineTo(256f,313f);close()
                        }
                        clipPath(face){
                            rotate(19f,Offset(292f,195f)){
                                drawImage(cover,IntOffset.Zero,IntSize(cover.width,cover.height),IntOffset(290,193),IntSize(129,126))
                            }
                            drawRect(Brush.linearGradient(listOf(Color.White.copy(.14f),Color.Black.copy(.21f)),Offset(280f,210f),Offset(380f,334f)))
                        }
                        val arm=Path().apply{
                            moveTo(220f,189f);lineTo(270f,245f);quadraticTo(298f,248f,323f,336f)
                            lineTo(335f,338f);lineTo(360f,309f);lineTo(369f,308f);lineTo(371f,322f)
                            lineTo(392f,331f);lineTo(388f,426f);lineTo(231f,429f);close()
                        }
                        clipPath(arm){torso()}
                    }
                }
            }
        }
    }
}

private fun DrawScope.leg(body:ImageBitmap,side:Int,phase:Float,weight:Float,dir:Offset,facing:Float){
    val front=side>0
    val swing=cos(phase)*side*weight
    val lift=max(0f,sin(phase)*side)*weight
    val hip=if(front)Offset(247f,486f)else Offset(173f,483f)
    val knee=if(front)Offset(245f,635f)else Offset(157f,621f)
    val foot=if(front)Offset(247f,783f)else Offset(159f,763f)
    val travel=(.65f+abs(dir.x)*.35f)*swing
    val stride=(travel*14+lift*11)*if(dir.x*facing<-.15f)-1f else 1f
    val shift=dir.y*swing*28f-lift*19f
    fun part(top:Int,bottom:Int){
        val left=if(front)195 else 105
        val width=if(front)158 else 103
        val contour=Path().apply{
            if(front){
                moveTo(210f,454f);lineTo(292f,461f);lineTo(285f,548f)
                lineTo(306f,564f);lineTo(299f,750f);lineTo(351f,780f)
                lineTo(351f,866f);lineTo(195f,866f);lineTo(196f,704f);close()
            }else{
                moveTo(144f,460f);lineTo(209f,460f);lineTo(203f,648f)
                lineTo(192f,780f);lineTo(201f,838f);lineTo(106f,838f);lineTo(106f,566f);lineTo(143f,548f);close()
            }
        }
        clipPath(contour){
            drawImage(body,IntOffset(left,top),IntSize(width,bottom-top),
                IntOffset(left,top),IntSize(width,bottom-top),filterQuality=FilterQuality.Medium)
        }
    }
    translate(0f,shift*.5f){
        rotate(-stride,hip){
            part(438,knee.y.toInt()+41)
            rotate(26f*lift+travel*3f,knee){
                part(knee.y.toInt()-13,foot.y.toInt()+14)
                rotate(stride-38f*lift-travel*3f,foot){
                    part(foot.y.toInt()-16,870)
                }
            }
        }
    }
}
