package dev.lzlabs.noma

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.Button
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
    private lateinit var picked: Model

    private lateinit var setup: View
    private lateinit var chat: View
    private lateinit var empty: View
    private lateinit var list: ListView
    private lateinit var input: EditText
    private lateinit var send: ImageButton
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var action: Button
    private lateinit var light: Button
    private lateinit var full: Button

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
        list = findViewById(R.id.list)
        input = findViewById(R.id.input)
        send = findViewById(R.id.send)
        status = findViewById(R.id.status)
        progress = findViewById(R.id.progress)
        action = findViewById(R.id.action)
        light = findViewById(R.id.light)
        full = findViewById(R.id.full)

        val recommended = Model.recommended(totalRam())
        picked = recommended
        for ((button, model) in listOf(light to Model.LIGHT, full to Model.FULL)) {
            val note = getString(if (model == Model.LIGHT) R.string.light_note else R.string.full_note)
            val tag = if (model == recommended) getString(R.string.recommended) else ""
            button.text = getString(R.string.model_option, model.title, model.sizeLabel, tag, note)
            button.setOnClickListener { picked = model; render() }
        }
        action.setOnClickListener { onAction() }

        list.adapter = adapter
        list.emptyView = empty
        list.setOnItemLongClickListener { _, _, position, _ ->
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Noma", app.messages[position].text))
            if (Build.VERSION.SDK_INT < 33) toast(R.string.copied) // o Android 13+ já avisa
            true
        }
        send.setOnClickListener {
            if (app.phase == NomaApp.Phase.ANSWERING) {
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
        val chatting = phase == NomaApp.Phase.READY || phase == NomaApp.Phase.ANSWERING
        setup.visibility = if (chatting) View.GONE else View.VISIBLE
        chat.visibility = if (chatting) View.VISIBLE else View.GONE
        if (chatting) renderChat(phase) else renderSetup(phase)
    }

    private fun renderChat(phase: NomaApp.Phase) {
        val answering = phase == NomaApp.Phase.ANSWERING
        send.setImageResource(if (answering) R.drawable.ic_stop else R.drawable.ic_send)
        send.contentDescription = getString(if (answering) R.string.stop else R.string.send)
        if (answering) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        adapter.notifyDataSetChanged()
        app.takeFailedText()?.let {
            if (input.text.isEmpty()) input.setText(it)
            toast(R.string.answer_failed)
        }
    }

    private fun renderSetup(phase: NomaApp.Phase) {
        val state = if (phase == NomaApp.Phase.SETUP && !app.choosing) app.store.state() else null
        val downloading = state as? ModelStore.State.Downloading
        val pick = phase == NomaApp.Phase.SETUP && downloading == null
        light.visibility = if (pick) View.VISIBLE else View.GONE
        full.visibility = light.visibility
        light.isSelected = picked == Model.LIGHT
        full.isSelected = picked == Model.FULL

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

    private fun isDownloaded(model: Model) = app.store.file(model).length() == model.bytes

    private fun onAction() {
        when {
            app.phase == NomaApp.Phase.LOAD_FAILED -> app.changeModel()
            app.phase != NomaApp.Phase.SETUP -> return
            !app.choosing && app.store.state() is ModelStore.State.Downloading -> app.store.cancel()
            isDownloaded(picked) -> app.choose(picked)
            app.store.freeBytes() < picked.bytes + SPARE_BYTES ->
                AlertDialog.Builder(this).setMessage(getString(R.string.no_space, picked.sizeLabel))
                    .setPositiveButton(R.string.ok, null).show()
            getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered ->
                AlertDialog.Builder(this).setMessage(getString(R.string.metered, picked.sizeLabel))
                    .setPositiveButton(R.string.use_mobile) { _, _ -> startDownload(true) }
                    .setNegativeButton(R.string.wait_wifi) { _, _ -> startDownload(false) }
                    .show()
            else -> startDownload(false)
        }
        render()
    }

    private fun startDownload(allowMetered: Boolean) {
        app.download(picked, allowMetered)
        app.choose(picked)
        render()
    }

    private fun showMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.new_chat)
            menu.add(0, 2, 1, R.string.change_model)
            menu.add(0, 3, 2, R.string.about)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> if (app.phase == NomaApp.Phase.ANSWERING) toast(R.string.wait_answer)
                    else if (app.messages.isNotEmpty()) {
                        AlertDialog.Builder(this@MainActivity).setMessage(R.string.new_chat_confirm)
                            .setPositiveButton(R.string.erase) { _, _ -> app.newChat() }
                            .setNegativeButton(R.string.cancel, null).show()
                    }
                    2 -> if (app.phase == NomaApp.Phase.ANSWERING) toast(R.string.wait_answer) else app.changeModel()
                    3 -> AlertDialog.Builder(this@MainActivity).setTitle(R.string.app_name)
                        .setMessage(getString(R.string.about_text, app.store.selected.title))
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

    private inner class MessageAdapter : BaseAdapter() {
        override fun getCount() = app.messages.size
        override fun getItem(position: Int) = app.messages[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = convertView ?: layoutInflater.inflate(R.layout.message, parent, false)
            val message = getItem(position)
            val bubble = row.findViewById<TextView>(R.id.text)
            bubble.text = message.text.ifEmpty { getString(R.string.thinking) }
            bubble.setBackgroundResource(if (message.fromUser) R.drawable.bubble_user else R.drawable.bubble_noma)
            bubble.maxWidth = (parent.width * 0.84).toInt()
            bubble.layoutParams = (bubble.layoutParams as FrameLayout.LayoutParams)
                .apply { gravity = if (message.fromUser) Gravity.END else Gravity.START }
            return row
        }
    }

    private companion object {
        const val SPARE_BYTES = 300_000_000L
    }
}
