#include <jni.h>
#include <cstring>
#include <string>
#include <vector>
#include <android/log.h>

#if MOMENTIKO_HAS_WHISPER_CPP
#include "whisper.h"
#endif

#define LOG_TAG "MomentikoWhisper"

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_momentiko_engine_speech_WhisperCppBridge_nativeIsCompiled(JNIEnv*, jobject) {
#if MOMENTIKO_HAS_WHISPER_CPP
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jlong JNICALL
Java_com_momentiko_engine_speech_WhisperCppBridge_nativeInitContext(
    JNIEnv* env,
    jobject,
    jstring modelPath
) {
#if MOMENTIKO_HAS_WHISPER_CPP
    const char* path = env->GetStringUTFChars(modelPath, nullptr);
    whisper_context_params cparams = whisper_context_default_params();
    whisper_context* ctx = whisper_init_from_file_with_params(path, cparams);
    env->ReleaseStringUTFChars(modelPath, path);
    return reinterpret_cast<jlong>(ctx);
#else
    (void)env;
    (void)modelPath;
    __android_log_print(ANDROID_LOG_WARN, LOG_TAG, "whisper.cpp source not bundled in this build");
    return 0L;
#endif
}

JNIEXPORT void JNICALL
Java_com_momentiko_engine_speech_WhisperCppBridge_nativeFreeContext(
    JNIEnv*,
    jobject,
    jlong handle
) {
#if MOMENTIKO_HAS_WHISPER_CPP
    if (handle != 0L) {
        whisper_free(reinterpret_cast<whisper_context*>(handle));
    }
#else
    (void)handle;
#endif
}

JNIEXPORT jobjectArray JNICALL
Java_com_momentiko_engine_speech_WhisperCppBridge_nativeTranscribeChunk(
    JNIEnv* env,
    jobject,
    jlong handle,
    jfloatArray pcmData,
    jstring language,
    jint numThreads
) {
    jclass stringClass = env->FindClass("java/lang/String");
#if MOMENTIKO_HAS_WHISPER_CPP
    if (handle == 0L || pcmData == nullptr) {
        return env->NewObjectArray(0, stringClass, nullptr);
    }

    auto* ctx = reinterpret_cast<whisper_context*>(handle);
    const jsize nSamples = env->GetArrayLength(pcmData);
    std::vector<float> samples(nSamples);
    env->GetFloatArrayRegion(pcmData, 0, nSamples, samples.data());

    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = numThreads > 0 ? numThreads : 4;
    params.greedy.best_of = 1;
    params.temperature = 0.0f;
    params.temperature_inc = 0.0f;
    params.print_progress = false;
    params.print_realtime = false;
    params.print_timestamps = false;
    params.no_context = true;
    params.single_segment = false;
    params.suppress_blank = true;
    params.suppress_nst = true;
    params.translate = false;

    const char* langPtr = nullptr;
    if (language != nullptr) {
        langPtr = env->GetStringUTFChars(language, nullptr);
        if (std::string(langPtr) != "auto" && std::strlen(langPtr) > 0) {
            params.language = langPtr;
        } else {
            params.language = nullptr; // auto-detect per chunk
        }
    }

    const int rc = whisper_full(ctx, params, samples.data(), nSamples);
    if (language != nullptr && langPtr != nullptr) {
        env->ReleaseStringUTFChars(language, langPtr);
    }

    if (rc != 0) {
        return env->NewObjectArray(0, stringClass, nullptr);
    }

    const int nSegments = whisper_full_n_segments(ctx);
    const int langId = whisper_full_lang_id(ctx);
    const char* detectedLang = whisper_lang_str(langId);

    // Format per entry: "startMs|endMs|noSpeechProb|language|text"
    jobjectArray result = env->NewObjectArray(nSegments, stringClass, nullptr);
    for (int i = 0; i < nSegments; ++i) {
        int64_t t0Ms = whisper_full_get_segment_t0(ctx, i) * 10;
        int64_t t1Ms = whisper_full_get_segment_t1(ctx, i) * 10;
        float noSpeech = whisper_full_get_segment_no_speech_prob(ctx, i);
        const char* text = whisper_full_get_segment_text(ctx, i);

        std::string encoded = std::to_string(t0Ms) + "|" +
                              std::to_string(t1Ms) + "|" +
                              std::to_string(noSpeech) + "|" +
                              (detectedLang ? detectedLang : "und") + "|" +
                              (text ? text : "");
        jstring jEntry = env->NewStringUTF(encoded.c_str());
        env->SetObjectArrayElement(result, i, jEntry);
        env->DeleteLocalRef(jEntry);
    }
    return result;
#else
    (void)handle;
    (void)pcmData;
    (void)language;
    (void)numThreads;
    return env->NewObjectArray(0, stringClass, nullptr);
#endif
}

} // extern "C"
