package dev.vinyl

import kotlinx.coroutines.*
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

data class LyricsMatch(val rows:List<Cue>,val source:String,val video:String="",val submitter:String="",val author:String=""){
    val rank get()=when{
        rows.isEmpty()->0
        rows.any{it.words.isNotEmpty()}->3
        rows.any{it.start>=0}->2
        else->1
    }
    fun encode()=JSONArray(listOf(rows.pack(),source,video,submitter,author)).toString()
    companion object{
        fun decode(s:String)=JSONArray(s).run{
            LyricsMatch(unpack(getString(0)),getString(1),getString(2),getString(3),getString(4))
        }
    }
}

private val external=http.newBuilder().callTimeout(5,TimeUnit.SECONDS).build()
private val retryAt=java.util.concurrent.ConcurrentHashMap<String,Long>()
private fun query(url:HttpUrl,key:String?=null):String{
    check((retryAt[url.host]?:0)<=System.currentTimeMillis())
    val request=Request.Builder().url(url).header("User-Agent","Vinyl/0.3.6 (Android personal music player)")
    if(key!=null)when(url.host){
        "api.paxsenix.org"->request.header("Authorization","Bearer $key")
        "api.betterlyrics.org"->request.header("X-API-Key",key)
        else->error("Unexpected provider")
    }
    return external.newCall(request.build()).execute().use{r->
        if(r.code==429)retryAt[url.host]=System.currentTimeMillis()+(r.header("Retry-After")?.toLongOrNull()?:60).coerceIn(1,86400)*1000
        check(r.isSuccessful)
        val source=r.body.source()
        check(!source.request(1_500_001L))
        source.readUtf8()
    }
}
private fun url(base:String,vararg args:Pair<String,String>)=base.toHttpUrl().newBuilder().apply{
    args.forEach{(k,v)->addQueryParameter(k,v)}
}.build()

private fun plain(text:String)=text.lineSequence().filter{it.isNotBlank()}.map{Cue(-1,it)}.toList()
private fun clean(s:String)=s.lowercase(Locale.ROOT).filter{it.isLetterOrDigit()||it.category==CharCategory.NON_SPACING_MARK}
private fun primary(artist:String)=artist.substringBefore(';').trim()
internal fun matchesRecording(t:Track,d:JSONObject):Boolean{
    val length=d.optDouble("duration",0.0)
    val sameAlbum=t.album.isNotBlank()&&clean(d.str("albumName"))==clean(t.album)
    val tolerance=if(sameAlbum)3 else 2
    if(t.seconds>0&&(!length.isFinite()||abs(length-t.seconds)>tolerance))return false
    val by=d.str("artistName",d.str("artist"))
    val name=d.str("trackName",d.str("song"))
    return clean(name)==clean(t.title)&&clean(by).isNotBlank()&&
        (clean(t.artist)==clean(by)||clean(primary(t.artist))==clean(primary(by).substringBefore(", ")))
}

private fun compatible(t:Track,base:String,search:Boolean=false):List<Cue>{
    val args=arrayOf("artist_name" to (if(search)primary(t.artist)else t.artist),"track_name" to t.title)
    val raw=if(search)query(url("$base/search",*args))else query(url("$base/get",*args,
        "album_name" to t.album,"duration" to t.seconds.toString()))
    val candidates=if(search)JSONArray(raw).objects()else listOf(JSONObject(raw))
    val best=candidates.filter{matchesRecording(t,it)}.maxByOrNull{
        (if(clean(it.str("albumName"))==clean(t.album))2 else 0)+(if(it.str("syncedLyrics").isNotEmpty())1 else 0)
    }?:return emptyList()
    if(best.optBoolean("instrumental"))return listOf(Cue(0,"Instrumental"))
    return parseLrc(best.str("syncedLyrics")).ifEmpty{plain(best.str("plainLyrics"))}
}

private fun lyricsPlus(t:Track):List<Cue>{
    val endpoint=url("https://lyricsplus.binimum.org/v1/ttml/get","title" to t.title,
        "artist" to primary(t.artist),"album" to t.album,"duration" to t.seconds.toString())
    val response=JSONObject(query(endpoint))
    response.optJSONObject("processingTime")?.optJSONObject("selectedSongMetadata")?.let{data->
        if(!matchesRecording(t,data.put("trackName",data.str("title")).put("albumName",data.str("album"))))return emptyList()
    }
    return parseTtml(response.getString("ttml"))
}

private fun biniLyrics(t:Track):List<Cue>{
    // BiniLyrics now redirects its search endpoint to lrc.red.
    val endpoint=url("https://lrc.red/api/v1","track" to t.title,"artist" to primary(t.artist),
        "album" to t.album,"duration" to t.seconds.toString())
    val results=JSONObject(query(endpoint)).optJSONArray("results").objects()
    for(d in results){
        if(!matchesRecording(t,d.put("trackName",d.str("track_name")).put("artistName",d.str("artist_name"))
            .put("albumName",d.str("album_name"))))continue
        val link=d.str("lyricsUrl").toHttpUrlOrNull()?:continue
        if(!link.isHttps||link.host!="lrc.red"||link.port!=443||link.username!=""||link.password!=""||
            !link.encodedPath.startsWith("/s/")||!link.encodedPath.endsWith(".ttml"))continue
        return parseTtml(query(link))
    }
    return emptyList()
}

private fun netEase(t:Track):List<Cue>{
    val endpoint=url("https://music.163.com/api/search/get","s" to (t.title+" "+primary(t.artist)),
        "type" to "1","offset" to "0","limit" to "8")
    val songs=JSONObject(query(endpoint)).optJSONObject("result")?.optJSONArray("songs").objects()
    val song=songs.firstOrNull{d->
        val artist=d.optJSONArray("artists")?.optJSONObject(0)?.str("name").orEmpty()
        matchesRecording(t,JSONObject().put("artistName",artist).put("trackName",d.str("name"))
            .put("duration",d.optLong("duration")/1000.0).put("albumName",d.optJSONObject("album")?.str("name")))
    }?:return emptyList()
    val entry=JSONObject(query(url("https://music.163.com/api/song/lyric","id" to song.getLong("id").toString(),
        "lv" to "-1","kv" to "-1","tv" to "-1","yv" to "-1")))
    return parseYrc(entry.optJSONObject("yrc")?.str("lyric").orEmpty()).ifEmpty{
        parseLrc(entry.optJSONObject("lrc")?.str("lyric").orEmpty())
    }
}

private fun paxApple(t:Track):List<Cue>{
    val search=url("https://itunes.apple.com/search","term" to (primary(t.artist)+" "+t.title),
        "entity" to "song","limit" to "8")
    val candidates=JSONObject(query(search)).optJSONArray("results").objects()
    val song=candidates.filter{d->matchesRecording(t,d.put("duration",d.optLong("trackTimeMillis")/1000.0)
        .put("albumName",d.str("collectionName")))}.maxByOrNull{if(clean(it.str("albumName"))==clean(t.album))1 else 0}
        ?:return emptyList()
    val data=JSONObject(query(url("https://lyrics.paxsenix.org/apple-music/lyrics","id" to song.getLong("trackId").toString())))
    val duration=data.optJSONObject("metadata")?.optLong("duration")?:0
    if(t.seconds>0&&duration>0&&abs(duration-t.seconds*1000L)>3500)return emptyList()
    return parseLrc(data.str("elrc")).ifEmpty{parseLrc(data.str("lrc"))}
}

private fun paxMusixmatch(t:Track,token:String):List<Cue>{
    val endpoint=url("https://api.paxsenix.org/lyrics/musixmatch","t" to t.title,"a" to primary(t.artist),
        "d" to t.seconds.toString())
    val doc=JSONObject(query(endpoint,token))
    val body=doc.optJSONObject("data")?:doc
    for(k in listOf("elrc","lrc","syncedLyrics","lyrics","subtitle_body","result","data")){
        val raw=body.opt(k) as? String?:continue
        val rows=parseLrc(raw)
        if(rows.isNotEmpty())return rows
    }
    return emptyList()
}

internal enum class Provider(val title:String){
    PLUS("LyricsPlus"),TTML("Better Lyrics"),LRCLIB("LRCLIB"),KUGOU("KuGou"),
    NETEASE("NetEase Cloud Music"),BINI("BiniLyrics"),PAX("PaxSenix"),UNISON("Unison"),
    PAX_MX("PaxSenix · Musixmatch"),KARA("Karalyr"),MUX("lrcmux"),QQ("QQ Music"),MX("Musixmatch"),OVH("lyrics.ovh");
    val preference get()="lyrics."+name
}

internal fun fetchLyrics(p:Provider,t:Track,token:String?=null):LyricsMatch{
    val duration=t.seconds.toString()
    val rows=when(p){
        Provider.PLUS->lyricsPlus(t)
        Provider.NETEASE->netEase(t)
        Provider.BINI->biniLyrics(t)
        Provider.PAX->paxApple(t)
        Provider.PAX_MX->paxMusixmatch(t,requireNotNull(token))
        Provider.LRCLIB->{
            val exact=runCatching{compatible(t,"https://lrclib.net/api")}.getOrDefault(emptyList())
            if(exact.any{it.start>=0})exact else {
                val more=runCatching{compatible(t,"https://lrclib.net/api",true)}.getOrDefault(emptyList())
                if(more.any{it.start>=0}||exact.isEmpty())more else exact
            }
        }
        Provider.KARA->compatible(t,"https://www.karalyr.com/api")
        Provider.MUX->compatible(t,"https://api.lrcmux.dev/compat/lrclib/api")
        Provider.TTML,Provider.QQ,Provider.KUGOU->{
            val path=when(p){Provider.QQ->"qq/";Provider.KUGOU->"kugou/";else->""}
            val endpoint=url("https://api.betterlyrics.org/"+path+"getLyrics","s" to t.title,
                "a" to primary(t.artist),"al" to t.album,"d" to duration)
            val obj=JSONObject(query(endpoint,if(p==Provider.TTML)token else null))
            when(p){
                Provider.TTML->parseTtml(obj.str("ttml"))
                Provider.QQ->parseQrc(obj.str("lyrics"))
                else->parseLrc(obj.str("lyrics"))
            }
        }
        Provider.UNISON->{
            val endpoint=url("https://unison.betterlyrics.org/lyrics","song" to t.title,"artist" to primary(t.artist),
                "album" to t.album,"duration" to duration)
            val d=JSONObject(query(endpoint)).getJSONObject("data")
            val author=d.getJSONObject("submitter")
            check(!d.optBoolean("hidden")&&clean(d.str("song"))==clean(t.title))
            val text=d.str("lyrics")
            val cues=if(d.str("format").equals("ttml",true))parseTtml(text)else parseLrc(text)
            return LyricsMatch(cues,p.title,d.getString("videoId"),author.getString("keyId"),author.getString("displayName"))
        }
        Provider.MX->{
            val endpoint=url("https://api.musixmatch.com/ws/1.1/matcher.subtitle.get",
                "q_track" to t.title,"q_artist" to t.artist,"f_subtitle_length" to duration,
                "f_subtitle_length_max_deviation" to "2","subtitle_format" to "lrc","apikey" to requireNotNull(token))
            parseLrc(JSONObject(query(endpoint)).getJSONObject("message").getJSONObject("body").getJSONObject("subtitle").str("subtitle_body"))
        }
        Provider.OVH->{
            val endpoint="https://api.lyrics.ovh/v1/".toHttpUrl().newBuilder().addPathSegment(primary(t.artist)).addPathSegment(t.title).build()
            plain(JSONObject(query(endpoint)).str("lyrics"))
        }
    }
    if(t.seconds>0&&rows.any{it.start>(t.seconds+5)*1000L})return LyricsMatch(emptyList(),p.title)
    return LyricsMatch(rows,p.title)
}

suspend fun Music.cues(t:Track):LyricsMatch=withContext(Dispatchers.IO){
    if(demo)return@withContext LyricsMatch(demoLines(),"Demo")
    val lang=value("Language",Locale.getDefault().language)
    val online=on("Online lyrics")
    val more=online&&on("Additional sources")
    val prefer=online&&on("Prefer Musixmatch")
    val word=more&&on("Prefer word timing",true)
    val key=if(online)app.vault.read("provider")else null
    val better=if(more)app.vault.read("betterKey")else null
    val pax=if(more)app.vault.read("paxKey")else null
    val choices=Provider.entries.filter{p->
        online&&on(p.preference,true)&&when(p){
            Provider.PAX_MX->pax!=null
            Provider.MX->key!=null
            Provider.LRCLIB->true
            else->more
        }
    }.sortedBy{if(it==Provider.MX&&prefer)-2 else if(!word&&it==Provider.LRCLIB)-1 else it.ordinal}
    val cacheId=listOf("providers4",t.id,t.size,lang,word,choices,better!=null).joinToString("|")
    app.db.text(cacheId)?.let{raw->runCatching{LyricsMatch.decode(raw)}.getOrNull()?.let{return@withContext it}}
    val source=app.api?:return@withContext LyricsMatch(emptyList(),"")
    var rows=runCatching{parseServer(source.request("getLyricsBySongId","id" to t.id,"enhanced" to "true"),lang)}.getOrDefault(emptyList())
    ensureActive()
    if(rows.isEmpty())rows=runCatching{parseServer(source.request("getLyricsBySongId","id" to t.id),lang)}.getOrDefault(emptyList())
    if(rows.isEmpty()){
        val text=runCatching{source.request("getLyrics","artist" to t.artist,"title" to t.title).getJSONObject("lyrics").str("value")}.getOrDefault("")
        rows=parseLrc(text).ifEmpty{plain(text)}
    }
    var best=LyricsMatch(rows,"Navidrome")
    if(rows.isNotEmpty())withContext(Dispatchers.Main){
        if(current?.id==t.id){lyricMatch=best;liveText=t.id to rows}
    }
    val deadline=System.nanoTime()+15_000_000_000L
    for(p in choices){
        ensureActive()
        if(best.rank>=if(word)3 else 2)break
        if(best.rank==2&&p in listOf(Provider.MX,Provider.KUGOU,Provider.OVH))continue
        if(p==Provider.OVH&&best.rank>0)continue
        if(System.nanoTime()>deadline)break
        val result=runCatching{fetchLyrics(p,t,when(p){Provider.PAX_MX->pax;Provider.MX->key;Provider.TTML->better;else->null})}.getOrNull()?:continue
        if(result.rank>best.rank){
            best=result
            withContext(Dispatchers.Main){
                if(current?.id==t.id){lyricMatch=result;liveText=t.id to result.rows}
            }
        }
    }
    ensureActive()
    if(best.rank>0&&!best.source.contains("Musixmatch"))app.db.save(TextCache(cacheId,best.encode()))
    best
}
