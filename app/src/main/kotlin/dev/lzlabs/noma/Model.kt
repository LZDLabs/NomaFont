package dev.lzlabs.noma

/** Modelos abertos oficiais da Qwen (Apache 2.0). A revisão é fixa para o arquivo nunca mudar. */
enum class Model(val title: String, val file: String, val bytes: Long, val sha256: String, val url: String) {
    LIGHT(
        "Leve", "qwen2.5-0.5b-instruct-q4_k_m.gguf", 491_400_032L,
        "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db",
        "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/9217f5db79a29953eb74d5343926648285ec7e67/qwen2.5-0.5b-instruct-q4_k_m.gguf",
    ),
    FULL(
        "Completo", "qwen2.5-1.5b-instruct-q4_k_m.gguf", 1_117_320_736L,
        "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
        "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/91cad51170dc346986eccefdc2dd33a9da36ead9/qwen2.5-1.5b-instruct-q4_k_m.gguf",
    );

    val sizeLabel: String
        get() = if (bytes >= 1_000_000_000L) "%.1f GB".format(PT_BR, bytes / 1e9) else "${bytes / 1_000_000} MB"

    companion object {
        /** O Android informa menos RAM do que a caixa diz: um celular "de 6 GB" mostra uns 5,5. */
        fun recommended(totalRamBytes: Long) = if (totalRamBytes >= 5_000_000_000L) FULL else LIGHT
    }
}

val PT_BR: java.util.Locale = java.util.Locale.forLanguageTag("pt-BR")
