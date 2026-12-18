package dev.vinyl

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class RouteIconTest {
    @Test fun smallOutputIconsAreVisibleAndDistinct(){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val icons=listOf(R.drawable.usb_c,R.drawable.wired_earbuds,R.drawable.wireless_earbuds,
            R.drawable.galaxy_buds3,R.drawable.compact_buds,R.drawable.sony_ch720n,
            R.drawable.over_ear,R.drawable.pods_max).map{resource->
            val bitmap=Bitmap.createBitmap(21,21,Bitmap.Config.ARGB_8888)
            val drawable=requireNotNull(context.getDrawable(resource))
            drawable.setBounds(0,0,21,21)
            drawable.draw(Canvas(bitmap))
            val mask=BooleanArray(441){i->bitmap.getPixel(i%21,i/21) ushr 24>100}
            assertTrue(mask.count{it} in 48..300)
            if(resource in listOf(R.drawable.galaxy_buds3,R.drawable.wireless_earbuds,R.drawable.compact_buds)){
                assertTrue(mask.indices.count{it%21<10&&mask[it]}>30)
                assertTrue(mask.indices.count{it%21>10&&mask[it]}>30)
            }
            mask
        }
        for(i in icons.indices)for(j in 0 until i){
            assertTrue(icons[i].indices.count{icons[i][it]!=icons[j][it]}>30)
        }
    }
}
