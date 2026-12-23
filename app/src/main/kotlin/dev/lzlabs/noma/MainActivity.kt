package dev.lzlabs.noma

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val app get() = application as NomaApp
    private val ui = Handler(Looper.getMainLooper())
    private val adapter = MessageAdapter()
    /** Nulo é a nuvem. */
    private var picked: Model? = null

    private lateinit var setup: View
    private lateinit var chat: View
    private lateinit var empty: View
    private lateinit var list: ListView
    private lateinit var activity: TextView
    private lateinit var input: EditText
    private lateinit var send: ImageButton
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var think: CheckBox
    private lateinit var action: Button
    private lateinit var options: Map<Model?, Button>

    private val poll = object : Runnable {
        override fun run() {
            if (app.phase == NomaApp.Phase.SETUP) {
                if (!app.choosing) app.advance()
                render()
            }
            ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.main)
        applyInsets(findViewById(R.id.root))
        setup = findViewById(R.id.setup)
        chat = findViewById(R.id.chat)
        empty = findViewById(R.id.empty)
        activity = findViewById(R.id.activity)
        list = findViewById(R.id.list)
        input = findViewById(R.id.input)
        send = findViewById(R.id.send)
        status = findViewById(R.id.status)
        progress = findViewById(R.id.progress)
        action = findViewById(R.id.action)
        options = mapOf(
            null to findViewById(R.id.cloud),
            Model.CODER to findViewById(R.id.coder),
            Model.GENIUS to findViewById(R.id.genius),
            Model.SMART to findViewById(R.id.smart),
        )

        val recommended = Model.recommended(totalRam())
        for ((model, button) in options) {
            button.setOnClickListener { picked = model; render() }
            if (model == null) {
                button.setText(R.string.cloud_option)
                continue
            }
            val tag = if (model == recommended) getString(R.string.recommended) else ""
            button.text = getString(R.string.model_option, model.title, model.sizeLabel, tag, getString(model.note))
        }
        action.setOnClickListener { onAction() }

        list.adapter = adapter
        list.emptyView = empty
        list.setOnItemLongClickListener { _, _, position, _ ->
            messageActions(app.messages[position])
            true
        }
        send.setOnClickListener {
            if (app.busy) {
                app.stopAnswer()
            } else {
                val text = input.text.toString().trim()
                if (text.isNotEmpty() && app.phase == NomaApp.Phase.READY) {
                    input.text.clear()
                    app.send(text)
                    list.setSelection(adapter.count - 1)
                }
            }
        }
        think = findViewById(R.id.think)
        think.isChecked = app.think
        think.setOnCheckedChangeListener { _, checked -> app.think = checked }
        findViewById<View>(R.id.menu).setOnClickListener(::showMenu)
    }

    override fun onStart() {
        super.onStart()
        app.onChange = ::render
        ui.post(poll)
        render()
    }

    override fun onStop() {
        app.onChange = null
        ui.removeCallbacks(poll)
        super.onStop()
    }

    private fun render() {
        val phase = app.phase
        val chatting = phase == NomaApp.Phase.READY || app.busy
        setup.visibility = if (chatting) View.GONE else View.VISIBLE
        chat.visibility = if (chatting) View.VISIBLE else View.GONE
        if (chatting) renderChat(phase) else renderSetup(phase)
    }

    private fun renderChat(phase: NomaApp.Phase) {
        val answering = phase != NomaApp.Phase.READY
        activity.visibility = if (phase == NomaApp.Phase.RUNNING || phase == NomaApp.Phase.INSTALLING) View.VISIBLE else View.GONE
        activity.setText(if (phase == NomaApp.Phase.INSTALLING) R.string.working else R.string.running)
        send.setImageResource(if (answering) R.drawable.ic_stop else R.drawable.ic_send)
        send.contentDescription = getString(if (answering) R.string.stop else R.string.send)
        if (answering) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        adapter.notifyDataSetChanged()
        val failed = app.takeFailedText()
        if (failed != null && input.text.isEmpty()) input.setText(failed)
        val notice = app.takeNotice() ?: failed?.let { getString(R.string.answer_failed) }
        notice?.let { Toast.makeText(this, it, Toast.LENGTH_LONG).show() }
    }

    private fun renderSetup(phase: NomaApp.Phase) {
        val state = if (phase == NomaApp.Phase.SETUP && !app.choosing) app.store.state() else null
        val downloading = state as? ModelStore.State.Downloading
        val pick = phase == NomaApp.Phase.SETUP && downloading == null
        for ((model, button) in options) {
            button.visibility = if (pick) View.VISIBLE else View.GONE
            button.isSelected = picked == model
        }

        progress.visibility = if (pick || phase == NomaApp.Phase.LOAD_FAILED) View.GONE else View.VISIBLE
        progress.isIndeterminate = downloading == null
        downloading?.let { progress.progress = it.percent }

        status.text = when {
            phase == NomaApp.Phase.VERIFYING -> getString(R.string.verifying)
            phase == NomaApp.Phase.LOADING -> getString(R.string.loading)
            phase == NomaApp.Phase.LOAD_FAILED -> getString(R.string.load_failed)
            downloading?.waiting == true -> getString(R.string.waiting, downloading.percent)
            downloading != null -> getString(R.string.downloading, downloading.percent)
            app.verifyFailed || state == ModelStore.State.Failed -> getString(R.string.download_failed)
            else -> getString(R.string.setup_text)
        }
        action.visibility =
            if (phase == NomaApp.Phase.VERIFYING || phase == NomaApp.Phase.LOADING) View.GONE else View.VISIBLE
        action.text = getString(
            when {
                downloading != null -> R.string.cancel
                phase == NomaApp.Phase.LOAD_FAILED -> R.string.choose_again
                isDownloaded(picked) -> R.string.use
                else -> R.string.download
            },
        )
    }

    /** A nuvem está sempre pronta. */
    private fun isDownloaded(model: Model?) = model == null || app.store.file(model).length() == model.bytes

    private fun onAction() {
        val picked = picked
        when {
            app.phase == NomaApp.Phase.LOAD_FAILED -> app.changeModel()
            app.phase != NomaApp.Phase.SETUP -> return
            !app.choosing && app.store.state() is ModelStore.State.Downloading -> app.store.cancel()
            picked == null -> app.chooseCloud()
            isDownloaded(picked) -> app.choose(picked)
            app.store.freeBytes() < picked.bytes + SPARE_BYTES ->
                AlertDialog.Builder(this).setMessage(getString(R.string.no_space, picked.sizeLabel))
                    .setPositiveButton(R.string.ok, null).show()
            getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered ->
                AlertDialog.Builder(this).setMessage(getString(R.string.metered, picked.sizeLabel))
                    .setPositiveButton(R.string.use_mobile) { _, _ -> startDownload(picked, true) }
                    .setNegativeButton(R.string.wait_wifi) { _, _ -> startDownload(picked, false) }
                    .show()
            else -> startDownload(picked, false)
        }
        render()
    }

    private fun startDownload(model: Model, allowMetered: Boolean) {
        app.download(model, allowMetered)
        app.choose(model)
        render()
    }

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.new_chat)
            menu.add(0, 4, 1, R.string.workshop)
            menu.add(0, 2, 2, R.string.change_model)
            menu.add(0, 3, 3, R.string.about)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> if (app.busy) toast(R.string.wait_answer)
                    else if (app.messages.isNotEmpty()) {
                        AlertDialog.Builder(this@MainActivity).setMessage(R.string.new_chat_confirm)
                            .setPositiveButton(R.string.erase) { _, _ -> app.newChat() }
                            .setNegativeButton(R.string.cancel, null).show()
                    }
                    4 -> showWorkshop()
                    2 -> if (app.busy) toast(R.string.wait_answer) else app.changeModel()
                    3 -> AlertDialog.Builder(this@MainActivity).setTitle(R.string.app_name)
                        .setMessage(getString(R.string.about_text, if (app.cloud) "Nuvem" else app.store.selected.title))
                        .setPositiveButton(R.string.ok, null).show()
                }
                true
            }
        }.show()
    }

    /** O Android 15+ desenha atrás das barras do sistema; aqui o conteúdo volta para a área visível. */
    private fun applyInsets(root: View) {
        if (Build.VERSION.SDK_INT < 30) return
        window.setDecorFitsSystemWindows(false)
        root.setOnApplyWindowInsetsListener { v, insets ->
            val i = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout(),
            )
            v.setPadding(i.left, i.top, i.right, i.bottom)
            WindowInsets.CONSUMED
        }
    }

    private fun totalRam() = ActivityManager.MemoryInfo()
        .also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem

    private fun toast(text: Int) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private var openThought: ChatMessage? = null

    /** Código em letra de máquina, com fundo; as cercas ``` somem. */
    private fun styled(raw: String): CharSequence {
        val out = SpannableStringBuilder()
        raw.split("```").forEachIndexed { i, part ->
            if (i % 2 == 0) {
                out.append(Chat.display(part).trim('\n'))
                return@forEachIndexed
            }
            val code = if ('\n' in part) part.substringAfter('\n').trimEnd() else ""
            if (out.isNotEmpty()) out.append("\n\n")
            val start = out.length
            out.append(code)
            for (span in listOf(TypefaceSpan("monospace"), RelativeSizeSpan(0.8f), ForegroundColorSpan(getColor(R.color.code)))) {
                out.setSpan(span, start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            out.append("\n\n")
        }
        return out.trimEnd()
    }

    private fun copy(text: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Noma", text))
        if (Build.VERSION.SDK_INT < 33) toast(R.string.copied) // o Android 13+ já avisa
    }

    private fun messageActions(message: ChatMessage) {
        val code = if (message.from == ChatMessage.From.NOMA) Chat.code(message.text) else null
        if (code == null) return copy(Chat.display(message.text))
        val actions = buildList<Pair<Int, () -> Unit>> {
            add(R.string.copy_code to { copy(code.source) })
            add(R.string.copy_all to { copy(Chat.display(message.text)) })
            add(R.string.run_again to { app.runAgain(code) })
            add(R.string.save_code to {
                export(code.source.toByteArray(), if (code.language == "c") "programa.c" else "programa.py")
            })
            if (code.language == "c") add(R.string.save_binary to {
                app.background({ app.workshop.buildBinary(code.source).readBytes() }) { result ->
                    result.onSuccess { export(it, "programa") }.onFailure(::showError)
                }
            })
        }
        AlertDialog.Builder(this).setItems(actions.map { getString(it.first) }.toTypedArray()) { _, i -> actions[i].second() }.show()
    }

    private var exporting: ByteArray? = null

    private fun export(data: ByteArray, name: String) {
        exporting = data
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name)
        runCatching { startActivityForResult(intent, 1) }.onFailure(::showError)
    }

    @Deprecated("Activity simples, sem AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val bytes = exporting ?: return
        exporting = null
        val target = data?.data ?: return
        runCatching { contentResolver.openOutputStream(target)!!.use { it.write(bytes) } }
            .onSuccess { toast(R.string.saved) }.onFailure(::showError)
    }

    private fun showError(e: Throwable) {
        AlertDialog.Builder(this).setMessage(e.message ?: e.toString()).setPositiveButton(R.string.ok, null).show()
    }

    /** Mostra o que será instalado antes de baixar: o nome veio do modelo, que pode ter inventado. */
    private fun offerPackage(module: String) {
        app.background({ app.workshop.find(module) }) { found ->
            found.onFailure { error ->
                AlertDialog.Builder(this).setMessage(error.message)
                    .setPositiveButton(R.string.do_without) { _, _ -> app.solveWithout(module) }
                    .setNegativeButton(R.string.cancel, null).show()
            }.onSuccess { info ->
                AlertDialog.Builder(this).setTitle(getString(R.string.install, info.name))
                    .setMessage(getString(R.string.install_text, info.name, info.version, info.summary, maxOf(1, info.size / 1000).toInt()))
                    .setPositiveButton(R.string.install_ok) { _, _ ->
                        app.background({ app.workshop.install(info) }) { done ->
                            done.onSuccess { app.retryLast() }.onFailure(::showError)
                        }
                    }
                    .setNeutralButton(R.string.do_without) { _, _ -> app.solveWithout(module) }
                    .setNegativeButton(R.string.cancel, null).show()
            }
        }
    }

    private fun showWorkshop() {
        val files = app.workshop.files().keys.sorted()
        val packages = app.workshop.packageFiles().map { it.name }
        val builder = AlertDialog.Builder(this).setTitle(R.string.workshop).setNegativeButton(R.string.close, null)
        if (files.isEmpty() && packages.isEmpty()) {
            builder.setMessage(R.string.workshop_empty).show()
            return
        }
        val labels = files + packages.map { getString(R.string.package_label, it.substringBefore('-'), it.split('-')[1]) }
        builder.setItems(labels.toTypedArray()) { _, i -> openItem((files + packages)[i], i < files.size) }
        if (packages.isNotEmpty()) builder.setPositiveButton(R.string.update_packages) { _, _ ->
            app.background({ app.workshop.updateAll() }) { result ->
                result.onSuccess { n -> Toast.makeText(this, getString(R.string.updated, n), Toast.LENGTH_LONG).show() }.onFailure(::showError)
            }
        }
        builder.show()
    }

    private fun openItem(name: String, file: Boolean) {
        val data = if (file) app.workshop.files()[name] else null
        val builder = AlertDialog.Builder(this).setTitle(name)
            .setNegativeButton(R.string.erase) { _, _ -> app.workshop.delete(name) }
            .setPositiveButton(R.string.close, null)
        if (data != null) builder.setMessage(data.decodeToString().take(4000))
            .setNeutralButton(R.string.save_code) { _, _ -> export(data, name.substringAfterLast('/')) }
        builder.show()
    }

    private inner class MessageAdapter : BaseAdapter() {
        override fun getCount() = app.messages.size
        override fun getItem(position: Int) = app.messages[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: layoutInflater.inflate(R.layout.message, parent, false)
            val message = getItem(position)
            val bubble = row.findViewById<View>(R.id.bubble)
            val text = row.findViewById<TextView>(R.id.text)
            val thought = row.findViewById<TextView>(R.id.thought)
            val install = row.findViewById<Button>(R.id.install)
            val result = message.from == ChatMessage.From.RESULT
            val live = position == count - 1 && app.phase == NomaApp.Phase.ANSWERING

            text.text = if (result) message.text else styled(message.text)
            text.visibility = if (message.text.isEmpty() && message.thinking.isNotEmpty()) View.GONE else View.VISIBLE
            if (message.text.isEmpty()) text.setText(R.string.thinking)
            text.typeface = if (result) Typeface.MONOSPACE else Typeface.DEFAULT
            text.textSize = if (result) 13f else 16f

            // Enquanto pensa, mostra o fim do raciocínio; depois, só a linha para abrir.
            thought.visibility = if (message.thinking.isEmpty()) View.GONE else View.VISIBLE
            val thinkingNow = live && message.text.isEmpty()
            thought.text = when {
                thinkingNow -> getString(R.string.thinking) + "\n" + message.thinking.trim().takeLast(220)
                message === openThought -> getString(R.string.thought_open) + "\n" + message.thinking.trim()
                else -> getString(R.string.thought_closed)
            }
            thought.setOnClickListener {
                openThought = if (openThought === message) null else message
                notifyDataSetChanged()
            }

            install.visibility = if (message.missing.isNotEmpty() && position == count - 1) View.VISIBLE else View.GONE
            install.text = getString(R.string.install, message.missing)
            install.setOnClickListener { offerPackage(message.missing) }

            bubble.setBackgroundResource(
                when {
                    message.fromUser -> R.drawable.bubble_user
                    !result -> R.drawable.bubble_noma
                    message.ok -> R.drawable.bubble_ok
                    else -> R.drawable.bubble_error
                },
            )
            val width = (parent.width * if (message.fromUser) 0.84 else 0.95).toInt()
            text.maxWidth = width
            thought.maxWidth = width
            bubble.layoutParams = (bubble.layoutParams as FrameLayout.LayoutParams)
                .apply { gravity = if (message.fromUser) Gravity.END else Gravity.START }
            return row
        }
    }

    private companion object {
        const val SPARE_BYTES = 300_000_000L
    }
}
