package dev.vinyl

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.io.File
import java.io.IOException
import kotlinx.coroutines.*

// Media3 populates the platform session's bitmap from this loader. Only opaque
// media IDs ever cross the process boundary, even for an uncached album.
internal class SystemArtwork(private val app:Vinyl,private val scope:CoroutineScope):BitmapLoader {
    override fun supportsMimeType(mimeType:String)=mimeType.startsWith("image/")
    private fun load(block:()->Bitmap?):ListenableFuture<Bitmap>{
        val result=SettableFuture.create<Bitmap>()
        scope.launch(Dispatchers.IO){
            try{
                val image=block()?:throw IOException("No cover")
                val side=maxOf(image.width,image.height)
                result.set(if(side<=512)image else Bitmap.createScaledBitmap(image,
                    (image.width*512/side).coerceAtLeast(1),(image.height*512/side).coerceAtLeast(1),true))
            }catch(e:Exception){result.setException(e)}
        }.invokeOnCompletion{if(it!=null)result.cancel(false)}
        return result
    }
    override fun decodeBitmap(data:ByteArray)=load{BitmapFactory.decodeByteArray(data,0,data.size)}
    override fun loadBitmap(uri:Uri)=load{
        if(uri.scheme!="vinyl-art")return@load null
        val t=app.tracks[uri.lastPathSegment?:return@load null]?:return@load null
        when(val src=app.artwork(t.art)){
            is File->BitmapFactory.decodeFile(src.path)
            is Int->BitmapFactory.decodeResource(app.resources,src)
            else->null
        }
    }
}
