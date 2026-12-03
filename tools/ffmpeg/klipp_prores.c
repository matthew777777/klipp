/*
 * libklipp_prores.so: the JNI side of Klipp's ProRes import (se.gendut.klipp.engine.ProResNative). Errors come back
 * to Kotlin as java.io.IOException with FFmpeg's or Klipp's message – never a crash. See prores_core.h and build.sh.
 */
#include <jni.h>
#include <android/log.h>

#include "prores_core.h"

#define TAG "klipp-prores"

static void throw_io(JNIEnv *env, const char *msg) {
    jclass c = (*env)->FindClass(env, "java/io/IOException");
    if (c) (*env)->ThrowNew(env, c, msg && *msg ? msg : "ProRes: unknown error");
}

static Kp *of(jlong h) { return (Kp *)(intptr_t)h; }

/* FFmpeg's warnings and errors in logcat (the trace report reads Klipp's own notes; this is for adb) */
static void log_cb(void *avcl, int level, const char *fmt, va_list vl) {
    (void)avcl;
    if (level > AV_LOG_WARNING) return;
    __android_log_vprint(level <= AV_LOG_ERROR ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN, TAG, fmt, vl);
}

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)vm; (void)reserved;
    av_log_set_callback(log_cb);
    return JNI_VERSION_1_6;
}

JNIEXPORT jstring JNICALL Java_se_gendut_klipp_engine_ProResNative_version(JNIEnv *env, jclass cls) {
    (void)cls;
    char v[160];
    snprintf(v, sizeof v, "FFmpeg %s (avcodec %u, avformat %u)", av_version_info(), avcodec_version(), avformat_version());
    return (*env)->NewStringUTF(env, v);
}

JNIEXPORT jlong JNICALL Java_se_gendut_klipp_engine_ProResNative_open(JNIEnv *env, jclass cls, jint fd) {
    (void)cls;
    char err[512] = {0};
    Kp *k = kp_open(fd, err, sizeof err);
    if (!k) { throw_io(env, err); return 0; }
    return (jlong)(intptr_t)k;
}

JNIEXPORT jstring JNICALL Java_se_gendut_klipp_engine_ProResNative_info(JNIEnv *env, jclass cls, jlong h) {
    (void)cls;
    char *s = kp_info(of(h));
    if (!s) { throw_io(env, "out of memory"); return NULL; }
    jstring r = (*env)->NewStringUTF(env, s);
    free(s);
    return r;
}

JNIEXPORT void JNICALL Java_se_gendut_klipp_engine_ProResNative_prepare(JNIEnv *env, jclass cls, jlong h, jstring out, jint threads,
                                                                       jintArray streams, jfloatArray mix, jint outChannels, jint copyStream) {
    (void)cls;
    Kp *k = of(h);
    const char *path = (*env)->GetStringUTFChars(env, out, NULL);
    jsize ns = streams ? (*env)->GetArrayLength(env, streams) : 0;
    jsize nm = mix ? (*env)->GetArrayLength(env, mix) : 0;
    jint *s = ns ? (*env)->GetIntArrayElements(env, streams, NULL) : NULL;
    jfloat *m = nm ? (*env)->GetFloatArrayElements(env, mix, NULL) : NULL;
    int ret;
    /* the matrix must cover every channel of every stream */
    int cols = 0;
    for (jsize i = 0; i < ns; i++) {
        int si = s[i];
        if (si >= 0 && (unsigned)si < k->ic->nb_streams) cols += k->ic->streams[si]->codecpar->ch_layout.nb_channels > 0 ? k->ic->streams[si]->codecpar->ch_layout.nb_channels : 1;
    }
    if (ns > 0 && nm != (jsize)(cols * outChannels)) ret = kp_failf(k, "the audio plan doesn't match the tracks");
    else ret = kp_prepare(k, path, threads, (const int *)s, ns, (const float *)m, outChannels, copyStream);
    if (s) (*env)->ReleaseIntArrayElements(env, streams, s, JNI_ABORT);
    if (m) (*env)->ReleaseFloatArrayElements(env, mix, m, JNI_ABORT);
    (*env)->ReleaseStringUTFChars(env, out, path);
    if (ret < 0) throw_io(env, k->err);
}

static int planes_of(JNIEnv *env, KpPlanes *p, jobject y, jint ys, jobject u, jint us, jint up, jobject v, jint vs, jint vp, jint w, jint hh, jint bits) {
    memset(p, 0, sizeof *p);
    if (!y || !u || !v) return 0;
    p->y = (*env)->GetDirectBufferAddress(env, y);
    p->u = (*env)->GetDirectBufferAddress(env, u);
    p->v = (*env)->GetDirectBufferAddress(env, v);
    jlong yc = (*env)->GetDirectBufferCapacity(env, y), uc = (*env)->GetDirectBufferCapacity(env, u), vc = (*env)->GetDirectBufferCapacity(env, v);
    if (!p->y || !p->u || !p->v || yc < 0 || uc < 0 || vc < 0) return 0;
    p->ycap = (size_t)yc; p->ucap = (size_t)uc; p->vcap = (size_t)vc;
    p->ys = ys; p->us = us; p->up = up; p->vs = vs; p->vp = vp; p->w = w; p->h = hh; p->bits = bits;
    return 1;
}

/*
 * The next picture into the encoder's input planes (direct buffers: Image planes or the input buffer's views). Returns
 * its time in µs, −1 after the last one.
 */
JNIEXPORT jlong JNICALL Java_se_gendut_klipp_engine_ProResNative_readFrame(JNIEnv *env, jclass cls, jlong h,
        jobject y, jint ys, jobject u, jint us, jint up, jobject v, jint vs, jint vp, jint w, jint hh, jint bits) {
    (void)cls;
    Kp *k = of(h);
    KpPlanes p;
    if (!planes_of(env, &p, y, ys, u, us, up, v, vs, vp, w, hh, bits)) { throw_io(env, "the encoder's buffers can't be reached"); return -1; }
    int64_t r = kp_read_frame(k, &p);
    if (r < -1) { throw_io(env, k->err); return -1; }
    return (jlong)r;
}

JNIEXPORT void JNICALL Java_se_gendut_klipp_engine_ProResNative_startMux(JNIEnv *env, jclass cls, jlong h, jbyteArray csd,
        jint w, jint hh, jint primaries, jint trc, jint space, jint range) {
    (void)cls;
    Kp *k = of(h);
    jsize n = (*env)->GetArrayLength(env, csd);
    jbyte *b = (*env)->GetByteArrayElements(env, csd, NULL);
    int ret = kp_start_mux(k, (const uint8_t *)b, n, w, hh, primaries, trc, space, range);
    (*env)->ReleaseByteArrayElements(env, csd, b, JNI_ABORT);
    if (ret < 0) throw_io(env, k->err);
}

JNIEXPORT void JNICALL Java_se_gendut_klipp_engine_ProResNative_writeVideo(JNIEnv *env, jclass cls, jlong h, jobject buf,
        jint offset, jint size, jlong ptsUs, jboolean key) {
    (void)cls;
    Kp *k = of(h);
    uint8_t *d = (*env)->GetDirectBufferAddress(env, buf);
    jlong cap = (*env)->GetDirectBufferCapacity(env, buf);
    if (!d || offset < 0 || size < 0 || (jlong)offset + size > cap) { throw_io(env, "bad encoder output buffer"); return; }
    int ret = kp_write_video(k, d + offset, size, ptsUs, key == JNI_TRUE);
    if (ret < 0) throw_io(env, k->err);
}

JNIEXPORT void JNICALL Java_se_gendut_klipp_engine_ProResNative_finish(JNIEnv *env, jclass cls, jlong h) {
    (void)cls;
    Kp *k = of(h);
    if (kp_finish(k) < 0) throw_io(env, k->err);
}

JNIEXPORT void JNICALL Java_se_gendut_klipp_engine_ProResNative_close(JNIEnv *env, jclass cls, jlong h) {
    (void)env; (void)cls;
    kp_close(of(h));
}

/* ------------------------------------------------------------------ Klipp Lab: the import picker's card */

/* One sample of component c at (x, y) of the picture, 0–1 of its range (planar formats, little-endian, 8–16 bits). */
static double thumb_at(const AVFrame *f, const AVPixFmtDescriptor *d, int c, int x, int y) {
    const AVComponentDescriptor *cd = &d->comp[c];
    if (c > 0 && !(d->flags & AV_PIX_FMT_FLAG_RGB)) { x >>= d->log2_chroma_w; y >>= d->log2_chroma_h; }
    const uint8_t *row = f->data[cd->plane] + (size_t)y * f->linesize[cd->plane];
    unsigned v = cd->step >= 2 ? ((const uint16_t *)row)[x] : row[x];
    return (double)((v >> cd->shift) & ((1u << cd->depth) - 1));
}

static unsigned char thumb_8(double v) { v = v * 255.0 + 0.5; return v < 0 ? 0 : v > 255 ? 255 : (unsigned char)v; }

/*
 * The file's first picture at most [maxw] wide (its pixel aspect kept) as ARGB: [width, height, pixels…]; NULL when it
 * isn't a picture this can show (Bayer CineForm). YUV as BT.709 / BT.601 / BT.2020 by the file's matrix, its range kept;
 * no transfer conversion (a log picture shows flat, as the gallery would).
 */
JNIEXPORT jintArray JNICALL Java_se_gendut_klipp_engine_ProResNative_thumb(JNIEnv *env, jclass cls, jlong h, jint maxw) {
    (void)cls;
    Kp *k = of(h);
    if (kp_prepare(k, NULL, 2, NULL, 0, NULL, 0, -1) < 0) { throw_io(env, k->err); return NULL; }
    if (!(k->thumb = av_frame_alloc())) return NULL;
    if (kp_read_frame(k, NULL) < 0 || !k->thumb->data[0]) { if (k->err[0]) throw_io(env, k->err); return NULL; }
    const AVFrame *f = k->thumb;
    const AVPixFmtDescriptor *d = av_pix_fmt_desc_get(f->format);
    if (!d || f->width <= 0 || f->height <= 0 || d->nb_components < 3 || !(d->flags & AV_PIX_FMT_FLAG_PLANAR)
        || (d->flags & (AV_PIX_FMT_FLAG_BE | AV_PIX_FMT_FLAG_BAYER | AV_PIX_FMT_FLAG_PAL))) return NULL;
    int rgb = (d->flags & AV_PIX_FMT_FLAG_RGB) != 0;
    int dw = maxw > 0 && maxw < f->width ? maxw : f->width;
    double sar = f->sample_aspect_ratio.num > 0 && f->sample_aspect_ratio.den > 0 ? av_q2d(f->sample_aspect_ratio) : 1.0;
    int dh = (int)((double)dw * f->height / (f->width * sar) + 0.5);
    if (dh < 1) dh = 1;
    if (dh > 4 * dw) dh = 4 * dw;
    jint *px = malloc(((size_t)dw * dh + 2) * sizeof(jint));
    if (!px) return NULL;
    px[0] = dw; px[1] = dh;
    double kr = 0.2126, kb = 0.0722;
    if (f->colorspace == AVCOL_SPC_BT2020_NCL || f->colorspace == AVCOL_SPC_BT2020_CL) { kr = 0.2627; kb = 0.0593; }
    else if (f->colorspace == AVCOL_SPC_SMPTE170M || f->colorspace == AVCOL_SPC_BT470BG) { kr = 0.299; kb = 0.114; }
    int depth = d->comp[0].depth;
    double maxv = (double)((1 << depth) - 1), s8 = (double)(1 << (depth - 8));
    int full = f->color_range == AVCOL_RANGE_JPEG;
    for (int y = 0; y < dh; y++) {
        int sy = (int)((long long)y * f->height / dh);
        for (int x = 0; x < dw; x++) {
            int sx = (int)((long long)x * f->width / dw);
            double r, g, b;
            if (rgb) {
                r = thumb_at(f, d, 0, sx, sy) / maxv; g = thumb_at(f, d, 1, sx, sy) / maxv; b = thumb_at(f, d, 2, sx, sy) / maxv;
            } else {
                double Y = thumb_at(f, d, 0, sx, sy), U = thumb_at(f, d, 1, sx, sy), V = thumb_at(f, d, 2, sx, sy);
                if (full) { Y /= maxv; U = (U - (maxv + 1) / 2) / maxv; V = (V - (maxv + 1) / 2) / maxv; }
                else { Y = (Y - 16 * s8) / (219 * s8); U = (U - 128 * s8) / (224 * s8); V = (V - 128 * s8) / (224 * s8); }
                r = Y + 2 * (1 - kr) * V;
                b = Y + 2 * (1 - kb) * U;
                g = (Y - kr * r - kb * b) / (1 - kr - kb);
            }
            px[2 + (size_t)y * dw + x] = (jint)(0xFF000000u | ((unsigned)thumb_8(r) << 16) | ((unsigned)thumb_8(g) << 8) | thumb_8(b));
        }
    }
    jintArray out = (*env)->NewIntArray(env, dw * dh + 2);
    if (out) (*env)->SetIntArrayRegion(env, out, 0, dw * dh + 2, px);
    free(px);
    return out;
}
