package dev.lzlabs.noma

/** Ponte para o compilador C e o Python (cpp/box). */
object NativeBox {
    init {
        System.loadLibrary("nomabox")
    }

    /** Só dentro do processo isolado: executa e encerra o processo. */
    external fun run(args: Array<ByteArray>, files: Array<ByteArray>, wheels: Array<ByteArray>, out: Int, result: Int)

    /** Gera um executável; devolve os erros do compilador, ou vazio. */
    external fun build(code: ByteArray, crtDir: ByteArray, out: ByteArray): ByteArray
}
