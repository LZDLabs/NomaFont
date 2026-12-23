package dev.lzlabs.noma

/** Ponte para o motor em C++ (engine.cpp). Os textos passam como bytes UTF-8. */
object NativeEngine {
    fun interface Sink {
        fun onText(utf8: ByteArray)
    }

    init {
        System.loadLibrary("noma")
    }

    external fun init(libDir: ByteArray)
    external fun load(path: ByteArray, contextSize: Int, threads: Int): Long
    external fun prime(handle: Long, system: ByteArray)
    external fun free(handle: Long)
    external fun setStop(handle: Long, stop: Boolean)
    external fun generate(handle: Long, parts: Array<ByteArray>, maxNew: Int, sink: Sink): Boolean
}
