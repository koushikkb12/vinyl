package dev.vinyl

import android.media.AudioFormat
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

internal enum class Tier(val title:String){
    HIRES("Hi-Res Lossless"),LOSSLESS("Lossless"),HIGH("High Quality"),STANDARD("Standard"),UNKNOWN("Audio quality")
}
// Vinyl labels source precision. Use sample rate only when the file depth is missing.
internal fun tier(codec:String,hz:Int,kbps:Int,bits:Int=0):Tier=when(codec.lowercase()){
    "flac","alac","pcm","aiff","aif","ape"->if(bits>=24||(bits<=0&&hz>48000))Tier.HIRES else Tier.LOSSLESS
    "aac","mp3","vorbis","opus","ac3","eac3"->when{
        kbps<=0->Tier.UNKNOWN
        kbps>=256->Tier.HIGH
        else->Tier.STANDARD
    }
    else->Tier.UNKNOWN
}
internal fun codecName(mime:String?,fallback:String)=when(mime){
    "audio/flac"->"FLAC"
    "audio/alac"->"ALAC"
    "audio/raw"->"PCM"
    "audio/mpeg"->"MP3"
    "audio/opus"->"Opus"
    "audio/vorbis"->"Vorbis"
    "audio/mp4a-latm","audio/aac"->"AAC"
    null->fallback.uppercase()
    else->mime.substringAfter('/').uppercase()
}
internal fun rateText(hz:Int):String{
    val fraction=(hz%1000).toString().padStart(3,'0').trimEnd('0')
    return (hz/1000).toString()+(if(fraction.isEmpty())"" else ".$fraction")+" kHz"
}
private fun pcm(encoding:Int,hz:Int):String{
    if(hz<=0)return "Waiting for playback"
    val sample=when(encoding){
        AudioFormat.ENCODING_PCM_FLOAT->"32-bit float"
        AudioFormat.ENCODING_PCM_8BIT->"8-bit"
        else->depth(encoding).takeIf{it>0}?.let{"$it-bit"}
    }
    return listOfNotNull("PCM",sample,rateText(hz)).joinToString("  ·  ")
}

private data class Source(val codec:String,val rate:Int,val bits:Int,val kbps:Int){
    val tier=tier(codec,rate,kbps,bits)
    val title=if(tier==Tier.UNKNOWN&&codec.isNotBlank()&&codec!="AUDIO")codec else tier.title
    val details=listOfNotNull(codec,bits.takeIf{it>0&&tier in listOf(Tier.HIRES,Tier.LOSSLESS)}?.let{"$it-bit"},
        rate.takeIf{it>0}?.let(::rateText),kbps.takeIf{it>0&&tier!=Tier.LOSSLESS&&tier!=Tier.HIRES}?.let{"$it kbps"}).joinToString("  ·  ")
}
private fun Track.source(s:Signal):Source{
    val live=s.takeIf{it.song==id}
    return Source(codecName(live?.mime,codec),live?.rate?.takeIf{it>0}?:rate,live?.bits?.takeIf{it>0}?:bits,kbps)
}

@Composable private fun QualityGlyph(kind:Tier){
    if(kind!=Tier.LOSSLESS&&kind!=Tier.HIRES){
        Icon(I.GraphicEq,null,Modifier.size(19.dp),tint=Ivory)
        return
    }
    Canvas(Modifier.size(24.dp,18.dp)){
        val h=size.height
        val w=size.width
        val wave=Path()
        for(sign in listOf(-1f,1f)){
            wave.moveTo(0f,h*.5f)
            wave.cubicTo(.17f*w,h*.5f,.22f*w,h*(.5f+.68f*sign),.42f*w,h*.5f)
            wave.cubicTo(.64f*w,h*(.5f-.86f*sign),.73f*w,h*.5f,w,h*.5f)
        }
        drawPath(wave,Ivory,style=Stroke(1.6.dp.toPx(),cap=StrokeCap.Round))
    }
}
internal fun qualityTitle(tracks:List<Track>):String{
    val types=tracks.map{tier(it.codec,it.rate,it.kbps,it.bits)}.distinct()
    return when{
        types.size==1->types.single().title
        types.isNotEmpty()&&types.all{it==Tier.LOSSLESS||it==Tier.HIRES}->Tier.LOSSLESS.title
        else->"Mixed quality"
    }
}

@Composable private fun QualityLink(tier:Tier,title:String,onClick:()->Unit){
    Row(Modifier.heightIn(min=48.dp).press(action=onClick),verticalAlignment=Alignment.CenterVertically){
        QualityGlyph(tier)
        Text(title,Modifier.padding(start=7.dp),fontSize=14.sp,color=Ivory,fontWeight=FontWeight.SemiBold)
        Icon(I.ChevronRight,null,Modifier.size(18.dp),tint=Ivory.copy(.8f))
    }
}
@Composable fun QualityLabel(t:Track){
    val m=vm.current
    val signal by AudioState.signal.collectAsState()
    val source=t.source(signal)
    QualityLink(source.tier,source.title){
        if(m.current?.id==t.id)m.sheet="Signal path"
        else {m.actions=t;m.sheet="Track information"}
    }
}

@Composable fun CollectionQuality(tracks:List<Track>){
    val m=vm.current
    val title=remember(tracks){qualityTitle(tracks)}
    val kind=Tier.entries.firstOrNull{it.title==title}?:Tier.UNKNOWN
    Row(Modifier.padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically){
        Text(countLabel(tracks.size,"song"),fontSize=14.sp,color=Ivory.copy(.86f))
        Text("·",Modifier.padding(horizontal=9.dp),color=Sub)
        QualityLink(kind,title){
            if(tracks.size==1&&m.current?.id==tracks.first().id)m.sheet="Signal path"
            else m.sheet="Source quality"
        }
    }
}

@Composable fun CollectionDetails(){
    val m=vm.current
    val playlist=m.route.startsWith("Playlist/")
    val tracks=if(playlist)m.selected else m.records.find{it.id==m.route.substringAfter('/')}?.tracks.orEmpty()
    val groups=remember(tracks){tracks.groupBy{Source(it.codec.uppercase(),it.rate,it.bits,it.kbps).details}}
    if(tracks.isEmpty()){Empty("No audio information available");return}
    val first=tracks.first()
    Row(Modifier.padding(horizontal=22.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically){
        Art(first.art,Modifier.size(64.dp),8)
        Names(if(playlist)"Playlist" else first.album,if(playlist)countLabel(tracks.size,"song") else first.albumArtist,
            Modifier.weight(1f).padding(start=13.dp),18)
    }
    for((details,group) in groups){
        val t=group.first()
        Row(Modifier.padding(start=22.dp,top=18.dp,end=22.dp),verticalAlignment=Alignment.CenterVertically){
            QualityGlyph(tier(t.codec,t.rate,t.kbps,t.bits))
            Text(qualityTitle(group),Modifier.padding(start=9.dp).weight(1f),fontSize=21.sp,fontWeight=FontWeight.Bold)
            if(groups.size>1)Text(countLabel(group.size,"song"),fontSize=14.sp,color=Sub)
        }
        Text(details.ifBlank{"Format unavailable"},Modifier.padding(horizontal=22.dp,vertical=5.dp),fontSize=16.sp)
    }
    val current=m.current
    if(current!=null&&tracks.any{it.id==current.id}){
        RowAction("Playing now",I.GraphicEq,"View Android signal path"){m.sheet="Signal path"}
    }else Text("Source files from your library. Play a song to see how Android processes the audio.",
        Modifier.padding(22.dp),fontSize=14.sp,lineHeight=20.sp,color=Sub)
}

@Composable private fun Stage(icon:ImageVector,title:String,detail:String,terminal:Boolean=false){
    Row(Modifier.fillMaxWidth().padding(horizontal=22.dp).drawBehind{
        if(!terminal)drawLine(Ivory.copy(.19f),Offset(19.dp.toPx(),38.dp.toPx()),Offset(19.dp.toPx(),size.height),1.dp.toPx())
    }){
        Box(Modifier.size(38.dp).background(Color.White.copy(.085f),CircleShape),contentAlignment=Alignment.Center){
            Icon(icon,null,Modifier.size(21.dp),tint=Accent)
        }
        Column(Modifier.weight(1f).padding(start=15.dp,bottom=20.dp)){
            Text(title,fontWeight=FontWeight.SemiBold,fontSize=16.sp)
            Text(detail,Modifier.padding(top=3.dp),color=Color(0xFFCBC8C5),fontSize=14.sp,lineHeight=20.sp)
        }
    }
}

internal fun mixerDescription(s:Signal):String=when{
    s.exact->"Bit-perfect USB mixer · ${rateText(s.trackRate)}"
    s.trackRate<=0->"Waiting for playback"
    s.wireless->"Android may mix or resample before Bluetooth encoding."
    s.musicRate<=0->"Android may mix or resample. Output rate unavailable."
    s.musicRate!=s.trackRate->"${rateText(s.trackRate)} input  →  ${rateText(s.musicRate)} system rate. Resampling is likely."
    else->"${rateText(s.trackRate)} input and system rate. Android can still mix audio."
}

@Composable fun SignalPath(t:Track?,signal:Signal){
    if(t==null){Empty("Play a song to see its audio path.");return}
    val s=if(signal.song==t.id)signal else Signal(kind=signal.kind,device=signal.device)
    val src=t.source(s)
    val stream=when{
        t.demo->"On-device recording"
        s.verified->"Original requested · stream size matches"
        else->"Original requested · stream unverified"
    }
    val channel=when(s.channels){1->"Mono";2->"Stereo";else->"${s.channels} channels"}
    val output=when{
        s.exact->"Bit-perfect output active"
        s.wireless->"Bluetooth output · bit-perfect unverified"
        s.trackRate<=0->"Waiting for audio"
        else->"System output · bit-perfect unverified"
    }
    Row(Modifier.fillMaxWidth().padding(horizontal=22.dp,vertical=18.dp),verticalAlignment=Alignment.CenterVertically){
        QualityGlyph(src.tier)
        Text(src.title,Modifier.padding(start=10.dp),fontSize=24.sp,fontWeight=FontWeight.Bold)
    }
    Stage(I.Album,"Source",src.details+"\n"+stream)
    Stage(I.GraphicEq,"Decoder",pcm(s.encoding,s.decoderRate))
    val sent=if(s.trackRate>0)"\n"+pcm(s.outputEncoding,s.trackRate)+" to Android" else ""
    val mixing by AudioState.mixing.collectAsState()
    Stage(I.Tune,"Vinyl",(if(mixing)"AutoMix · overlapping tracks" else "No EQ, normalisation or crossfade")+sent)
    Stage(I.Memory,"Android mixer",mixerDescription(s))
    Stage(outputIcon(s),s.device,when{
        s.exact->"$channel  ·  "+pcm(s.outputEncoding,s.trackRate)
        s.trackRate>0->"$channel input  ·  Final format unavailable"
        else->"Waiting for audio"
    },true)
    Row(Modifier.padding(horizontal=22.dp).fillMaxWidth().background(Ivory.copy(.07f),RoundedCornerShape(15.dp))
        .padding(15.dp),verticalAlignment=Alignment.CenterVertically){
        Icon(if(s.exact)I.CheckCircle else I.Info,null,Modifier.size(18.dp),tint=if(s.exact)Color(0xff9fdfb4) else Sub)
        Text(output,Modifier.padding(start=10.dp),fontSize=14.sp,color=Ivory)
    }
}
