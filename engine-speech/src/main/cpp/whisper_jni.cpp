#include <jni.h>
#include <cstring>
#include <string>
#include <vector>
#include <android/log.h>
#include <cctype>

#if PEEKIT_HAS_WHISPER_CPP
#include "whisper.h"
#endif

#define LOG_TAG "PeekitWhisper"

#if PEEKIT_HAS_WHISPER_CPP
// Whisper can cut a Hindi or Tamil letter in half between two tokens, and emoji use four bytes.
// NewStringUTF accepts neither and stops the whole app, so let Java decode the bytes instead:
// anything incomplete becomes a replacement character.
static jstring toJavaString(JNIEnv* env, const std::string& text) {
    jclass stringClass = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(stringClass, "<init>", "([BLjava/lang/String;)V");
    const auto size = static_cast<jsize>(text.size());
    jbyteArray bytes = env->NewByteArray(size);
    if (bytes == nullptr) return nullptr;
    env->SetByteArrayRegion(bytes, 0, size, reinterpret_cast<const jbyte*>(text.data()));
    jstring charset = env->NewStringUTF("UTF-8");
    auto result = static_cast<jstring>(env->NewObject(stringClass, ctor, bytes, charset));
    env->DeleteLocalRef(charset);
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(stringClass);
    return result;
}

static std::string encodeWords(whisper_context* ctx, int iSegment) {
    const int nTokens = whisper_full_n_tokens(ctx, iSegment);
    std::string words;
    std::string current;
    int64_t wordStart = -1;
    int64_t wordEnd = -1;

    auto flush = [&]() {
        if (current.empty() || wordStart < 0) {
            current.clear();
            wordStart = -1;
            wordEnd = -1;
            return;
        }
        if (!words.empty()) words.push_back('\x1f');
        words += std::to_string(wordStart) + "," + std::to_string(wordEnd) + "," + current;
        current.clear();
        wordStart = -1;
        wordEnd = -1;
    };

    for (int t = 0; t < nTokens; ++t) {
        const char* raw = whisper_full_get_token_text(ctx, iSegment, t);
        if (raw == nullptr) continue;
        std::string token(raw);
        if (token.empty()) continue;
        if (token[0] == '[' || token[0] == '<') continue; // special tokens
        const int64_t t0 = whisper_full_get_token_t0(ctx, iSegment, t) * 10;
        const int64_t t1 = whisper_full_get_token_t1(ctx, iSegment, t) * 10;
        const bool startsNew = !token.empty() && std::isspace(static_cast<unsigned char>(token[0]));
        std::string trimmed = token;
        while (!trimmed.empty() && std::isspace(static_cast<unsigned char>(trimmed.front()))) {
            trimmed.erase(trimmed.begin());
        }
        if (trimmed.empty()) continue;
        if (startsNew || current.empty()) {
            flush();
            current = trimmed;
            wordStart = t0;
            wordEnd = t1;
        } else {
            current += trimmed;
            wordEnd = t1;
        }
    }
    flush();
    return words;
}

float meanTokenProbability(whisper_context* ctx, int iSegment) {
    float sum = 0.0f;
    int count = 0;
    for (int t = 0; t < whisper_full_n_tokens(ctx, iSegment); ++t) {
        if (whisper_full_get_token_id(ctx, iSegment, t) >= whisper_token_eot(ctx)) continue; // special tokens
        sum += whisper_full_get_token_p(ctx, iSegment, t);
        ++count;
    }
    return count > 0 ? sum / static_cast<float>(count) : 0.0f;
}
#endif

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_peekit_engine_speech_WhisperCppBridge_nativeIsCompiled(JNIEnv*, jobject) {
#if PEEKIT_HAS_WHISPER_CPP
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jlong JNICALL
Java_com_peekit_engine_speech_WhisperCppBridge_nativeInitContext(
    JNIEnv* env,
    jobject,
    jstring modelPath
) {
#if PEEKIT_HAS_WHISPER_CPP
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
Java_com_peekit_engine_speech_WhisperCppBridge_nativeFreeContext(
    JNIEnv*,
    jobject,
    jlong handle
) {
#if PEEKIT_HAS_WHISPER_CPP
    if (handle != 0L) {
        whisper_free(reinterpret_cast<whisper_context*>(handle));
    }
#else
    (void)handle;
#endif
}

JNIEXPORT jobjectArray JNICALL
Java_com_peekit_engine_speech_WhisperCppBridge_nativeTranscribeChunk(
    JNIEnv* env,
    jobject,
    jlong handle,
    jfloatArray pcmData,
    jstring language,
    jint numThreads
) {
    jclass stringClass = env->FindClass("java/lang/String");
#if PEEKIT_HAS_WHISPER_CPP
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
    params.token_timestamps = true;

    const char* langPtr = nullptr;
    if (language != nullptr) {
        langPtr = env->GetStringUTFChars(language, nullptr);
        if (std::string(langPtr) != "auto" && std::strlen(langPtr) > 0) {
            params.language = langPtr;
        } else {
            params.language = nullptr; // auto-detect per chunk
        }
    }

    int rc = whisper_full(ctx, params, samples.data(), nSamples);
    if (rc != 0) rc = whisper_full(ctx, params, samples.data(), nSamples);
    if (language != nullptr && langPtr != nullptr) {
        env->ReleaseStringUTFChars(language, langPtr);
    }

    if (rc != 0) {
        __android_log_print(ANDROID_LOG_ERROR, "Peekit", "Speech was not read [code=WHISPER_%d]", rc);
        return env->NewObjectArray(0, stringClass, nullptr);
    }

    const int nSegments = whisper_full_n_segments(ctx);
    const int langId = whisper_full_lang_id(ctx);
    const char* detectedLang = whisper_lang_str(langId);

    // Format: "startMs|endMs|noSpeechProb|language|text||wordStart,wordEnd,word;..."
    jobjectArray result = env->NewObjectArray(nSegments, stringClass, nullptr);
    for (int i = 0; i < nSegments; ++i) {
        int64_t t0Ms = whisper_full_get_segment_t0(ctx, i) * 10;
        int64_t t1Ms = whisper_full_get_segment_t1(ctx, i) * 10;
        float noSpeech = whisper_full_get_segment_no_speech_prob(ctx, i);
        // The model sometimes says "maybe nobody spoke" about a sentence that it heard clearly.
        // Only believe that when it was unsure about the words as well.
        if (noSpeech > 0.3f && meanTokenProbability(ctx, i) >= 0.6f) noSpeech = 0.3f;
        const char* text = whisper_full_get_segment_text(ctx, i);
        std::string words = encodeWords(ctx, i);

        std::string encoded = std::to_string(t0Ms) + "|" +
                              std::to_string(t1Ms) + "|" +
                              std::to_string(noSpeech) + "|" +
                              (detectedLang ? detectedLang : "und") + "|" +
                              (text ? text : "") + "||" + words;
        jstring jEntry = toJavaString(env, encoded);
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
