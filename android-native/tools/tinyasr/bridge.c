#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include "tinyasr.h"

typedef struct { tinyasr_models *model; tinyasr_session *session; } Stream;

JNIEXPORT jlong JNICALL Java_com_adawoodjee_notes_poc_voice_TinyNative_open(
    JNIEnv *env, jobject self, jstring model, jstring vad, jstring language) {
    Stream *s = calloc(1, sizeof(Stream));
    if (!s) return 0;
    const char *a = (*env)->GetStringUTFChars(env, model, NULL);
    const char *b = (*env)->GetStringUTFChars(env, vad, NULL);
    const char *lang = (*env)->GetStringUTFChars(env, language, NULL);
    if (a && b && lang) {
        s->model = tinyasr_load_file(a, b, NULL, 0);
        if (s->model) s->session = tinyasr_session_new(s->model, lang, NULL, 0, 0, NULL, 0);
    }
    if (a) (*env)->ReleaseStringUTFChars(env, model, a);
    if (b) (*env)->ReleaseStringUTFChars(env, vad, b);
    if (lang) (*env)->ReleaseStringUTFChars(env, language, lang);
    if (!s->session) { tinyasr_free(s->model); free(s); return 0; }
    return (jlong)(intptr_t)s;
}

JNIEXPORT jbyteArray JNICALL Java_com_adawoodjee_notes_poc_voice_TinyNative_feed(
    JNIEnv *env, jobject self, jlong handle, jfloatArray pcm, jint n) {
    Stream *s = (Stream *)(intptr_t)handle;
    const char *json;
    if (pcm) {
        if (n <= 0 || n > (*env)->GetArrayLength(env, pcm)) return NULL;
        jfloat *data = (*env)->GetFloatArrayElements(env, pcm, NULL);
        if (!data) return NULL;
        json = tinyasr_session_push(s->session, data, n);
        (*env)->ReleaseFloatArrayElements(env, pcm, data, JNI_ABORT);
    } else {
        json = tinyasr_session_finish(s->session);
    }
    if (!json) return NULL;
    // JNI strings use modified UTF-8. Pass the library's real UTF-8 to Kotlin intact.
    jsize len = (jsize)strlen(json);
    jbyteArray result = (*env)->NewByteArray(env, len);
    if (result) (*env)->SetByteArrayRegion(env, result, 0, len, (const jbyte *)json);
    return result;
}

JNIEXPORT void JNICALL Java_com_adawoodjee_notes_poc_voice_TinyNative_close(
    JNIEnv *env, jobject self, jlong handle) {
    Stream *s = (Stream *)(intptr_t)handle;
    if (!s) return;
    tinyasr_session_free(s->session);
    tinyasr_free(s->model);
    free(s);
}

extern int notes_voiced(const tinyasr_session *);
JNIEXPORT jboolean JNICALL Java_com_adawoodjee_notes_poc_voice_TinyNative_voiced(
    JNIEnv *env, jobject self, jlong handle) {
    return notes_voiced(((Stream *)(intptr_t)handle)->session) != 0;
}
