package dev.lzlabs.noma

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle

/** Confere a área isolada num aparelho de verdade, sem precisar de modelo. Uso: adb shell am instrument -w dev.lzlabs.noma.test/dev.lzlabs.noma.SandboxCheck */
class SandboxCheck : Instrumentation() {
    private val report = StringBuilder()
    private var failures = 0

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    private fun check(name: String, ok: Boolean, detail: String) {
        if (!ok) failures++
        report.append(if (ok) "ok     " else "FALHOU ").append(name).append(if (ok) "" else "\n$detail").append('\n')
    }

    override fun onStart() {
        val box = Sandbox(targetContext)
        val shop = Workshop(targetContext)
        val secret = java.io.File(targetContext.filesDir, "segredo.txt").apply { writeText("segredo") }

        fun run(name: String, language: String, code: String, files: Map<String, ByteArray> = emptyMap(), wheels: List<ByteArray> = emptyList(), good: (RunResult) -> Boolean) {
            val start = System.nanoTime()
            val r = runCatching { box.run(language, code, files, wheels) }.getOrElse { RunResult(false, "", "EXCEÇÃO $it") }
            check("$name (${(System.nanoTime() - start) / 1_000_000} ms)", good(r), "  saida=${r.output}\n  erro=${r.error}")
        }

        val fatorial = "#include <stdio.h>\nlong long f(int n){return n<2?1:n*f(n-1);}\nint main(){printf(\"%lld ação %.2f\\n\", f(20), 1.5);return 0;}"
        run("C compila e roda", "c", fatorial) { it.ok && it.output == "2432902008176640000 ação 1.50\n" }
        run("C erro de compilação", "c", "int main(){ return x; }") { !it.ok && "programa.c:1" in it.error }
        run("C acesso inválido", "c", "int main(){ int *p=0; *p=1; return 0; }") { !it.ok && "memória" in it.error }
        run("C recursão sem fim", "c", "int f(int n){return f(n+1)+1;} int main(){return f(0);}") { !it.ok && it.error.isNotEmpty() }
        run("C laço sem fim", "c", "int main(){ for(;;); }") { !it.ok && "limite" in it.error }
        run("Python", "python", "import json, sqlite3, decimal, datetime, hashlib, zlib, random, asyncio, statistics\nprint(sum(map(int, str(2**1000))), hashlib.sha256(b'a').hexdigest()[:8], 'ação')") {
            it.ok && it.output == "1366 ca978112 ação\n"
        }
        run("Python erro com linha", "python", "x = 1\nprint(x/0)") { !it.ok && "linha 2" in it.error && "ZeroDivisionError" in it.error }
        run("Python módulo que falta", "python", "import numpy") { !it.ok && it.missing == "numpy" }
        run("Python guarda ferramenta", "python", "# arquivo: dobro.py\ndef dobro(x):\n    return 2*x\nprint(dobro(4))") {
            it.ok && "dobro.py" in it.files && shop.save(it.files) == listOf("dobro.py")
        }
        run("Python usa ferramenta", "python", "from dobro import dobro\nprint(dobro(21))", shop.files()) { it.ok && it.output == "42\n" }
        run("não lê arquivos do app", "python", "print(open(${'"'}${secret.path}${'"'}).read())") { !it.ok && it.output.isEmpty() && ("PermissionError" in it.error || "FileNotFoundError" in it.error) }
        run("não acessa a rede", "python", "import socket\nsocket.create_connection(('1.1.1.1', 80), 3)\nprint('conectou')") { !it.ok && "conectou" !in it.output && "Errno" in it.error }

        check("descreve o ambiente", "import dobro: dobro(x)" in shop.describe(), shop.describe())
        check("recusa sair da pasta", shop.save(mapOf("../fuga.py" to ByteArray(1))).isEmpty(), "")
        shop.delete("dobro.py")
        secret.delete()

        val built = runCatching { shop.buildBinary(fatorial) }
        check("gera binário", built.isSuccess && built.getOrThrow().readBytes().decodeToString(1, 4) == "ELF", built.toString())
        // Fica no cache para ser executado pelo adb.

        val installed = runCatching {
            shop.install(shop.find("emoji"))
            box.run("python", "import emoji\nprint(emoji.emojize(':red_heart:'))", emptyMap(), shop.wheels())
        }
        // Sem internet no emulador isto só avisa.
        report.append("pacote do PyPI: ").append(installed.map { "${it.ok} ${it.output}${it.error}" }.getOrElse { it.message }).append('\n')
        shop.packageFiles().forEach { shop.delete(it.name) }

        finish(if (failures == 0) Activity.RESULT_OK else Activity.RESULT_CANCELED, Bundle().apply {
            putString("stream", "\n$report\nfalhas: $failures\n")
        })
    }
}
