package dev.lzlabs.noma

/** Ponte para o motor em C++ (engine.cpp). Os textos passam como bytes UTF-8. */
object NativeEngine {
    fun interface Sink {
        /** Devolver false encerra a resposta. */
        fun onText(utf8: ByteArray, thinking: Boolean): Boolean
    }

    init {
        System.loadLibrary("noma")
    }

    external fun init(libDir: ByteArray)
    external fun load(path: ByteArray, contextSize: Int, threads: Int): Long
    external fun prime(handle: Long, system: ByteArray)
    external fun free(handle: Long)
    external fun setStop(handle: Long, stop: Boolean)
    external fun generate(handle: Long, parts: Array<ByteArray>, maxNew: Int, think: Int, sink: Sink): Boolean
}
