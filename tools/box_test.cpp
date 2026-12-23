// Testa a área isolada no PC. Uso: box_test c|py|elf arquivo [stdlib boot.py]
#include "c_runner.h"
#include "py_runner.h"

#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <iterator>

static std::string read(const char * path) {
    std::ifstream f(path);
    return {std::istreambuf_iterator<char>(f), {}};
}

int main(int argc, char ** argv) {
    if (argc < 3) return 2;
    const std::string mode = argv[1], code = read(argv[2]);
    if (mode == "c") run_c(code, [](int status, const std::string & error) {
        fprintf(stderr, "[%d] %s\n", status, error.c_str());
        _Exit(status);
    });
    if (mode == "elf") return puts(build_c(code, argv[3], argv[4]).c_str()), 0;
    PythonJob job;
    job.stdlib = argv[3];
    if (const char * ext = getenv("NOMA_EXT")) job.ext_dir = ext;
    job.boot = read(argv[4]);
    job.code = code;
    job.files["soma.py"] = "def soma(a, b):\n    return a + b\n";
    for (int i = 5; i < argc; ++i) job.wheels.push_back(read(argv[i]));
    fprintf(stderr, "%s\n", run_python(job).c_str());
}
