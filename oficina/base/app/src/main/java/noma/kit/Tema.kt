package noma.kit

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun familia(recurso: Int) = FontFamily(
    listOf(400, 500, 600, 700, 800).map {
        Font(recurso, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    },
)

/** Preto ou branco, o que se lê melhor por cima de [fundo]. */
fun sobre(fundo: Color): Color = if (fundo.luminance() > 0.36f) Color(0xFF14131A) else Color.White

/** Gera o conjunto completo de cores a partir das três que a identidade do app define. */
@Composable
fun NomaTema(conteudo: @Composable () -> Unit) {
    val fundo = Identidade.fundo
    val escuro = fundo.luminance() < 0.4f
    val tinta = if (escuro) Color.White else Color(0xFF14131A)
    fun nivel(quanto: Float) = if (escuro) lerp(fundo, lerp(Color.White, Identidade.principal, .35f), quanto) else lerp(Color.White, fundo, 1 - quanto * 4)
    val texto = lerp(tinta, fundo, .04f)
    val suave = lerp(tinta, fundo, if (escuro) .36f else .38f)
    val base = if (escuro) darkColorScheme() else lightColorScheme()
    val cores = base.copy(
        primary = Identidade.principal, onPrimary = sobre(Identidade.principal),
        primaryContainer = lerp(fundo, Identidade.principal, if (escuro) .24f else .16f), onPrimaryContainer = texto,
        secondary = Identidade.secundaria, onSecondary = sobre(Identidade.secundaria),
        secondaryContainer = lerp(fundo, Identidade.secundaria, .2f), onSecondaryContainer = texto,
        tertiary = Identidade.secundaria, onTertiary = sobre(Identidade.secundaria),
        background = fundo, onBackground = texto, surface = fundo, onSurface = texto,
        surfaceVariant = nivel(.11f), onSurfaceVariant = suave, surfaceTint = Identidade.principal,
        surfaceContainerLowest = fundo, surfaceContainerLow = nivel(.05f), surfaceContainer = nivel(.07f),
        surfaceContainerHigh = nivel(.10f), surfaceContainerHighest = nivel(.14f),
        outline = lerp(fundo, tinta, .24f), outlineVariant = lerp(fundo, tinta, .1f),
    )
    val f = Identidade.fonte
    fun estilo(tamanho: Int, linha: Int, peso: Int, espaco: Double = 0.0) =
        TextStyle(fontFamily = f, fontSize = tamanho.sp, lineHeight = linha.sp, fontWeight = FontWeight(peso), letterSpacing = espaco.sp)
    MaterialTheme(
        colorScheme = cores,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(32.dp),
        ),
        typography = Typography(
            displayLarge = estilo(56, 58, 800, -1.6), displayMedium = estilo(44, 46, 800, -1.2), displaySmall = estilo(36, 40, 700, -.8),
            headlineLarge = estilo(32, 37, 700, -.7), headlineMedium = estilo(27, 32, 700, -.5), headlineSmall = estilo(23, 28, 700, -.3),
            titleLarge = estilo(20, 26, 700, -.2), titleMedium = estilo(16, 22, 600), titleSmall = estilo(14, 20, 600),
            bodyLarge = estilo(16, 24, 400), bodyMedium = estilo(14, 21, 400), bodySmall = estilo(12, 17, 500),
            labelLarge = estilo(15, 20, 600), labelMedium = estilo(13, 17, 600), labelSmall = estilo(11, 15, 600),
        ),
        content = conteudo,
    )
}

fun <T> mola() = spring<T>(dampingRatio = .72f, stiffness = Spring.StiffnessMediumLow)
