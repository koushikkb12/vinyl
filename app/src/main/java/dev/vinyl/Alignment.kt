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
import android.content.Context
import android.media.*
import androidx.work.*
import ai.onnxruntime.*
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.security.MessageDigest
import okhttp3.Request
import kotlin.math.*

fun modelFile(context:Context)=File(context.noBackupFilesDir,"mms.onnx")
class FetchModel(context:Context,params:WorkerParameters):CoroutineWorker(context,params){
    override suspend fun doWork():Result=withContext(Dispatchers.IO){
        val target=modelFile(applicationContext)
        val tmp=File(target.parent,"mms.part")
        try{
            val url="https://huggingface.co/onnx-community/mms-300m-1130-forced-aligner-ONNX/resolve/main/onnx/model_quantized.onnx"
            val digest=MessageDigest.getInstance("SHA-256")
            http.newBuilder().followRedirects(true).followSslRedirects(false).build().newCall(Request.Builder().url(url).build()).execute().use{resp->
                check(resp.isSuccessful)
                tmp.outputStream().buffered().use{out->
                    val input=resp.body.byteStream()
                    val buffer=ByteArray(65536)
                    while(true){
                        ensureActive()
                        val n=input.read(buffer)
                        if(n<0)break
                        digest.update(buffer,0,n);out.write(buffer,0,n)
                    }
                }
            }
            check(digest.digest().joinToString(""){"%02x".format(it)}=="dc79e3bd48bffa9b4fb850d6195710d4eeb13e2fdf1f521eccbca512ab530254")
            check(tmp.renameTo(target))
            Result.success()
        }catch(e:Exception){Result.failure()}finally{tmp.delete()}
    }
}
@Composable fun ModelSettings(){
    val c=LocalContext.current
    val wm=remember{WorkManager.getInstance(c)}
    val work by remember{wm.getWorkInfosForUniqueWorkFlow("alignment")}.collectAsState(initial=emptyList())
    val state=work.firstOrNull()?.state
    var installed by remember(state){mutableStateOf(modelFile(c).exists())}
    val busy=state?.isFinished==false
    val title=when{installed->"Remove timing model";busy->"Cancel download";else->"Download timing model"}
    RowAction(title,I.Download,if(state==WorkInfo.State.FAILED)"Download failed · tap to retry" else "317 MB · experimental · Wi-Fi"){
        when{
            installed->{modelFile(c).delete();installed=false}
            busy->wm.cancelUniqueWork("alignment")
            else->wm.enqueueUniqueWork("alignment",ExistingWorkPolicy.REPLACE,OneTimeWorkRequestBuilder<FetchModel>()
                .setConstraints(androidx.work.Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build()).build())
        }
    }
    Text("Meta MMS · ONNX Community · CC BY-NC 4.0. Personal use. Timing analyses a separate audio copy on this device. Accuracy varies with singing and language.",Modifier.padding(21.dp),color=Sub,fontSize=13.sp)
}

// Feed an independent decoder, never the playback AudioTrack. Bound memory by
// emitting ten-second mono windows instead of retaining the entire recording.
private suspend fun decode(file:File,window:(FloatArray)->Unit){
    val extractor=MediaExtractor()
    try{
        extractor.setDataSource(file.path)
        val i=(0 until extractor.trackCount).first{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/")==true}
        extractor.selectTrack(i)
        val fmt=extractor.getTrackFormat(i)
        val codec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        try{
            codec.configure(fmt,null,null,0);codec.start()
            val info=MediaCodec.BufferInfo()
            var end=false;var rate=0;var channels=0;var phase=0
            val samples=FloatArray(160000)
            var cursor=0
            while(true){
                currentCoroutineContext().ensureActive()
                if(!end){
                    val k=codec.dequeueInputBuffer(5000)
                    if(k>=0){
                        val len=extractor.readSampleData(codec.getInputBuffer(k)!!,0)
                        end=len<0
                        codec.queueInputBuffer(k,0,max(len,0),max(0L,extractor.sampleTime),if(end)MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if(!end)extractor.advance()
                    }
                }
                val k=codec.dequeueOutputBuffer(info,5000)
                if(k==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    val f=codec.outputFormat
                    rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    require(rate>=16000&&channels>0&&f.getInteger(MediaFormat.KEY_PCM_ENCODING,2)==2)
                }else if(k>=0){
                    require(channels>0)
                    val b=codec.getOutputBuffer(k)!!.order(java.nio.ByteOrder.LITTLE_ENDIAN)
                    while(b.remaining()>=2*channels){
                        var mono=0f
                        repeat(channels){mono+=b.short.toFloat()}
                        phase+=16000
                        if(phase>=rate){
                            phase-=rate;samples[cursor++]=mono/(channels*32768f)
                            if(cursor==samples.size){window(samples);cursor=0}
                        }
                    }
                    codec.releaseOutputBuffer(k,false)
                    if(info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0)break
                }
            }
            if(cursor>800)window(samples.copyOf(cursor))
        }finally{codec.release()}
    }finally{extractor.release()}
}

private val vocabulary="____aienou ts rmkldghybpwcvjzf'qx".replace(" ","")
internal fun timing(logits:List<FloatArray>,labels:List<Int>):IntArray?{
    if(labels.isEmpty()||logits.size<labels.size||labels.size.toLong()*logits.size>26000000)return null
    val n=labels.size*2+1
    val tokens=IntArray(n){if(it%2==0)0 else labels[it/2]}
    val path=Array(logits.size){ByteArray(n)}
    var prev=FloatArray(n){if(it==0)0f else Float.NEGATIVE_INFINITY}
    var next=FloatArray(n)
    for((frame,row) in logits.withIndex()){
        for(j in 0 until n){
            var best=j
            if(j>0&&prev[j-1]>prev[best])best=j-1
            if(j>=2&&tokens[j]!=0&&tokens[j]!=tokens[j-2]&&prev[j-2]>prev[best])best=j-2
            next[j]=prev[best]+row[tokens[j]]
            path[frame][j]=(j-best).toByte()
        }
        val tmp=prev;prev=next;next=tmp
    }
    var j=if(prev[n-1]>prev[n-2])n-1 else n-2
    if(!prev[j].isFinite())return null
    val result=IntArray(labels.size)
    val confidence=FloatArray(labels.size)
    for(k in logits.indices.reversed()){
        if(j%2==1){
            result[j/2]=k
            val row=logits[k]
            val probability=1.0/row.sumOf{exp((it-row[tokens[j]]).toDouble())}
            confidence[j/2]=max(confidence[j/2],probability.toFloat())
        }
        j-=path[k][j]
    }
    return result.takeIf{confidence.average()>.45}
}
suspend fun align(app:Vinyl,t:Track,plain:List<Cue>):List<Cue> = withContext(Dispatchers.Default){
    val key="timing"+(t.id+plain.pack()).digest()
    app.db.text(key)?.let{return@withContext unpack(it)}
    require(t.seconds in 1..600&&t.size in 1L..300000000L)
    val latin=android.icu.text.Transliterator.getInstance("Any-Latin; Latin-ASCII; Lower")
    val labels=mutableListOf<Int>()
    val positions=plain.map{c->Regex("\\S+").findAll(c.line).mapNotNull{word->
        val start=labels.size
        latin.transliterate(word.value).forEach{ch->val i=vocabulary.indexOf(ch);if(i>3)labels.add(i)}
        if(labels.size==start)null else start to word.range
    }.toList()}
    require(labels.isNotEmpty())
    val file=File.createTempFile("analysis",".${t.codec.filter{it.isLetterOrDigit()}}",app.cacheDir)
    try{
        val url=app.api!!.server.endpoint("stream","id" to t.id,"format" to "raw")
        http.newCall(Request.Builder().url(url).build()).execute().use{r->
            check(r.isSuccessful&&r.body.contentLength()==t.size)
            file.outputStream().use{r.body.byteStream().copyTo(it)}
        }
        val env=OrtEnvironment.getEnvironment()
        val logits=ArrayList<FloatArray>()
        OrtSession.SessionOptions().use{options->
            options.setIntraOpNumThreads(2)
            env.createSession(modelFile(app).path,options).use{session->
                decode(file){x->
                    val mean=x.average().toFloat()
                    val scale=sqrt(x.sumOf{(it-mean).toDouble().pow(2)}/x.size+1e-7).toFloat()
                    for(i in x.indices)x[i]=(x[i]-mean)/scale
                    val shape=longArrayOf(1,x.size.toLong())
                    val input=mutableMapOf("input_values" to OnnxTensor.createTensor(env,FloatBuffer.wrap(x),shape))
                    if("attention_mask" in session.inputNames)input["attention_mask"]=OnnxTensor.createTensor(env,LongBuffer.wrap(LongArray(x.size){1}),shape)
                    try{session.run(input).use{out->
                        val rows=(out[0].value as Array<*>)[0] as Array<*>
                        for(row in rows)logits.add(row as FloatArray)
                    }}finally{input.values.forEach{it.close()}}
                }
            }
        }
        val stamps=timing(logits,labels)?:return@withContext emptyList()
        val result=plain.mapIndexed{i,c->
            val words=positions[i].map{(j,range)->Word(stamps[j]*t.seconds*1000L/logits.size,range.first,range.last+1)}
            c.copy(start=words.firstOrNull()?.start?:-1,words=words)
        }
        ensureActive()
        app.db.save(TextCache(key,result.pack()))
        result
    }finally{file.delete()}
}
