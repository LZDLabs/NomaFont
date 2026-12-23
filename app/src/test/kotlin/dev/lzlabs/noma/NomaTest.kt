package dev.lzlabs.noma

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NomaTest {
    private val conversa = listOf(
        ChatMessage(true, "Oi \"Noma\" 😀\nlinha 2"),
        ChatMessage(false, "Olá!"),
    )

    @Test
    fun conversaSobreviveAoArquivo() {
        val file = File.createTempFile("conversa", ".json")
        Chat.save(file, conversa + ChatMessage(false, ""))
        assertEquals(conversa.map { it.fromUser to it.text }, Chat.load(file).map { it.fromUser to it.text })
        file.writeText("{quebrado")
        assertTrue(Chat.load(file).isEmpty())
        file.delete()
        assertTrue(Chat.load(file).isEmpty())
    }

    @Test
    fun promptComecaPeloSistemaEPulaVazias() {
        val parts = Chat.toParts(conversa + ChatMessage(false, "")).map { it.decodeToString() }
        assertEquals(
            listOf("system", Chat.SYSTEM_PROMPT, "user", conversa[0].text, "assistant", "Olá!"),
            parts,
        )
    }

    @Test
    fun recomendaPelaMemoria() {
        assertEquals(Model.LIGHT, Model.recommended(3_800_000_000))
        assertEquals(Model.FULL, Model.recommended(5_500_000_000))
        assertEquals("491 MB", Model.LIGHT.sizeLabel)
        assertEquals("1,1 GB", Model.FULL.sizeLabel)
    }

    @Test
    fun sha256Confere() {
        val file = File.createTempFile("sha", ".bin").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", ModelStore.sha256(file))
        file.delete()
    }
}
