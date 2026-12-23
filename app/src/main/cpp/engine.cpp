#include "engine.h"

#include <algorithm>

static constexpr int kBatch = 128;

// Quantos bytes do início formam UTF-8 completo (um emoji pode vir dividido em vários tokens).
static size_t complete_utf8(const std::string & s) {
    size_t i = s.size(), back = 0;
    while (i > 0 && back < 4) {
        const unsigned char c = s[--i];
        ++back;
        if ((c & 0xC0) == 0x80) continue;
        const size_t need = c < 0x80 ? 1 : (c >> 5) == 6 ? 2 : (c >> 4) == 14 ? 3 : (c >> 3) == 30 ? 4 : 1;
        return back >= need ? s.size() : i;
    }
    return s.size();
}

Engine::~Engine() {
    if (batch_) llama_batch_ext_free(batch_);
    if (sampler_) llama_sampler_free(sampler_);
    if (ctx_) llama_free(ctx_);
    if (model_) llama_model_free(model_);
}

bool Engine::load(const std::string & path, int n_ctx, int n_threads) {
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    model_ = llama_model_load_from_file(path.c_str(), mp);
    if (!model_) return false;
    vocab_ = llama_model_get_vocab(model_);

    char arch[64] = "";
    llama_model_meta_val_str(model_, "general.architecture", arch, sizeof(arch));
    if (std::string(arch) == "gemma4") {
        open_ = "<|turn>", close_ = "<turn|>", assistant_ = "model";
    } else {  // ChatML, usado pelos modelos Qwen
        open_ = "<|im_start|>", close_ = "<|im_end|>", assistant_ = "assistant";
        // O Qwen3.5 "pensa em voz alta" antes de responder; o bloco vazio desliga isso.
        if (std::string(arch) == "qwen35") answer_prefix_ = "<think>\n\n</think>\n\n";
    }

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = n_ctx;
    cp.n_batch = kBatch;
    cp.n_ubatch = kBatch;
    cp.n_threads = n_threads;
    cp.n_threads_batch = n_threads;
    ctx_ = llama_init_from_model(model_, cp);
    if (!ctx_) return false;
    batch_ = llama_batch_ext_init(ctx_);
    // Interrompe no meio da conta, para o botão Parar responder na hora mesmo em celular lento.
    llama_set_abort_callback(ctx_, [](void * stop) { return static_cast<std::atomic<bool> *>(stop)->load(); }, &stop_);

    sampler_ = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler_, llama_sampler_init_top_k(20));
    llama_sampler_chain_add(sampler_, llama_sampler_init_penalties(llama_vocab_n_tokens(vocab_), 64, 1.05f, 0.0f, 0.0f));
    llama_sampler_chain_add(sampler_, llama_sampler_init_top_p(0.8f, 1));
    llama_sampler_chain_add(sampler_, llama_sampler_init_temp(0.6f));
    llama_sampler_chain_add(sampler_, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    return batch_ && sampler_;
}

void Engine::append(std::vector<llama_token> & out, const std::string & text, bool special) const {
    if (text.empty()) return;
    const int n = -llama_tokenize(vocab_, text.data(), text.size(), nullptr, 0, false, special);
    if (n <= 0) return;
    const size_t at = out.size();
    out.resize(at + n);
    llama_tokenize(vocab_, text.data(), text.size(), out.data() + at, n, false, special);
}

// O conteúdo é tokenizado sem tokens especiais, então digitar "<|im_end|>" no chat não quebra a conversa.
std::vector<llama_token> Engine::render(const Message & m) const {
    std::vector<llama_token> t;
    const bool answer = m.role == "assistant";
    append(t, open_ + (answer ? assistant_ + "\n" + answer_prefix_ : m.role + "\n"), true);
    append(t, m.content, false);
    append(t, close_ + "\n", true);
    return t;
}

std::vector<llama_token> Engine::build_prompt(const std::vector<Message> & messages, int budget) {
    std::vector<std::vector<llama_token>> parts;
    for (const auto & m : messages) parts.push_back(render(m));
    if (llama_vocab_get_add_bos(vocab_)) parts[0].insert(parts[0].begin(), llama_vocab_bos(vocab_));
    std::vector<llama_token> tail;
    append(tail, open_ + assistant_ + "\n" + answer_prefix_, true);

    // A janela só anda quando enche, e aí anda bastante (metade): andar um pouco a cada pergunta
    // obrigaria a reler a conversa inteira sempre.
    if (messages.size() < last_count_) first_ = 1;
    last_count_ = messages.size();
    const int fixed = parts[0].size() + tail.size();
    int used = fixed;
    for (size_t i = first_; i < parts.size(); ++i) used += parts[i].size();
    if (used > budget) {
        first_ = parts.size();
        used = fixed;
        for (size_t i = parts.size(); i-- > 1;) {
            used += parts[i].size();
            if (used > budget || (used > budget / 2 && first_ < parts.size())) break;
            if (messages[i].role == "user") first_ = i;  // a janela sempre começa numa fala do usuário
        }
        if (first_ == parts.size()) {  // nem a última mensagem cabe
            first_ = 1;
            return {};
        }
    }

    std::vector<llama_token> out = parts[0];
    for (size_t i = first_; i < parts.size(); ++i) out.insert(out.end(), parts[i].begin(), parts[i].end());
    out.insert(out.end(), tail.begin(), tail.end());
    return out;
}

bool Engine::prime(const std::string & system) {
    if (!cached_.empty()) return true;
    std::vector<llama_token> tokens = render({"system", system});
    if (llama_vocab_get_add_bos(vocab_)) tokens.insert(tokens.begin(), llama_vocab_bos(vocab_));
    return tokens.size() < llama_n_ctx(ctx_) && decode(tokens, 0);
}

// Processa tokens[from..] e mantém cached_ igual ao que o contexto tem de fato.
bool Engine::decode(const std::vector<llama_token> & tokens, size_t from) {
    for (size_t i = from; i < tokens.size() && !stop_;) {
        const size_t end = std::min(tokens.size(), i + kBatch);
        llama_batch_ext_clear(batch_);
        for (size_t j = i; j < end; ++j) {
            const int32_t idx = llama_batch_ext_add_token(batch_, 0, tokens[j]);
            if (idx < 0) return false;
            const llama_pos pos = cached_.size() + (j - i);
            llama_batch_ext_set_pos(batch_, idx, &pos);
            if (j + 1 == tokens.size()) llama_batch_ext_set_output_logits(batch_, idx, true);
        }
        const int32_t status = llama_process(ctx_, LLAMA_PROCESS_TYPE_DECODE, batch_);
        if (status == 2) {  // interrompido: descarta o que entrou pela metade
            if (!llama_memory_seq_rm(llama_get_memory(ctx_), 0, cached_.size(), -1)) {
                llama_memory_clear(llama_get_memory(ctx_), true);
                cached_.clear();
            }
            return true;
        }
        if (status != 0) return false;
        cached_.insert(cached_.end(), tokens.begin() + i, tokens.begin() + end);
        i = end;
    }
    return true;
}

bool Engine::generate(const std::vector<Message> & messages, int max_new, const OnText & on_text) {
    if (!ctx_ || messages.size() < 2) return false;
    const std::vector<llama_token> prompt = build_prompt(messages, (int) llama_n_ctx(ctx_) - max_new);
    if (prompt.empty()) return false;

    // Reaproveita o começo que não mudou. O último token sempre roda de novo para gerar os logits.
    size_t keep = 0;
    while (keep < cached_.size() && keep + 1 < prompt.size() && cached_[keep] == prompt[keep]) ++keep;
    if (!llama_memory_seq_rm(llama_get_memory(ctx_), 0, keep, -1)) {
        llama_memory_clear(llama_get_memory(ctx_), true);
        keep = 0;
    }
    cached_.resize(keep);
    llama_sampler_reset(sampler_);

    auto fail = [&] {
        llama_memory_clear(llama_get_memory(ctx_), true);
        cached_.clear();
        return false;
    };
    if (!decode(prompt, keep)) return fail();

    std::string pending;
    for (int i = 0; i < max_new && !stop_; ++i) {
        const llama_token token = llama_sampler_sample(sampler_, ctx_, -1);
        if (llama_vocab_is_eog(vocab_, token)) break;
        char buf[256];
        const int n = llama_token_to_piece(vocab_, token, buf, sizeof(buf), 0, false);
        if (n > 0) pending.append(buf, n);
        const size_t ready = complete_utf8(pending);
        if (ready > 0) {
            if (!on_text(pending.substr(0, ready))) break;
            pending.erase(0, ready);
        }
        if (!decode({token}, 0)) return fail();
    }
    return true;
}
