package dev.vinyl

import android.media.AudioDeviceInfo as Device
import org.junit.Assert.*
import org.junit.Test

class OutputRouteTest {
    @Test fun earpodsUseTheWiredIconOverUsbAndAnalog(){
        for(type in listOf(Device.TYPE_USB_HEADSET,Device.TYPE_USB_DEVICE,Device.TYPE_WIRED_HEADSET,Device.TYPE_WIRED_HEADPHONES)){
            for(name in listOf("Apple EarPods","USB audio - EarPods","EarPods (USB-C)")){
                assertEquals(OutputRoute("Wired EarPods",OutputKind.WiredBuds,false),outputRoute(type,name))
            }
        }
        assertEquals("Wired earbuds",outputRoute(Device.TYPE_WIRED_HEADSET,"Pixel","Pixel").name)
    }
    @Test fun showNamesWithoutMisidentifyingOtherWirelessDevices(){
        for(name in listOf("Kai’s AirPods Pro","Galaxy Buds3 Pro","WF-1000XM5")){
            for(type in listOf(Device.TYPE_BLUETOOTH_A2DP,Device.TYPE_BLE_HEADSET)){
                assertEquals(OutputRoute(name,OutputKind.WirelessBuds,true),outputRoute(type,name))
            }
        }
        assertEquals(OutputRoute("AirPods Max",OutputKind.Headphones,true),outputRoute(Device.TYPE_BLUETOOTH_A2DP,"AirPods Max"))
        assertEquals(OutputKind.Bluetooth,outputRoute(Device.TYPE_BLUETOOTH_A2DP,"Car audio").kind)
        assertEquals(OutputKind.Speaker,outputRoute(Device.TYPE_BLE_SPEAKER,"Speaker").kind)
    }
    @Test fun usbDacsAndPhonesHaveDistinctNames(){
        assertEquals(OutputRoute("USB · KA13",OutputKind.Usb,false),outputRoute(Device.TYPE_USB_DEVICE,"KA13"))
        assertEquals("USB audio",outputRoute(Device.TYPE_USB_HEADSET,"USB Headset").name)
        assertEquals("USB DAC",outputRoute(Device.TYPE_USB_ACCESSORY,"USB DAC").name)
        assertEquals("Phone speaker",outputRoute(Device.TYPE_BUILTIN_SPEAKER,"Galaxy S25").name)
    }
    @Test fun deviceSilhouettesPreserveTheWirelessRoute(){
        val examples=mapOf("Samsung Galaxy Buds3" to R.drawable.galaxy_buds3,
            "Galaxy Buds 3 Pro" to R.drawable.galaxy_buds3,"Sony WH-CH720N" to R.drawable.sony_ch720n,
            "WH-1000XM5" to R.drawable.over_ear,"Bose QuietComfort 45" to R.drawable.over_ear,
            "AirPods Max" to R.drawable.pods_max,"AirPods Pro" to R.drawable.wireless_earbuds,
            "WF-1000XM5" to R.drawable.compact_buds,"Pixel Buds Pro" to R.drawable.compact_buds,
            "Beats Studio Buds" to R.drawable.compact_buds,"Bose QuietComfort Earbuds II" to R.drawable.compact_buds)
        for((name,icon) in examples){
            val route=outputRoute(Device.TYPE_BLUETOOTH_A2DP,name)
            assertEquals(name,route.name)
            assertTrue(route.wireless)
            assertEquals(name,icon,deviceDrawable(route.kind,name))
        }
    }
}
