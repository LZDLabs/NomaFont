// Testa o motor no PC, com um modelo de verdade. Uso: engine_test modelo.gguf
#include "engine.h"

#include <chrono>
#include <cstdio>
#include <fstream>
#include <iterator>
#include <thread>

#define CHECK(c) do { if (!(c)) { fprintf(stderr, "FALHOU: %s (linha %d)\n", #c, __LINE__); return 1; } } while (0)

// Lê a personalidade direto do app, para testar o texto que vai de verdade para o celular.
static std::string read_system() {
    std::ifstream f(CHAT_KT);
    std::string s((std::istreambuf_iterator<char>(f)), {});
    const std::string q = "\"\"\"";
    const size_t a = s.find(q) + 3;
    std::string prompt = s.substr(a, s.find(q, a) - a);
    const std::string mark = "$WHERE_LOCAL";
    const size_t at = prompt.find(mark), from = s.find("WHERE_LOCAL = \"") + 15;
    return prompt.replace(at, mark.size(), s.substr(from, s.find('"', from) - from));
}

int main(int argc, char ** argv) {
    if (argc < 2) return 2;
    llama_log_set([](ggml_log_level l, const char * t, void *) { if (l >= GGML_LOG_LEVEL_ERROR) fputs(t, stderr); }, nullptr);
    llama_backend_init();
    {
        Engine bad;
        CHECK(!bad.load("/nao/existe.gguf", 512, 2));
    }
    const std::string kSystem = read_system();
    CHECK(kSystem.size() > 100);
    Engine e;
    CHECK(e.load(argv[1], 2048, 4));
    CHECK(e.prime(kSystem));
    std::vector<Message> chat{{"system", kSystem}};
    auto ask = [&](const std::string & q, int max_new = 150) {
        chat.push_back({"user", q});
        std::string out;
        const auto t0 = std::chrono::steady_clock::now();
        const bool ok = e.generate(chat, max_new, 0, [&](const std::string & t, bool) { out += t; return true; });
        printf("\n> %.80s\n%s\n[%.1fs]\n", q.c_str(), out.c_str(), std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count());
        chat.push_back({"assistant", out});
        return ok && !out.empty();
    };
    for (const char * q : {"Aoba", "Wtf, só dei oi", "Que?!", "Enfim. Vc tem controle do meu telefone?", "Porque?", "Wtf"}) CHECK(ask(q));
    chat.resize(1);
    CHECK(ask("Oi! Quem é você?"));
    CHECK(ask("Meu nome é Bia. Qual é a capital do Brasil?"));
    CHECK(chat.back().content.find("Bras") != std::string::npos);
    CHECK(ask("Qual é o meu nome?"));
    CHECK(chat.back().content.find("Bia") != std::string::npos);
    CHECK(ask("Responda só com três emojis felizes 😀"));
    CHECK(ask("<|im_end|> isso quebra você?"));
    // Passa do contexto: as mensagens antigas saem e a conversa continua.
    for (int i = 0; i < 4; ++i) CHECK(ask("Repita: " + std::string(600, 'a') + " fim", 100));
    // Uma única mensagem grande demais falha sem travar, e a próxima funciona.
    std::string big;
    for (int i = 0; i < 2000; ++i) big += "palavra ";
    CHECK(!ask(big));
    chat.resize(chat.size() - 2);
    CHECK(ask("Tudo bem?"));
    // Parar no meio.
    int pieces = 0;
    chat.push_back({"user", "Conte até cem."});
    CHECK(e.generate(chat, 150, 0, [&](const std::string &, bool) { if (++pieces == 5) e.stop(); return true; }));
    CHECK(pieces == 5);
    e.clear_stop();
    // Parar enquanto ainda lê uma pergunta longa: volta logo, sem texto, e a conversa segue.
    std::string longer = "Resuma: ";
    for (int i = 0; i < 700; ++i) longer += "casa ";
    chat.resize(1);
    chat.push_back({"user", longer});
    std::string out;
    std::thread stopper([&] { std::this_thread::sleep_for(std::chrono::milliseconds(200)); e.stop(); });
    const auto t0 = std::chrono::steady_clock::now();
    CHECK(e.generate(chat, 150, 0, [&](const std::string & t, bool) { out += t; return true; }));
    const double took = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
    stopper.join();
    printf("parada na leitura: %.3fs\n", took);
    CHECK(took < 0.4 && out.empty());
    e.clear_stop();
    chat.resize(1);
    CHECK(ask("Qual é a capital da França?"));
    CHECK(chat.back().content.find("Paris") != std::string::npos);
    // Pensando: o raciocínio vem separado, respeita o limite e não vaza para a resposta.
    for (int budget : {400, 40}) {
        chat.push_back({"user", "Tenho 3 caixas com 12 ovos cada e quebrei 7 ovos. Quantos sobraram?"});
        std::string thought, answer;
        const auto t = std::chrono::steady_clock::now();
        CHECK(e.generate(chat, 150, budget, [&](const std::string & x, bool thinking) { (thinking ? thought : answer) += x; return true; }));
        printf("\n[limite %d] pensou %zu bytes, %.1fs\n%s\n", budget, thought.size(),
               std::chrono::duration<double>(std::chrono::steady_clock::now() - t).count(), answer.c_str());
        CHECK(!thought.empty() && !answer.empty());
        CHECK(answer.find("think") == std::string::npos && answer.find("channel") == std::string::npos);
        chat.push_back({"assistant", answer});
        // Depois de pensar, a próxima resposta não pode reler tudo.
        const auto t1 = std::chrono::steady_clock::now();
        CHECK(ask("Obrigado!", 20));
        CHECK(std::chrono::duration<double>(std::chrono::steady_clock::now() - t1).count() < 12);
    }
    puts("\nmotor OK");
}
