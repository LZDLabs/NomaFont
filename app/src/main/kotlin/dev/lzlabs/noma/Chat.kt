package dev.lzlabs.noma

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ChatMessage(
    val from: From,
    var text: String,
    var thinking: String = "",
    /** O que o Noma fez nesta resposta, uma atividade por linha. */
    var steps: String = "",
    /** Só para RESULT: se o programa funcionou e qual módulo faltou. */
    val ok: Boolean = true,
    val missing: String = "",
    /** Pedido feito à oficina ("id segredo") e em que pé está. */
    var order: String = "",
    var stage: Stage = Stage.NONE,
) {
    enum class Stage { NONE, BUILDING, READY, FAILED }

    enum class From { USER, NOMA, RESULT }

    val fromUser get() = from == From.USER
}

class Code(val language: String, val source: String)

object Chat {
    const val WHERE_LOCAL = "Você funciona dentro do celular da pessoa, sem internet."
    /** Vai no fim das instruções da nuvem: sem isto o modelo raciocina em inglês, e a pessoa pode abrir o pensamento. */
    const val THINK_IN_PORTUGUESE = "\n\n# Idioma do raciocínio\nEscreva todo o raciocínio (canal analysis) em português do Brasil, nunca em inglês. Comece o raciocínio com \"A pessoa quer\"."

    const val THINK_REMINDER = "\n\n(Raciocine em português do Brasil.)"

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

    private val BLOCK = Regex("""```(python|py|c|html)[ \t]*\n(.*?)\n?[ \t]*```""", RegexOption.DOT_MATCHES_ALL)
    const val HTML = "```html"
    private val HTML_BLOCK = Regex("""```html.*?(```|$)""", RegexOption.DOT_MATCHES_ALL)
    private val APP_WORDS = Regex("""(?iu)\b(apps?|aplicativos?|jogos?|joguinho|games?|sites?|p[áa]gina|tela|interface|widget)\b""")

    /** Pedido de app ou conversa que já tem um: o modelo recebe as instruções do kit e pensa mais. */
    fun wantsApp(messages: List<ChatMessage>): Boolean =
        messages.any { HTML in it.text } || messages.lastOrNull { it.fromUser }?.let { APP_WORDS.containsMatchIn(it.text) } == true

    private val NATIVE_APP = Regex("""(?iu)\b(apps?|aplicativos?|apk|jogos?|joguinho|games?|teclados?|widget)\b""")
    private val MAKE = Regex("""(?iu)\b(cri[ae]\w*|fa[zçc]\w*|ger[ae]\w*|mont[ae]\w*|constr\w+|desenvolv\w+|program[ae]\w*|quer(o|ia))\b""")

    /** Pedido de app para instalar, e não uma pergunta sobre apps. */
    fun wantsApk(text: String) = NATIVE_APP.containsMatchIn(text) && MAKE.containsMatchIn(text) && !text.trimEnd().endsWith('?')

    private val SAVE_LINE = Regex("""^\s*#\s*arquivo:.*$""", RegexOption.MULTILINE)

    /** O modelo às vezes manda o app sem marcar como código, ou esquece de fechar a marcação. */
    fun fence(text: String, finished: Boolean): String {
        var fenced = text
        if (HTML !in text) {
            val start = text.indexOf("<!DOCTYPE html", ignoreCase = true)
            if (start < 0 || "```" in text.substring(0, start)) return text
            fenced = text.substring(0, start) + HTML + "\n" + text.substring(start)
        }
        val end = fenced.lastIndexOf("</html>")
        if (!finished || end < 0 || "```" in fenced.substring(end)) return fenced
        return fenced.substring(0, end) + "</html>\n```" + fenced.substring(end + "</html>".length)
    }

    /** O programa completo de uma resposta, se houver. Bloco sem fechar não conta: veio cortado. */
    fun code(text: String): Code? = BLOCK.find(text)?.let {
        val language = when (val name = it.groupValues[1]) { "py" -> "python"; else -> name }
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
        // Só o app mais novo vai inteiro: os antigos gastariam a cota à toa.
        val newestApp = messages.lastOrNull { HTML in it.text }
        val parts = mutableListOf("system", system)
        for (m in messages) {
            if (m.text.isEmpty()) continue
            parts += if (m.from == ChatMessage.From.NOMA) "assistant" else "user"
            parts += if (m.from == ChatMessage.From.RESULT) resultForModel(m) else if (m !== newestApp) HTML_BLOCK.replace(m.text, "(código de um app anterior)")
            else m.text
        }
        return parts.map { it.toByteArray() }.toTypedArray()
    }

    fun encode(messages: List<ChatMessage>): String = JSONArray(messages.map {
        JSONObject().put("from", it.from.name).put("text", it.text).put("thinking", it.thinking).put("steps", it.steps).put("ok", it.ok).put("missing", it.missing)
            .put("order", it.order).put("stage", it.stage.name)
    }).toString()

    fun decode(json: String): List<ChatMessage> {
        val array = JSONArray(json)
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            // Até a versão 0.2 só existia o campo "user".
            val from = if (o.has("from")) ChatMessage.From.valueOf(o.getString("from"))
            else if (o.getBoolean("user")) ChatMessage.From.USER else ChatMessage.From.NOMA
            ChatMessage(from, o.getString("text"), o.optString("thinking"), o.optString("steps"), o.optBoolean("ok", true), o.optString("missing"),
                o.optString("order"), ChatMessage.Stage.valueOf(o.optString("stage", "NONE")))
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
