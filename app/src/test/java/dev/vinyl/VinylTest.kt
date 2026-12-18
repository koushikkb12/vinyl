package dev.vinyl

import android.media.AudioDeviceInfo
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VinylTest {
    @Test fun qualityUsesTheCodecAndNotJustTheContainer(){
        assertEquals(Tier.LOSSLESS,tier("FLAC",44100,920))
        assertEquals(Tier.LOSSLESS,tier("ALAC",48000,0))
        assertEquals(Tier.HIRES,tier("flac",96000,0))
        assertEquals(Tier.HIGH,tier("aac",96000,256))
        assertEquals(Tier.STANDARD,tier("mp3",44100,128))
        assertEquals(Tier.UNKNOWN,tier("M4A",96000,1000))
        assertEquals("ALAC",codecName("audio/alac","m4a"))
        assertEquals("AAC",codecName("audio/mp4a-latm","m4a"))
    }
    @Test fun mixerKeepsSourceAndOutputDistinct(){
        val s=Signal(trackRate=44100,musicRate=48000,verified=true)
        assertTrue(mixerDescription(s).contains("44.1 kHz"))
        assertTrue(mixerDescription(s).contains("48 kHz"))
        assertFalse(mixerDescription(s.copy(trackRate=48000)).contains("Bit-perfect"))
        assertTrue(mixerDescription(s.copy(wireless=true)).contains("Bluetooth"))
        assertTrue(mixerDescription(s.copy(exact=true)).contains("Bit-perfect"))
        assertEquals("88.2 kHz",rateText(88200))
    }
    @Test fun audioRouteIcons(){
        assertEquals(OutputKind.Phone,outputKind(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertEquals(OutputKind.Headphones,outputKind(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertEquals(OutputKind.Headphones,outputKind(AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertEquals(OutputKind.Headphones,outputKind(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertEquals(OutputKind.Usb,outputKind(AudioDeviceInfo.TYPE_USB_DEVICE))
        assertEquals(OutputKind.Usb,outputKind(AudioDeviceInfo.TYPE_USB_ACCESSORY))
        assertEquals(OutputKind.Speaker,outputKind(AudioDeviceInfo.TYPE_BLE_SPEAKER))
        assertEquals(OutputKind.Bluetooth,outputKind(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertEquals(OutputKind.Display,outputKind(AudioDeviceInfo.TYPE_HDMI))
        assertEquals(OutputKind.Other,outputKind(AudioDeviceInfo.TYPE_UNKNOWN))
    }
    @Test fun streamInfoDepth(){
        val header=ByteArray(42)
        "fLaC".toByteArray().copyInto(header)
        header[4]=0x80.toByte()
        header[7]=34
        header[20]=2
        header[21]=0xf0.toByte()
        assertEquals(16,flacBits(header))
        header[20]=3
        header[21]=0x70
        assertEquals(24,flacBits(header))
        assertNull(flacBits(header.copyOf(20)))
        header[4]=1
        assertNull(flacBits(header))
        assertNull(flacBits(null))
    }
    @Test fun connection(){
        val s=Server("https://music.example.org:8443/base/","Me","private",false,false)
        val u=s.endpoint("stream","id" to "a/b","format" to "raw")
        assertEquals("/base/rest/stream",u.encodedPath)
        assertEquals("a/b",u.queryParameter("id"))
        assertEquals("raw",u.queryParameter("format"))
        assertFalse(u.toString().contains("private"))
        assertEquals(32,u.queryParameter("t")?.length)
        assertNotEquals(u.queryParameter("s"),s.endpoint("stream").queryParameter("s"))
        assertEquals(s,Server.decode(s.encode()))
    }
    @Test fun cleartext(){
        assertThrows(IllegalArgumentException::class.java){Server("http://server:4533","u","s",false,false)}
        val url=Server("http://server:4533","name","key",true,true).endpoint("ping")
        assertEquals("key",url.queryParameter("apiKey"))
        assertNull(url.queryParameter("t"))
        assertNull(url.queryParameter("u"))
    }
    @Test fun original(){
        assertTrue(originalResponse(500,500,null,"audio/flac"))
        assertTrue(originalResponse(500,100,"bytes 400-499/500","audio/flac"))
        assertFalse(originalResponse(500,280,null,"audio/aac"))
        assertFalse(originalResponse(500,500,null,"text/xml"))
        assertFalse(originalResponse(0,0,null,"audio/wav"))
    }
    @Test fun repeatedLrc(){
        val result=parseLrc("[offset:50]\n[00:02.30][00:04.051]Hello\n[00:03.5]world")
        assertEquals(listOf(2350L,3550L,4101L),result.map{it.start})
        assertEquals(result,unpack(result.pack()))
    }
    @Test fun translatedCues(){
        val data=JSONObject("""{"lyricsList":{"structuredLyrics":[{"lang":"ja","synced":true,"line":[{"start":10,"value":"音 A"}],"cueLine":[{"index":0,"value":"音 A","cue":[{"start":10,"byteStart":0,"byteEnd":2},{"start":120,"byteStart":4,"byteEnd":4}]}]},{"kind":"translation","lang":"en","line":[{"start":10,"value":"sound"}]}]}}""")
        val row=parseServer(data,"en").first()
        assertEquals("sound",row.translation)
        assertEquals(listOf(Word(10,0,1),Word(120,2,3)),row.words)
        assertEquals(row,unpack(listOf(row).pack()).first())
    }
    @Test fun forcedAlignment(){
        val rows=listOf(0,4,0,4,5,0).map{n->FloatArray(31){if(it==n)8f else -5f}}
        assertArrayEquals(intArrayOf(1,3,4),timing(rows,listOf(4,4,5)))
        assertNull(timing(List(8){FloatArray(31)},listOf(4,5)))
    }
}
