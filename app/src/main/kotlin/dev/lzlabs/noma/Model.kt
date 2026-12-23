package dev.lzlabs.noma

/** Modelos abertos, todos Apache 2.0. A revisão é fixa para o arquivo nunca mudar. */
enum class Model(val title: String, val note: Int, val file: String, val bytes: Long, val sha256: String, val url: String) {
    SMART(
        "Esperto", R.string.smart_note, "Qwen3.5-2B-Q4_K_M.gguf", 1_280_835_840L,
        "aaf42c8b7c3cab2bf3d69c355048d4a0ee9973d48f16c731c0520ee914699223",
        "https://huggingface.co/unsloth/Qwen3.5-2B-GGUF/resolve/f6d5376be1edb4d416d56da11e5397a961aca8ae/Qwen3.5-2B-Q4_K_M.gguf",
    ),
    CODER(
        "Programador", R.string.coder_note, "Qwen3.5-4B-Q4_K_M.gguf", 2_740_937_888L,
        "00fe7986ff5f6b463e62455821146049db6f9313603938a70800d1fb69ef11a4",
        "https://huggingface.co/unsloth/Qwen3.5-4B-GGUF/resolve/e87f176479d0855a907a41277aca2f8ee7a09523/Qwen3.5-4B-Q4_K_M.gguf",
    ),
    GENIUS(
        "Gênio", R.string.genius_note, "gemma-4-E2B-it-Q4_K_M.gguf", 3_106_738_272L,
        "740185b21d22ceb83a11c3aa62ad5842ef32c70f6096d756bbee85a1e4ec34b8",
        "https://huggingface.co/unsloth/gemma-4-E2B-it-GGUF/resolve/0314792d7f1f7e229411f620751375812bb9faf2/gemma-4-E2B-it-Q4_K_M.gguf",
    );

    val sizeLabel: String
        get() = if (bytes >= 1_000_000_000L) "%.1f GB".format(PT_BR, bytes / 1e9) else "${bytes / 1_000_000} MB"

    companion object {
        /** O Android informa menos RAM do que a caixa diz: um celular "de 8 GB" mostra uns 7,4. */
        fun recommended(totalRamBytes: Long) = if (totalRamBytes >= 6_800_000_000L) CODER else SMART
    }
}

val PT_BR: java.util.Locale = java.util.Locale.forLanguageTag("pt-BR")
