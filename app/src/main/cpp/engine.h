#pragma once
#include "llama.h"

#include <atomic>
#include <functional>
#include <string>
#include <vector>

struct Message {
    std::string role;
    std::string content;
};

// Uma instância por modelo. load() e generate() devem rodar na mesma thread; stop() pode vir de qualquer uma.
class Engine {
public:
    // Recebe só UTF-8 completo; thinking diz se é raciocínio ou resposta. Devolver false interrompe.
    using OnText = std::function<bool(const std::string & text, bool thinking)>;

    ~Engine();
    bool load(const std::string & path, int n_ctx, int n_threads);
    // messages[0] é a instrução de sistema e nunca é descartada. Devolve false em caso de erro.
    // think é o limite de tokens de raciocínio; 0 responde direto.
    bool generate(const std::vector<Message> & messages, int max_new, int think, const OnText & on_text);
    // Processa a instrução de sistema antes da primeira pergunta, para a primeira resposta sair mais rápido.
    bool prime(const std::string & system);
    void stop() { stop_ = true; }
    void clear_stop() { stop_ = false; }

private:
    void append(std::vector<llama_token> & out, const std::string & text, bool special) const;
    std::vector<llama_token> render(const Message & message) const;
    std::vector<llama_token> build_prompt(const std::vector<Message> & messages, int budget);
    bool decode(const std::vector<llama_token> & tokens, size_t from);
    size_t rewind(const std::vector<llama_token> & prompt);
    void save_checkpoint();

    llama_model * model_ = nullptr;
    llama_context * ctx_ = nullptr;
    llama_sampler * sampler_ = nullptr;
    llama_batch_ext * batch_ = nullptr;
    const llama_vocab * vocab_ = nullptr;
    std::vector<llama_token> cached_;  // o que já está na memória do contexto
    std::atomic<bool> stop_{false};

    // Formato de conversa do modelo.
    std::string open_, close_, assistant_, answer_prefix_, think_prefix_, think_close_, think_cut_;
    llama_token think_end_ = LLAMA_TOKEN_NULL;

    // Modelos recorrentes (Qwen3.5) não voltam atrás; o ponto salvo evita reler a conversa inteira.
    std::vector<uint8_t> checkpoint_;
    size_t checkpoint_pos_ = 0;
    size_t first_ = 1;  // primeira mensagem ainda dentro da janela
    size_t last_count_ = 0;
};
