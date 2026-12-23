#pragma once
#include <string>

// Chamado quando o programa termina; não volta.
using Finish = void (*)(int code, const std::string & error);

// Compila para código de máquina na memória e executa. Os erros do compilador chegam por finish.
[[noreturn]] void run_c(const std::string & source, Finish finish);

// Gera um executável ELF para Android. crt_dir tem os arquivos de início e os cabeçalhos do TCC.
std::string build_c(const std::string & source, const std::string & crt_dir, const std::string & out);
