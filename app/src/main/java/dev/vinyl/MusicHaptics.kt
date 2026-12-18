package dev.vinyl

import android.content.Context
import android.media.AudioAttributes
import android.os.*
import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

internal const val MUSIC_HAPTICS="Music Haptics"
internal const val HAPTIC_SHIFT="Music haptic offset"
internal const val HAPTIC_STRENGTH="Music haptic strength"

@Suppress("DEPRECATION")
internal fun Context.musicMotor():Vibrator? =
    (if(Build.VERSION.SDK_INT>=31)getSystemService(VibratorManager::class.java)?.defaultVibrator
    else getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.takeIf{it.hasVibrator()}

// Require four evenly spaced bass attacks before locking. Once locked,
// only a real attack near the expected beat can fire. Never synthesize ticks.
internal class BeatGrid{
    private val recent=LongArray(32)
    private var count=0
    private var period=0L
    private var anchor=0L
    fun reset(){count=0;period=0;anchor=0}
    fun accepts(at:Long,strong:Boolean=true):Boolean{
        if(period>0L){
            val gap=at-anchor
            if(gap>period*3+48000L)reset()
            else{
                val beats=((gap+period/2)/period).coerceIn(1L,3L)
                val error=gap-beats*period
                if(abs(error)>min(44000L,period/10))return false
                period+=error/(beats*8)
                anchor=at-error/2
                return true
            }
        }
        if(!strong)return false
        // Fit all three intervals together so a single early kick can't set
        // the tempo. Ignore extra attacks between beats.
        for(i in count-3 downTo 0){
            val step=(at-recent[i])/3
            if(step<280000L)continue
            if(step>1050000L)break
            val tolerance=min(32000L,step/12)
            var matches=0
            for(j in i+1 until count){
                if(abs(recent[j]-(recent[i]+step*(matches+1)))<=tolerance)matches++
                if(matches==2){
                    period=step;anchor=at
                    return true
                }
            }
        }
        if(count==recent.size){
            recent.copyInto(recent,0,1)
            count--
        }
        recent[count++]=at
        return false
    }
}

internal class BeatTracker {
    private val grid=BeatGrid()
    private val times=LongArray(48)
    private val levels=FloatArray(times.size)
    private var head=0
    private var count=0
    private var lastHit=-1_000_000L
    private var frames=0
    private var low=0f
    private var filtered=0f
    private var bassEnergy=0f
    private var energy=0f
    private var bassFloor=0f
    private var envelope=0f

    fun reset(){
        head=0;count=0;lastHit=-1_000_000L;frames=0
        grid.reset();low=0f;filtered=0f;bassEnergy=0f;energy=0f;bassFloor=0f;envelope=0f
    }
    fun read(input:ByteBuffer,timeUs:Long,rate:Int,channels:Int,encoding:Int){
        if(rate !in 8000..384000||channels !in 1..32||timeUs<0)return
        val width=when(encoding){
            C.ENCODING_PCM_8BIT->1
            C.ENCODING_PCM_16BIT->2
            C.ENCODING_PCM_24BIT->3
            C.ENCODING_PCM_FLOAT,C.ENCODING_PCM_32BIT->4
            else->return
        }
        // Absolute reads on a read-only view leave the decoder buffer untouched.
        val pcm=input.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
        val frameSize=channels*width
        val window=rate/100
        val alpha=1f-exp(-2f*PI.toFloat()*135f/rate)
        val start=pcm.position()
        var i=start
        while(i<=pcm.limit()-frameSize){
            var sample=0f
            val used=min(2,channels)
            for(c in 0 until used){
                val p=i+c*width
                sample+=when(encoding){
                    C.ENCODING_PCM_FLOAT->pcm.getFloat(p).let{if(it.isFinite())it.coerceIn(-1f,1f) else 0f}
                    C.ENCODING_PCM_8BIT->((pcm.get(p).toInt() and 255)-128)/128f
                    else->pcm.getShort(p+width-2)/32768f
                }
            }
            sample/=used
            low+=alpha*(sample-low)
            filtered+=alpha*(low-filtered)
            bassEnergy+=filtered*filtered
            energy+=sample*sample
            i+=frameSize
            if(++frames==window){
                val end=timeUs+(i-start)/frameSize*1_000_000L/rate
                detect(end-5000L,sqrt(bassEnergy/window),sqrt(energy/window))
                frames=0;bassEnergy=0f;energy=0f
            }
        }
    }

    private fun detect(at:Long,bass:Float,level:Float){
        // Compare with a short envelope and a slower baseline. Allow quieter
        // hits to maintain an established rhythm, never to start a new one.
        val attack=bass>max(.019f,bassFloor*1.06f)&&bass>envelope*1.16f+.005f&&bass>.34f*level
        if(attack){
            val strong=bass>max(.028f,bassFloor*1.32f)&&bass>envelope*1.36f+.009f&&bass>.44f*level
                &&at-lastHit>=135000L
            if(strong)lastHit=at
            if(grid.accepts(at,strong)&&count<times.size){
                val index=(head+count)%times.size
                times[index]=at
                levels[index]=(.30f+2.7f*(bass-bassFloor)).coerceAtMost(1f)
                count++
            }
        }
        bassFloor+=.058f*(bass-bassFloor)
        envelope+=.34f*(bass-envelope)
    }

    // Follow the sink clock and compensate for the phone's motor onset.
    fun due(positionUs:Long):Float{
        if(positionUs<0)return 0f
        var strength=0f
        while(count>0&&times[head]<=positionUs+14_000L){
            if(times[head]>=positionUs-55_000L)strength=max(strength,levels[head])
            head=(head+1)%times.size
            count--
        }
        return strength
    }
}

internal class MusicHaptics(context:Context){
    private val motor=context.musicMotor()
    private val amplitude=motor?.hasAmplitudeControl()==true
    private val main=Handler(Looper.getMainLooper())
    private val tracker=BeatTracker()
    @Volatile private var strength=0
    @Volatile private var generation=0L
    @Volatile private var delayMs=0
    private var playing=false
    private var tracking=false

    // Main thread. Pulses are single shots, with no repeating vibration to leak.
    private fun reportActivity(){
        AudioState.hapticsActive.value=playing&&strength>0
    }
    fun settings(enabled:Boolean,level:Int,delay:Int){
        delayMs=delay.coerceIn(-100,300)
        strength=if(enabled&&motor!=null)level.coerceIn(1,3) else 0
        reportActivity()
    }
    fun playing(active:Boolean){playing=active;reportActivity()}
    fun close(){if(playing)playing(false);strength=0;main.removeCallbacksAndMessages(null)}

    // Render thread. Don't call vibrator services or allocate effects on the audio path.
    fun reset(){
        generation++
        tracker.reset()
        tracking=false
    }
    fun observe(buffer:ByteBuffer,at:Long,rate:Int,channels:Int,encoding:Int){
        if(strength==0){if(tracking)reset();return}
        tracking=true
        tracker.read(buffer,at,rate,channels,encoding)
    }
    fun advance(at:Long){
        if(!tracking||strength==0||at<0)return
        val amount=tracker.due(at-delayMs*1000L)
        if(amount<=0f)return
        val expected=generation
        val sent=SystemClock.uptimeMillis()
        main.post{
            if(playing&&strength>0&&expected==generation&&SystemClock.uptimeMillis()-sent<65L)
                pulse(amount,strength)
        }
    }
    @Suppress("DEPRECATION")
    private fun pulse(amount:Float,level:Int){
        val vibrator=motor?:return
        val ms=(5+level*2+amount*8).roundToLong()
        val gain=if(amplitude)((.23f+.25f*level)*amount*255).roundToInt().coerceIn(1,255) else VibrationEffect.DEFAULT_AMPLITUDE
        runCatching{
            val effect=VibrationEffect.createOneShot(ms,gain)
            if(Build.VERSION.SDK_INT>=33){
                vibrator.vibrate(effect,VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
            }else{
                vibrator.vibrate(effect,AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            }
        }
    }
}
