package dev.lzlabs.noma

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.io.File
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * Estado que sobrevive à tela: conversa, modelo e resposta em andamento.
 * Tudo aqui é lido e alterado na thread principal; só o motor roda na thread [worker].
 */
class NomaApp : Application() {
    enum class Phase { SETUP, VERIFYING, LOADING, READY, ANSWERING, RUNNING, INSTALLING, LOAD_FAILED }

    lateinit var store: ModelStore
        private set
    val messages = mutableListOf<ChatMessage>()
    var phase = Phase.SETUP
        private set
    var verifyFailed = false
        private set
    var onChange: (() -> Unit)? = null

    lateinit var workshop: Workshop
        private set
    private lateinit var sandbox: Sandbox
    val busy get() = phase == Phase.ANSWERING || phase == Phase.RUNNING || phase == Phase.INSTALLING

    var think: Boolean
        get() = getSharedPreferences("noma", MODE_PRIVATE).getBoolean("think", false)
        set(value) = getSharedPreferences("noma", MODE_PRIVATE).edit().putBoolean("think", value).apply()

    /** Fixo durante a conversa: mudar as instruções obrigaria o modelo a reler tudo. */
    private var system = ""
    @Volatile private var stopped = false

    /** Verdadeiro quando quem responde é o modelo grande, pela internet. */
    var cloud: Boolean
        get() = getSharedPreferences("noma", MODE_PRIVATE).getBoolean("cloud", false)
        private set(value) = getSharedPreferences("noma", MODE_PRIVATE).edit().putBoolean("cloud", value).apply()
    private val cloudClient = Cloud()

    /** Aviso da última resposta, para a tela mostrar uma vez. */
    private var notice: String? = null
    fun takeNotice() = notice.also { notice = null }

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var handle = 0L
    private var nativeReady = false
    private val historyFile get() = File(filesDir, "conversa.json")

    override fun onCreate() {
        super.onCreate()
        // Esta classe também abre no processo isolado, que não pode tocar em arquivo nenhum.
        if (Process.myUid() % 100_000 >= 90_000) return
        store = ModelStore(this)
        store.deleteRetired()
        workshop = Workshop(this)
        sandbox = Sandbox(this)
        messages += Chat.load(historyFile)
        messages.filter { it.stage == ChatMessage.Stage.BUILDING }.forEach {
            if (it.order.isEmpty()) fail(it, getString(R.string.order_gone)) else watch(it)
        }
    }

    private fun set(next: Phase) {
        phase = next
        if (!busy) live = null
        onChange?.invoke()
    }

    /** Avança da instalação até o modelo carregado. A tela chama de tempos em tempos durante o download. */
    fun advance() {
        if (phase != Phase.SETUP) return
        if (cloud) {
            refreshSystem()
            set(Phase.READY)
            return
        }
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
        refreshSystem()
        val instructions = system.toByteArray()
        val path = store.file(store.selected).path
        worker.execute {
            val loaded = openEngine(path)
            main.post {
                handle = loaded
                set(if (loaded != 0L) Phase.READY else Phase.LOAD_FAILED)
                if (loaded != 0L) worker.execute { NativeEngine.prime(loaded, instructions) }
            }
        }
    }

    private fun refreshSystem() {
        system = listOf(Chat.SYSTEM_PROMPT, workshop.describe()).filter { it.isNotEmpty() }.joinToString("\n\n")
    }

    fun send(text: String) {
        if (phase != Phase.READY) return
        messages += ChatMessage(ChatMessage.From.USER, text)
        stopped = false
        answer(FIXES)
    }

    /** Automático: cria APKs e instala pacotes sem perguntar antes. */
    var automatic: Boolean
        get() = getSharedPreferences("noma", MODE_PRIVATE).getBoolean("automatic", false)
        set(value) = getSharedPreferences("noma", MODE_PRIVATE).edit().putBoolean("automatic", value).apply()

    private val workbench = Workbench()

    fun tell(text: String) = main.post {
        notice = text
        onChange?.invoke()
    }

    /** Manda a oficina criar um app ou, com [previous], mudar um que ela já fez. */
    fun order(request: String, previous: ChatMessage? = null) {
        messages += ChatMessage(ChatMessage.From.USER, request)
        val answer = ChatMessage(ChatMessage.From.NOMA, getString(R.string.order_sent), stage = ChatMessage.Stage.BUILDING)
        messages += answer
        onChange?.invoke()
        thread {
            val result = runCatching { workbench.create(request, previous?.let { Workbench.Order.parse(it.order) }) }
            main.post {
                result.onSuccess {
                    answer.order = it.toString()
                    watch(answer)
                }.onFailure { fail(answer, it.message.orEmpty()) }
                save()
                onChange?.invoke()
            }
        }
    }

    private fun fail(answer: ChatMessage, reason: String) {
        answer.stage = ChatMessage.Stage.FAILED
        answer.text = getString(R.string.order_failed, reason)
    }

    private val watching = mutableSetOf<String>()

    /** Acompanha o pedido até o fim, também depois de fechar e abrir o Noma. */
    private fun watch(answer: ChatMessage) {
        val order = Workbench.Order.parse(answer.order) ?: return
        if (!watching.add(order.id)) return
        thread {
            while (true) {
                val found = runCatching { workbench.look(order) }
                val progress = found.getOrNull()
                // Sem internet o pedido continua na nuvem; só para se ele não existe mais.
                val gone = (found.exceptionOrNull() as? Cloud.CloudError)?.wait == 404
                val finished = gone || progress?.state == "pronto" || progress?.state == "falhou"
                main.post {
                    if (progress != null) answer.steps = progress.steps.joinToString("\n")
                    if (finished) {
                        watching -= order.id
                        if (progress?.state == "pronto") {
                            answer.stage = ChatMessage.Stage.READY
                            answer.text = getString(R.string.order_ready, progress.name)
                        } else fail(answer, progress?.error ?: getString(R.string.order_gone))
                        save()
                    }
                    if (progress != null || finished) onChange?.invoke()
                }
                if (finished) return@thread
                Thread.sleep(if (onChange == null) 20_000 else 4_000)
            }
        }
    }

    /** O APK de uma mensagem, baixado uma vez só. */
    fun apk(message: ChatMessage): File {
        val order = checkNotNull(Workbench.Order.parse(message.order))
        val file = File(cacheDir, "${order.id}.apk")
        if (!file.exists()) workbench.fetch(order, file)
        return file
    }

    private var lastAutomatic = ""

    /** O que está acontecendo agora, para a linha de atividades. */
    var live: String? = null
        private set

    // A nuvem manda centenas de pedaços por segundo; a tela recebe tudo junto, algumas vezes por segundo.
    private val pending = StringBuilder()
    private val pendingThought = StringBuilder()
    private var pendingLive: String? = null
    private var flushing = false

    private fun show(answer: ChatMessage, piece: String, isThought: Boolean) {
        synchronized(pending) {
            (if (isThought) pendingThought else pending).append(piece)
            if (flushing) return
            flushing = true
        }
        main.postDelayed({ flush(answer) }, 120)
    }

    private fun flush(answer: ChatMessage, finished: Boolean = false) {
        synchronized(pending) {
            answer.text = Chat.fence(answer.text + pending, finished)
            answer.thinking += pendingThought
            pendingLive?.let { live = it }
            pending.clear()
            pendingThought.clear()
            pendingLive = null
            flushing = false
        }
        onChange?.invoke()
    }

    private fun live(text: String?) = main.post {
        live = text
        onChange?.invoke()
    }

    private fun step(message: ChatMessage?, text: String) {
        message ?: return
        message.steps += (if (message.steps.isEmpty()) "" else "\n") + text
        onChange?.invoke()
    }

    private fun lines(text: String) = text.count { it == '\n' } + 1

    /** Gera uma resposta. Se ela tiver um programa, executa; se ele falhar, pede a correção até [fixes] vezes. */
    private fun answer(fixes: Int) {
        val localParts = Chat.toParts(system, messages)
        val app = Chat.wantsApp(messages)
        val extra = if (app) "\n\n" + assets.open("apps.txt").use { it.readBytes().decodeToString().trim() } else ""
        val parts = Chat.toParts(system.replace(Chat.WHERE_LOCAL, Chat.WHERE_CLOUD) + extra + Chat.THINK_IN_PORTUGUESE, messages)
        parts[parts.lastIndex] += Chat.THINK_REMINDER.toByteArray()
        val answer = ChatMessage(ChatMessage.From.NOMA, "")
        messages += answer
        if (fixes < FIXES) step(answer, getString(R.string.step_fixing))
        val thinking = think
        val online = cloud
        if (handle != 0L) NativeEngine.setStop(handle, false)
        live = getString(R.string.thinking)
        save()
        set(Phase.ANSWERING)
        worker.execute {
            val written = StringBuilder()
            var start = System.nanoTime()
            var thought = false
            val onText = { piece: String, isThought: Boolean ->
                if (isThought) thought = true
                else {
                    if (written.isEmpty()) {
                        val seconds = (System.nanoTime() - start) / 1_000_000_000
                        if (thought) main.post { step(answer, getString(R.string.step_thought, maxOf(1, seconds.toInt()))) }
                        live(getString(R.string.writing))
                    }
                    written.append(piece)
                    val code = Chat.fence(written.toString(), false).indexOf("```")
                    if (code >= 0 && '\n' in piece) synchronized(pending) {
                        pendingLive = getString(R.string.writing_code, lines(written.substring(code)) - 1)
                    }
                }
                show(answer, piece, isThought)
                // Com o programa completo, para aqui: quem mostra o resultado é a execução, não um palpite.
                !stopped && (isThought || !piece.contains('`') || Chat.code(written.toString()) == null)
            }
            var problem: String? = null
            var ok = true
            if (online) {
                var request = parts
                var attempt = 0
                var continued = false
                while (true) {
                    attempt++
                    problem = null
                    start = System.nanoTime()
                    try {
                        val whole = cloudClient.generate(request, (thinking || app) && !continued, if (continued) withoutFence(onText) else onText)
                        if (!whole) {
                            problem = getString(R.string.cut)
                            // App cortado pelo limite: pede o resto uma vez.
                            if (!continued && !stopped && Chat.HTML in Chat.fence(written.toString(), false)) {
                                continued = true
                                attempt = 0
                                request = parts + listOf("assistant", written.toString(), "user", CONTINUE).map { it.toByteArray() }
                                continue
                            }
                        }
                    } catch (e: Cloud.CloudError) {
                        if (stopped) break
                        problem = e.message
                        // Cota por minuto: espera a vez e tenta de novo.
                        if ((written.isEmpty() || continued) && e.wait in 1..65 && attempt < 3) {
                            for (left in e.wait downTo 1) {
                                if (stopped) break
                                live(getString(R.string.waiting_turn, left))
                                Thread.sleep(1000)
                            }
                            live(getString(R.string.thinking))
                            if (!stopped) continue
                        }
                    }
                    break
                }
            }
            // Fora da nuvem, ou quando ela falha antes de escrever, responde o modelo do celular, se houver um.
            if (!online || (problem != null && written.isEmpty())) {
                if (localReady()) live(getString(if (handle == 0L) R.string.loading else R.string.thinking))
                val engine = localEngine()
                if (engine != 0L && !stopped) {
                    if (online) {
                        problem = getString(R.string.used_local, problem)
                        main.post { answer.thinking = "" }
                    }
                    ok = NativeEngine.generate(engine, localParts, MAX_ANSWER, if (thinking) MAX_THINK else 0) { utf8, isThought ->
                        onText(utf8.decodeToString(), isThought)
                    }
                } else ok = stopped
            }
            main.post {
                flush(answer, finished = true)
                notice = problem
                finishAnswer(answer, ok, fixes)
            }
        }
    }

    /** Na continuação, o modelo às vezes abre o bloco de código de novo; essa linha não pode entrar no meio do app. */
    private fun withoutFence(onText: (String, Boolean) -> Boolean): (String, Boolean) -> Boolean {
        val start = StringBuilder()
        var checked = false
        return { piece, isThought ->
            if (isThought || checked) onText(piece, isThought)
            else {
                start.append(piece)
                if (start.length < 12 && '\n' !in start) true
                else {
                    checked = true
                    onText(if (start.startsWith("```html")) start.substring(start.indexOf("\n") + 1) else start.toString(), false)
                }
            }
        }
    }

    private fun localReady() = handle != 0L || store.selected.let { store.file(it).length() == it.bytes }

    /** Na thread [worker]: o motor aberto ou, na nuvem, o último modelo baixado, aberto só quando faz falta. */
    private fun localEngine(): Long {
        if (handle != 0L) return handle
        val model = store.selected.takeIf { store.file(it).length() == it.bytes } ?: return 0L
        handle = openEngine(store.file(model).path)
        return handle
    }

    private fun openEngine(path: String): Long = try {
        if (!nativeReady) NativeEngine.init(applicationInfo.nativeLibraryDir.toByteArray())
        nativeReady = true
        val threads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
        NativeEngine.load(path.toByteArray(), CONTEXT_SIZE, threads)
    } catch (e: UnsatisfiedLinkError) {
        0L
    }

    private fun finishAnswer(answer: ChatMessage, ok: Boolean, fixes: Int) {
        val question = messages.getOrNull(messages.lastIndex - 1)
        if (answer.text.isBlank()) {
            messages.remove(answer)
            // Sem resposta, a pergunta sai do histórico para não travar as próximas.
            if (!ok && question != null && question.fromUser) {
                messages.remove(question)
                failedText = question.text
            }
        }
        save()
        val code = Chat.code(answer.text)
        if (code != null && !stopped) {
            step(answer, getString(if (code.language == "html") R.string.step_app else R.string.step_program, lines(code.source), if (code.language == "c") "C" else "Python"))
            if (code.language == "html") testApp(code, answer, fixes) else execute(code, fixes)
        } else set(Phase.READY)
    }

    /** Erros de cada app aberto, por nome; a tela oferece a correção. */
    val appErrors = mutableMapOf<String, MutableSet<String>>()

    /** Guarda o app, abre escondido para ver se dá erro e, se der, pede a correção. */
    private fun testApp(code: Code, answer: ChatMessage, fixes: Int) {
        workshop.saveApp(code.source)
        live = getString(R.string.testing_app)
        set(Phase.RUNNING)
        AppKit.test(this, code.source) { errors ->
            step(answer, if (errors.isEmpty()) getString(R.string.step_app_ok) else getString(R.string.step_app_bad))
            if (errors.isEmpty() || stopped || fixes == 0) {
                if (errors.isNotEmpty()) messages += ChatMessage(ChatMessage.From.RESULT, errors.joinToString("\n"), ok = false)
                save()
                set(Phase.READY)
            } else fixApp(errors, fixes - 1)
        }
    }

    fun fixApp(errors: Collection<String>, fixes: Int = FIXES - 1) {
        messages += ChatMessage(ChatMessage.From.RESULT, errors.joinToString("\n"), ok = false)
        stopped = false
        answer(fixes)
    }

    private fun execute(code: Code, fixes: Int) {
        val writer = messages.lastOrNull { it.from == ChatMessage.From.NOMA }
        live = getString(R.string.running)
        set(Phase.RUNNING)
        worker.execute {
            val result = runCatching { sandbox.run(code.language, code.source, workshop.files(), workshop.wheels()) }
                .getOrElse { RunResult(false, "", "O ambiente falhou: ${it.message}") }
            val saved = workshop.save(result.files)
            main.post {
                step(writer, getString(if (result.ok) R.string.step_ran else R.string.step_ran_bad))
                messages += ChatMessage(ChatMessage.From.RESULT, Chat.resultText(result, saved), ok = result.ok, missing = result.missing)
                save()
                // Pacote que falta depende da pessoa: a tela oferece a instalação.
                if (!result.ok && result.missing.isEmpty() && fixes > 0 && !stopped) answer(fixes - 1) else {
                    set(Phase.READY)
                    if (automatic && result.missing.isNotEmpty() && result.missing != lastAutomatic) {
                        lastAutomatic = result.missing
                        background({ workshop.install(workshop.find(result.missing)) }) { done ->
                            done.onSuccess { retryLast() }.onFailure { tell(it.message.orEmpty()) }
                        }
                    }
                }
            }
        }
    }

    fun runAgain(code: Code) {
        if (phase != Phase.READY) return
        stopped = false
        execute(code, 0)
    }

    /** Trabalho com internet ou compilador, fora da tela. Erros viram texto. */
    fun <T> background(work: () -> T, done: (Result<T>) -> Unit) {
        if (phase != Phase.READY) return
        live = getString(R.string.working)
        set(Phase.INSTALLING)
        worker.execute {
            val result = runCatching(work)
            main.post {
                set(Phase.READY)
                done(result)
            }
        }
    }

    /** Depois de instalar, roda de novo o último programa. */
    fun retryLast() {
        val code = messages.lastOrNull { it.from == ChatMessage.From.NOMA }?.let { Chat.code(it.text) } ?: return
        if (phase != Phase.READY) return
        stopped = false
        execute(code, FIXES)
    }

    /** O pacote não serve ou não foi aceito: o Noma refaz sem ele. */
    fun solveWithout(module: String) {
        if (phase != Phase.READY) return
        messages += ChatMessage(ChatMessage.From.RESULT, "O módulo $module não está disponível. Faça sem ele, só com a biblioteca padrão.", ok = false)
        stopped = false
        answer(FIXES - 1)
    }

    /** Pergunta que o motor não conseguiu responder; a tela devolve o texto ao campo. */
    private var failedText: String? = null
    fun takeFailedText() = failedText.also { failedText = null }

    fun stopAnswer() {
        stopped = true
        if (phase != Phase.ANSWERING) return
        if (handle != 0L) NativeEngine.setStop(handle, true)
        if (cloud) thread { cloudClient.stop() }
    }

    fun newChat() {
        if (busy) return
        messages.clear()
        if (::workshop.isInitialized) refreshSystem()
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
        cloud = false
        store.selected = model
        onChange?.invoke()
        advance()
    }

    fun chooseCloud() {
        choosing = false
        cloud = true
        store.cancel()
        advance()
    }

    private fun save() {
        runCatching { Chat.save(historyFile, messages) }
    }

    private companion object {
        const val CONTEXT_SIZE = 4096
        const val MAX_ANSWER = 900
        const val MAX_THINK = 600
        const val CONTINUE = "A resposta foi cortada. Continue exatamente do caractere onde parou, sem repetir nada, sem comentar e sem abrir outro bloco de código. Feche o documento e o bloco no fim."
        const val FIXES = 2
    }
}
