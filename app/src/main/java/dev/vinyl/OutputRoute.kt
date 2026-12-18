package dev.vinyl

import android.media.AudioDeviceInfo as Device

internal data class OutputRoute(val name:String,val kind:OutputKind,val wireless:Boolean)

// Icon and transport are independent. Bluetooth headphones and wired USB
// earphones must retain the correct signal-path diagnostics.
internal fun outputRoute(type:Int,product:String,phone:String=""):OutputRoute{
    val base=outputKind(type)
    val raw=product.trim().takeUnless{it.equals(phone,true)}.orEmpty()
    val key=raw.lowercase().filter{it.isLetterOrDigit()}
    val name=when(key){
        "unknown","default","usb","usbaudio","usbheadset","bluetooth","a2dp","bta2dp","headset","wiredheadset","wiredheadphones"->""
        else->raw
    }
    val wireless=base==OutputKind.Bluetooth||base==OutputKind.Speaker||type==Device.TYPE_BLE_HEADSET
    val headphones=isOverEar(key)
    val buds=listOf("airpods","earpods","earbud","buds","earphones","wfxm","wf1000","wfc",
        "tws","powerbeats","nothingear","linkbuds","jabraelite","inzonebuds","soundcoreliberty",
        "soundcorespacea","momentumtruewireless","jblwave","jbltune230","beatsfitpro").any{it in key}
    val kind=when{
        base==OutputKind.Phone||base==OutputKind.Speaker||base==OutputKind.Display->base
        headphones&&(wireless||base==OutputKind.Usb||base==OutputKind.Headphones)->OutputKind.Headphones
        wireless&&buds->OutputKind.WirelessBuds
        wireless->base
        (base==OutputKind.Usb||base==OutputKind.Headphones)&&buds->OutputKind.WiredBuds
        type==Device.TYPE_WIRED_HEADSET&&!headphones->OutputKind.WiredBuds
        type==Device.TYPE_USB_HEADSET&&!headphones->OutputKind.Usb
        else->base
    }
    val label=when(kind){
        OutputKind.Phone->if(type==Device.TYPE_BUILTIN_EARPIECE)"Phone earpiece" else "Phone speaker"
        OutputKind.WiredBuds->if("earpods" in key)"Wired EarPods" else name.ifBlank{"Wired earbuds"}
        OutputKind.WirelessBuds->name.ifBlank{"Wireless earbuds"}
        OutputKind.Headphones->name.ifBlank{if(wireless)"Bluetooth headphones" else "Wired headphones"}
        OutputKind.Usb->if(name.isBlank())"USB audio" else if(name.contains("USB",true))name else "USB · $name"
        OutputKind.Bluetooth->name.ifBlank{"Bluetooth"}
        OutputKind.Speaker->name.ifBlank{"Bluetooth speaker"}
        OutputKind.Display->name.ifBlank{"HDMI"}
        OutputKind.Other->name.ifBlank{"Android output"}
    }
    return OutputRoute(label,kind,wireless)
}


// Match normalized model names, including custom prefixes such as "Alex’s".
private fun isOverEar(key:String)=listOf("airpodsmax","headphones","wh1000","whch","whxb",
    "ultwear","quietcomfort","boseqc","beatsstudio","beatssolo","momentum4","hd450",
    "soundcoreq","soundcorespaceone","jbltune5","jbltune7","jbltourone").any{it in key}&&
    listOf("earbud","buds","tws","earphones").none{it in key}

// Device art is cosmetic. Audio transport and quality still come from the route.
internal fun deviceDrawable(kind:OutputKind,name:String):Int?{
    val key=name.lowercase().filter{it.isLetterOrDigit()}
    return when(kind){
        OutputKind.WirelessBuds->when{
            "buds3" in key->R.drawable.galaxy_buds3
            listOf("galaxybuds","pixelbuds","wf1000","wfc","jabraelite","quietcomfort",
                "beatsstudiobuds","beatsfitpro","linkbuds","momentumtruewireless").any{it in key}->R.drawable.compact_buds
            else->R.drawable.wireless_earbuds
        }
        OutputKind.Headphones->when{
            "whch720n" in key->R.drawable.sony_ch720n
            "airpodsmax" in key->R.drawable.pods_max
            else->R.drawable.over_ear
        }
        OutputKind.WiredBuds->R.drawable.wired_earbuds
        OutputKind.Usb->R.drawable.usb_c
        else->null
    }
}
