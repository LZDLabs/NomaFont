#include "engine.h"

#include <android/log.h>
#include <jni.h>

static std::string to_string(JNIEnv * env, jbyteArray a) {
    std::string s(env->GetArrayLength(a), '\0');
    env->GetByteArrayRegion(a, 0, s.size(), reinterpret_cast<jbyte *>(s.data()));
    return s;
}

// Textos cruzam o JNI como bytes UTF-8: NewStringUTF usa "UTF-8 modificado" e quebra com emoji.
extern "C" JNIEXPORT void JNICALL
Java_dev_lzlabs_noma_NativeEngine_init(JNIEnv * env, jobject, jbyteArray lib_dir) {
    llama_log_set([](ggml_log_level level, const char * text, void *) {
        if (level >= GGML_LOG_LEVEL_WARN) __android_log_write(ANDROID_LOG_WARN, "Noma", text);
    }, nullptr);
    ggml_backend_load_all_from_path(to_string(env, lib_dir).c_str());
    llama_backend_init();
}

extern "C" JNIEXPORT jlong JNICALL
Java_dev_lzlabs_noma_NativeEngine_load(JNIEnv * env, jobject, jbyteArray path, jint n_ctx, jint n_threads) {
    auto * engine = new Engine();
    if (engine->load(to_string(env, path), n_ctx, n_threads)) return reinterpret_cast<jlong>(engine);
    delete engine;
    return 0;
}

extern "C" JNIEXPORT void JNICALL
Java_dev_lzlabs_noma_NativeEngine_prime(JNIEnv * env, jobject, jlong handle, jbyteArray system) {
    reinterpret_cast<Engine *>(handle)->prime(to_string(env, system));
}

extern "C" JNIEXPORT void JNICALL
Java_dev_lzlabs_noma_NativeEngine_free(JNIEnv *, jobject, jlong handle) {
    delete reinterpret_cast<Engine *>(handle);
}

extern "C" JNIEXPORT void JNICALL
Java_dev_lzlabs_noma_NativeEngine_setStop(JNIEnv *, jobject, jlong handle, jboolean stop) {
    auto * engine = reinterpret_cast<Engine *>(handle);
    if (stop) engine->stop(); else engine->clear_stop();
}

// parts alterna papel e conteúdo: [papel, texto, papel, texto, ...]
extern "C" JNIEXPORT jboolean JNICALL
Java_dev_lzlabs_noma_NativeEngine_generate(JNIEnv * env, jobject, jlong handle, jobjectArray parts, jint max_new, jint think, jobject sink) {
    std::vector<Message> messages;
    const jsize n = env->GetArrayLength(parts);
    for (jsize i = 0; i + 1 < n; i += 2) {
        auto role = (jbyteArray) env->GetObjectArrayElement(parts, i);
        auto content = (jbyteArray) env->GetObjectArrayElement(parts, i + 1);
        messages.push_back({to_string(env, role), to_string(env, content)});
        env->DeleteLocalRef(role);
        env->DeleteLocalRef(content);
    }
    const jmethodID on_text = env->GetMethodID(env->GetObjectClass(sink), "onText", "([BZ)Z");
    return reinterpret_cast<Engine *>(handle)->generate(messages, max_new, think, [&](const std::string & text, bool thinking) {
        jbyteArray bytes = env->NewByteArray(text.size());
        if (!bytes) return false;
        env->SetByteArrayRegion(bytes, 0, text.size(), reinterpret_cast<const jbyte *>(text.data()));
        const bool more = env->CallBooleanMethod(sink, on_text, bytes, (jboolean) thinking);
        env->DeleteLocalRef(bytes);
        return more && !env->ExceptionCheck();
    });
}
