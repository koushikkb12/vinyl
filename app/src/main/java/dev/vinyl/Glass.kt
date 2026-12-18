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
import android.os.Build
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.drawscope.*
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.lens

internal const val DEFAULT_GLASS_TINT=.64f
internal fun Music.glassTint()=value("Glass tint").toFloatOrNull()?.coerceIn(.08f,.75f)?:DEFAULT_GLASS_TINT

// Keep the sampled centre sharp. The lens displaces the background near a
// rounded edge, then an independent lighting layer adds two specular rims.
@Composable fun Modifier.liquid(layer:LayerBackdrop,radius:Int,tone:Color?=null):Modifier = opticalGlass(layer,radius,tone)
@Composable fun Modifier.glass(radius:Int=21):Modifier = opticalGlass(null,radius)

// A lighter film keeps the walnut grain visible at the higher default tint.
@Composable internal fun Modifier.shelfGlass(layer:LayerBackdrop,selected:Boolean=false)=
    clearGlass(layer,selected).background(Ivory.copy(.095f))

// Keep the centre clear over artwork and wood grain.
@Composable internal fun Modifier.clearGlass(layer:LayerBackdrop,selected:Boolean=false):Modifier {
    val reduced=vm.current.on("Reduce motion")
    val amount by animateFloatAsState(if(selected)1f else 0f,tween(if(reduced)0 else 210))
    return opticalGlass(layer,26,clear=true).drawWithCache{
        val glint=Brush.radialGradient(listOf(Ivory.copy(.18f),Color.Transparent),
            Offset(size.width*.28f,-size.height*.45f),size.height*1.14f)
        onDrawBehind{
            drawRect(glint)
            if(amount>0f)drawRect(Ivory.copy(.17f*amount))
        }
    }
}

@Composable private fun Modifier.opticalGlass(layer:LayerBackdrop?,radius:Int,tone:Color?=null,clear:Boolean=false):Modifier {
    val m=vm.current
    val reduced=m.on("Reduce motion")
    val tint=m.glassTint()
    val shape=RoundedCornerShape(radius.dp)
    val lensEnabled=Build.VERSION.SDK_INT>=33&&layer!=null
    var focus by remember{mutableStateOf(Offset.Zero)}
    var pressed by remember{mutableStateOf(false)}
    val light by animateFloatAsState(if(pressed&&!reduced)1f else 0f,tween(if(pressed)84 else 305))
    val refraction=if(lensEnabled)drawPlainBackdrop(layer!!,{shape},{
        val height=minOf((if(clear)14 else 19).dp.toPx(),radius.dp.toPx()*.78f)
        lens(height, height*(if(clear)1.65f else 1.42f), depthEffect=true, chromaticAberration=true)
    })else this
    return refraction.clip(shape).pointerInput(reduced){
        if(!reduced)awaitEachGesture{
            val down=awaitFirstDown(false,androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            pressed=true
            focus=down.position
            try {
                do {
                    val event=awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    val finger=event.changes.firstOrNull{it.id==down.id}
                    if(finger!=null)focus=finger.position
                }while(event.changes.any{it.pressed})
            }finally{pressed=false}
        }
    }.drawWithCache{
        val white=Color.White
        val width=size.width
        val height=size.height
        val corner=minOf(radius.dp.toPx(),height/2,width/2)
        val depth=if(lensEnabled)tint else (tint+.10f).coerceAtMost(.85f)
        val wash=Brush.verticalGradient(0f to white.copy(.14f),.14f to white.copy(.045f),
            .50f to Color.Transparent,.79f to Color.Black.copy(.06f),1f to white.copy(.11f))
        val rim=Brush.linearGradient(0f to white.copy(.85f),.13f to white.copy(.3f),
            .34f to white.copy(.09f),.60f to white.copy(.42f),.83f to white.copy(.12f),1f to white.copy(.70f))
        val edge=1.dp.toPx()
        onDrawWithContent{
            if(clear)drawRect(Color(0xff1b0e08).copy(depth*.42f))
            else if(tone==null)drawRect(Color(0xff090a0d).copy(depth))
            else drawRect(tone.copy((.22f+depth*.68f).coerceAtMost(.84f)))
            drawRect(wash)
            if(light>0f)drawRect(Brush.radialGradient(listOf(white.copy(.26f*light),Color.Transparent),focus,height*1.6f))
            drawContent()
            drawRoundRect(rim,Offset(edge*.5f,edge*.5f),Size(width-edge,height-edge),CornerRadius(corner-edge*.5f),style=Stroke(edge))
            if(corner>edge*2)drawRoundRect(white.copy(.07f),Offset(edge*1.9f,edge*1.9f),Size(width-edge*3.8f,height-edge*3.8f),CornerRadius(corner-edge*1.9f),style=Stroke(.6.dp.toPx()))
        }
    }
}
