package dev.vinyl;

import android.os.Handler;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;
import androidx.media3.decoder.CryptoConfig;
import androidx.media3.decoder.DecoderException;
import androidx.media3.decoder.DecoderInputBuffer;
import androidx.media3.decoder.SimpleDecoder;
import androidx.media3.decoder.SimpleDecoderOutputBuffer;
import androidx.media3.exoplayer.audio.AudioRendererEventListener;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.DecoderAudioRenderer;
import java.nio.ByteBuffer;

// Select only ALAC packets. Other codecs stay on the platform renderer.
final class AlacRenderer extends DecoderAudioRenderer<AlacRenderer.Decoder> {
    AlacRenderer(Handler handler, AudioRendererEventListener listener, AudioSink sink) {
        super(handler, listener, sink);
    }

    @Override public String getName() { return "Vinyl ALAC"; }

    @Override protected int supportsFormatInternal(Format format) {
        if (!MimeTypes.AUDIO_ALAC.equals(format.sampleMimeType)) return C.FORMAT_UNSUPPORTED_TYPE;
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) return C.FORMAT_UNSUPPORTED_DRM;
        return config(format) == null ? C.FORMAT_UNSUPPORTED_SUBTYPE : C.FORMAT_HANDLED;
    }

    static AlacConfig config(Format f) {
        return f.initializationData.isEmpty() ? null : AlacConfig.parse(f.initializationData.get(0));
    }

    @Override protected Decoder createDecoder(Format f, CryptoConfig crypto) throws DecoderException {
        AlacConfig info = config(f);
        if (info == null) throw new DecoderException("Missing ALAC configuration");
        long handle = AlacNative.open(info.getAtom());
        if (handle == 0) throw new DecoderException("Cannot initialise ALAC");
        return new Decoder(info, handle);
    }

    @Override protected Format getOutputFormat(Decoder d) {
        AlacConfig info = d.info;
        int encoding = info.getBits() == 16 ? C.ENCODING_PCM_16BIT :
                info.getBits() == 32 ? C.ENCODING_PCM_32BIT : C.ENCODING_PCM_24BIT;
        return new Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW)
                // Identify verified integer ALAC even before the library probe finishes.
                .setCodecs(info.getBits() == 20 ? null : "alac")
                .setSampleRate(info.getRate()).setChannelCount(info.getChannels())
                .setPcmEncoding(encoding).build();
    }

    static final class Decoder extends SimpleDecoder<DecoderInputBuffer,SimpleDecoderOutputBuffer,DecoderException> {
        final AlacConfig info;
        private long handle;

        Decoder(AlacConfig info, long handle) {
            super(new DecoderInputBuffer[8],new SimpleDecoderOutputBuffer[8]);
            this.info = info;
            this.handle = handle;
        }
        @Override public String getName() { return "vinyl.ffmpeg.alac"; }
        @Override protected DecoderInputBuffer createInputBuffer() {
            return new DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT);
        }
        @Override protected SimpleDecoderOutputBuffer createOutputBuffer() {
            return new SimpleDecoderOutputBuffer(this::releaseOutputBuffer);
        }
        @Override protected DecoderException createUnexpectedDecodeException(Throwable error) {
            return new DecoderException(error);
        }
        @Override protected DecoderException decode(DecoderInputBuffer in, SimpleDecoderOutputBuffer out, boolean reset) {
            ByteBuffer data = in.data;
            if (data == null) return new DecoderException("Missing ALAC packet");
            ByteBuffer pcm = out.init(in.timeUs, info.getMaxFrameBytes());
            int size = AlacNative.decode(handle, data, data.position(), data.remaining(), pcm, reset);
            if (size <= 0) return new DecoderException("Invalid ALAC packet");
            pcm.limit(size);
            return null;
        }
        @Override public void release() {
            super.release();
            AlacNative.close(handle);
            handle = 0;
        }
    }
}

final class AlacNative {
    static { System.loadLibrary("vinyl_alac"); }
    static native long open(byte[] atom);
    static native int decode(long handle, ByteBuffer input, int offset, int length, ByteBuffer output, boolean reset);
    static native void close(long handle);
}
