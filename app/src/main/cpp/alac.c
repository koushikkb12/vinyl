// Packet decoder only. Media3 handles the MP4 container, timestamps and seeking.
// FFmpeg returns planar signed PCM, with 20/24-bit samples left-aligned in S32.
#include <jni.h>
#include <stdint.h>
#include <libavcodec/avcodec.h>
#include <libavutil/mem.h>

typedef struct {
    AVCodecContext *ctx;
    AVPacket *packet;
    AVFrame *frame;
} Decoder;

static void destroy(Decoder *d) {
    if (!d) return;
    av_frame_free(&d->frame);
    av_packet_free(&d->packet);
    avcodec_free_context(&d->ctx);
    av_free(d);
}

JNIEXPORT jlong JNICALL Java_dev_vinyl_AlacNative_open(JNIEnv *env, jobject self, jbyteArray atom) {
    if (!atom || (*env)->GetArrayLength(env, atom) != 36) return 0;
    const AVCodec *codec = avcodec_find_decoder(AV_CODEC_ID_ALAC);
    Decoder *d = av_mallocz(sizeof(*d));
    if (!codec || !d) goto fail;
    d->ctx = avcodec_alloc_context3(codec);
    d->frame = av_frame_alloc();
    d->packet = av_packet_alloc();
    if (!d->ctx || !d->frame || !d->packet) goto fail;
    d->ctx->extradata = av_mallocz(36 + AV_INPUT_BUFFER_PADDING_SIZE);
    if (!d->ctx->extradata) goto fail;
    (*env)->GetByteArrayRegion(env, atom, 0, 36, (jbyte*)d->ctx->extradata);
    d->ctx->extradata_size = 36;
    if (avcodec_open2(d->ctx, codec, NULL) < 0) goto fail;
    return (jlong)(intptr_t)d;
fail:
    destroy(d);
    return 0;
}

JNIEXPORT void JNICALL Java_dev_vinyl_AlacNative_close(JNIEnv *env, jobject self, jlong handle) {
    destroy((Decoder*)(intptr_t)handle);
}

JNIEXPORT jint JNICALL Java_dev_vinyl_AlacNative_decode(JNIEnv *env, jobject self, jlong handle,
        jobject src, jint offset, jint length, jobject dst, jboolean reset) {
    Decoder *d = (Decoder*)(intptr_t)handle;
    if (!d || offset < 0 || length <= 0 || length > 8388608 ||
        (jlong)offset + length > (*env)->GetDirectBufferCapacity(env, src)) return -1;
    const uint8_t *input = (*env)->GetDirectBufferAddress(env, src);
    uint8_t *out = (*env)->GetDirectBufferAddress(env, dst);
    if (!input || !out) return -1;
    if (reset) avcodec_flush_buffers(d->ctx);
    if (av_new_packet(d->packet, length) < 0) return -1;
    memcpy(d->packet->data, input + offset, length);
    int status = avcodec_send_packet(d->ctx, d->packet);
    av_packet_unref(d->packet);
    AVFrame *f = d->frame;
    if (status < 0 || avcodec_receive_frame(d->ctx, f) < 0) return -1;
    const int channels = f->ch_layout.nb_channels;
    const int width = (d->ctx->bits_per_raw_sample + 7) / 8;
    const int stride = f->format == AV_SAMPLE_FMT_S16P ? 2 : 4;
    int result = -1;
    const int64_t bytes = (int64_t)channels * f->nb_samples * width;
    if (channels < 1 || channels > 8 || channels != d->ctx->ch_layout.nb_channels ||
        (f->format != AV_SAMPLE_FMT_S16P && f->format != AV_SAMPLE_FMT_S32P) ||
        width > stride || bytes <= 0 || bytes > (*env)->GetDirectBufferCapacity(env,dst)) goto end;
    for (int i = 0; i < f->nb_samples; ++i) {
        for (int c = 0; c < channels; ++c) {
            const uint8_t *sample = f->extended_data[c] + (i+1)*stride - width;
            for (int k = 0; k < width; ++k) *out++ = sample[k];
        }
    }
    result = (int)bytes;
end:
    av_frame_unref(f);
    return result;
}
