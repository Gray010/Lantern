#include <jni.h>
#include <stdint.h>
#include "aubio_priv.h"
#include "fvec.h"
#include "tempo/tempo.h"

// One tempo tracker; a Kotlin block (a multiple of HOP samples) is fed as several hops. Audio is analysed and dropped.
#define WIN 1024
#define HOP 512

typedef struct { aubio_tempo_t *t; fvec_t *in; fvec_t *out; } lantern_t;

JNIEXPORT jlong JNICALL Java_com_gray_lantern_AubioTempo_nCreate(JNIEnv *env, jobject self, jint rate) {
  lantern_t *l = calloc(1, sizeof(lantern_t));
  if (!l) return 0;
  l->t = new_aubio_tempo("default", WIN, HOP, (uint_t)rate);
  l->in = new_fvec(HOP);
  l->out = new_fvec(2);
  if (!l->t || !l->in || !l->out) {
    if (l->t) del_aubio_tempo(l->t);
    if (l->in) del_fvec(l->in);
    if (l->out) del_fvec(l->out);
    free(l);
    return 0;
  }
  return (jlong)(intptr_t)l;
}

JNIEXPORT jboolean JNICALL Java_com_gray_lantern_AubioTempo_nFeed(JNIEnv *env, jobject self, jlong h, jfloatArray x) {
  lantern_t *l = (lantern_t *)(intptr_t)h;
  jsize n = (*env)->GetArrayLength(env, x);
  jboolean beat = JNI_FALSE;
  for (jsize i = 0; i + HOP <= n; i += HOP) {
    (*env)->GetFloatArrayRegion(env, x, i, HOP, l->in->data);
    aubio_tempo_do(l->t, l->in, l->out);
    if (l->out->data[0] != 0) beat = JNI_TRUE;
  }
  return beat;
}

JNIEXPORT jfloat JNICALL Java_com_gray_lantern_AubioTempo_nBpm(JNIEnv *env, jobject self, jlong h) {
  return aubio_tempo_get_bpm(((lantern_t *)(intptr_t)h)->t);
}

JNIEXPORT jfloat JNICALL Java_com_gray_lantern_AubioTempo_nConfidence(JNIEnv *env, jobject self, jlong h) {
  return aubio_tempo_get_confidence(((lantern_t *)(intptr_t)h)->t);
}

JNIEXPORT void JNICALL Java_com_gray_lantern_AubioTempo_nClose(JNIEnv *env, jobject self, jlong h) {
  lantern_t *l = (lantern_t *)(intptr_t)h;
  if (!l) return;
  del_aubio_tempo(l->t); del_fvec(l->in); del_fvec(l->out);
  free(l);
}
