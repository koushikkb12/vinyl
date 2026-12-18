package dev.vinyl

import android.app.Application
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.*
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

val Context.preferences by preferencesDataStore("listening")
@Entity
data class Track(
    @PrimaryKey val id:String, val title:String, val artist:String, val album:String,
    val albumId:String, val artistId:String, val art:String, val genre:String,
    val seconds:Int, val codec:String, val rate:Int, val bits:Int, val kbps:Int,
    val number:Int, val disc:Int, val year:Int, val added:String, val plays:Int,
    val favourite:Boolean=false, val size:Long=0, val albumArtist:String=artist
) {
    val quality get()=listOfNotNull(codec.uppercase(),bits.takeIf{it>0}?.let{"$it-bit"},
        rate.takeIf{it>0}?.let(::rateText),kbps.takeIf{bits==0&&it>0}?.let{"$it kbps"}).joinToString(" · ")
    val demo get()=id.startsWith("demo:") && art.startsWith("res:")
}
data class Record(val tracks:List<Track>){
    val first=tracks.first()
    val name=first.album
    val artist=first.albumArtist
    val id=first.albumId
}
@Entity data class Mix(@PrimaryKey val id:String,val name:String,val count:Int,val art:String)
@Entity data class Listen(@PrimaryKey(autoGenerate=true) val key:Long=0,val song:String,val time:Long=System.currentTimeMillis())
@Entity data class TextCache(@PrimaryKey val id:String,val data:String)
@Dao interface Library {
    @Query("SELECT * FROM Track ORDER BY added DESC") suspend fun tracks():List<Track>
    @Query("SELECT * FROM Mix") suspend fun mixes():List<Mix>
    @Query("SELECT * FROM Listen ORDER BY time DESC LIMIT 300") suspend fun history():List<Listen>
    @Insert suspend fun add(tracks:List<Track>)
    @Insert suspend fun playlists(mixes:List<Mix>)
    @Insert suspend fun log(play:Listen)
    @Query("UPDATE Track SET codec=:codec,bits=:bits,rate=:rate WHERE id=:id")
    suspend fun updateAudio(id:String,codec:String,bits:Int,rate:Int)
    @Query("DELETE FROM Track") suspend fun clearTracks()
    @Query("DELETE FROM Mix") suspend fun clearMixes()
    @Query("DELETE FROM Listen") suspend fun clearHistory()
    @Query("DELETE FROM TextCache") suspend fun clearText()
    @Query("UPDATE Track SET favourite = :value WHERE id = :id") suspend fun star(id:String,value:Boolean)
    @Query("SELECT data FROM TextCache WHERE id = :id") suspend fun text(id:String):String?
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun save(cache:TextCache)
    @Transaction suspend fun replace(tracks:List<Track>,mixes:List<Mix>){
        clearTracks();clearMixes();add(tracks);playlists(mixes)
    }
}
@Database(entities=[Track::class,Mix::class,Listen::class,TextCache::class],version=1,exportSchema=false)
abstract class Catalogue:RoomDatabase(){abstract fun library():Library}

fun demoTracks(): List<Track> {
    val titles=listOf("Slow Motion","Solar Flare","Undertow","In Bloom","Night Train")
    val artists=listOf("Mira Vale","Lio Park","North Index","Aki Ito","Ellis Lane")
    val albums=listOf("Light Leaks","High Noon","Tidal","Komorebi","Off Beat")
    val genres=listOf("Dream pop","Ambient","Electronic","Ambient","Jazz")
    return listOf(R.drawable.drift,R.drawable.sun,R.drawable.blue,R.drawable.green,R.drawable.red).mapIndexed { i, art ->
        Track("demo:$i",titles[i],artists[i],albums[i],"album$i","artist$i","res:$art",genres[i],
            48,"flac",44100,16,0,1,1,2025,"2026-10-0${5-i}",10-i,i==0)
    }
}
fun Track.resource()=listOf(R.raw.slow,R.raw.noon,R.raw.tide,R.raw.garden,R.raw.beat)[id.substringAfter(':').toInt()]
fun String.digest(algorithm:String="SHA-256")=MessageDigest.getInstance(algorithm).digest(toByteArray()).joinToString(""){"%02x".format(it)}
fun JSONArray?.objects()=(0 until (this?.length()?:0)).mapNotNull{this?.optJSONObject(it)}
fun JSONObject.str(key:String,other:String="")=if(isNull(key))other else optString(key).ifBlank{other}

data class Server(val url:String,val user:String,val secret:String,val key:Boolean,val allowHttp:Boolean){
    val base = url.trim().trimEnd('/').toHttpUrl().also{
        require(it.username.isEmpty()&&it.password.isEmpty()&&it.query==null&&it.fragment==null){"Enter the server address without credentials or a query."}
        require(it.isHttps||allowHttp){"Confirm the HTTP warning first."}
    }
    // Password rotation keeps the library. Key-only logins have no account name.
    val identity by lazy { (base.toString()+"|"+if(key)"key:"+secret else "user:"+user).digest() }
    fun endpoint(method:String,vararg params:Pair<String,String>):HttpUrl {
        val b=base.newBuilder().addPathSegment("rest").addPathSegment(method)
            .addQueryParameter("v","1.16.1").addQueryParameter("c","Vinyl").addQueryParameter("f","json")
        if(key)b.addQueryParameter("apiKey",secret) else {
            val salt=SecureRandom().nextLong().toULong().toString(16).padStart(16,'0')
            b.addQueryParameter("u",user).addQueryParameter("s",salt).addQueryParameter("t",(secret+salt).digest("MD5"))
        }
        params.forEach{(k,v)->b.addQueryParameter(k,v)}
        return b.build()
    }
    fun encode()=JSONArray(listOf(url,user,secret,key,allowHttp)).toString()
    companion object{
        fun decode(s:String)=JSONArray(s).run{Server(getString(0),getString(1),getString(2),getBoolean(3),getBoolean(4))}
    }
}

class Vault(val context:Context) {
    private fun key():SecretKey {
        val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        return store.getKey("vinyl",null) as? SecretKey ?: KeyGenerator.getInstance("AES","AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("vinyl",KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").build())
            generateKey()
        }
    }
    private fun file(name:String)=File(context.noBackupFilesDir,name)
    @Synchronized fun put(name:String,value:String){
        if(value.isBlank()){file(name).delete();return}
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE,key())
        val tmp=file("$name.tmp")
        tmp.writeBytes(c.iv+c.doFinal(value.toByteArray()))
        check(tmp.renameTo(file(name)))
    }
    @Synchronized fun read(name:String)=runCatching{
        val b=file(name).readBytes()
        Cipher.getInstance("AES/GCM/NoPadding").run{
            init(Cipher.DECRYPT_MODE,key(),GCMParameterSpec(128,b,0,12))
            doFinal(b,12,b.size-12).decodeToString()
        }
    }.getOrNull()
}

val http=OkHttpClient.Builder().connectTimeout(12,TimeUnit.SECONDS).readTimeout(35,TimeUnit.SECONDS)
    .followRedirects(false).followSslRedirects(false).build()
fun getJson(url:HttpUrl):JSONObject = http.newCall(Request.Builder().url(url).header("User-Agent","Vinyl/0.2 (Android)").build()).execute().use{
    if(!it.isSuccessful)throw IOException("HTTP ${it.code}")
    JSONObject(it.body.string())
}

class Navidrome(val server:Server) {
    fun request(method:String,vararg args:Pair<String,String>):JSONObject{
        val data=getJson(server.endpoint(method,*args)).getJSONObject("subsonic-response")
        if(data.optString("status")!="ok")throw IOException(when(data.optJSONObject("error")?.optInt("code")){
            40,41,42,43,44 -> "Sign-in failed. Check your credentials."
            50 -> "This account cannot perform that action."
            else -> "Server rejected $method."
        })
        return data
    }
    fun all(progress:(Int)->Unit):Pair<List<Track>,List<Mix>>{
        val result=linkedMapOf<String,Track>()
        while(true){
            val songs=request("search3","query" to "","albumCount" to "0","artistCount" to "0",
                "songCount" to "500","songOffset" to result.size.toString())
                .optJSONObject("searchResult3")?.optJSONArray("song").objects()
            if(songs.isEmpty())break
            val before=result.size
            for(s in songs)result[s.getString("id")]=parse(s)
            check(result.size>before){"Server did not advance to the next page."}
            progress(result.size)
        }
        val mixes=request("getPlaylists").optJSONObject("playlists")?.optJSONArray("playlist").objects().map {
            Mix(it.getString("id"),it.getString("name"),it.optInt("songCount"),it.str("coverArt"))
        }
        return result.values.sortedByDescending{it.added} to mixes
    }
    fun parse(s:JSONObject)=s.run{
        val artist=str("artist","Unknown artist")
        Track(getString("id"),str("title","Untitled"),artist,str("album","Singles"),str("albumId",artist+str("album")),
            str("artistId",artist),str("coverArt"),str("genre","Other"),optInt("duration"),when(str("codec").lowercase()){
                "alac","aac","flac","opus","mp3"->str("codec").lowercase()
                else->when(str("contentType").lowercase()){
                    "audio/alac","audio/x-alac"->"alac"
                    else->str("suffix","Audio")
                }
            },
            optInt("samplingRate"),optInt("bitDepth"),optInt("bitRate"),optInt("track"),optInt("discNumber"),
            optInt("year"),str("created"),optInt("playCount"),!isNull("starred"),optLong("size"),str("albumArtist",artist))
    }
}
class Vinyl:Application(){
    val vault by lazy { Vault(this) }
    internal val favouriteLock=kotlinx.coroutines.sync.Mutex()
    internal val favouriteChanges=kotlinx.coroutines.flow.MutableSharedFlow<Track>()
    // Keep the pre-profile database in place for the original listener.
    private val catalogues=mutableMapOf<String,Catalogue>()
    @Volatile var space=""
    private fun dbName(id:String)="library$id.db"
    @Synchronized fun libraryFor(id:String)=catalogues.getOrPut(id){
        Room.databaseBuilder(this,Catalogue::class.java,dbName(id)).build()
    }.library()
    val db get()=libraryFor(space)
    @Synchronized fun removeLibrary(id:String){
        require(id!=space)
        catalogues.remove(id)?.close()
        deleteDatabase(dbName(id))
        File(cacheDir,"covers$id").deleteRecursively()
    }
    @Volatile var api:Navidrome?=null
    @Volatile var strict=false
    @Volatile var tracks=emptyMap<String,Track>()
    val artDir get()=File(cacheDir,"covers$space").apply{mkdirs()}
    fun artFile(id:String)=File(artDir,id.digest()+".jpg")
    private val slots=java.util.concurrent.Semaphore(4)
    fun artwork(id:String):Any? {
        if(id.isBlank())return null
        val client=api?:return id.removePrefix("res:").toIntOrNull()
        val f=artFile(id)
        if(f.exists())return f
        slots.acquire()
        try{
            if(f.exists())return f
            val url=client.server.endpoint("getCoverArt","id" to id,"size" to "900")
            return http.newCall(Request.Builder().url(url).build()).execute().use{resp->
                if(!resp.isSuccessful||resp.body.contentType()?.type!="image")return null
                val tmp=File.createTempFile("cover",".tmp",artDir)
                try{
                    tmp.outputStream().use{resp.body.byteStream().copyTo(it)}
                    if(api===client && tmp.renameTo(f)) f else null
                } finally {tmp.delete()}
            }
        }finally{slots.release()}
    }
}
