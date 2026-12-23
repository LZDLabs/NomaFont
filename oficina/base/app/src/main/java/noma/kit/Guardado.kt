package noma.kit

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/** Dados que ficam no aparelho. Serve para tipos simples, listas e classes @Serializable. */
object Guardado {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun arquivo(context: Context) = context.applicationContext.getSharedPreferences("guardado", Context.MODE_PRIVATE)!!

    inline fun <reified T> ler(context: Context, chave: String, padrao: T): T =
        arquivo(context).getString(chave, null)?.let { runCatching { json.decodeFromString(serializer<T>(), it) }.getOrNull() } ?: padrao

    inline fun <reified T> gravar(context: Context, chave: String, valor: T) =
        arquivo(context).edit().putString(chave, json.encodeToString(serializer<T>(), valor)).apply()
}

/** Como remember { mutableStateOf(padrao) }, mas continua lá quando o app fecha. */
@Composable
inline fun <reified T> rememberGuardado(chave: String, padrao: T): MutableState<T> {
    val context = LocalContext.current
    return remember(chave) {
        val estado = mutableStateOf(Guardado.ler(context, chave, padrao))
        object : MutableState<T> {
            override var value: T
                get() = estado.value
                set(novo) { estado.value = novo; Guardado.gravar(context, chave, novo) }
            override fun component1() = value
            override fun component2(): (T) -> Unit = { value = it }
        }
    }
}
