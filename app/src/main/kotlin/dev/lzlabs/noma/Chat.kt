package dev.lzlabs.noma

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ChatMessage(
    val from: From,
    var text: String,
    var thinking: String = "",
    /** Só para RESULT: se o programa funcionou e qual módulo faltou. */
    val ok: Boolean = true,
    val missing: String = "",
) {
    enum class From { USER, NOMA, RESULT }

    val fromUser get() = from == From.USER
}

class Code(val language: String, val source: String)

object Chat {
    const val WHERE_LOCAL = "Você funciona dentro do celular da pessoa, sem internet."
    const val WHERE_CLOUD = "Você conversa por um aplicativo de celular e não consegue pesquisar na internet."

    const val SYSTEM_PROMPT = """Você é o Noma, um assistente de inteligência artificial criado pela LZD Labs. Você conversa em português do Brasil, com jeito natural e amigável, como um amigo esperto.

- Responda em poucas frases, direto ao ponto.
- Muita gente escreve com gírias e abreviações. "Aoba", "eae", "salve", "opa" e "fala" são jeitos de dizer oi: responda cumprimentando de volta. "Vc" é você, "blz" é beleza, "wtf" mostra espanto.
- $WHERE_LOCAL Você não controla o celular, não abre aplicativos, não vê arquivos nem mensagens.
- Não invente fatos.

Você também sabe programar. Quando a pessoa pedir um programa, uma conta difícil ou algo que um programa resolva, escreva um único bloco de código completo, começando com ```python ou ```c. O aplicativo compila, executa e mostra o resultado sozinho; então não adivinhe a saída.
- O programa precisa mostrar o resultado com print ou printf.
- Não use input() nem scanf: coloque valores de exemplo no código.
- Prefira Python com a biblioteca padrão. Use C quando a pessoa pedir C.
- Para guardar uma ferramenta e usar depois com import, escreva em Python e comece o código com a linha: # arquivo: nome.py
- Contas com datas, números grandes ou listas: sempre faça com um programa.
- Em conversa normal, não escreva código."""

    private val BLOCK = Regex("""```(python|py|c)[ \t]*\n(.*?)\n?[ \t]*```""", RegexOption.DOT_MATCHES_ALL)
    private val SAVE_LINE = Regex("""^\s*#\s*arquivo:.*$""", RegexOption.MULTILINE)

    /** O programa completo de uma resposta, se houver. Bloco sem fechar não conta: veio cortado. */
    fun code(text: String): Code? = BLOCK.find(text)?.let {
        val language = if (it.groupValues[1] == "c") "c" else "python"
        val source = it.groupValues[2]
        Code(language, if (language == "c") SAVE_LINE.replace(source, "") else source)
    }

    /** Resultado como o modelo lê, curto para não ocupar o contexto. */
    fun resultText(result: RunResult, saved: List<String>): String = buildString {
        append(result.output.trimEnd())
        if (result.error.isNotEmpty()) append(if (isEmpty()) "" else "\n").append(result.error.trimEnd())
        if (saved.isNotEmpty()) append(if (isEmpty()) "" else "\n").append("Guardado: ${saved.joinToString(", ")}")
        if (isEmpty()) append("(o programa terminou sem mostrar nada)")
    }

    private fun resultForModel(m: ChatMessage): String {
        val text = if (m.text.length > 900) m.text.take(300) + "\n…\n" + m.text.takeLast(600) else m.text
        return if (m.ok) "[Resultado do aplicativo]\n$text"
        else "[Resultado do aplicativo] O programa falhou:\n$text\nCorrija e mande o programa completo de novo."
    }

    /** Alguns modelos marcam negrito com **; a tela mostra texto simples. */
    fun display(text: String) = text.replace("**", "")

    /** Papel e conteúdo alternados, como o motor espera. */
    fun toParts(system: String, messages: List<ChatMessage>): Array<ByteArray> {
        val parts = mutableListOf("system", system)
        for (m in messages) {
            if (m.text.isEmpty()) continue
            parts += if (m.from == ChatMessage.From.NOMA) "assistant" else "user"
            parts += if (m.from == ChatMessage.From.RESULT) resultForModel(m) else m.text
        }
        return parts.map { it.toByteArray() }.toTypedArray()
    }

    fun encode(messages: List<ChatMessage>): String = JSONArray(messages.map {
        JSONObject().put("from", it.from.name).put("text", it.text).put("thinking", it.thinking).put("ok", it.ok).put("missing", it.missing)
    }).toString()

    fun decode(json: String): List<ChatMessage> {
        val array = JSONArray(json)
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            // Até a versão 0.2 só existia o campo "user".
            val from = if (o.has("from")) ChatMessage.From.valueOf(o.getString("from"))
            else if (o.getBoolean("user")) ChatMessage.From.USER else ChatMessage.From.NOMA
            ChatMessage(from, o.getString("text"), o.optString("thinking"), o.optBoolean("ok", true), o.optString("missing"))
        }
    }

    /** Grava num temporário e troca, para uma queda no meio não apagar a conversa. */
    fun save(file: File, messages: List<ChatMessage>) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(encode(messages))
        check(tmp.renameTo(file)) { "não foi possível salvar a conversa" }
    }

    /** Mensagem vazia é uma resposta interrompida pelo fechamento do app. */
    fun load(file: File): List<ChatMessage> =
        if (!file.exists()) emptyList()
        else runCatching { decode(file.readText()).filter { it.text.isNotBlank() } }.getOrDefault(emptyList())
}
