package noma.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

data class Aba(val icone: ImageVector, val nome: String)

/** Moldura de uma tela: título grande, ações à direita, conteúdo que rola, botão principal e abas. */
@Composable
fun Tela(
    titulo: String,
    modifier: Modifier = Modifier,
    subtitulo: String? = null,
    aoVoltar: (() -> Unit)? = null,
    acoes: @Composable RowScope.() -> Unit = {},
    rodape: (@Composable () -> Unit)? = null,
    espaco: Dp = 14.dp,
    conteudo: LazyListScope.() -> Unit,
) {
    val cor = MaterialTheme.colorScheme.primary
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { rodape?.invoke() },
    ) { bordas ->
        LazyColumn(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.radialGradient(listOf(cor.copy(alpha = .16f), Color.Transparent), Offset(size.width, 0f), size.width * .95f))
            }.imePadding(),
            contentPadding = PaddingValues(20.dp, bordas.calculateTopPadding() + 14.dp, 20.dp, bordas.calculateBottomPadding() + 24.dp),
            verticalArrangement = Arrangement.spacedBy(espaco),
        ) {
            item(key = "titulo") {
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (aoVoltar != null) {
                        BotaoIcone(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", aoVoltar)
                        Spacer(Modifier.width(14.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(titulo, style = if (aoVoltar == null) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall)
                        if (subtitulo != null) Text(subtitulo, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = acoes)
                }
            }
            conteudo()
        }
    }
}

/** Barra de abas que vai em Tela(rodape = { … }). */
@Composable
fun Abas(abas: List<Aba>, atual: Int, aoMudar: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).navigationBarsPadding().padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
    ) {
        abas.forEachIndexed { i, aba ->
            val ligada = i == atual
            val fundo by animateColorAsState(if (ligada) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, label = "aba")
            val cor = if (ligada) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.weight(1f).clip(MaterialTheme.shapes.medium).clickable(role = Role.Tab) { aoMudar(i) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.clip(CircleShape).background(fundo).padding(horizontal = 18.dp, vertical = 5.dp)) { Icon(aba.icone, null, tint = cor) }
                Text(aba.nome, color = cor, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

/** Botão largo fixo embaixo, para a ação principal da tela: Tela(rodape = { AcaoFixa("Salvar") { … } }). */
@Composable
fun AcaoFixa(texto: String, icone: ImageVector? = null, ativo: Boolean = true, aoTocar: () -> Unit) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).navigationBarsPadding().padding(20.dp, 10.dp, 20.dp, 14.dp)) {
        Botao(texto, Modifier.fillMaxWidth(), icone, ativo = ativo, aoTocar = aoTocar)
    }
}

/** Encolhe de leve ao toque. */
@Composable
private fun Modifier.toque(fonte: MutableInteractionSource): Modifier {
    val apertado by fonte.collectIsPressedAsState()
    val escala by animateFloatAsState(if (apertado) .96f else 1f, mola(), label = "toque")
    return graphicsLayer { scaleX = escala; scaleY = escala }
}

@Composable
fun Cartao(
    modifier: Modifier = Modifier,
    aoTocar: (() -> Unit)? = null,
    selecionado: Boolean = false,
    cor: Color = MaterialTheme.colorScheme.surfaceContainer,
    margem: Dp = 18.dp,
    conteudo: @Composable ColumnScope.() -> Unit,
) {
    val fonte = remember { MutableInteractionSource() }
    val borda by animateColorAsState(if (selecionado) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "borda")
    val forma = MaterialTheme.shapes.large
    Column(
        modifier.toque(fonte).clip(forma).background(cor).border(if (selecionado) 2.dp else 1.dp, borda, forma)
            .then(if (aoTocar != null) Modifier.clickable(fonte, LocalIndication.current, onClick = aoTocar) else Modifier).padding(margem),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = conteudo,
    )
}

/** Cartão principal, em degradê. Um por tela. */
@Composable
fun CartaoDestaque(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    val a = MaterialTheme.colorScheme.primary
    val b = lerp(a, MaterialTheme.colorScheme.secondary, .75f)
    Column(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(Brush.linearGradient(listOf(a, b))).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { CompositionLocalProvider(LocalContentColor provides sobre(lerp(a, b, .5f))) { conteudo() } }
}

@Composable
fun Titulo(texto: String, modifier: Modifier = Modifier, acao: String? = null, aoTocar: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(texto, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (acao != null) TextButton(aoTocar) { Text(acao) }
    }
}

/** Linha de lista: símbolo, dois textos e algo no fim (seta, valor, Switch). */
@Composable
fun Linha(
    titulo: String,
    modifier: Modifier = Modifier,
    subtitulo: String? = null,
    icone: ImageVector? = null,
    cor: Color = MaterialTheme.colorScheme.primary,
    aoTocar: (() -> Unit)? = null,
    fim: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainer)
            .then(if (aoTocar != null) Modifier.clickable(onClick = aoTocar) else Modifier).padding(14.dp).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icone != null) Simbolo(icone, cor)
        Column(Modifier.weight(1f)) {
            Text(titulo, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitulo != null) Text(subtitulo, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        fim()
    }
}

@Composable
fun Simbolo(icone: ImageVector, cor: Color = MaterialTheme.colorScheme.primary, tamanho: Dp = 44.dp) {
    Box(Modifier.size(tamanho).clip(MaterialTheme.shapes.small).background(cor.copy(alpha = .16f)), Alignment.Center) {
        Icon(icone, null, Modifier.size(tamanho * .52f), tint = cor)
    }
}

enum class Estilo { CHEIO, SUAVE, PERIGO }

@Composable
fun Botao(
    texto: String,
    modifier: Modifier = Modifier,
    icone: ImageVector? = null,
    estilo: Estilo = Estilo.CHEIO,
    ativo: Boolean = true,
    aoTocar: () -> Unit,
) {
    val fonte = remember { MutableInteractionSource() }
    val c = MaterialTheme.colorScheme
    val (fundo, frente) = when (estilo) {
        Estilo.CHEIO -> c.primary to c.onPrimary
        Estilo.SUAVE -> c.surfaceContainerHighest to c.onSurface
        Estilo.PERIGO -> c.error.copy(alpha = .16f) to c.error
    }
    Button(
        aoTocar, modifier.heightIn(min = 54.dp).toque(fonte), enabled = ativo, interactionSource = fonte, shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(fundo, frente), contentPadding = PaddingValues(horizontal = 22.dp),
    ) {
        if (icone != null) {
            Icon(icone, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(texto, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
fun BotaoIcone(icone: ImageVector, descricao: String, aoTocar: () -> Unit) {
    FilledIconButton(
        aoTocar, Modifier.size(46.dp), shape = MaterialTheme.shapes.small,
        colors = IconButtonDefaults.filledIconButtonColors(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface),
    ) { Icon(icone, descricao) }
}

/** Opções em pílulas que rolam para o lado. */
@Composable
fun Escolhas(opcoes: List<String>, atual: Int, modifier: Modifier = Modifier, aoEscolher: (Int) -> Unit) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        opcoes.forEachIndexed { i, nome ->
            val ligada = i == atual
            val fundo by animateColorAsState(if (ligada) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, label = "opcao")
            Text(
                nome, Modifier.clip(CircleShape).background(fundo).clickable(role = Role.RadioButton) { aoEscolher(i) }.padding(18.dp, 11.dp),
                color = if (ligada) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

@Composable
fun Campo(
    valor: String,
    aoMudar: (String) -> Unit,
    rotulo: String,
    modifier: Modifier = Modifier,
    dica: String = "",
    tipo: KeyboardType = KeyboardType.Text,
    linhas: Int = 1,
) {
    OutlinedTextField(
        valor, aoMudar, modifier.fillMaxWidth(), label = { Text(rotulo) }, placeholder = { Text(dica) }, singleLine = linhas == 1, minLines = linhas,
        shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(keyboardType = tipo),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = Color.Transparent, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    )
}

/** Controle deslizante com nome e valor. */
@Composable
fun Deslizante(nome: String, valor: Float, faixa: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, mostra: String = valor.toInt().toString(), aoMudar: (Float) -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row {
            Text(nome, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(mostra, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        }
        Slider(valor, aoMudar, valueRange = faixa)
    }
}

/** Folha que sobe de baixo; use para criar, editar e confirmar. */
@Composable
fun Folha(titulo: String, aoFechar: () -> Unit, conteudo: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        aoFechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(titulo, style = MaterialTheme.typography.headlineSmall)
            conteudo()
        }
    }
}

@Composable
fun Vazio(icone: ImageVector, titulo: String, texto: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 44.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Simbolo(icone, tamanho = 76.dp)
        Text(titulo, style = MaterialTheme.typography.titleLarge)
        Text(texto, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** Amostras de cor, com a escolhida marcada. */
@Composable
fun Cores(atual: Color, modifier: Modifier = Modifier, opcoes: List<Color> = CORES, aoEscolher: (Color) -> Unit) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        opcoes.forEach { cor ->
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(cor).border(BorderStroke(1.dp, MaterialTheme.colorScheme.outline), CircleShape)
                    .clickable { aoEscolher(cor) }, Alignment.Center,
            ) { if (cor == atual) Icon(Icons.Rounded.Check, "Escolhida", tint = sobre(cor)) }
        }
    }
}

val CORES = listOf(
    0xFF0B0B0F, 0xFF1B1D29, 0xFF3A3F55, 0xFF8A90A6, 0xFFDFE3EE, 0xFFFFFFFF, 0xFFFF4D6D, 0xFFFF7A45, 0xFFFFC145, 0xFFB8E04A,
    0xFF2BD98F, 0xFF1CC8C8, 0xFF2F9BFF, 0xFF4C5BFF, 0xFF8B5CFF, 0xFFD65CFF, 0xFFFF6FB5, 0xFFF6D9C0, 0xFF6B4A35, 0xFF0F3D3E,
).map(::Color)
