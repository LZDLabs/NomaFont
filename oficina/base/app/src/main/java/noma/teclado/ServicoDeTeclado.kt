package noma.teclado

import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** O teclado que o Android mostra nos outros apps, com o estilo escolhido em [TecladoDoSistema]. */
class ServicoDeTeclado : InputMethodService(), LifecycleOwner, SavedStateRegistryOwner {
    private val vida = LifecycleRegistry(this)
    private val estado = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = vida
    override val savedStateRegistry get() = estado.savedStateRegistry
    private var estilo by mutableStateOf(TecladoDoSistema.PADRAO)

    override fun onCreate() {
        super.onCreate()
        estado.performRestore(null)
        vida.currentState = Lifecycle.State.CREATED
    }

    override fun onCreateInputView(): View {
        // O Compose procura estes donos na janela, que num teclado não é uma Activity.
        window?.window?.decorView?.let {
            it.setViewTreeLifecycleOwner(this)
            it.setViewTreeSavedStateRegistryOwner(this)
        }
        return ComposeView(this).apply {
            setContent { Box(Modifier.background(cor(estilo.fundo2)).navigationBarsPadding()) { TecladoVisual(estilo, aoTocar = ::receber) } }
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        estilo = TecladoDoSistema.emUso(this)
        vida.currentState = Lifecycle.State.RESUMED
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        vida.currentState = Lifecycle.State.CREATED
    }

    override fun onDestroy() {
        vida.currentState = Lifecycle.State.DESTROYED
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode() = false

    private fun receber(toque: Toque) {
        val campo = currentInputConnection ?: return
        when (toque) {
            is Toque.Texto -> campo.commitText(toque.texto, 1)
            Toque.Apagar -> sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            Toque.Enter -> if (!sendDefaultEditorAction(true)) campo.commitText("\n", 1)
        }
    }
}
