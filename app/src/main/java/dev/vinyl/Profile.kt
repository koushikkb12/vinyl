package dev.vinyl

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil3.compose.AsyncImage
import java.time.LocalTime
import kotlinx.coroutines.delay

internal fun greeting(hour:Int)=when(hour){
    in 5..11->"Good morning"
    in 12..17->"Good afternoon"
    else->"Good evening"
}
internal fun displayName(custom:String,login:String):String =
    custom.trim().ifBlank{
        login.substringBefore('@').trim().split(' ','.','_').first().replaceFirstChar{it.titlecase()}
    }.ifBlank{"Listener"}

private fun Music.listener()=displayName(value("Display name"),app.api?.server?.user.orEmpty())

@Composable fun Greeting(){
    val m=vm.current
    val hour by produceState(LocalTime.now().hour){
        while(true){
            val now=LocalTime.now()
            value=now.hour
            delay((60L-now.second)*1000)
        }
    }
    Column(Modifier.fillMaxWidth().padding(start=22.dp,end=181.dp,top=10.dp,bottom=11.dp)){
        Text(greeting(hour)+",",color=Ivory.copy(.88f),fontSize=16.sp,lineHeight=21.sp,fontWeight=FontWeight.Medium)
        Text(m.listener(),fontWeight=FontWeight.Bold,maxLines=1,overflow=TextOverflow.Ellipsis,
            fontSize=30.sp,lineHeight=36.sp,letterSpacing=(-.95).sp)
    }
}

@Composable fun Portrait(size:Dp){
    val m=vm.current
    val photo=m.value("Profile photo")
    Box(Modifier.size(size).clip(CircleShape).background(Accent).semantics{contentDescription="Profile"},contentAlignment=Alignment.Center){
        Text(m.listener().take(1).uppercase(),fontWeight=FontWeight.Bold,color=Base,fontSize=(size.value*.44f).sp)
        if(photo.isNotEmpty())AsyncImage(Uri.parse(photo),null,Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
    }
}

@Composable fun Profile(){
    val m=vm.current
    val resolver=LocalContext.current.contentResolver
    val photo=m.value("Profile photo")
    fun update(uri:Uri?){
        val permission=Intent.FLAG_GRANT_READ_URI_PERMISSION
        if(uri!=null){
            if(uri.scheme!="content"||runCatching{resolver.takePersistableUriPermission(uri,permission)}.isFailure){
                m.issue="Choose a photo that can be saved on this device."
                return
            }
        }
        if(photo.isNotEmpty()&&photo!=uri?.toString())runCatching{resolver.releasePersistableUriPermission(Uri.parse(photo),permission)}
        m.set("Profile photo",uri?.toString().orEmpty())
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){if(it!=null)update(it)}
    var name by rememberSaveable{mutableStateOf(m.value("Display name"))}
    val art=m.current?.art?:m.records.firstOrNull()?.first?.art
    if(art!=null&&m.on("Artwork colours",true)){
        ArtworkField(art,m.on("Reduce motion"))
        Box(Modifier.fillMaxSize().background(Color.Black.copy(.22f)))
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(bottom=210.dp)){
        Title("Profile")
        Column(Modifier.fillMaxWidth().padding(20.dp,12.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Portrait(90.dp)
            Row{
                TextButton({picker.launch(arrayOf("image/*"))}){Text(if(photo.isEmpty())"Choose photo" else "Change photo")}
                if(photo.isNotEmpty())TextButton({update(null)}){Text("Remove photo")}
            }
            OutlinedTextField(name,{name=it.take(48)},Modifier.fillMaxWidth(),singleLine=true,
                label={Text("Display name")},placeholder={Text(m.listener())},
                trailingIcon={if(name.trim()!=m.value("Display name"))Btn(I.Check,"Save display name"){m.set("Display name",name.trim());name=name.trim()}})
        }
        Heading("Music servers")
        if(m.account.isNotEmpty())RowAction(if(m.demo)"Demo library" else "Navidrome",I.Dns,
            "Connected  ·  "+countLabel(m.records.size,"album")){m.go("Server")}
        SavedServers()
        RowAction("Add Navidrome server",I.Add,"Connect another music library"){if(m.busy.isEmpty())m.go("Connect")}
        Heading("Providers")
        RowAction("Lyrics providers",I.Lyrics,if(m.on("Online lyrics"))"Navidrome and online sources" else "Navidrome only"){m.go("Lyric settings")}
        RowAction("Audio settings",I.GraphicEq,"Output and signal path"){m.go("Audio")}
    }
}

@Composable fun SavedServers(){
    val m=vm.current
    var pending by remember{mutableStateOf<Server?>(null)}
    var deleting by remember{mutableStateOf(false)}
    for(server in m.savedServers){
        Row(Modifier.fillMaxWidth().padding(end=10.dp),verticalAlignment=Alignment.CenterVertically){
            Box(Modifier.weight(1f)){
                RowAction(server.base.host,I.Storage,if(server.key)"API key" else server.user){
                    if(m.busy.isEmpty()){deleting=false;pending=server}
                }
            }
            Btn(I.DeleteOutline,"Forget saved server"){if(m.busy.isEmpty()){deleting=true;pending=server}}
        }
    }
    if(m.busy.isNotEmpty())Text(m.busy,Modifier.padding(horizontal=22.dp))
    pending?.let{server->
        AlertDialog(onDismissRequest={pending=null},title={Text(if(deleting)"Forget server?" else "Switch music library?")},
            text={Text(if(deleting)"Remove the saved login and local library for this server from this device?" else
                "Connect to ${server.base.host}? Playback stops and the queue clears once the new library is ready.")},
            confirmButton={TextButton({pending=null;if(deleting)m.forget(server) else m.connect(server,true)}){Text(if(deleting)"Forget" else "Switch")}},
            dismissButton={TextButton({pending=null}){Text("Cancel")}})
    }
}
