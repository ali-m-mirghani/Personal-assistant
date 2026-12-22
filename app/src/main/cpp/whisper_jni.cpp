// Thin JNI layer over whisper.cpp (phase 12). One call: load the model, transcribe 16 kHz mono audio, free it.
// Nothing stays in memory between recordings. No network, no system services; errors become Java exceptions.
#include <jni.h>

#include <atomic>
#include <exception>
#include <string>
#include <vector>

#include "whisper.h"

namespace {

std::atomic<bool> g_cancel{false};

bool abort_cb(void*) { return g_cancel.load(); }
void quiet_log(ggml_log_level, const char*, void*) {}

void fail(JNIEnv* env, const char* msg) {
    if (env->ExceptionCheck()) return;
    jclass c = env->FindClass("java/lang/RuntimeException");
    if (c) env->ThrowNew(c, msg);
}

std::string to_string(JNIEnv* env, jbyteArray a) {
    if (!a) return {};
    jsize n = env->GetArrayLength(a);
    std::string s(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(&s[0]));
    return s;
}

struct Ctx {
    whisper_context* p = nullptr;
    ~Ctx() { if (p) whisper_free(p); }
};

}  // namespace

extern "C" {

JNIEXPORT void JNICALL Java_com_personal_assistant_local_WhisperBridge_nativeReset(JNIEnv*, jobject) {
    g_cancel.store(false);
}

JNIEXPORT void JNICALL Java_com_personal_assistant_local_WhisperBridge_nativeCancel(JNIEnv*, jobject) {
    g_cancel.store(true);
}

JNIEXPORT jbyteArray JNICALL Java_com_personal_assistant_local_WhisperBridge_nativeTranscribe(
        JNIEnv* env, jobject, jbyteArray jpath, jfloatArray jpcm, jbyteArray jlang, jint threads, jboolean fast) {
    try {
        const std::string path = to_string(env, jpath);
        const std::string lang = to_string(env, jlang);
        const jsize n = jpcm ? env->GetArrayLength(jpcm) : 0;
        if (n <= 0) { fail(env, "no audio"); return nullptr; }
        std::vector<float> pcm(static_cast<size_t>(n));
        env->GetFloatArrayRegion(jpcm, 0, n, pcm.data());
        // whisper.cpp returns nothing for clips under one second: pad with silence.
        const size_t min_samples = WHISPER_SAMPLE_RATE * 11 / 10;
        if (pcm.size() < min_samples) pcm.resize(min_samples, 0.0f);

        whisper_log_set(quiet_log, nullptr);
        whisper_context_params cp = whisper_context_default_params();
        cp.use_gpu = false;
        cp.flash_attn = false;
        Ctx ctx;
        ctx.p = whisper_init_from_file_with_params(path.c_str(), cp);
        if (!ctx.p) { fail(env, "cannot load the speech model"); return nullptr; }

        whisper_full_params p = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
        p.n_threads = threads > 0 ? threads : 1;
        if (fast) {
            // Encode only about as much as was recorded (50 frames per second plus a margin) instead of 30 s.
            const int frames = static_cast<int>(pcm.size() * 50 / WHISPER_SAMPLE_RATE) + 128;
            p.audio_ctx = frames < 384 ? 384 : (frames > 1500 ? 1500 : frames);
        }
        p.language = lang.c_str();
        p.translate = false;
        p.no_context = true;
        p.no_timestamps = true;
        p.suppress_nst = true;
        p.print_progress = false;
        p.print_realtime = false;
        p.print_special = false;
        p.print_timestamps = false;
        p.abort_callback = abort_cb;
        p.abort_callback_user_data = nullptr;

        if (whisper_full(ctx.p, p, pcm.data(), static_cast<int>(pcm.size())) != 0) {
            if (!g_cancel.load()) fail(env, "transcription failed");
            return nullptr;
        }
        std::string text;
        const int segments = whisper_full_n_segments(ctx.p);
        for (int i = 0; i < segments; i++) text += whisper_full_get_segment_text(ctx.p, i);

        jbyteArray out = env->NewByteArray(static_cast<jsize>(text.size()));
        if (out && !text.empty()) {
            env->SetByteArrayRegion(out, 0, static_cast<jsize>(text.size()), reinterpret_cast<const jbyte*>(text.data()));
        }
        return out;
    } catch (const std::exception& e) {
        fail(env, e.what());
        return nullptr;
    }
}

}  // extern "C"
