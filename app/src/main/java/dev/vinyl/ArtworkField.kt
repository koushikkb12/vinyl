package dev.vinyl

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as Pixel
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.*
import kotlin.random.Random

// Blend broad areas of the artwork in floating point. Quantise only once, with
// a small, static luminance dither so smooth transitions don't break into bands.
private fun sample(app:Vinyl,art:String):Array<FloatArray>?{
    val src=app.artwork(art)?:return null
    val opts=BitmapFactory.Options().apply { inSampleSize=8;inScaled=false }
    val raw=when(src){
        is File->BitmapFactory.decodeFile(src.path,opts)
        is Int->BitmapFactory.decodeResource(app.resources,src,opts)
        else->null
    }?:return null
    val swatches=Array(6){FloatArray(4)}
    for(y in 0 until raw.height)for(x in 0 until raw.width){
        val p=raw.getPixel(x,y)
        val r=Pixel.red(p);val g=Pixel.green(p);val b=Pixel.blue(p)
        val weight=(maxOf(r,g,b)-minOf(r,g,b)+26f)*(maxOf(r,g,b)+30f)
        val zone=swatches[(y*3/raw.height)*2+x*2/raw.width]
        zone[0]+=r*weight;zone[1]+=g*weight;zone[2]+=b*weight;zone[3]+=weight
    }
    raw.recycle()
    for((i,zone) in swatches.withIndex()){
        zone[3]=zone[3].coerceAtLeast(1f)
        val peak=maxOf(zone[0],zone[1],zone[2])/zone[3]
        val target=floatArrayOf(123f,101f,96f,79f,65f,48f)[i]
        val chroma=(peak/95f).coerceIn(.18f,1f)
        for(c in 0..2)zone[c]=16f+target*(.16f+.84f*zone[c]/zone[3]/peak.coerceAtLeast(1f))*chroma
    }
    return swatches
}
internal fun field(app:Vinyl,art:String,second:String?):Bitmap?{
    val swatches=sample(app,art)?:return null
    if(!second.isNullOrBlank()&&second!=art){
        runCatching{sample(app,second)}.getOrNull()?.let{right->
            for(i in 1..5 step 2)swatches[i]=right[i]
        }
    }
    val w=540;val h=1080
    val rgba=IntArray(w*h)
    val random=Random(72)
    fun mix(a:Float,b:Float,t:Float)=a+(b-a)*t
    fun smooth(t:Float):Float{val v=t.coerceIn(0f,1f);return v*v*(3f-2f*v)}
    val bend=FloatArray(w){.16f*sin(it*5f/w)}
    for(y in 0 until h){
        val drift=.2f*cos(y*8f/h)
        for(x in 0 until w){
            val u=smooth(x.toFloat()/w+drift)
            val v=(2f*y/h+bend[x]).coerceIn(0f,2f)
            val i=if(v<1)0 else 2
            val t=smooth(v-i*.5f)
            val noise=(random.nextFloat()-random.nextFloat())*2.35f+.5f
            fun channel(c:Int):Int{
                val top=mix(swatches[i][c],swatches[i+1][c],u)
                val bottom=mix(swatches[i+2][c],swatches[i+3][c],u)
                return (mix(top,bottom,t)+noise).toInt()
            }
            rgba[y*w+x]=Pixel.rgb(channel(0),channel(1),channel(2))
        }
    }
    return Bitmap.createBitmap(rgba,w,h,Bitmap.Config.ARGB_8888)
}

@Composable fun ArtworkField(art:String,reduced:Boolean,second:String?=null){
    val app=vm.current.app
    val playing=LocalPlayingArt.current
    val image=if(playing?.id==art&&second==null)playing.background else produceState<Bitmap?>(null,art,second){
        value=withContext(Dispatchers.IO){runCatching{field(app,art,second)}.getOrNull()}
    }.value
    Crossfade(image,Modifier.fillMaxSize(),animationSpec=tween(if(reduced)0 else 540)){b->
        if(b!=null)Image(b.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.FillBounds)
    }
}

// Keep the optical surface clear and tint it with a muted midtone from the cover.
@Composable fun dockTint(art:String?):Color{
    val m=vm.current
    val enabled=m.on("Artwork colours",true)
    val neutral=Color(0xff505058)
    val target by produceState(neutral,art,enabled){
        value=if(!enabled||art.isNullOrBlank())neutral else withContext(Dispatchers.IO){
            val swatches=runCatching{sample(m.app,art)}.getOrNull()?:return@withContext neutral
            fun channel(c:Int)=((swatches[0][c]+swatches[1][c]+swatches[2][c]+swatches[3][c])*.185f+25f).roundToInt().coerceIn(48,111)
            Color(channel(0),channel(1),channel(2))
        }
    }
    return animateColorAsState(target,tween(if(m.on("Reduce motion"))0 else 510)).value
}
