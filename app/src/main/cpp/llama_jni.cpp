// Thin JNI layer over llama.cpp (SPEC 14.2). No business logic here: no tools, no permissions,
// no system services, no network. It only loads a GGUF, generates text (optionally constrained by a
// GBNF grammar), cancels, and unloads. Errors become Java exceptions; nothing C++ escapes.
// Targets the llama.cpp commit pinned in third_party/llama.cpp (see HANDOFF.md). That commit deprecates
// llama_decode/llama_batch_get_one in favour of llama_batch_ext, but still ships them; we keep the simple
// pair because the commit is pinned (and measured in phase 7). Revisit when the pin is moved.
#include <cmath>
#include <jni.h>

#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <exception>
#include <mutex>
#include <new>
#include <stdexcept>
#include <string>
#include <vector>

#include "llama.h"

#ifdef __ANDROID__
#include <android/log.h>
#define ANVO_LOG(prio, ...) __android_log_print(prio, "AnvoLlama", __VA_ARGS__)
#else
#include <cstdio>
#define ANDROID_LOG_DEBUG 3
#define ANDROID_LOG_WARN 5
#define ANDROID_LOG_ERROR 6
#define ANVO_LOG(prio, ...) do { std::fprintf(stderr, __VA_ARGS__); std::fputc('\n', stderr); } while (0)
#endif

namespace {

constexpr int kStopEog = 0, kStopMaxTokens = 1, kStopCancel = 2, kStopSink = 3;

// What a sequence has read stays between requests, so the next prompt only reads what changed. Prompts of
// kKeepTokens or more (the tool prompt) use sequence 0. Shorter ones use sequence 1 or 2: the one that starts
// the same way, else the one used longest ago, so a chat title does not push the chat instructions out.
constexpr int32_t kKeepTokens = 384;
constexpr int kSeqs = 3;
constexpr int32_t kMinShared = 16;  // fewer equal tokens than this is only the chat template

struct Engine {
    std::vector<llama_token> cached[kSeqs];  // the prompt tokens each sequence holds
    uint64_t           used[kSeqs] = {};      // when each sequence was last used
    uint64_t           requests = 0;
    llama_model*       model = nullptr;
    llama_context*     ctx = nullptr;
    const llama_vocab* vocab = nullptr;
    int                n_ctx = 0;
    int                n_batch = 0;
    std::atomic<bool>  cancel{false};
    // statistics of the last generate() call
    double prompt_total = 0, prompt_tokens = 0, prompt_ms = 0, gen_tokens = 0, gen_ms = 0, load_ms = 0, stop = 0;
};

using Clock = std::chrono::steady_clock;
double ms_since(Clock::time_point t) {
    return std::chrono::duration<double, std::milli>(Clock::now() - t).count();
}

void throw_java(JNIEnv* env, const char* cls, const std::string& msg) {
    if (env->ExceptionCheck()) return;  // keep the first one
    jclass c = env->FindClass(cls);
    if (c) env->ThrowNew(c, msg.c_str());
}

std::string to_string(JNIEnv* env, jbyteArray a) {
    if (!a) return {};
    jsize n = env->GetArrayLength(a);
    std::string s(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(&s[0]));
    return s;
}

jbyteArray to_bytes(JNIEnv* env, const std::string& s) {
    jbyteArray a = env->NewByteArray(static_cast<jsize>(s.size()));
    if (a && !s.empty()) env->SetByteArrayRegion(a, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte*>(s.data()));
    return a;
}

// Length of the longest prefix of `s` that does not end inside a UTF-8 sequence.
size_t complete_utf8_prefix(const std::string& s) {
    size_t n = s.size();
    size_t back = 0;  // continuation bytes at the tail
    while (back < n && back < 3 && (static_cast<unsigned char>(s[n - 1 - back]) & 0xC0) == 0x80) back++;
    if (back == n) return n;
    unsigned char lead = static_cast<unsigned char>(s[n - 1 - back]);
    size_t need = lead >= 0xF0 ? 4 : lead >= 0xE0 ? 3 : lead >= 0xC0 ? 2 : 1;
    return (back + 1 < need) ? n - 1 - back : n;
}

void log_cb(ggml_log_level level, const char* text, void*) {
    int prio = level == GGML_LOG_LEVEL_ERROR ? ANDROID_LOG_ERROR : level == GGML_LOG_LEVEL_WARN ? ANDROID_LOG_WARN : level == GGML_LOG_LEVEL_DEBUG ? ANDROID_LOG_DEBUG : 4 /* info */;
    (void)prio;
    ANVO_LOG(prio, "%s", text ? text : "");
}

std::once_flag g_init;
void init_backend() {
    std::call_once(g_init, [] {
        llama_log_set(log_cb, nullptr);
        llama_backend_init();
    });
}

bool abort_cb(void* data) { return static_cast<Engine*>(data)->cancel.load(std::memory_order_relaxed); }

// llama_decode for `n` tokens at positions pos.. of one sequence; only the last one may ask for logits.
int32_t decode_at(llama_context* ctx, const llama_token* toks, int32_t n, llama_pos pos, llama_seq_id seq, bool logits) {
    llama_batch b = llama_batch_init(n, 0, 1);
    b.n_tokens = n;
    for (int32_t i = 0; i < n; i++) {
        b.token[i] = toks[i];
        b.pos[i] = pos + i;
        b.n_seq_id[i] = 1;
        b.seq_id[i][0] = seq;
        b.logits[i] = logits && i == n - 1;
    }
    int32_t rc = llama_decode(ctx, b);
    llama_batch_free(b);
    return rc;
}

void forget(Engine* e) {
    llama_memory_clear(llama_get_memory(e->ctx), true);
    for (auto& c : e->cached) c.clear();
}

int32_t shared_prefix(const std::vector<llama_token>& a, const std::vector<llama_token>& b) {
    size_t n = 0;
    while (n < a.size() && n < b.size() && a[n] == b[n]) n++;
    return static_cast<int32_t>(n);
}

llama_seq_id pick_seq(const Engine* e, const std::vector<llama_token>& toks) {
    if (static_cast<int32_t>(toks.size()) >= kKeepTokens) return 0;
    const int32_t a = shared_prefix(e->cached[1], toks), b = shared_prefix(e->cached[2], toks);
    if (a >= kMinShared || b >= kMinShared) return a >= b ? 1 : 2;
    return e->used[1] <= e->used[2] ? 1 : 2;
}

struct SamplerGuard {
    llama_sampler* s = nullptr;
    ~SamplerGuard() { if (s) llama_sampler_free(s); }
};

// The most likely token the grammar allows. Testing the whole vocabulary against the grammar costs several times
// more than the model itself, and the most likely token is nearly always allowed: it is tried alone first.
static llama_token pick_token(llama_sampler* grammar, const float* logits, int32_t n_vocab,
                              std::vector<llama_token_data>& all) {
    llama_token best = 0;
    for (llama_token i = 1; i < n_vocab; i++) if (logits[i] > logits[best]) best = i;
    if (!grammar) return best;
    llama_token_data one = {best, logits[best], 0.0f};
    llama_token_data_array single = {&one, 1, -1, false};
    llama_sampler_apply(grammar, &single);
    if (one.logit == -INFINITY) {
        all.resize(static_cast<size_t>(n_vocab));
        for (llama_token i = 0; i < n_vocab; i++) all[i] = {i, logits[i], 0.0f};
        llama_token_data_array array = {all.data(), all.size(), -1, false};
        llama_sampler_apply(grammar, &array);
        best = 0;
        for (llama_token i = 1; i < n_vocab; i++) if (all[i].logit > all[best].logit) best = i;
    }
    llama_sampler_accept(grammar, best);
    return best;
}


}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_personal_assistant_local_NativeBridge_nativeLoad(
        JNIEnv* env, jobject, jbyteArray jpath, jint n_ctx, jint n_threads) {
    Engine* e = nullptr;
    try {
        init_backend();
        if (n_ctx < 256 || n_ctx > 8192) { throw_java(env, "java/lang/IllegalArgumentException", "n_ctx out of range"); return 0; }
        if (n_threads < 1 || n_threads > 16) { throw_java(env, "java/lang/IllegalArgumentException", "n_threads out of range"); return 0; }
        std::string path = to_string(env, jpath);
        auto t0 = Clock::now();
        e = new Engine();

        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0;                      // CPU only in this release
        mp.load_mode = LLAMA_LOAD_MODE_MMAP;      // map the file: pages are reclaimable by the OS
        mp.use_extra_bufts = false;               // no repacked weight copies: they duplicate memory (measure on phone before enabling)
        mp.check_tensors = false;
        e->model = llama_model_load_from_file(path.c_str(), mp);
        if (!e->model) throw std::runtime_error("cannot load model file (corrupt, unsupported or out of memory)");
        e->vocab = llama_model_get_vocab(e->model);

        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = static_cast<uint32_t>(n_ctx);
        cp.n_batch = static_cast<uint32_t>(n_ctx < 512 ? n_ctx : 512);
        cp.n_ubatch = cp.n_batch < 256 ? cp.n_batch : 256;
        cp.n_seq_max = kSeqs;
        cp.kv_unified = true;  // the sequences share the whole of n_ctx
        cp.n_threads = n_threads;
        cp.n_threads_batch = n_threads;
        cp.offload_kqv = false;
        cp.op_offload = false;
        cp.embeddings = false;
        cp.swa_full = true;    // Gemma: without the full window a prompt that was read cannot be used again
        e->ctx = llama_init_from_model(e->model, cp);
        if (!e->ctx) throw std::runtime_error("cannot create context (not enough memory for n_ctx)");
        e->n_ctx = static_cast<int>(llama_n_ctx(e->ctx));
        e->n_batch = static_cast<int>(cp.n_batch);
        llama_set_abort_callback(e->ctx, abort_cb, e);
        e->load_ms = ms_since(t0);
        return reinterpret_cast<jlong>(e);
    } catch (const std::exception& ex) {
        if (e) { if (e->ctx) llama_free(e->ctx); if (e->model) llama_model_free(e->model); delete e; }
        throw_java(env, "java/lang/RuntimeException", ex.what());
    } catch (...) {
        if (e) { if (e->ctx) llama_free(e->ctx); if (e->model) llama_model_free(e->model); delete e; }
        throw_java(env, "java/lang/RuntimeException", "unknown native error while loading");
    }
    return 0;
}

// Applies the chat template stored in the GGUF, appends `assistant_prefix` (e.g. an empty think block
// for Qwen3), tokenizes, decodes the prompt, then samples greedily under an optional GBNF grammar.
JNIEXPORT jbyteArray JNICALL Java_com_personal_assistant_local_NativeBridge_nativeGenerate(
        JNIEnv* env, jobject, jlong handle, jobjectArray jroles, jobjectArray jcontents, jbyteArray jprefix,
        jbyteArray jgrammar, jint max_tokens, jint n_threads, jobject sink) {
    auto* e = reinterpret_cast<Engine*>(handle);
    if (!e || !e->ctx) { throw_java(env, "java/lang/IllegalStateException", "model not loaded"); return nullptr; }
    try {
        e->cancel.store(false);
        e->prompt_total = e->prompt_tokens = e->prompt_ms = e->gen_tokens = e->gen_ms = 0;
        e->stop = kStopEog;

        // --- prompt text from the model's own chat template
        jsize n_msg = env->GetArrayLength(jroles);
        if (n_msg < 1 || n_msg != env->GetArrayLength(jcontents)) throw std::invalid_argument("roles/contents mismatch");
        std::vector<std::string> roles, contents;
        for (jsize i = 0; i < n_msg; i++) {
            auto* r = static_cast<jbyteArray>(env->GetObjectArrayElement(jroles, i));
            auto* c = static_cast<jbyteArray>(env->GetObjectArrayElement(jcontents, i));
            roles.push_back(to_string(env, r));
            contents.push_back(to_string(env, c));
            env->DeleteLocalRef(r);
            env->DeleteLocalRef(c);
        }
        // A single message of role "raw" is a prompt already written out (FunctionGemma and its tools); its
        // answer is made of special tokens, which must appear in the text.
        const bool raw = n_msg == 1 && roles[0] == "raw";
        std::string prompt;
        if (raw) {
            prompt = contents[0];
        } else {
            std::vector<llama_chat_message> msgs(static_cast<size_t>(n_msg));
            size_t total = 0;
            for (size_t i = 0; i < msgs.size(); i++) { msgs[i] = {roles[i].c_str(), contents[i].c_str()}; total += contents[i].size() + roles[i].size(); }
            const char* tmpl = llama_model_chat_template(e->model, nullptr);
            if (!tmpl) throw std::runtime_error("the model has no chat template");
            prompt.assign(total * 2 + 4096, '\0');
            int32_t len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, &prompt[0], static_cast<int32_t>(prompt.size()));
            if (len > static_cast<int32_t>(prompt.size())) {
                prompt.assign(static_cast<size_t>(len) + 16, '\0');
                len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, &prompt[0], static_cast<int32_t>(prompt.size()));
            }
            if (len < 0) throw std::runtime_error("the model's chat template is not supported");
            prompt.resize(static_cast<size_t>(len));
            prompt += to_string(env, jprefix);
        }

        // --- tokenize
        std::vector<llama_token> toks(prompt.size() + 16);
        int32_t nt = llama_tokenize(e->vocab, prompt.data(), static_cast<int32_t>(prompt.size()), toks.data(),
                                    static_cast<int32_t>(toks.size()), llama_vocab_get_add_bos(e->vocab), true);
        if (nt < 0) {
            toks.resize(static_cast<size_t>(-nt));
            nt = llama_tokenize(e->vocab, prompt.data(), static_cast<int32_t>(prompt.size()), toks.data(),
                                static_cast<int32_t>(toks.size()), llama_vocab_get_add_bos(e->vocab), true);
        }
        if (nt <= 0) throw std::runtime_error("tokenization failed");
        toks.resize(static_cast<size_t>(nt));
        if (nt >= e->n_ctx - 8) throw std::length_error("prompt does not fit in the context window");
        int budget = e->n_ctx - nt - 1;
        if (max_tokens > 0 && max_tokens < budget) budget = max_tokens;

        // --- sampler: greedy (temperature 0, same as the phase 7 evaluation), under an optional grammar
        SamplerGuard rules;
        std::string grammar = to_string(env, jgrammar);
        if (!grammar.empty()) {
            rules.s = llama_sampler_init_grammar(e->vocab, grammar.c_str(), "root");
            if (!rules.s) throw std::invalid_argument("invalid GBNF grammar");
        }
        const int32_t n_vocab = llama_vocab_n_tokens(e->vocab);
        std::vector<llama_token_data> candidates;

        llama_set_n_threads(e->ctx, n_threads > 0 ? n_threads : 1, n_threads > 0 ? n_threads : 1);
        // --- keep what the sequence already read of this prompt
        const llama_seq_id seq = pick_seq(e, toks);
        e->used[seq] = ++e->requests;
        std::vector<llama_token>& cached = e->cached[seq];
        int32_t n_past = shared_prefix(cached, toks);
        if (n_past > nt - 1) n_past = nt - 1;  // the last one gives the logits
        cached.resize(static_cast<size_t>(n_past));
        if (!llama_memory_seq_rm(llama_get_memory(e->ctx), seq, n_past, -1)) { forget(e); n_past = 0; }
        ANVO_LOG(ANDROID_LOG_WARN, "prompt: %d tokens, %d already read, sequence %d", nt, n_past, static_cast<int>(seq));

        // The sink also hears about the reading of the prompt: an empty piece after each chunk.
        jmethodID on_piece = nullptr;
        if (sink) {
            jclass sc = env->GetObjectClass(sink);
            on_piece = env->GetMethodID(sc, "onPiece", "([B)Z");
            env->DeleteLocalRef(sc);
            if (!on_piece) throw std::runtime_error("sink has no onPiece([B)Z");
        }

        // --- prompt evaluation in small chunks, so a slow phone still shows that it is moving
        auto t_prompt = Clock::now();
        e->prompt_total = nt;
        const int32_t chunk = e->n_batch < 256 ? e->n_batch : 256;
        bool retried = false;
        // Say how much there is to read before the first chunk, which takes seconds on a slow phone.
        e->prompt_tokens = n_past;
        if (on_piece) {
            jbyteArray none = to_bytes(env, "");
            jboolean go = env->CallBooleanMethod(sink, on_piece, none);
            env->DeleteLocalRef(none);
            if (env->ExceptionCheck() || !go) { e->stop = kStopSink; return to_bytes(env, ""); }
        }
        for (int32_t i = n_past; i < nt; i += chunk) {
            int32_t n = nt - i < chunk ? nt - i : chunk;
            int32_t rc = decode_at(e->ctx, toks.data() + i, n, i, seq, i + n == nt);
            if (rc == 1 && !retried) { retried = true; forget(e); i = -chunk; continue; }  // no room: start over, alone
            if (rc != 0) forget(e);  // a part of the chunk may be in memory
            if (rc == 2 || e->cancel.load()) { e->stop = kStopCancel; e->prompt_tokens = i; e->prompt_ms = ms_since(t_prompt); return to_bytes(env, ""); }
            if (rc != 0) throw std::runtime_error("decode failed during prompt evaluation (code " + std::to_string(rc) + ")");
            cached.insert(cached.end(), toks.begin() + i, toks.begin() + i + n);
            e->prompt_tokens = i + n;
            e->prompt_ms = ms_since(t_prompt);
            if (on_piece) {
                jbyteArray none = to_bytes(env, "");
                jboolean go = env->CallBooleanMethod(sink, on_piece, none);
                env->DeleteLocalRef(none);
                if (env->ExceptionCheck() || !go) { e->stop = kStopSink; return to_bytes(env, ""); }
            }
        }

        // --- generation
        std::string out, pending;
        auto t_gen = Clock::now();
        e->stop = kStopMaxTokens;
        for (int i = 0; i < budget; i++) {
            if (e->cancel.load()) { e->stop = kStopCancel; break; }
            const float* logits = llama_get_logits_ith(e->ctx, -1);
            if (!logits) throw std::runtime_error("no logits after decode");
            llama_token tok = pick_token(rules.s, logits, n_vocab, candidates);
            if (llama_vocab_is_eog(e->vocab, tok)) { e->stop = kStopEog; break; }
            char buf[256];
            int32_t n = llama_token_to_piece(e->vocab, tok, buf, sizeof(buf), 0, raw);
            if (n > 0) { out.append(buf, static_cast<size_t>(n)); pending.append(buf, static_cast<size_t>(n)); }
            e->gen_tokens += 1;
            if (on_piece) {
                size_t ok_len = complete_utf8_prefix(pending);
                if (ok_len > 0) {
                    jbyteArray piece = to_bytes(env, pending.substr(0, ok_len));
                    pending.erase(0, ok_len);
                    jboolean go = env->CallBooleanMethod(sink, on_piece, piece);
                    env->DeleteLocalRef(piece);
                    if (env->ExceptionCheck()) { e->stop = kStopSink; break; }
                    if (!go) { e->stop = kStopSink; break; }
                }
            }
            int32_t rc = decode_at(e->ctx, &tok, 1, nt + i, seq, true);
            if (rc == 1) {  // no room: drop the other sequences and try once more
                for (llama_seq_id other = 0; other < kSeqs; other++) {
                    if (other == seq) continue;
                    llama_memory_seq_rm(llama_get_memory(e->ctx), other, -1, -1);
                    e->cached[other].clear();
                }
                rc = decode_at(e->ctx, &tok, 1, nt + i, seq, true);
            }
            if (rc != 0) forget(e);
            if (rc == 2) { e->stop = kStopCancel; break; }
            if (rc != 0) throw std::runtime_error("decode failed during generation (code " + std::to_string(rc) + ")");
        }
        e->gen_ms = ms_since(t_gen);
        return to_bytes(env, out);
    } catch (const std::bad_alloc&) {
        throw_java(env, "java/lang/OutOfMemoryError", "native allocation failed");
    } catch (const std::length_error& ex) {
        throw_java(env, "java/lang/IllegalArgumentException", ex.what());
    } catch (const std::invalid_argument& ex) {
        throw_java(env, "java/lang/IllegalArgumentException", ex.what());
    } catch (const std::exception& ex) {
        throw_java(env, "java/lang/RuntimeException", ex.what());
    } catch (...) {
        throw_java(env, "java/lang/RuntimeException", "unknown native error while generating");
    }
    return nullptr;
}

JNIEXPORT void JNICALL Java_com_personal_assistant_local_NativeBridge_nativeCancel(JNIEnv*, jobject, jlong handle) {
    if (auto* e = reinterpret_cast<Engine*>(handle)) e->cancel.store(true);
}

// Caller guarantees no generate() is running on this handle (NativeLlama serializes calls).
JNIEXPORT void JNICALL Java_com_personal_assistant_local_NativeBridge_nativeUnload(JNIEnv*, jobject, jlong handle) {
    auto* e = reinterpret_cast<Engine*>(handle);
    if (!e) return;
    if (e->ctx) llama_free(e->ctx);
    if (e->model) llama_model_free(e->model);
    delete e;
}

// {promptTokens, promptMs, generatedTokens, generatedMs, loadMs, stopReason(0 eog,1 max,2 cancel,3 sink), promptTotal}
JNIEXPORT jdoubleArray JNICALL Java_com_personal_assistant_local_NativeBridge_nativeStats(JNIEnv* env, jobject, jlong handle) {
    auto* e = reinterpret_cast<Engine*>(handle);
    jdouble v[7] = {0, 0, 0, 0, 0, 0, 0};
    if (e) { v[0] = e->prompt_tokens; v[1] = e->prompt_ms; v[2] = e->gen_tokens; v[3] = e->gen_ms; v[4] = e->load_ms; v[5] = e->stop; v[6] = e->prompt_total; }
    jdoubleArray a = env->NewDoubleArray(7);
    if (a) env->SetDoubleArrayRegion(a, 0, 7, v);
    return a;
}

// CPU features as seen by ggml (documented in HANDOFF.md; shown on the diagnostics screen).
JNIEXPORT jbyteArray JNICALL Java_com_personal_assistant_local_NativeBridge_nativeSystemInfo(JNIEnv* env, jobject) {
    init_backend();
    const char* s = llama_print_system_info();
    return to_bytes(env, s ? s : "");
}

}  // extern "C"
