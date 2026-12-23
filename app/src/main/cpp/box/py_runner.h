#pragma once
#include <map>
#include <string>
#include <vector>

struct PythonJob {
    std::string stdlib;   // pasta ou caminho dentro de um zip
    std::string ext_dir;  // pasta dos módulos em C; vazio usa os do próprio stdlib
    std::string boot;     // conteúdo de boot.py
    std::string code;
    std::map<std::string, std::string> files;
    std::vector<std::string> wheels;
};

// Executa e devolve o resultado em JSON (veja _run em boot.py). Só pode ser chamado uma vez por processo.
std::string run_python(const PythonJob & job);
