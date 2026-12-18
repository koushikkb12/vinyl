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
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.res.painterResource
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File

@Composable fun Toggle(name:String,default:Boolean=false,detail:String="",label:String=name){
    val m=vm.current
    Row(Modifier.fillMaxWidth().padding(21.dp,6.dp),verticalAlignment=Alignment.CenterVertically){
        Names(label,detail,Modifier.weight(1f).padding(end=9.dp))
        Switch(m.on(name,default),{m.set(name,it)})
    }
}
@Composable fun Entry(page:String){
    val m=vm.current
    if(page=="Launch"){
        val scale=remember{Animatable(.35f)}
        LaunchedEffect(Unit){scale.animateTo(1f,tween(400))}
        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Image(painterResource(R.drawable.mark),null,Modifier.size(112.dp).scale(scale.value))}
    }else if(page=="Welcome"){
        Box(Modifier.fillMaxSize()){
            Image(painterResource(R.drawable.studio),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent,Color.Black.copy(.14f),Base,Base),endY=Float.POSITIVE_INFINITY)))
            Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(26.dp).verticalScroll(rememberScrollState())){
                Text("Vinyl",fontSize=70.sp,lineHeight=80.sp,letterSpacing=(-4).sp,fontWeight=FontWeight.Bold)
                Text("Your music. Your record shop.",color=Sub,fontSize=18.sp)
                Spacer(Modifier.height(32.dp))
                Button({m.go("Connect")},Modifier.fillMaxWidth().height(57.dp)){Text("Connect to Navidrome",fontSize=17.sp)}
                SavedServers()
                TextButton({m.openDemo()},Modifier.fillMaxWidth().height(57.dp)){Text("Try the demo library",fontSize=16.sp)}
            }
        }
    } else if(page=="Preferences"){
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())){
            Title("Listening",false)
            Toggle("Strict USB",false,"Block unverified output")
            Toggle("Online lyrics",false,"Share track details with LRCLIB")
            Toggle("Reduce motion")
            Button({m.root("Home")},Modifier.padding(21.dp).fillMaxWidth()){Text("Start listening")}
        }
    }else{
        var host by remember{mutableStateOf("https://")}
        var user by remember{mutableStateOf("")}
        var password by remember{mutableStateOf("")}
        var key by remember{mutableStateOf(false)}
        var consent by remember{mutableStateOf(false)}
        val clear=host.trim().startsWith("http://",true)
        val context=LocalContext.current
        var waiting by remember{mutableStateOf<Server?>(null)}
        val grant=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->
            if(ok)waiting?.let{m.connect(it,true)}else m.issue="Local network access is required for a LAN server."
            waiting=null
        }
        Column(Modifier.statusBarsPadding().imePadding().verticalScroll(rememberScrollState())){
            Title("Connect")
            Column(Modifier.padding(22.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
                Text("Navidrome",fontSize=35.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1).sp)
                if(m.account.isNotEmpty())Text("Connecting a new library stops playback and clears the queue after sync. You can switch back in Profile.",color=Sub)
                OutlinedTextField(host,{host=it;consent=false},Modifier.fillMaxWidth(),label={Text("Server URL")},singleLine=true)
                if(clear)Row(verticalAlignment=Alignment.CenterVertically){
                    Checkbox(consent,{consent=it})
                    Text("Allow HTTP for this server. People on the network could read your credentials, library and streams.",color=Accent,fontSize=14.sp)
                }
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    listOf("Password","API key").forEachIndexed{i,s->FilterChip(key==(i==1),{key=i==1;password=""},{Text(s)})}
                }
                if(!key)OutlinedTextField(user,{user=it},Modifier.fillMaxWidth(),label={Text("Username")},singleLine=true)
                OutlinedTextField(password,{password=it},Modifier.fillMaxWidth(),label={Text(if(key)"API key" else "Password")},singleLine=true,visualTransformation=PasswordVisualTransformation())
                Button({
                    val server=runCatching{Server(host.trim(),user.trim(),password,key,consent)}.getOrNull()
                    if(server==null)m.issue="Enter a valid HTTP or HTTPS address."
                    else{
                        val h=server.base.host
                        val lan=h.endsWith(".local")||!h.contains(".")||h.startsWith("192.168.")||h.startsWith("10.")||Regex("^172\\.(1[6-9]|2[0-9]|3[01])\\..*").matches(h)||h.startsWith("127.")
                        if(Build.VERSION.SDK_INT>=37&&lan&&context.checkSelfPermission("android.permission.ACCESS_LOCAL_NETWORK")!=PackageManager.PERMISSION_GRANTED){
                            waiting=server;grant.launch("android.permission.ACCESS_LOCAL_NETWORK")
                        }else m.connect(server,true)
                    }
                },Modifier.fillMaxWidth().height(54.dp),enabled=m.busy.isEmpty()&&password.isNotBlank()&&(key||user.isNotBlank())&&(!clear||consent)){
                    Text(m.busy.ifEmpty{"Connect"})
                }
                if(m.busy.isNotEmpty())LinearProgressIndicator(Modifier.fillMaxWidth())
                if(Build.VERSION.SDK_INT>=37)TextButton({grant.launch("android.permission.ACCESS_LOCAL_NETWORK")}){Text("Allow local network access")}
            }
        }
    }
}
@Composable fun Preferences(page:String){
    val m=vm.current
    var deleting by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    Column(Modifier.statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom=210.dp)){
        Title(page)
        when(page){
            "Settings"->{
                listOf("Profile" to I.Person,"Server" to I.Dns,"Audio" to I.GraphicEq,"Appearance" to I.Palette,"Lyric settings" to I.Lyrics,"Vinyl settings" to I.Album,"Storage" to I.Storage,"About" to I.Info).forEach{(n,i)->RowAction(n,i){m.go(n)}}
            }
            "Server"->{
                Text(if(m.demo)"Demo library" else m.account,Modifier.padding(22.dp))
                if(!m.demo)RowAction("Resync",I.Sync,m.busy){m.app.api?.let{m.connect(it.server,false)}}
                RowAction(if(m.demo)"Leave demo" else "Disconnect",I.Logout,"Clears local data for this library"){deleting=true}
                if(deleting)AlertDialog(onDismissRequest={deleting=false},title={Text("Disconnect this library?")},text={Text("This clears local history, the queue, cached covers and your saved login. Your server stays unchanged.")},
                    confirmButton={TextButton({m.disconnect()}){Text("Disconnect")}},dismissButton={TextButton({deleting=false}){Text("Cancel")}})
            }
            "Audio"->{
                Toggle(AUTOPLAY,false,"Continue with related songs from your library")
                if(m.on("Strict USB")){
                    RowAction(AUTOMIX,I.GraphicEq,"Unavailable in Strict USB mode"){m.issue="Turn off Strict USB to use AutoMix."}
                }else Toggle(AUTOMIX,false,"Adapt the overlap to the music")
                MusicHapticsControl(true)
                Toggle("Strict USB",false,"Require verified bit-perfect output")
                Text("Vinyl requests original files. AutoMix adjusts the volume during transitions and skips consecutive album tracks. Strict USB and bit-perfect output disable mixing.",Modifier.padding(22.dp),color=Sub)
                RowAction("Signal path",I.GraphicEq){m.sheet="Signal path"}
                val signal by AudioState.signal.collectAsState()
                RowAction("Audio output",outputIcon(signal),signal.device){m.sheet="Output"}
            }
            "Appearance"->{
                Toggle("Haptics",true,"Controls, album browsing and Vinyl");Toggle("Pure black");Toggle("Artwork colours",true);Toggle("Reduce motion");Toggle("Rotate to Cover Flow",true)
                Heading("Glass tint")
                Slider(m.glassTint(),{m.set("Glass tint",it)},Modifier.padding(horizontal=23.dp),valueRange=.08f.. .75f)
            }
            "Vinyl settings"->{
                Toggle("Walk around",false,"Explore the original shop with the character")
                if(m.on("Walk around")){Toggle("Show entrance",true);Toggle("Fast walking")}
                Toggle("Haptics",true);Toggle("Animate turntable",true)
            }
            "Lyric settings"->{
                Toggle("Online lyrics",false,"Search by title, artist, album and duration")
                Text("Navidrome is always checked first.",Modifier.padding(horizontal=22.dp),fontSize=14.sp,color=Sub)
                if(m.on("Online lyrics")){
                    Toggle(Provider.LRCLIB.preference,true,"Exact match and search", "LRCLIB")
                    Toggle("Additional sources",false,"Share track details with the providers enabled below")
                    if(m.on("Additional sources")){
                        Toggle("Prefer word timing",true,"Look for individual words when only line timing is available")
                        listOf(Provider.PLUS to "Syllable timing from LyricsPlus",
                            Provider.TTML to "Syllable timing · cached results without a key",
                            Provider.NETEASE to "NetEase word and line timing",
                            Provider.BINI to "Timed lyrics from lrc.red",
                            Provider.PAX to "Uses Apple song search and PaxSenix",
                            Provider.PAX_MX to "Requires a PaxSenix key",
                            Provider.UNISON to "Community lyrics · personal use",
                            Provider.KARA to "Enhanced LRC · personal use", Provider.MUX to "Multiple sources including Deezer and YouTube Music",
                            Provider.QQ to "Word timing via Better Lyrics",
                            Provider.KUGOU to "Line timing via Better Lyrics", Provider.OVH to "Plain text fallback").forEach{(p,hint)->
                            Toggle(p.preference,true,hint,p.title)
                        }
                        var pax by remember{mutableStateOf("")}
                        OutlinedTextField(pax,{pax=it},Modifier.fillMaxWidth().padding(horizontal=20.dp),
                            label={Text("Optional PaxSenix key")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                        TextButton({m.app.vault.put("paxKey",pax.trim());pax="";m.prepareLyrics(m.current)},Modifier.padding(horizontal=16.dp)){
                            Text(if(pax.isBlank())"Clear PaxSenix key" else "Save PaxSenix key")
                        }
                        var credential by remember{mutableStateOf("")}
                        OutlinedTextField(credential,{credential=it},Modifier.fillMaxWidth().padding(horizontal=20.dp),
                            label={Text("Optional Better Lyrics key")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                        TextButton({m.app.vault.put("betterKey",credential);credential="";m.prepareLyrics(m.current)},Modifier.padding(horizontal=16.dp)){
                            Text(if(credential.isBlank())"Clear Better Lyrics key" else "Save Better Lyrics key")
                        }
                    }
                }
                Toggle("Prefer Musixmatch",false,"Use before LRCLIB when configured")
                Toggle("Show translations",true)
                var key by remember{mutableStateOf("")}
                OutlinedTextField(m.value("Language"),{m.set("Language",it)},Modifier.fillMaxWidth().padding(20.dp),label={Text("Preferred language code")},singleLine=true)
                OutlinedTextField(key,{key=it},Modifier.fillMaxWidth().padding(horizontal=20.dp),label={Text("Optional Musixmatch key")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
                TextButton({m.app.vault.put("provider",key);key="";m.prepareLyrics(m.current)},Modifier.padding(horizontal=16.dp)){Text(if(key.isBlank())"Clear Musixmatch key" else "Save Musixmatch key")}
                Toggle("Auto timing",false,"Use the installed alignment model")
                ModelSettings()
            }
            "Storage"->{
                var bytes by remember{mutableLongStateOf(-1)}
                LaunchedEffect(Unit){bytes=withContext(Dispatchers.IO){m.app.artDir.walk().sumOf{it.length()}}}
                RowAction("Clear artwork",I.Delete,"${bytes.coerceAtLeast(0)/1048576} MB cached"){scope.launch{withContext(Dispatchers.IO){m.app.artDir.deleteRecursively()};bytes=0}}
                RowAction("Clear lyrics",I.Lyrics){scope.launch{m.app.db.clearText()}}
                ModelSettings()
            }
            else->{
                Text("Vinyl 0.3.6  ·  Obsidian Studio",Modifier.padding(20.dp),fontSize=23.sp)
                Text("Android ${Build.VERSION.RELEASE}   ·   ${countLabel(m.songs.size,"song")}\n\nKotlin, AndroidX, Media3, Coil and OkHttp · Apache 2.0\nONNX Runtime · MIT\nFFmpeg 8.1.4 · LGPL v2.1 or later\n\nDemo recordings are original instrumentals. The lyric cues in demo mode illustrate timing. Shop and sleeve artwork generated with OpenAI.",Modifier.padding(horizontal=20.dp),color=Sub)
            }
        }
    }
}

@Composable fun MusicHapticsControl(detailed:Boolean=false){
    val m=vm.current
    val available=remember(m.app){m.app.musicMotor()!=null}
    if(!available&&!detailed)return
    val enabled=m.on(MUSIC_HAPTICS)
    val level=m.value(HAPTIC_STRENGTH,"2").toIntOrNull()?:2
    Row(Modifier.fillMaxWidth().padding(horizontal=22.dp).heightIn(min=64.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)){
        Icon(I.Vibration,null,tint=Accent)
        Names(MUSIC_HAPTICS,if(available)"Feel the rhythm on your phone" else "No vibration motor available",Modifier.weight(1f),17)
        Switch(checked=enabled&&available,onCheckedChange={m.set(MUSIC_HAPTICS,it)},enabled=available)
    }
    if(detailed&&available&&enabled){
        Row(Modifier.fillMaxWidth().padding(horizontal=21.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            listOf("Light","Medium","Strong").forEachIndexed{i,name->
                FilterChip(level==i+1,{m.set(HAPTIC_STRENGTH,i+1)},{Text(name)})
            }
        }
        val shift=m.value(HAPTIC_SHIFT).toIntOrNull()?:0
        Row(Modifier.fillMaxWidth().padding(start=22.dp,end=12.dp),verticalAlignment=Alignment.CenterVertically){
            Names("Pulse timing",when{shift<0->"${-shift} ms earlier";shift>0->"$shift ms later";else->"In sync"},Modifier.weight(1f))
            Btn(I.Remove,"Earlier"){m.set(HAPTIC_SHIFT,(shift-10).coerceAtLeast(-100))}
            TextButton({m.set(HAPTIC_SHIFT,0)}){Text("Reset")}
            Btn(I.Add,"Later"){m.set(HAPTIC_SHIFT,(shift+10).coerceAtMost(300))}
        }
        Text("Pulses start after a steady bass rhythm emerges. Use Later if you hear the beat after you feel it.",

            Modifier.padding(start=22.dp,end=22.dp,bottom=16.dp),fontSize=14.sp,lineHeight=20.sp,color=Sub)
    }
}
