#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <cstring>
#include <cstdint>
#include <thread>
#include <algorithm>
#include <android/log.h>
#include "llama.h"

#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "TwinAI", __VA_ARGS__)
static jstring utf8_to_jstring(JNIEnv *env, const std::string &value) {
    std::vector<jchar> utf16;
    for (size_t i = 0; i < value.size();) {
        const unsigned char b0 = (unsigned char)value[i];
        uint32_t cp = 0xFFFD;
        size_t count = 1;
        if (b0 < 0x80) { cp = b0; count = 1; }
        else if ((b0 & 0xE0) == 0xC0 && i + 1 < value.size()) {
            const unsigned char b1 = (unsigned char)value[i + 1];
            if ((b1 & 0xC0) == 0x80) { cp = ((b0 & 0x1F) << 6) | (b1 & 0x3F); count = 2; }
        } else if ((b0 & 0xF0) == 0xE0 && i + 2 < value.size()) {
            const unsigned char b1 = (unsigned char)value[i + 1], b2 = (unsigned char)value[i + 2];
            if ((b1 & 0xC0) == 0x80 && (b2 & 0xC0) == 0x80) {
                cp = ((b0 & 0x0F) << 12) | ((b1 & 0x3F) << 6) | (b2 & 0x3F); count = 3;
            }
        } else if ((b0 & 0xF8) == 0xF0 && i + 3 < value.size()) {
            const unsigned char b1 = (unsigned char)value[i + 1], b2 = (unsigned char)value[i + 2], b3 = (unsigned char)value[i + 3];
            if ((b1 & 0xC0) == 0x80 && (b2 & 0xC0) == 0x80 && (b3 & 0xC0) == 0x80) {
                cp = ((b0 & 0x07) << 18) | ((b1 & 0x3F) << 12) | ((b2 & 0x3F) << 6) | (b3 & 0x3F); count = 4;
            }
        }
        i += count;
        if (cp > 0x10FFFF || (cp >= 0xD800 && cp <= 0xDFFF)) cp = 0xFFFD;
        if (cp <= 0xFFFF) utf16.push_back((jchar)cp);
        else {
            cp -= 0x10000;
            utf16.push_back((jchar)(0xD800 + (cp >> 10)));
            utf16.push_back((jchar)(0xDC00 + (cp & 0x3FF)));
        }
    }
    if (utf16.empty()) return env->NewStringUTF("");
    return env->NewString(utf16.data(), (jsize)utf16.size());
}

static size_t complete_utf8_prefix(const std::string &s) {
    size_t i = 0;
    while (i < s.size()) {
        const unsigned char b = (unsigned char)s[i];
        size_t n = b < 0x80 ? 1 : ((b & 0xE0) == 0xC0 ? 2 : ((b & 0xF0) == 0xE0 ? 3 : ((b & 0xF8) == 0xF0 ? 4 : 1)));
        if (i + n > s.size()) break;
        bool valid = true;
        for (size_t j = 1; j < n; ++j) if (((unsigned char)s[i + j] & 0xC0) != 0x80) valid = false;
        if (!valid) n = 1;
        i += n;
    }
    return i;
}

static std::mutex g_mutex;
static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static llama_sampler * g_sampler = nullptr;
static uint32_t g_context_size = 2048;

static void release_model() {
    if (g_sampler) { llama_sampler_free(g_sampler); g_sampler = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_twinai_app_core_ai_NativeLlama_loadModel(JNIEnv *env, jobject, jstring jpath, jint context_size) {
    std::lock_guard<std::mutex> lock(g_mutex);
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    release_model();
    llama_backend_init();
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    g_model = llama_model_load_from_file(path, mp);
    env->ReleaseStringUTFChars(jpath, path);
    if (!g_model) { LOGE("Failed to load GGUF model"); return JNI_FALSE; }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = context_size > 0 ? (uint32_t)context_size : 2048;
    cp.n_batch = 512;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) { release_model(); return JNI_FALSE; }
    g_context_size = cp.n_ctx;
    g_sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(g_sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(g_sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_twinai_app_core_ai_NativeLlama_isLoaded(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return g_model && g_ctx ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_twinai_app_core_ai_NativeLlama_generate(JNIEnv *env, jobject, jstring jprompt, jint max_tokens, jobject callback) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_ctx || !g_sampler) return env->NewStringUTF("[TwinAI: модель не загружена]");
    const char *prompt = env->GetStringUTFChars(jprompt, nullptr);
    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    int n = -llama_tokenize(vocab, prompt, (int)strlen(prompt), nullptr, 0, true, true);
    if (n <= 0) { env->ReleaseStringUTFChars(jprompt, prompt); return env->NewStringUTF(""); }
    std::vector<llama_token> tokens((size_t)n);
    if (llama_tokenize(vocab, prompt, (int)strlen(prompt), tokens.data(), n, true, true) < 0) {
        env->ReleaseStringUTFChars(jprompt, prompt); return env->NewStringUTF("");
    }
    env->ReleaseStringUTFChars(jprompt, prompt);
    llama_free(g_ctx);
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = g_context_size;
    cp.n_batch = 512;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) return env->NewStringUTF("[TwinAI: не удалось создать контекст]");
    llama_sampler_reset(g_sampler);
    if (tokens.size() >= g_context_size - 16) return env->NewStringUTF("[TwinAI: запрос слишком длинный для контекста 2048 токенов]");
    for (size_t offset = 0; offset < tokens.size(); offset += 512) {
        const size_t count = std::min<size_t>(512, tokens.size() - offset);
        llama_batch batch = llama_batch_get_one(tokens.data() + offset, (int)count);
        if (llama_decode(g_ctx, batch) != 0) return env->NewStringUTF("[TwinAI: ошибка обработки prompt]");
    }
    std::string output;
    std::string pending;
    jclass consumerClass = callback ? env->GetObjectClass(callback) : nullptr;
    jmethodID acceptMethod = consumerClass ? env->GetMethodID(consumerClass, "accept", "(Ljava/lang/Object;)V") : nullptr;
    std::vector<char> piece(8192);
    for (int i = 0; i < max_tokens && tokens.size() + (size_t)i < g_context_size - 1; ++i) {
        llama_token id = llama_sampler_sample(g_sampler, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, id)) break;
        llama_sampler_accept(g_sampler, id);
        int len = llama_token_to_piece(vocab, id, piece.data(), (int)piece.size(), 0, true);
        if (len > 0) {
            output.append(piece.data(), (size_t)len);
            pending.append(piece.data(), (size_t)len);
            const size_t ready = complete_utf8_prefix(pending);
            if (ready > 0 && acceptMethod) {
                jstring chunk = utf8_to_jstring(env, pending.substr(0, ready));
                if (chunk) { env->CallVoidMethod(callback, acceptMethod, chunk); env->DeleteLocalRef(chunk); }
                pending.erase(0, ready);
                if (env->ExceptionCheck()) break;
            }
        }
        llama_batch next_batch = llama_batch_get_one(&id, 1);
        if (llama_decode(g_ctx, next_batch) != 0) break;
    }
    if (!pending.empty() && acceptMethod && !env->ExceptionCheck()) {
        jstring chunk = utf8_to_jstring(env, pending);
        if (chunk) { env->CallVoidMethod(callback, acceptMethod, chunk); env->DeleteLocalRef(chunk); }
    }
    if (consumerClass) env->DeleteLocalRef(consumerClass);
    return utf8_to_jstring(env, output);
}

extern "C" JNIEXPORT void JNICALL
Java_com_twinai_app_core_ai_NativeLlama_unload(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    release_model();
}
