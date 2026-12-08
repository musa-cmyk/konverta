// JNI bridge for com.musacmyk.konverta.convert.Mp3Encoder
#include <jni.h>
#include <stdint.h>
#include "mp3enc.h"

JNIEXPORT jlong JNICALL
Java_com_musacmyk_konverta_convert_Mp3Encoder_nativeOpen(JNIEnv *env, jclass clazz,
                                                         jint sample_rate, jint channels, jint bitrate) {
    return (jlong) (intptr_t) mp3_open(sample_rate, channels, bitrate);
}

JNIEXPORT jint JNICALL
Java_com_musacmyk_konverta_convert_Mp3Encoder_nativeEncode(JNIEnv *env, jclass clazz, jlong handle,
                                                           jshortArray pcm, jint frames, jint channels,
                                                           jbyteArray out) {
    jshort *in = (*env)->GetShortArrayElements(env, pcm, NULL);
    jbyte *dst = (*env)->GetByteArrayElements(env, out, NULL);
    jsize out_size = (*env)->GetArrayLength(env, out);
    int n = mp3_encode((void *) (intptr_t) handle, in, frames, channels, (unsigned char *) dst, out_size);
    (*env)->ReleaseShortArrayElements(env, pcm, in, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, out, dst, 0);
    return n;
}

JNIEXPORT jint JNICALL
Java_com_musacmyk_konverta_convert_Mp3Encoder_nativeFlush(JNIEnv *env, jclass clazz, jlong handle,
                                                          jbyteArray out) {
    jbyte *dst = (*env)->GetByteArrayElements(env, out, NULL);
    jsize out_size = (*env)->GetArrayLength(env, out);
    int n = mp3_flush((void *) (intptr_t) handle, (unsigned char *) dst, out_size);
    (*env)->ReleaseByteArrayElements(env, out, dst, 0);
    return n;
}

JNIEXPORT void JNICALL
Java_com_musacmyk_konverta_convert_Mp3Encoder_nativeClose(JNIEnv *env, jclass clazz, jlong handle) {
    mp3_close((void *) (intptr_t) handle);
}
