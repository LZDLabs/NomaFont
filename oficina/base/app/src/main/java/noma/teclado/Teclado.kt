package noma.teclado

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardCapslock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import noma.R
import noma.kit.Guardado
import noma.kit.familia
import noma.kit.sobre

enum class FonteTeclado(val nome: String, val recurso: Int) {
    MANROPE("Limpa", R.font.manrope), SORA("Moderna", R.font.sora), NUNITO("Redonda", R.font.nunito), GROTESK("Técnica", R.font.grotesk)
}

enum class Arranjo(val nome: String, val linhas: List<String>) {
    QWERTY("QWERTY", listOf("qwertyuiop", "asdfghjklç", "zxcvbnm")),
    AZERTY("AZERTY", listOf("azertyuiop", "qsdfghjklm", "wxcvbnç")),
    QWERTZ("QWERTZ", listOf("qwertzuiop", "asdfghjklç", "yxcvbnm")),
    ABC("Alfabético", listOf("abcdefghij", "klmnopqrst", "uvwxyzç")),
}

/** Um teclado criado pela pessoa. Cores em ARGB: use cor(estilo.tecla) para ler e argb(cor) para gravar. */
@Serializable
data class EstiloTeclado(
    val id: String,
    val nome: String,
    val fundo: Int,
    val fundo2: Int = fundo,
    val tecla: Int,
    val letra: Int,
    val destaque: Int,
    val raio: Int = 10,
    val espaco: Int = 6,
    val altura: Int = 52,
    val tamanhoLetra: Int = 21,
    val sombra: Boolean = false,
    val contorno: Boolean = false,
    val numeros: Boolean = false,
    val vibrar: Boolean = true,
    val fonte: FonteTeclado = FonteTeclado.MANROPE,
    val arranjo: Arranjo = Arranjo.QWERTY,
)

fun cor(argb: Int) = Color(argb)
fun argb(cor: Color): Int = (cor.alpha * 255 + .5f).toInt().shl(24) or (cor.red * 255 + .5f).toInt().shl(16) or
    (cor.green * 255 + .5f).toInt().shl(8) or (cor.blue * 255 + .5f).toInt()

/** O que liga o app ao teclado do Android. */
object TecladoDoSistema {
    val PADRAO = EstiloTeclado("padrao", "Noite", 0xFF12101A.toInt(), 0xFF1D1730.toInt(), 0xFF2A2440.toInt(), 0xFFF4F0FF.toInt(), 0xFF8B5CFF.toInt())
    fun emUso(context: Context): EstiloTeclado = Guardado.ler(context, "teclado_em_uso", PADRAO)
    /** Passa a valer na próxima vez que o teclado abrir, em qualquer app. */
    fun usar(context: Context, estilo: EstiloTeclado) = Guardado.gravar(context, "teclado_em_uso", estilo)
    private fun gerente(context: Context) = context.getSystemService(InputMethodManager::class.java)
    fun ligado(context: Context) = gerente(context).enabledInputMethodList.any { it.packageName == context.packageName }
    fun escolhido(context: Context) =
        Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith(context.packageName + "/") == true
    fun abrirAjustes(context: Context) =
        context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    fun escolher(context: Context) = gerente(context).showInputMethodPicker()
}

sealed interface Toque {
    data class Texto(val texto: String) : Toque
    data object Apagar : Toque
    data object Enter : Toque
}

private val ACENTOS = mapOf('a' to "áàãâ", 'e' to "éêè", 'i' to "íî", 'o' to "óõôò", 'u' to "úü", 'c' to "ç", 'n' to "ñ")
private val SIMBOLOS = listOf("1234567890", "@#R$%&-+()", "*\"':;!?/")
private val EMOJIS = "😀 😂 🥰 😎 🤔 😭 😡 👍 🙏 👏 🔥 ❤️ 💜 ✨ 🎉 💯 😴 🤯 👀 🤝 ☕ 🍕 ⚽ 🎮 🎵 📷 🚀 ✅".split(" ")

/** Desenha o teclado. Sem [aoTocar] vira só uma prévia, que se ajusta à largura dada. */
@Composable
fun TecladoVisual(estilo: EstiloTeclado, modifier: Modifier = Modifier, escala: Float = 1f, aoTocar: ((Toque) -> Unit)? = null) {
    var maiuscula by remember { mutableIntStateOf(0) }
    var pagina by remember { mutableIntStateOf(0) }
    val e = estilo
    val letra = TextStyle(color = cor(e.letra), fontSize = (e.tamanhoLetra * escala).sp, fontWeight = FontWeight.SemiBold, fontFamily = remember(e.fonte) { familia(e.fonte.recurso) })
    val especial = lerp(cor(e.tecla), cor(e.fundo), .45f)
    val enviar: (Toque) -> Unit = { aoTocar?.invoke(it) }

    @Composable
    fun RowScope.Tecla(peso: Float, fundo: Color, nome: String, repete: Boolean = false, aoSegurar: (() -> Unit)? = null, acao: () -> Unit, dentro: @Composable () -> Unit) {
        var apertada by remember { mutableStateOf(false) }
        val view = LocalView.current
        val acaoAtual by rememberUpdatedState(acao)
        val segurarAtual by rememberUpdatedState(aoSegurar)
        val forma = RoundedCornerShape((e.raio * escala).dp)
        // A área de toque inclui o espaço entre as teclas, para nenhum toque se perder.
        Box(
            Modifier.weight(peso).height((e.altura * escala).dp).semantics { contentDescription = nome }
                .then(
                    if (aoTocar == null) Modifier else Modifier.pointerInput(repete) {
                        awaitEachGesture {
                            awaitFirstDown()
                            apertada = true
                            if (e.vibrar) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                            if (repete) {
                                acaoAtual()
                                var espera = 380L
                                while (withTimeoutOrNull(espera) { waitForUpOrCancellation(); true } == null) {
                                    acaoAtual()
                                    espera = 45L
                                }
                            } else {
                                var soltou = false
                                val dentroDoTempo = withTimeoutOrNull(340L) { soltou = waitForUpOrCancellation() != null; true } != null
                                if (dentroDoTempo) { if (soltou) acaoAtual() } else {
                                    segurarAtual?.invoke() ?: acaoAtual()
                                    waitForUpOrCancellation()
                                }
                            }
                            apertada = false
                        }
                    },
                )
                .padding(horizontal = (e.espaco * escala / 2).dp, vertical = (e.espaco * escala / 2).dp)
                .then(if (e.sombra) Modifier.shadow((4 * escala).dp, forma) else Modifier).clip(forma)
                .background(if (apertada) lerp(fundo, cor(e.destaque), .55f) else fundo)
                .then(if (e.contorno) Modifier.border(1.dp, cor(e.destaque).copy(alpha = .6f), forma) else Modifier),
            Alignment.Center,
        ) { dentro() }
    }

    @Composable
    fun RowScope.Letra(c: String, peso: Float = 1f) {
        var acento by remember { mutableIntStateOf(-1) }
        val mostra = if (maiuscula > 0) c.uppercase() else c
        Tecla(peso, cor(e.tecla), mostra, aoSegurar = ACENTOS[c.first()]?.let { lista ->
            {
                acento = (acento + 1) % lista.length
                val a = lista[acento].toString()
                enviar(Toque.Texto(if (maiuscula > 0) a.uppercase() else a))
                if (maiuscula == 1) maiuscula = 0
            }
        }, acao = {
            enviar(Toque.Texto(mostra))
            if (maiuscula == 1) maiuscula = 0
        }) { Text(mostra, style = letra) }
    }

    Column(modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(cor(e.fundo), cor(e.fundo2)))).padding((5 * escala).dp)) {
        val linhas = when (pagina) { 0 -> e.arranjo.linhas; 1 -> SIMBOLOS; else -> emptyList() }
        if (pagina == 2) EMOJIS.chunked(7).forEach { linha ->
            Row(Modifier.fillMaxWidth()) {
                linha.forEach { emoji -> Tecla(1f, Color.Transparent, emoji, acao = { enviar(Toque.Texto(emoji)) }) { Text(emoji, fontSize = (24 * escala).sp) } }
            }
        } else {
            if (e.numeros && pagina == 0) Row(Modifier.fillMaxWidth()) { "1234567890".forEach { Letra(it.toString()) } }
            linhas.forEachIndexed { i, linha ->
                Row(Modifier.fillMaxWidth()) {
                    if (i == 2) Tecla(1.4f, if (maiuscula > 0) cor(e.destaque) else especial, "Maiúsculas", acao = { maiuscula = (maiuscula + 1) % 3 }) {
                        Icon(
                            if (maiuscula == 2) Icons.Rounded.KeyboardCapslock else Icons.Rounded.KeyboardArrowUp, null, Modifier.size((24 * escala).dp),
                            tint = if (maiuscula > 0) sobre(cor(e.destaque)) else cor(e.letra),
                        )
                    }
                    linha.forEach { Letra(it.toString()) }
                    if (i == 2) Tecla(1.4f, especial, "Apagar", repete = true, acao = { enviar(Toque.Apagar) }) {
                        Icon(Icons.AutoMirrored.Rounded.Backspace, null, Modifier.size((22 * escala).dp), tint = cor(e.letra))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            val menor = letra.copy(fontSize = (15 * escala).sp)
            Tecla(1.5f, especial, "Símbolos", acao = { pagina = if (pagina == 0) 1 else 0 }) { Text(if (pagina == 0) "?123" else "ABC", style = menor) }
            Tecla(1.1f, especial, "Emojis", acao = { pagina = 2 }) { Text("☺", style = letra) }
            Letra(",")
            Tecla(4.2f, cor(e.tecla), "Espaço", acao = { enviar(Toque.Texto(" ")) }) { Text(e.nome, style = menor.copy(color = cor(e.letra).copy(alpha = .55f)), maxLines = 1) }
            Letra(".")
            if (pagina == 2) Tecla(1.4f, especial, "Apagar", repete = true, acao = { enviar(Toque.Apagar) }) {
                Icon(Icons.AutoMirrored.Rounded.Backspace, null, Modifier.size((22 * escala).dp), tint = cor(e.letra))
            }
            Tecla(1.6f, cor(e.destaque), "Enter", acao = { enviar(Toque.Enter) }) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardReturn, null, Modifier.size((22 * escala).dp), tint = sobre(cor(e.destaque)))
            }
        }
    }
}
