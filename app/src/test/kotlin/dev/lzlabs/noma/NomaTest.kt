package dev.lzlabs.noma

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NomaTest {
    private val conversa = listOf(
        ChatMessage(ChatMessage.From.USER, "Oi \"Noma\" 😀\nlinha 2"),
        ChatMessage(ChatMessage.From.NOMA, "Olá!"),
    )

    @Test
    fun conversaSobreviveAoArquivo() {
        val file = File.createTempFile("conversa", ".json")
        Chat.save(file, conversa + ChatMessage(ChatMessage.From.NOMA, ""))
        assertEquals(conversa.map { it.fromUser to it.text }, Chat.load(file).map { it.fromUser to it.text })
        file.writeText("{quebrado")
        assertTrue(Chat.load(file).isEmpty())
        file.delete()
        assertTrue(Chat.load(file).isEmpty())
    }

    @Test
    fun promptComecaPeloSistemaEPulaVazias() {
        val parts = Chat.toParts("instrução", conversa + ChatMessage(ChatMessage.From.NOMA, "")).map { it.decodeToString() }
        assertEquals(
            listOf("system", "instrução", "user", conversa[0].text, "assistant", "Olá!"),
            parts,
        )
    }

    @Test
    fun recomendaPelaMemoria() {
        assertEquals(Model.SMART, Model.recommended(3_800_000_000))
        assertEquals(Model.CODER, Model.recommended(7_400_000_000))
        assertEquals("1,3 GB", Model.SMART.sizeLabel)
    }

    @Test
    fun sha256Confere() {
        val file = File.createTempFile("sha", ".bin").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", ModelStore.sha256(file))
        file.delete()
    }

    @Test
    fun abreConversaDaVersaoAntiga() {
        val old = Chat.decode("""[{"user":true,"text":"oi"},{"user":false,"text":"olá"}]""")
        assertEquals(listOf(ChatMessage.From.USER, ChatMessage.From.NOMA), old.map { it.from })
    }

    @Test
    fun achaOPrograma() {
        val answer = "Claro!\n```python\nprint(1)\n```\nPronto."
        assertEquals("print(1)", Chat.code(answer)!!.source)
        assertEquals("c", Chat.code("```c\nint main(){}\n```")!!.language)
        assertEquals(null, Chat.code("```python\nprint(1)")) // cortado
        assertEquals(null, Chat.code("```json\n{}\n```"))
        assertEquals(false, "arquivo" in Chat.code("```c\n# arquivo: a.c\nint main(){}\n```")!!.source)
    }

    @Test
    fun leOResultado() {
        val r = Sandbox.parse("""{"code":1,"error":"x","missing":"numpy","files":{"a.txt":""}}""".replace("\"files\":{\"a.txt\":\"\"}", "\"files\":{}"), "saida")
        assertEquals(false, r.ok)
        assertEquals("numpy", r.missing)
        assertEquals("saida\nx\nGuardado: b.py", Chat.resultText(r, listOf("b.py")))
        assertEquals(false, Sandbox.parse("", "").ok)
    }

    @Test
    fun escolhePacotePuro() {
        fun json(file: String) = org.json.JSONObject(
            """{"info":{"name":"a","version":"1","summary":"s","requires_dist":["idna>=2","x; extra == 'dev'","tomli; python_version < '3.11'","colorama; platform_system == 'Windows'","y; python_version >= '3.9'"]},
            "urls":[{"filename":"$file","url":"https://f/$file","size":5,"digests":{"sha256":"ab"}}]}""",
        )
        assertEquals(listOf("idna", "y"), Workshop.choose(json("a-1-py3-none-any.whl"))!!.needs)
        assertEquals(null, Workshop.choose(json("a-1-cp313-cp313-manylinux_x86_64.whl")))
    }

    @Test
    fun cortaParaANuvem() {
        val parts = listOf("system", "s", "user", "velha".repeat(3000), "assistant", "a", "user", "b")
        assertEquals(listOf("system" to "s", "assistant" to "a", "user" to "b"), Cloud.trim(parts))
        assertEquals(2, Cloud.trim(listOf("system", "s", "user", "x".repeat(20_000))).size)
    }

    @Test
    fun leANuvem() {
        val server = java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))
        var reply = 200 to ""
        kotlin.concurrent.thread(isDaemon = true) {
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use {
                    val input = it.getInputStream()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                    val size = Regex("(?i)content-length: (\\d+)").find(head)!!.groupValues[1].toInt()
                    repeat(size) { input.read() }
                    val body = reply.second.toByteArray()
                    it.getOutputStream().write("HTTP/1.1 ${reply.first} X\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray() + body)
                }
            }
        }
        val cloud = Cloud("http://127.0.0.1:${server.localPort}/")
        val parts = listOf("system", "s", "user", "oi").map { it.toByteArray() }.toTypedArray()
        fun ask(status: Int, body: String, stopAt: Int = 99): String {
            reply = status to body
            val out = StringBuilder()
            var n = 0
            val error = runCatching { cloud.generate(parts, true) { t, thinking -> out.append(if (thinking) "($t)" else t); ++n < stopAt } }
                .exceptionOrNull()?.message
            return out.toString() + (error?.let { "!$it" } ?: "")
        }
        try {
            assertEquals("(hm)olá ação", ask(200, "{\"r\":\"hm\"}\n{\"t\":\"olá \"}\n{\"t\":\"ação\"}\n{\"end\":\"stop\"}\n"))
            assertEquals("a", ask(200, "{\"t\":\"a\"}\n{\"t\":\"b\"}\n", stopAt = 1))
            assertEquals("a!A conexão caiu no meio da resposta.", ask(200, "{\"t\":\"a\"}\n"))
            assertEquals("!acabou", ask(429, "{\"error\":\"acabou\"}"))
            assertEquals("!A nuvem respondeu com erro 500.", ask(500, "x"))
        } finally {
            server.close()
        }
        val closed = java.net.ServerSocket(0).use { it.localPort }
        val offline = runCatching { Cloud("http://127.0.0.1:$closed/").generate(parts, false) { _, _ -> true } }.exceptionOrNull()
        assertEquals("Sem conexão com a nuvem. Confira a internet.", offline?.message)
    }

    @Test
    fun marcaOAppSemMarcacao() {
        val page = "<!DOCTYPE html><html></html>"
        assertEquals("Oi\n```html\n$page\n```", Chat.fence("Oi\n$page", true))
        assertEquals("```html\n$page", Chat.fence(page, false))
        assertEquals("```html\n$page\n```", Chat.fence("```html\n$page", true))
        assertEquals("```html\n$page\n```", Chat.fence("```html\n$page\n```", true))
        assertEquals("```\n$page\n```", Chat.fence("```\n$page\n```", true))
        assertEquals("Oi", Chat.fence("Oi", true))
    }

    @Test
    fun montaOApp() {
        val source = "<!DOCTYPE html><html><head><title>Minhas Missões!</title><style>body{a}</style></head><body></body></html>"
        assertEquals("minhas-missoes", AppKit.slug(AppKit.title(source)))
        assertEquals("app-2048", AppKit.slug("2048"))
        assertEquals(
            "<!DOCTYPE html><html><head><title>Minhas Missões!</title><style>@layer app{body{a}}</style><style>K</style><script>\$1</script></head><body></body></html>",
            AppKit.build(source, "K", "\$1"),
        )
        val answer = "Pronto!\n```html\n$source\n```"
        assertEquals("html", Chat.code(answer)!!.language)
        fun user(t: String) = ChatMessage(ChatMessage.From.USER, t)
        assertEquals(true, Chat.wantsApp(listOf(user("Faz um jogo da velha"))))
        assertEquals(false, Chat.wantsApp(listOf(user("Aplica 10% em 50"))))
        val parts = Chat.toParts("s", listOf(ChatMessage(ChatMessage.From.NOMA, answer), user("outro"), ChatMessage(ChatMessage.From.NOMA, answer)))
        assertEquals("Pronto!\n(código de um app anterior)", parts[3].decodeToString())
        assertEquals(answer, parts[7].decodeToString())
    }

    @Test
    fun reconhecePedidoDeApk() {
        for (yes in listOf(
            "Cria um aplicativo que tem uma biblioteca de teclados que a gente possa criar nosso próprio teclado",
            "faz um jogo da cobrinha", "Quero um app pra controlar gastos", "gera um APK de lista de compras",
        )) assertEquals(yes, true, Chat.wantsApk(yes))
        for (no in listOf("qual o melhor app de banco?", "aoba", "Programa em C os 20 primeiros primos", "meu jogo travou")) {
            assertEquals(no, false, Chat.wantsApk(no))
        }
        val message = ChatMessage(ChatMessage.From.NOMA, "ok", steps = "Compilando", order = "a b", stage = ChatMessage.Stage.BUILDING)
        val back = Chat.decode(Chat.encode(listOf(message))).single()
        assertEquals(Workbench.Order("a", "b"), Workbench.Order.parse(back.order))
        assertEquals(ChatMessage.Stage.BUILDING, back.stage)
        assertEquals(ChatMessage.Stage.NONE, Chat.decode("""[{"user":true,"text":"oi"}]""").single().stage)
    }
}
