"""Generate short, original stereo lossless test vectors for device tests."""
import hashlib
import math
import subprocess
from pathlib import Path

assets = Path(__file__).resolve().parents[1] / 'app/src/androidTest/assets'
assets.mkdir(parents=True, exist_ok=True)
for bits, hz in ((16, 44100), (24, 48000)):
    pcm = bytearray()
    for i in range(hz+45):
        for frequency in [233, 349]:
            value = int((1 << (bits-5)) * math.sin(2*math.pi*i*frequency/hz))
            pcm.extend(value.to_bytes(bits//8,'little',signed=True))
    name = assets / f'stereo-{bits}.m4a'
    subprocess.run(['ffmpeg','-loglevel','error','-y','-f',f's{bits}le','-ac','2','-ar',str(hz),
                    '-i','pipe:0','-c:a','alac','-sample_fmt','s16p' if bits == 16 else 's32p',
                    '-movflags','+faststart' if bits == 16 else '-faststart',str(name)],input=pcm,check=True)
    name.with_suffix('.sha256').write_text(hashlib.sha256(pcm).hexdigest())
