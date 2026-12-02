#include <jni.h>
#include <string>
#include <sstream>
#include <vector>
#include <chrono>
#include <random>
#include <memory>
#include <cstring>
#include <cstdint>
#include <algorithm>
#include <mutex>
#include <android/log.h>

#if USE_MNN
#include "MNN/llm.hpp"

static std::unique_ptr<MNN::Transformer::Llm> g_kove_llm = nullptr;
static bool g_kove_loaded = false;
static std::mutex g_kove_mutex;

namespace KoveGuard {

struct Transition {
    int8_t paren_delta = 0;
    int8_t min_paren_dip = 0;
    bool end_in_string = false;
    bool has_newline = false;
    bool nl_forbidden = false;
    int8_t nl_req_depth = 0;
    bool has_colon = false;
    bool colon_forbidden = false;
    int8_t colon_req_depth = 0;
    bool bad_rparen_quote = false;
};

struct TokenMeta {
    bool always_ban = false;
    bool ban_at_line_start = false;
    bool starts_with_var_lparen = false;
    bool starts_with_pass = false;
    bool starts_with_quote = false;
    bool starts_with_digit = false;
    bool is_only_spaces = false;
    bool is_stop_token = false;
    Transition from_out;
    Transition from_in;
};

static std::vector<TokenMeta> g_vocab_meta;
static int g_vocab_size = 0;

static bool contains_cjk_or_arabic(const std::string& s) {
    const unsigned char* p = reinterpret_cast<const unsigned char*>(s.data());
    size_t n = s.size();
    for (size_t i = 0; i < n; ) {
        uint32_t cp = 0;
        if (p[i] < 0x80) {
            cp = p[i]; i += 1;
        } else if ((p[i] & 0xE0) == 0xC0 && i + 1 < n) {
            cp = ((p[i] & 0x1F) << 6) | (p[i + 1] & 0x3F); i += 2;
        } else if ((p[i] & 0xF0) == 0xE0 && i + 2 < n) {
            cp = ((p[i] & 0x0F) << 12) | ((p[i + 1] & 0x3F) << 6) | (p[i + 2] & 0x3F); i += 3;
        } else if ((p[i] & 0xF8) == 0xF0 && i + 3 < n) {
            cp = ((p[i] & 0x07) << 18) | ((p[i + 1] & 0x3F) << 12) | ((p[i + 2] & 0x3F) << 6) | (p[i + 3] & 0x3F); i += 4;
        } else {
            i += 1;
            continue;
        }
        if ((cp >= 0x0600 && cp <= 0x109F) ||
            (cp >= 0x2E80 && cp <= 0x9FFF) ||
            (cp >= 0xAC00 && cp <= 0xD7AF) ||
            (cp >= 0xF900 && cp <= 0xFAFF) ||
            (cp >= 0xFF00 && cp <= 0xFFEF)) {
            return true;
        }
    }
    return false;
}

static Transition compute_transition(const std::string& piece, bool start_in_str) {
    Transition t;
    bool in_str = start_in_str;
    int depth = 0;
    int min_dip = 0;
    bool escaped = false;
    char prev_non_str = 0;

    for (size_t i = 0; i < piece.size(); ++i) {
        char c = piece[i];
        if (in_str) {
            if (escaped) {
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '"') {
                in_str = false;
                prev_non_str = '"';
            } else if (c == '\n' || c == '\r') {
                t.has_newline = true;
                t.nl_forbidden = true;
            }
        } else {
            if (c == '"') {
                if (prev_non_str == ')') {
                    t.bad_rparen_quote = true;
                }
                in_str = true;
                escaped = false;
            } else if (c == '(') {
                depth++;
                prev_non_str = '(';
            } else if (c == ')') {
                depth--;
                if (depth < min_dip) min_dip = depth;
                prev_non_str = ')';
            } else if (c == ':') {
                int req = -depth;
                if (t.has_colon && t.colon_req_depth != req) {
                    t.colon_forbidden = true;
                } else if (req < 0 || req > 120) {
                    t.colon_forbidden = true;
                } else {
                    t.has_colon = true;
                    t.colon_req_depth = static_cast<int8_t>(req);
                }
                prev_non_str = ':';
            } else if (c == '\n' || c == '\r') {
                int req = -depth;
                if (t.has_newline && t.nl_req_depth != req) {
                    t.nl_forbidden = true;
                } else if (req < 0 || req > 120) {
                    t.nl_forbidden = true;
                } else {
                    t.has_newline = true;
                    t.nl_req_depth = static_cast<int8_t>(req);
                }
                prev_non_str = '\n';
            } else if (c != ' ' && c != '\t') {
                prev_non_str = c;
            }
        }
    }

    t.paren_delta = static_cast<int8_t>(std::clamp(depth, -120, 120));
    t.min_paren_dip = static_cast<int8_t>(std::clamp(min_dip, -120, 120));
    t.end_in_string = in_str;
    return t;
}

static void init_vocab_if_needed(MNN::Transformer::Llm* llm, int vocab_size) {
    if (g_vocab_size == vocab_size && !g_vocab_meta.empty()) return;

    auto t0 = std::chrono::high_resolution_clock::now();
    g_vocab_meta.assign(vocab_size, TokenMeta{});
    g_vocab_size = vocab_size;

    auto is_id_char = [](char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    };

    for (int id = 0; id < vocab_size; ++id) {
        TokenMeta meta;
        meta.is_stop_token = llm->is_stop(id);

        std::string piece = llm->tokenizer_decode(id);

        if (!meta.is_stop_token) {
            if (piece.find("<|fim_") != std::string::npos ||
                piece.find("<|file_sep|>") != std::string::npos ||
                piece.find("<|im_") != std::string::npos ||
                piece.find("<|endoftext|>") != std::string::npos) {
                meta.always_ban = true;
            } else if (contains_cjk_or_arabic(piece)) {
                meta.always_ban = true;
            }
        }

        size_t first_ns = piece.find_first_not_of(" \t");
        if (first_ns == std::string::npos) {
            meta.is_only_spaces = true;
        } else {
            std::string trimmed = piece.substr(first_ns);
            char c0 = trimmed[0];
            if (c0 == '"') meta.starts_with_quote = true;
            if (c0 >= '0' && c0 <= '9') meta.starts_with_digit = true;
            if (c0 == '@' || c0 == '#' || c0 == ')' || c0 == ',' || c0 == ':' || c0 == '=') {
                meta.ban_at_line_start = true;
            }
            if (trimmed.rfind("class", 0) == 0 ||
                trimmed.rfind("def", 0) == 0 ||
                trimmed.rfind("import", 0) == 0 ||
                trimmed.rfind("return", 0) == 0) {
                meta.ban_at_line_start = true;
            }
            if (trimmed.rfind("pass", 0) == 0 && (trimmed.size() == 4 || !is_id_char(trimmed[4]))) {
                meta.ban_at_line_start = true;
                meta.starts_with_pass = true;
            }
           if (trimmed.rfind("var(", 0) == 0) {
                meta.starts_with_var_lparen = true;
            }
        }

        meta.from_out = compute_transition(piece, false);
        meta.from_in = compute_transition(piece, true);

        g_vocab_meta[id] = meta;
    }

    auto t1 = std::chrono::high_resolution_clock::now();
    auto ms = std::chrono::duration_cast<std::chrono::milliseconds>(t1 - t0).count();
    __android_log_print(ANDROID_LOG_INFO, "KOVE_GUARD", "Vocab table built for %d tokens in %lld ms", vocab_size, ms);
}

struct LineState {
    int paren_depth = 0;
    bool in_string = false;
    bool at_line_start = true;
    char last_non_space = 0;
    int consecutive_digits = 0;
    int last_token_id = -1;
    int same_token_streak = 0;
    std::string current_line;
    std::string last_completed_line;
    int completed_lines = 0;
    bool hit_duplicate_line = false;

    bool ends_with(const char* suffix) const {
        size_t slen = std::strlen(suffix);
        if (current_line.size() < slen) return false;
        return current_line.compare(current_line.size() - slen, slen, suffix) == 0;
    }

    void advance(int token_id, const std::string& piece) {
        if (token_id == last_token_id) {
            same_token_streak++;
        } else {
            last_token_id = token_id;
            same_token_streak = 1;
        }

        bool escaped = false;
        for (char c : piece) {
            if (c == '\n' || c == '\r') {
                std::string trimmed = current_line;
                size_t a = trimmed.find_first_not_of(" \t");
                size_t b = trimmed.find_last_not_of(" \t");
                if (a != std::string::npos) {
                    trimmed = trimmed.substr(a, b - a + 1);
                    if (!trimmed.empty() && trimmed == last_completed_line) {
                        hit_duplicate_line = true;
                    }
                    last_completed_line = trimmed;
                    completed_lines++;
                }
                current_line.clear();
                at_line_start = true;
                last_non_space = 0;
                consecutive_digits = 0;
                paren_depth = 0;
                in_string = false;
                escaped = false;
                continue;
            }

            current_line.push_back(c);
            if (c != ' ' && c != '\t') {
                at_line_start = false;
                last_non_space = c;
            }

            if (in_string) {
                consecutive_digits = 0;
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    in_string = false;
                }
            } else {
                if (c >= '0' && c <= '9') {
                    consecutive_digits++;
                } else {
                    consecutive_digits = 0;
                }
                if (c == '"') {
                    in_string = true;
                    escaped = false;
                } else if (c == '(') {
                    paren_depth++;
                } else if (c == ')') {
                    paren_depth = std::max(0, paren_depth - 1);
                }
            }
        }
    }
};

static bool apply_logit_mask(float* logits, int vocab_size, const LineState& st, int step_idx) {
    const float NEG_INF = -1e9f;

    int raw_top1 = 0;
    float raw_max = logits[0];
    for (int i = 1; i < vocab_size; ++i) {
        if (logits[i] > raw_max) {
            raw_max = logits[i];
            raw_top1 = i;
        }
    }

    bool ban_nested_var = !st.in_string && (
        st.ends_with("var(") ||
        st.ends_with("set_var(") ||
        st.ends_with("change_var(")
    );
    bool ban_quote_after_rparen = (!st.in_string && st.last_non_space == ')');
    bool ban_more_digits = (!st.in_string && st.consecutive_digits >= 6);
    bool ban_pass = !st.in_string;
    bool must_keep_going = (st.paren_depth > 0 || st.in_string || step_idx == 0);

    for (int id = 0; id < vocab_size; ++id) {
        const TokenMeta& m = g_vocab_meta[id];

        if (m.always_ban) {
            logits[id] = NEG_INF;
            continue;
        }

        if (m.is_stop_token) {
            if (must_keep_going) {
                logits[id] = NEG_INF;
            }
            continue;
        }

        if (ban_pass && m.starts_with_pass) {
            logits[id] = NEG_INF;
            continue;
        }

        if (st.at_line_start && m.ban_at_line_start) {
            logits[id] = NEG_INF;
            continue;
        }

        if (ban_nested_var && m.starts_with_var_lparen) {
            logits[id] = NEG_INF;
            continue;
        }

        if (ban_quote_after_rparen && m.starts_with_quote) {
            logits[id] = NEG_INF;
            continue;
        }

        if (ban_more_digits && m.starts_with_digit) {
            logits[id] = NEG_INF;
            continue;
        }

        if (st.same_token_streak >= 3 && id == st.last_token_id && !m.is_only_spaces) {
            logits[id] = NEG_INF;
            continue;
        }

        const Transition& tr = st.in_string ? m.from_in : m.from_out;

        if (st.paren_depth + tr.min_paren_dip < 0) {
            logits[id] = NEG_INF;
            continue;
        }

        if (tr.bad_rparen_quote) {
            logits[id] = NEG_INF;
            continue;
        }

        if (tr.has_newline) {
            if (tr.nl_forbidden || st.paren_depth != tr.nl_req_depth) {
                logits[id] = NEG_INF;
                continue;
            }
        }

        if (tr.has_colon) {
            if (tr.colon_forbidden || st.paren_depth != tr.colon_req_depth) {
                logits[id] = NEG_INF;
                continue;
            }
        }
    }

    return (logits[raw_top1] <= NEG_INF * 0.5f);
}

} // namespace KoveGuard
#endif

static std::string jstring_to_utf8(JNIEnv* env, jstring j_str) {
    if (!j_str) return "";

    jclass string_class = env->FindClass("java/lang/String");
    jmethodID get_bytes_method = env->GetMethodID(string_class, "getBytes", "(Ljava/lang/String;)[B");
    jstring utf8_charset = env->NewStringUTF("UTF-8");

    auto byte_array = (jbyteArray)env->CallObjectMethod(j_str, get_bytes_method, utf8_charset);
    jsize len = env->GetArrayLength(byte_array);
    jbyte* bytes = env->GetByteArrayElements(byte_array, nullptr);

    std::string result(reinterpret_cast<char*>(bytes), len);

    env->ReleaseByteArrayElements(byte_array, bytes, JNI_ABORT);
    env->DeleteLocalRef(utf8_charset);
    env->DeleteLocalRef(byte_array);
    env->DeleteLocalRef(string_class);

    return result;
}

static jstring utf8_to_jstring(JNIEnv* env, const std::string& str) {
    jbyteArray byte_array = env->NewByteArray(static_cast<jsize>(str.size()));
    if (!str.empty()) {
        env->SetByteArrayRegion(byte_array, 0, static_cast<jsize>(str.size()),
                                reinterpret_cast<const jbyte*>(str.data()));
    }
    jclass string_class = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(string_class, "<init>", "([BLjava/lang/String;)V");
    jstring utf8_charset = env->NewStringUTF("UTF-8");

    auto result = (jstring)env->NewObject(string_class, ctor, byte_array, utf8_charset);

    env->DeleteLocalRef(utf8_charset);
    env->DeleteLocalRef(byte_array);
    env->DeleteLocalRef(string_class);
    return result;
}

extern "C" {

JNIEXPORT jboolean JNICALL
Java_org_catrobat_catroid_ai_KoveManager_nativeInitKove(JNIEnv* env, jclass, jstring j_model_path) {
#if USE_MNN
    std::lock_guard<std::mutex> lock(g_kove_mutex);
    if (g_kove_loaded) {
        __android_log_print(ANDROID_LOG_INFO, "KOVE_NATIVE", "Kove is already initialized.");
        return JNI_TRUE;
    }

    std::string model_path = jstring_to_utf8(env, j_model_path);
    if (model_path.empty()) {
        __android_log_print(ANDROID_LOG_ERROR, "KOVE_NATIVE", "Failed to convert model path.");
        return JNI_FALSE;
    }

    std::string config_path = model_path + "/config.json";
    __android_log_print(ANDROID_LOG_INFO, "KOVE_NATIVE", "Kove JNI started with config: %s", config_path.c_str());

    try {
        g_kove_llm.reset(MNN::Transformer::Llm::createLLM(config_path));
        if (!g_kove_llm) {
            __android_log_print(ANDROID_LOG_ERROR, "KOVE_NATIVE", "MNN Llm::createLLM returned nullptr!");
            return JNI_FALSE;
        }

        auto start_load = std::chrono::high_resolution_clock::now();
        g_kove_llm->load();
        auto end_load = std::chrono::high_resolution_clock::now();
        auto load_duration = std::chrono::duration_cast<std::chrono::milliseconds>(end_load - start_load).count();
        __android_log_print(ANDROID_LOG_INFO, "KOVE_BENCHMARK", "[SUCCESS] Kove weights loaded in %lld ms!", load_duration);

        g_kove_loaded = true;
    } catch (const std::exception& e) {
        __android_log_print(ANDROID_LOG_ERROR, "KOVE_NATIVE", "Exception during Kove JNI init: %s", e.what());
        g_kove_loaded = false;
        g_kove_llm.reset();
    } catch (...) {
        __android_log_print(ANDROID_LOG_ERROR, "KOVE_NATIVE", "Unknown error during Kove JNI init.");
        g_kove_loaded = false;
        g_kove_llm.reset();
    }

    return g_kove_loaded ? JNI_TRUE : JNI_FALSE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jstring JNICALL
Java_org_catrobat_catroid_ai_KoveManager_nativeCompleteKove(JNIEnv* env, jclass, jstring j_prompt, jfloat j_temperature) {
#if USE_MNN
    std::lock_guard<std::mutex> lock(g_kove_mutex);
    if (!g_kove_loaded || !g_kove_llm) {
        return utf8_to_jstring(env, "ERROR: Model not initialized");
    }

    std::string prompt = jstring_to_utf8(env, j_prompt);
    if (prompt.empty()) {
        return utf8_to_jstring(env, "ERROR: Empty or corrupted prompt");
    }

    try {
        auto t_start = std::chrono::high_resolution_clock::now();
        g_kove_llm->reset();

        float temp = static_cast<float>(j_temperature);
        unsigned int random_seed = std::random_device{}();

        std::string config_json;
        if (temp > 0.05f) {
            float top_p_val = (temp > 0.4f) ? 0.98f : 0.90f;
            int top_k_val = (temp > 0.4f) ? 15 : 40;
            float rep_penalty = (temp > 0.4f) ? 1.25f : 1.15f;

            config_json = "{"
                "\"temperature\":" + std::to_string(temp) + ","
                "\"top_k\":" + std::to_string(top_k_val) + ","
                "\"top_p\":" + std::to_string(top_p_val) + ","
                "\"repetition_penalty\":" + std::to_string(rep_penalty) + ","
                "\"sampler_type\":\"mixed\","
                "\"seed\":" + std::to_string(random_seed) +
            "}";
        } else {
            config_json = "{\"sampler_type\":\"greedy\"}";
        }

        g_kove_llm->set_config(config_json);
        g_kove_llm->generate_init(nullptr, nullptr);

        std::vector<int> input_ids = g_kove_llm->tokenizer_encode(prompt);
        if (input_ids.empty()) {
            return utf8_to_jstring(env, "ERROR: Empty tokenized prompt");
        }

        auto* ctx = const_cast<MNN::Transformer::LlmContext*>(g_kove_llm->getContext());
        if (ctx) {
            ctx->prompt_len = static_cast<int>(input_ids.size());
            ctx->history_tokens = input_ids;
            ctx->output_tokens.clear();
        }

        // Prefill
        MNN::Express::VARP logits = g_kove_llm->forward(input_ids, true);
        if (logits.get() == nullptr || logits->getInfo() == nullptr) {
            __android_log_print(ANDROID_LOG_WARN, "KOVE_GUARD", "forward() returned null, falling back to response()");
            g_kove_llm->reset();
            std::stringstream fallback_buf;
            g_kove_llm->response(prompt, &fallback_buf, nullptr, 96);
            return utf8_to_jstring(env, fallback_buf.str());
        }

        auto t_prefill = std::chrono::high_resolution_clock::now();

        const int MAX_NEW_TOKENS = 128;
        const int MAX_COMPLETED_LINES = 6;
        KoveGuard::LineState state;
        std::string response;
        int blocked_top1_count = 0;
        int gen_tokens = 0;

        for (int step = 0; step < MAX_NEW_TOKENS; ++step) {
            if (logits.get() == nullptr || logits->getInfo() == nullptr) break;

            MNN::Express::VARP float_logits = logits;
            auto info = float_logits->getInfo();
            if (info->type != halide_type_of<float>()) {
                float_logits = MNN::Express::_Cast<float>(float_logits);
                if (float_logits.get() == nullptr) break;
                info = float_logits->getInfo();
            }
            if (info == nullptr || info->size == 0) break;

            const float* raw_ptr = float_logits->readMap<float>();
            if (!raw_ptr) break;

            int vocab_size = (!info->dim.empty()) ? info->dim.back() : static_cast<int>(info->size);
            int total_size = static_cast<int>(info->size);
            int offset = std::max(0, total_size - vocab_size);

            KoveGuard::init_vocab_if_needed(g_kove_llm.get(), vocab_size);

            MNN::Express::VARP masked = MNN::Express::_Input({1, 1, vocab_size}, MNN::Express::NCHW, halide_type_of<float>());
            float* dst = masked->writeMap<float>();
            std::memcpy(dst, raw_ptr + offset, static_cast<size_t>(vocab_size) * sizeof(float));

            if (KoveGuard::apply_logit_mask(dst, vocab_size, state, step)) {
                blocked_top1_count++;
            }
            masked->unMap();

            int next_token = g_kove_llm->sample(masked, 0, vocab_size);
            if (g_kove_llm->is_stop(next_token)) {
                break;
            }

            gen_tokens++;
            if (ctx) {
                ctx->current_token = next_token;
                ctx->output_tokens.push_back(next_token);
                ctx->history_tokens.push_back(next_token);
            }

            std::string piece = g_kove_llm->tokenizer_decode(next_token);
            response += piece;
            state.advance(next_token, piece);

            if (state.hit_duplicate_line || (state.completed_lines >= MAX_COMPLETED_LINES && state.at_line_start)) {
                break;
            }

            logits = g_kove_llm->forward({next_token}, false);
        }

        auto t_end = std::chrono::high_resolution_clock::now();
        auto prefill_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t_prefill - t_start).count();
        auto decode_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t_end - t_prefill).count();

        __android_log_print(
            ANDROID_LOG_INFO, "KOVE_GUARD",
            "Done: %d tokens (prompt=%zu, prefill=%lldms, decode=%lldms), blocked_top1=%d, lines=%d",
            gen_tokens, input_ids.size(), prefill_ms, decode_ms, blocked_top1_count, state.completed_lines
        );

        return utf8_to_jstring(env, response);
    } catch (const std::exception& e) {
        __android_log_print(ANDROID_LOG_ERROR, "KOVE_NATIVE", "Exception during Kove completion: %s", e.what());
        return utf8_to_jstring(env, "ERROR: Exception during inference");
    }
#else
    return utf8_to_jstring(env, "ERROR: MNN not enabled");
#endif
}

} // extern "C"