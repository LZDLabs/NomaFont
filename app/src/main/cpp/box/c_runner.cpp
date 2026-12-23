#include "c_runner.h"

#include "libtcc.h"

#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <set>
#include <sstream>

static const char kPrelude[] =
#include "prelude.h"
    ;
// Funções de apoio que o TCC espera encontrar (long double no ARM, va_arg no x86).
static const char kSupport[] =
#include "tcc_support.inc"
    ;

extern "C" void noma_link_process(TCCState * s);

static Finish g_finish;

static void end_program(int code) {
    fflush(stdout);
    g_finish(code, code ? "O programa terminou com o código " + std::to_string(code) + "." : "");
}
static void on_abort() { fflush(stdout); g_finish(134, "O programa chamou abort()."); }
static void on_assert(const char * expr, const char * func, int line) {
    fflush(stdout);
    g_finish(134, "assert falhou na linha " + std::to_string(line) + ", em " + func + ": " + expr);
}
static int * errno_address() { return &errno; }

// Todas as declarações padrão já vêm no prelúdio, então os #include conhecidos viram linhas vazias
// (vazias, e não apagadas, para os erros apontarem a linha certa).
static std::string prepare(const std::string & source) {
    static const std::set<std::string> known{
        "stdio.h", "stdlib.h", "string.h", "strings.h", "math.h", "ctype.h", "time.h", "stdint.h", "inttypes.h", "limits.h",
        "errno.h", "assert.h", "unistd.h", "locale.h", "sys/time.h", "sys/types.h", "stdbool.h", "stddef.h", "stdarg.h", "float.h"};
    std::string out = kPrelude;
    std::istringstream lines(source);
    for (std::string line; std::getline(lines, line);) {
        const size_t hash = line.find_first_not_of(" \t"), open = line.find('<'), close = line.find('>');
        const bool skip = hash != std::string::npos && line[hash] == '#' && line.find("include") != std::string::npos &&
            open != std::string::npos && close != std::string::npos && close > open && known.count(line.substr(open + 1, close - open - 1));
        out += (skip ? "" : line) + "\n";
    }
    return out;
}

static TCCState * compile(const std::string & source, int type, const std::string & options, std::string & errors) {
    TCCState * s = tcc_new();
    if (!s) return nullptr;
    tcc_set_error_func(s, &errors, [](void * out, const char * msg) {
        auto & e = *static_cast<std::string *>(out);
        if (e.size() < 2000) e += std::string(msg) + "\n";
    });
    tcc_set_options(s, options.c_str());
    tcc_set_output_type(s, type);
    if (tcc_compile_string(s, prepare(source).c_str()) != 0) {
        tcc_delete(s);
        return nullptr;
    }
    if (tcc_compile_string(s, kSupport) != 0) {
        tcc_delete(s);
        return nullptr;
    }
    return s;
}

void run_c(const std::string & source, Finish finish) {
    g_finish = finish;
    std::string errors;
    TCCState * s = compile(source, TCC_OUTPUT_MEMORY, "-nostdlib -nostdinc", errors);
    if (!s) finish(1, "Erro de compilação:\n" + errors);
    tcc_add_symbol(s, "exit", (void *) end_program);
    tcc_add_symbol(s, "abort", (void *) on_abort);
    tcc_add_symbol(s, "__noma_assert", (void *) on_assert);
    tcc_add_symbol(s, "__errno", (void *) errno_address);
    noma_link_process(s);
    if (tcc_relocate(s) < 0) finish(1, "Erro ao ligar o programa:\n" + errors);
    auto entry = (int (*)(int, char **)) tcc_get_symbol(s, "main");
    if (!entry) finish(1, "O programa não tem a função main.");
    char name[] = "programa";
    char * argv[] = {name, nullptr};
    end_program(entry(1, argv));
    abort();
}

std::string build_c(const std::string & source, const std::string & crt_dir, const std::string & out) {
    std::string errors;
    const std::string shim = source +
        "\n#undef assert\nvoid __noma_assert(const char *e, const char *f, int l)"
        "{ fprintf(stderr, \"assert falhou na linha %d, em %s: %s\\n\", l, f, e); abort(); }\n";
    TCCState * s = compile(shim, TCC_OUTPUT_EXE, "-nostdinc -B" + crt_dir + " -L/system/lib64", errors);
    if (!s) return errors;
    tcc_add_library(s, "m");
    const int failed = tcc_output_file(s, out.c_str());
    tcc_delete(s);
    return failed ? (errors.empty() ? "não foi possível gerar o binário" : errors) : "";
}
