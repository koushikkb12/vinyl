package dev.vinyl

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

// A short hand-off driven by the playback clock. A pause holds that exact
// frame and a seek reconstructs it directly without a backlog of animations.
internal fun wordArrival(now:Long,start:Long,next:Long?):Float{
    val duration=if(next==null)140f else ((next-start)*.48f).coerceIn(35f,140f)
    val t=((now-start)/duration).coerceIn(0f,1f)
    return t*t*(3f-2f*t)
}

internal fun wordFocus(now:Long,starts:List<Long>,index:Int):Float{
    val next=starts.getOrNull(index+1)
    val rise=wordArrival(now,starts[index],next)
    val fall=if(next==null)0f else wordArrival(now,next,starts.getOrNull(index+2))
    return (rise-fall).coerceIn(0f,1f)
}

// Use real provider ranges, preserving leading text and punctuation when a
// provider timestamps only part of a line. Avoid cutting a combining cluster.
internal fun lyricRuns(cue:Cue):List<Word>{
    val line=cue.line
    if(line.isBlank()||cue.words.isEmpty())return emptyList()
    val boundaries=java.text.BreakIterator.getCharacterInstance().apply{setText(line)}
    val starts=cue.words.filter{it.from in line.indices&&it.to in (it.from+1)..line.length}
        .sortedBy{it.from}
    if(starts.isEmpty())return emptyList()
    val result=mutableListOf<Word>()
    for(word in starts){
        var from=word.from
        while(from<word.to&&line[from].isWhitespace())from++
        if(from==word.to)continue
        if(!boundaries.isBoundary(from))from=boundaries.preceding(from)
        val prior=result.lastOrNull()
        if(prior!=null&&(prior.from>=from||prior.start>=word.start))continue
        if(prior!=null)result[result.lastIndex]=prior.copy(to=from)
        result.add(Word(word.start,if(prior==null)0 else from,line.length))
    }
    return result
}

internal fun wordProgress(now:Long,start:Long,next:Long?,nextLine:Long?):Float{
    // Do not stretch the last syllable across a long instrumental gap.
    val end=next?:nextLine?.coerceAtMost(start+1800)?: (start+650)
    val t=((now-start).toFloat()/(end-start).coerceAtLeast(1)).coerceIn(0f,1f)
    return t*(.65f+.35f*t*(3f-2f*t))
}

private data class Fragment(val word:Int,val rect:Rect,val rtl:Boolean,val before:Float,val total:Float)
private fun TextLayoutResult.fragments(runs:List<Word>):List<Fragment>{
    val text=layoutInput.text.text
    return buildList{
        runs.forEachIndexed{index,run->
            val pieces=mutableListOf<Pair<Rect,Boolean>>()
            for(row in getLineForOffset(run.from)..getLineForOffset(run.to-1)){
                var from=maxOf(getLineStart(row),run.from)
                var to=minOf(getLineEnd(row,true),run.to)
                while(from<to&&text[from].isWhitespace())from++
                while(to>from&&text[to-1].isWhitespace())to--
                if(to>from){
                    val bounds=getPathForRange(from,to).getBounds()
                    if(!bounds.isEmpty)pieces.add(bounds to (getBidiRunDirection(from)==ResolvedTextDirection.Rtl))
                }
            }
            val total=pieces.sumOf{it.first.width.toDouble()}.toFloat()
            var before=0f
            for((rect,rtl) in pieces){
                add(Fragment(index,rect,rtl,before,total))
                before+=rect.width
            }
        }
    }
}

// One raster for the focused line. The gradient modulates its alpha in the
// shader so a moving highlight never needs to reshape or repaint text.
private class LyricInk(layout:TextLayoutResult){
    private val image=Bitmap.createBitmap(layout.size.width,layout.size.height,Bitmap.Config.ARGB_8888)
    private val gradient=LinearGradient(0f,0f,1f,0f,-1,0x88ffffff.toInt(),Shader.TileMode.CLAMP)
    private val matrix=Matrix()
    private val solid=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dim=Paint(solid)
    private val blend=Paint(solid)
    init{
        layout.multiParagraph.paint(androidx.compose.ui.graphics.Canvas(android.graphics.Canvas(image)),color=Ivory)
        val ink=BitmapShader(image,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
        solid.shader=ink
        dim.shader=ink
        dim.alpha=136
        blend.shader=ComposeShader(ink,gradient,PorterDuff.Mode.DST_IN)
        image.prepareToDraw()
    }
    fun sweep(part:Fragment,edge:Float,feather:Float):Paint{
        if(edge>=part.rect.width)return solid
        if(edge<=-feather)return dim
        val x=if(part.rtl)part.rect.right-edge else part.rect.left+edge
        val width=if(part.rtl)-feather else feather
        matrix.setScale(width,1f)
        matrix.postTranslate(x,0f)
        gradient.setLocalMatrix(matrix)
        return blend
    }
}

@Composable internal fun LyricLine(cue:Cue,timed:Boolean,chosen:Boolean,reduced:Boolean,
    intensity:State<Float>,clock:LongState,offset:Long,nextLine:Long?){
    // Keep the old word drawn while its line eases back into the list.
    val settling by remember(intensity){derivedStateOf{intensity.value>0f}}
    val animated=(chosen||settling)&&cue.words.isNotEmpty()
    val measured=remember(cue){mutableStateOf<TextLayoutResult?>(null)}
    val layout=if(animated)measured.value else null
    val effect=if(layout==null||layout.size.width !in 1..4096||layout.size.height !in 1..4096||
        layout.size.width*layout.size.height>4_000_000)Modifier else remember(layout,cue,clock,offset,nextLine,reduced,intensity){
        val runs=lyricRuns(cue)
        val starts=runs.map{it.start}
        val parts=layout.fragments(runs)
        if(parts.isEmpty())Modifier else {
            val ink=LyricInk(layout)
            Modifier.drawWithCache{
                val lift=2.6.dp.toPx()
                val extra=2.25.dp.toPx()
                val feather=18.dp.toPx()
                onDrawWithContent{
                    val now=clock.longValue+offset
                    val canvas=drawContext.canvas.nativeCanvas
                    for(part in parts){
                        val rect=part.rect
                        val i=part.word
                        val progress=if(reduced)wordArrival(now,starts[i],starts.getOrNull(i+1))
                            else wordProgress(now,starts[i],starts.getOrNull(i+1),nextLine)
                        val pop=if(reduced)0f else intensity.value*wordFocus(now,starts,i)
                        val grow=min(.095f*rect.width*.5f,extra)
                        val left=min(grow,rect.left.coerceAtLeast(0f))
                        val right=min(grow,(size.width-rect.right).coerceAtLeast(0f))
                        val amount=1f+pop*(left+right)/rect.width
                        val edge=progress*(part.total+feather)-feather-part.before
                        val paint=ink.sweep(part,edge,feather)
                        canvas.save()
                        canvas.translate((right-left)*.5f*pop,-lift*pop)
                        canvas.scale(amount,amount,rect.center.x,rect.center.y)
                        canvas.drawRect(rect.left,rect.top,rect.right,rect.bottom,paint)
                        canvas.restore()
                    }
                }
            }
        }
    }
    Text(cue.line,modifier=effect,color=Ivory,fontSize=if(timed)33.sp else 30.sp,
        lineHeight=if(timed)41.sp else 36.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.8).sp,
        onTextLayout={if(cue.words.isNotEmpty())measured.value=it})
}
