package dev.lzlabs.noma

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ChatMessage(val fromUser: Boolean, var text: String)

object Chat {
    const val SYSTEM_PROMPT =
        "Você é o Noma, um assistente criado pela LZD Labs. Responda sempre em português do Brasil, " +
            "de forma curta, clara e amigável. Se não souber algo, diga que não sabe."

    /** Papel e conteúdo alternados, como o motor espera. */
    fun toParts(messages: List<ChatMessage>): Array<ByteArray> {
        val parts = mutableListOf("system", SYSTEM_PROMPT)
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
