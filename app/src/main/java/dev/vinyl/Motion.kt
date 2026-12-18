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
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState

enum class Touch { Step, Select, Confirm, Lift }

class Feedback(private val view:View,private val model:Music){
    private var lastTick=0L
    fun play(feel:Touch=Touch.Select){
        if(!model.on("Haptics",true))return
        if(feel==Touch.Step){
            val time=android.os.SystemClock.uptimeMillis()
            if(time-lastTick<55)return
            lastTick=time
        }
        val type=when(feel){
            Touch.Step->HapticFeedbackConstants.CLOCK_TICK
            Touch.Select->HapticFeedbackConstants.VIRTUAL_KEY
            Touch.Lift->if(Build.VERSION.SDK_INT>=30)HapticFeedbackConstants.GESTURE_START else HapticFeedbackConstants.LONG_PRESS
            Touch.Confirm->if(Build.VERSION.SDK_INT>=30)HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
        }
        view.performHapticFeedback(type)
    }
}
@Composable fun feedback():Feedback {
    val view=LocalView.current
    val m=vm.current
    return remember(view,m){Feedback(view,m)}
}
@Composable fun Modifier.press(feel:Touch=Touch.Select, action:()->Unit):Modifier {
    val h=feedback()
    val input=remember{MutableInteractionSource()}
    val down by input.collectIsPressedAsState()
    val reduced=vm.current.on("Reduce motion")
    val scale by animateFloatAsState(if(down&&!reduced).94f else 1f,spring(.7f,650f))
    return graphicsLayer{scaleX=scale;scaleY=scale}.clickable(input,null){h.play(feel);action()}
}

@Composable fun ShowRoute(route:String,body:@Composable ()->Unit){
    val reduced=vm.current.on("Reduce motion")
    val progress=remember(route){Animatable(if(reduced)1f else 0f)}
    val sheet=route in setOf("Crate","Deck","Directory")
    val shop=route in setOf("Vinyl","Crate","Deck")
    LaunchedEffect(route){if(!reduced)progress.animateTo(1f,tween(if(shop)445 else 300,easing=LinearOutSlowInEasing))}
    Box(Modifier.fillMaxSize().graphicsLayer{
        val left=1-progress.value
        alpha=1-left*.76f
        translationY=if(sheet)size.height*.124f*left else 0f
        scaleX=1+(if(shop).063f else -.019f)*left
        scaleY=scaleX
    }){body()}
}
