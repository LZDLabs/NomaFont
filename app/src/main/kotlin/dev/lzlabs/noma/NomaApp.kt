package dev.lzlabs.noma

import android.app.Application
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

/**
 * Estado que sobrevive à tela: conversa, modelo e resposta em andamento.
 * Tudo aqui é lido e alterado na thread principal; só o motor roda na thread [worker].
 */
class NomaApp : Application() {
    enum class Phase { SETUP, VERIFYING, LOADING, READY, ANSWERING, LOAD_FAILED }

    lateinit var store: ModelStore
        private set
    val messages = mutableListOf<ChatMessage>()
    var phase = Phase.SETUP
        private set
    var verifyFailed = false
        private set
    var onChange: (() -> Unit)? = null

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var handle = 0L
    private var nativeReady = false
    private val historyFile get() = File(filesDir, "conversa.json")

    override fun onCreate() {
        super.onCreate()
        store = ModelStore(this)
        store.deleteRetired()
        messages += Chat.load(historyFile)
    }

    private fun set(next: Phase) {
        phase = next
        onChange?.invoke()
    }

    /** Avança da instalação até o modelo carregado. A tela chama de tempos em tempos durante o download. */
    fun advance() {
        if (phase != Phase.SETUP) return
        when (store.state()) {
            ModelStore.State.Ready -> loadModel()
            ModelStore.State.Downloaded -> {
                set(Phase.VERIFYING)
                worker.execute {
                    val ok = runCatching { store.verify() }.getOrDefault(false)
                    main.post {
                        verifyFailed = !ok
                        set(Phase.SETUP)
                        advance()
                    }
                }
            }
            else -> Unit
        }
    }

    fun download(model: Model, allowMetered: Boolean) {
        verifyFailed = false
        store.start(model, allowMetered)
        onChange?.invoke()
    }

    private fun loadModel() {
        set(Phase.LOADING)
        val path = store.file(store.selected).path
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        worker.execute {
            val loaded = try {
                if (!nativeReady) NativeEngine.init(applicationInfo.nativeLibraryDir.toByteArray())
                nativeReady = true
                NativeEngine.load(path.toByteArray(), CONTEXT_SIZE, threads)
            } catch (e: UnsatisfiedLinkError) {
                0L
            }
            main.post {
                handle = loaded
                set(if (loaded != 0L) Phase.READY else Phase.LOAD_FAILED)
                if (loaded != 0L) worker.execute { NativeEngine.prime(loaded, Chat.SYSTEM_PROMPT.toByteArray()) }
            }
        }
    }

    fun send(text: String) {
        if (phase != Phase.READY) return
        messages += ChatMessage(true, text)
        val parts = Chat.toParts(Chat.SYSTEM_PROMPT, messages)
        val answer = ChatMessage(false, "")
        messages += answer
        val engine = handle
        NativeEngine.setStop(engine, false)
        save()
        set(Phase.ANSWERING)
        worker.execute {
            val ok = NativeEngine.generate(engine, parts, MAX_ANSWER) { utf8 ->
                val piece = utf8.decodeToString()
                main.post {
                    answer.text += piece
                    onChange?.invoke()
                }
            }
            main.post {
                if (answer.text.isBlank()) {
                    messages.remove(answer)
                    // Sem resposta, a pergunta sai do histórico para não travar as próximas.
                    if (!ok) messages.removeAt(messages.lastIndex)
                }
                failedText = if (ok) null else text
                save()
                set(Phase.READY)
            }
        }
    }

    /** Pergunta que o motor não conseguiu responder; a tela devolve o texto ao campo. */
    private var failedText: String? = null
    fun takeFailedText() = failedText.also { failedText = null }

    fun stopAnswer() {
        if (phase == Phase.ANSWERING) NativeEngine.setStop(handle, true)
    }

    fun newChat() {
        if (phase == Phase.ANSWERING) return
        messages.clear()
        save()
        onChange?.invoke()
    }

    /** Volta para a tela de escolha. Só apaga o arquivo quando ele não abriu. */
    fun changeModel() {
        if (phase != Phase.READY && phase != Phase.LOAD_FAILED) return
        if (phase == Phase.LOAD_FAILED) store.delete(store.selected)
        val old = handle
        handle = 0L
        if (old != 0L) worker.execute { NativeEngine.free(old) }
        choosing = true
        set(Phase.SETUP)
    }

    /** Verdadeiro enquanto a pessoa escolhe outro modelo, mesmo com um já baixado. */
    var choosing = false
        private set

    fun choose(model: Model) {
        choosing = false
        store.selected = model
        onChange?.invoke()
        advance()
    }

    private fun save() {
        runCatching { Chat.save(historyFile, messages) }
    }

    private companion object {
        const val CONTEXT_SIZE = 2048
        const val MAX_ANSWER = 512
    }
}
