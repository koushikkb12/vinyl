package dev.vinyl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import java.time.Year
import kotlin.math.*
import kotlin.random.Random

// Soft pools of light across book-matched grain. Geometry stays still as records move.
private fun Modifier.walnut(horizontal:Boolean=false)=drawWithCache {
    val w=size.width
    val h=size.height
    val length=if(horizontal)w else h
    val breadth=if(horizontal)h else w
    val rng=Random(if(horizontal)61 else 23)
    fun point(u:Float,v:Float)=if(horizontal)Offset(v,u) else Offset(u,v)
    val fibers=List((breadth/1.1.dp.toPx()).toInt()+12){i->
        val u=(i-6)*1.1.dp.toPx()+rng.nextFloat()*1.dp.toPx()
        val path=Path()
        val phase=u/19.dp.toPx()
        for(step in 0..48){
            val t=step/48f
            val wave=sin(phase+t*6f)*.38f+sin(t*12f+phase*.6f)*.22f+
                cos(phase*1.6f+t*3f)*.4f+sin(phase*4+t*19f)*.06f
            // Spread nearby grain around a pair of small knots.
            fun knot(x:Float,y:Float):Float{
                val dx=(u/breadth-x)*14f
                val dy=(t-y)*9f
                return dx*exp(-dx*dx-dy*dy)*breadth*.051f
            }
            val drift=if(horizontal)0f else knot(.82f,.62f)+knot(.12f,.135f)
            val p=point(u+drift+wave*(if(horizontal)2.dp else 8.dp).toPx(),length*t)
            if(step==0)path.moveTo(p.x,p.y) else path.lineTo(p.x,p.y)
        }
        Triple(path,(if(rng.nextBoolean())Color(0xfff0a768) else Color(0xff160905)).copy(.045f+rng.nextFloat()*.13f),
            (.22f+rng.nextFloat().pow(4)*1.6f).dp.toPx())
    }
    val finish=if(horizontal)Brush.verticalGradient(
        0f to Color(0xff57331d),.25f to Color(0xffd69c67),.29f to Color(0xfff1bd86),
        .34f to Color(0xff825031),.72f to Color(0xff61341e),.78f to Color(0xff976340),
        .84f to Color(0xff3d1e10),1f to Color(0xff160d09))
    else Brush.radialGradient(listOf(Color(0xff965d38),Color(0xff603820),Color(0xff332017),Color(0xff201510)),
        Offset(w*.46f,h*.31f),max(w*.78f,h*.66f))
    val shade=Brush.horizontalGradient(0f to Color.Black.copy(.35f),.2f to Color.Transparent,.78f to Color.Transparent,1f to Color.Black.copy(.35f))
    onDrawBehind{
        drawRect(finish)
        for((path,color,weight) in fibers)drawPath(path,color,style=Stroke(weight))
        drawRect(shade)
    }
}

@Composable fun WalnutWall(){
    Box(Modifier.fillMaxSize().walnut().background(Brush.verticalGradient(
        0f to Color.Black.copy(.47f),.31f to Color.Transparent,.59f to Color.Transparent,1f to Color.Black.copy(.48f))))
}
@Composable fun RecordLedge(mod:Modifier){
    Column(mod.fillMaxWidth()){
        Box(Modifier.fillMaxWidth().height(29.dp).walnut(true))
        Box(Modifier.fillMaxWidth().height(28.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(.64f),Color.Transparent))))
    }
}

internal fun sleeveAge(year:Int,now:Int):Float =
    if(year<=0)0f else ((now-year-5)/38f).coerceIn(0f,1f)

// Imperfections are stable per pressing, even across the shelf-to-tracklist flip.
fun Modifier.paperWear(record:Record):Modifier=drawWithCache{
    val wear=sleeveAge(record.first.year,Year.now().value)
    if(wear==0f)return@drawWithCache onDrawWithContent{drawContent()}
    val random=Random(record.id.hashCode())
    val paper=Color(0xfff1d9af)
    val side=size.minDimension
    val radius=side*.473f
    val ring=List(26){
        Triple(random.nextFloat()*360f,random.nextFloat()*42f,radius+side*(random.nextFloat()-.5f)*.022f)
    }
    fun edge(i:Int,t:Float,inset:Float)=when(i%4){
        0->Offset(t,inset)
        1->Offset(side-inset,t)
        2->Offset(t,side-inset)
        else->Offset(inset,t)
    }
    val nicks=List((310*wear).toInt()){i->
        val p=random.nextFloat().pow(2.4f)
        val t=side*(if(random.nextBoolean())p else 1-p)
        val depth=random.nextFloat().pow(3)*side*.009f
        Triple(edge(i,t,depth),edge(i,t+random.nextFloat()*side*.038f,depth*.83f),random.nextFloat()*.51f)
    }
    val folds=List(4){i->
        val corner=if(i<2)0f else side
        val reach=side*wear*(.016f+random.nextFloat()*.024f)
        val x=if(i%2==0)0f else side
        Path().apply{
            moveTo(x,corner);lineTo(x+if(x==0f)reach else -reach,corner)
            lineTo(x,corner+if(corner==0f)reach*.8f else -reach*.8f);close()
        }
    }
    onDrawWithContent{
        drawContent()
        drawRect(paper.copy(.063f*wear))
        for((angle,sweep,r) in ring){
            drawArc(paper.copy(.086f*wear),angle,sweep,false,center-Offset(r,r),Size(r*2,r*2),style=Stroke(side*.0045f))
        }
        for((start,end,alpha) in nicks)drawLine(paper.copy(alpha*wear),start,end,side*.0025f)
        for(fold in folds)drawPath(fold,paper.copy(.68f*wear))
    }
}
