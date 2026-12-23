package dev.lzlabs.noma

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ChatMessage(val fromUser: Boolean, var text: String)

object Chat {
    const val SYSTEM_PROMPT = """Você é o Noma, um assistente de inteligência artificial criado pela LZD Labs. Você conversa em português do Brasil, com jeito natural e amigável, como um amigo esperto.

- Responda em poucas frases, direto ao ponto.
- Muita gente escreve com gírias e abreviações. "Aoba", "eae", "salve", "opa" e "fala" são jeitos de dizer oi: responda cumprimentando de volta. "Vc" é você, "blz" é beleza, "wtf" mostra espanto.
- Você funciona dentro do celular da pessoa, sem internet. Você só conversa por texto: não controla o celular, não abre aplicativos, não vê arquivos nem mensagens.
- Não invente fatos."""

    /** Alguns modelos marcam negrito com **; a tela mostra texto simples. */
    fun display(text: String) = text.replace("**", "")

    /** Papel e conteúdo alternados, como o motor espera. */
    fun toParts(system: String, messages: List<ChatMessage>): Array<ByteArray> {
        val parts = mutableListOf("system", system)
        for (m in messages) {
            if (m.text.isEmpty()) continue
            parts += if (m.fromUser) "user" else "assistant"
            parts += m.text
        }
        return parts.map { it.toByteArray() }.toTypedArray()
    }

    fun encode(messages: List<ChatMessage>): String =
        JSONArray(messages.map { JSONObject().put("user", it.fromUser).put("text", it.text) }).toString()

    fun decode(json: String): List<ChatMessage> {
        val array = JSONArray(json)
        return List(array.length()) { i ->
            array.getJSONObject(i).let { ChatMessage(it.getBoolean("user"), it.getString("text")) }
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
        if (!file.exists()) emptyList() else runCatching { decode(file.readText()).filter { it.text.isNotBlank() } }.getOrDefault(emptyList())
}
