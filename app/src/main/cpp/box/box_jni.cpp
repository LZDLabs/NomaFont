#include "c_runner.h"
#include "py_runner.h"

#include <jni.h>
#include <signal.h>
#include <unistd.h>

#include <cstdio>
#include <cstdlib>

static int g_result_fd = -1;

static void send(const std::string & json) {
    for (size_t at = 0; at < json.size();) {
        const ssize_t n = write(g_result_fd, json.data() + at, json.size() - at);
        if (n <= 0) break;
        at += n;
    }
}

static std::string quote(const std::string & text) {
    std::string out = "\"";
    for (const unsigned char c : text) {
        char hex[8];
        if (c == '"' || c == '\\') out += '\\', out += c;
        else if (c < 0x20) snprintf(hex, sizeof(hex), "\\u%04x", c), out += hex;
        else out += c;
    }
    return out + "\"";
}

static void finish(int code, const std::string & error) {
    send("{\"code\":" + std::to_string(code) + ",\"error\":" + quote(error) + "}");
    _exit(0);
}

// Só funções seguras dentro de um tratador de sinal: mensagens prontas e write().
static void on_crash(int signal) {
    const char * text = signal == SIGFPE ? "{\"code\":136,\"error\":\"O programa travou: divisão por zero.\"}"
        : signal == SIGABRT ? "{\"code\":134,\"error\":\"O programa foi abortado (memória corrompida?).\"}"
                            : "{\"code\":139,\"error\":\"O programa travou: acesso inválido à memória ou recursão sem fim.\"}";
    size_t n = 0;
    while (text[n]) ++n;
    write(g_result_fd, text, n);
    _exit(0);
}

static std::string bytes(JNIEnv * env, jobject array) {
    auto a = (jbyteArray) array;
    std::string s(env->GetArrayLength(a), '\0');
    env->GetByteArrayRegion(a, 0, s.size(), reinterpret_cast<jbyte *>(s.data()));
    env->DeleteLocalRef(array);
    return s;
}

// Roda dentro do processo isolado e termina o processo no fim. args: linguagem, código, boot.py, stdlib, pasta dos módulos.
extern "C" JNIEXPORT void JNICALL
Java_dev_lzlabs_noma_NativeBox_run(JNIEnv * env, jobject, jobjectArray args, jobjectArray files, jobjectArray wheels, jint out, jint result) {
    g_result_fd = result;
    dup2(out, STDOUT_FILENO);
    dup2(out, STDERR_FILENO);
    close(out);
    setvbuf(stdout, nullptr, _IOLBF, 4096);

    static char stack[64 * 1024];
    stack_t alternate{};
    alternate.ss_sp = stack;
    alternate.ss_size = sizeof(stack);
    sigaltstack(&alternate, nullptr);
    struct sigaction action {};
    action.sa_handler = on_crash;
    action.sa_flags = SA_ONSTACK;
    for (int s : {SIGSEGV, SIGBUS, SIGFPE, SIGILL, SIGABRT}) sigaction(s, &action, nullptr);

    auto arg = [&](int i) { return bytes(env, env->GetObjectArrayElement(args, i)); };
    const std::string code = arg(1);
    if (arg(0) == "c") run_c(code, finish);

    PythonJob job;
    job.code = code;
    job.boot = arg(2);
    job.stdlib = arg(3);
    job.ext_dir = arg(4);
    for (jsize i = 0; i + 1 < env->GetArrayLength(files); i += 2) {
        const std::string name = bytes(env, env->GetObjectArrayElement(files, i));
        job.files[name] = bytes(env, env->GetObjectArrayElement(files, i + 1));
    }
    for (jsize i = 0; i < env->GetArrayLength(wheels); ++i) job.wheels.push_back(bytes(env, env->GetObjectArrayElement(wheels, i)));
    send(run_python(job));
    _exit(0);
}

// Só compila, não executa: pode rodar no processo do app. Devolve os erros; vazio é sucesso.
extern "C" JNIEXPORT jbyteArray JNICALL
Java_dev_lzlabs_noma_NativeBox_build(JNIEnv * env, jobject, jbyteArray code, jbyteArray crt_dir, jbyteArray out) {
    const std::string source = bytes(env, code), dir = bytes(env, crt_dir), path = bytes(env, out);
    const std::string errors = build_c(source, dir, path);
    jbyteArray result = env->NewByteArray(errors.size());
    env->SetByteArrayRegion(result, 0, errors.size(), reinterpret_cast<const jbyte *>(errors.data()));
    return result;
}
