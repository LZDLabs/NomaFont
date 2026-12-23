package dev.lzlabs.noma

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Fala com a ponte no Supabase (supabase/functions/noma), que repassa a conversa para a Groq. */
class Cloud(private val url: String = URL_NOMA) {
    /** [wait]: em quantos segundos a cota volta, quando esse é o problema. */
    class CloudError(message: String, val wait: Int = 0) : Exception(message)

    @Volatile private var connection: HttpURLConnection? = null

    /** Bloqueia até a resposta acabar. [onText] devolve false para encerrar antes. Devolve false se o limite cortou o texto. */
    fun generate(parts: Array<ByteArray>, think: Boolean, onText: (text: String, thinking: Boolean) -> Boolean): Boolean {
        val body = JSONObject().put("think", think).put("messages", JSONArray(trim(parts.map { it.decodeToString() })
            .map { (role, content) -> JSONObject().put("role", role).put("content", content) }))
        val open = URL(url).openConnection() as HttpURLConnection
        connection = open
        try {
            open.requestMethod = "POST"
            open.doOutput = true
            open.connectTimeout = 10_000
            open.readTimeout = 60_000
            open.setRequestProperty("Content-Type", "application/json")
            open.setRequestProperty("Authorization", "Bearer $PUBLIC_KEY")
            open.outputStream.use { it.write(body.toString().toByteArray()) }
            if (open.responseCode != 200) {
                val text = open.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
                val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
                throw CloudError(json.optString("error").ifEmpty { "A nuvem respondeu com erro ${open.responseCode}." }, json.optInt("wait"))
            }
            var end = ""
            open.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = JSONObject(reader.readLine() ?: break)
                    if (line.has("error")) throw CloudError(line.getString("error"))
                    end = line.optString("end", end)
                    if (line.has("r") && !onText(line.getString("r"), true)) return true
                    if (line.has("t") && !onText(line.getString("t"), false)) return true
                }
            }
            if (end.isEmpty()) throw CloudError("A conexão caiu no meio da resposta.")
            return end != "length"
        } catch (e: IOException) {
            throw CloudError("Sem conexão com a nuvem. Confira a internet.")
        } finally {
            connection = null
            open.disconnect()
        }
    }

    /** Pode ser chamado de outra thread, mas não da tela: fecha a conexão. */
    fun stop() {
        connection?.disconnect()
    }

    companion object {
        const val URL_NOMA = "https://egoktalkrnlhfrglkzcx.supabase.co/functions/v1/noma"
        // Chave pública (anon) do projeto: pode ficar no app. A chave da Groq fica só no Supabase.
        private const val PUBLIC_KEY = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImVnb2t0YWxrcm5saGZyZ2xremN4Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTgwNDQ2MzMsImV4cCI6MjExMzYyMDYzM30.j1JI7Qpnri_1Vhmz73daLNKmhFNJBTMiD9AiqTEp99s"
        /** Abaixo dos limites da ponte (16 mil letras e 60 mensagens). */
        const val MAX_CHARS = 15_000
        const val MAX_MESSAGES = 40

        /** Mantém as instruções e as mensagens mais novas que cabem; a última vai sempre. */
        fun trim(parts: List<String>): List<Pair<String, String>> {
            val all = parts.chunked(2).map { it[0] to it[1] }
            var room = MAX_CHARS - all.first().second.length
            val recent = all.drop(1).reversed().withIndex()
                .takeWhile { (i, m) -> room -= m.second.length; i == 0 || (room >= 0 && i < MAX_MESSAGES) }
            return listOf(all.first()) + recent.map { it.value }.reversed()
        }
    }
}
