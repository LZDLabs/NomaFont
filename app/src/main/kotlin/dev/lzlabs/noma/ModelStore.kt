package dev.lzlabs.noma

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest

/** Baixa o modelo pelo gerenciador do Android, que continua e retoma mesmo com o app fechado. */
class ModelStore(private val context: Context) {
    sealed interface State {
        data object Missing : State
        data class Downloading(val percent: Int, val waiting: Boolean) : State
        data object Downloaded : State // falta conferir
        data object Failed : State
        data object Ready : State
    }

    private val prefs = context.getSharedPreferences("noma", Context.MODE_PRIVATE)
    private val downloads = context.getSystemService(DownloadManager::class.java)
    private val dir get() = context.getExternalFilesDir("modelos") ?: error("armazenamento indisponível")

    var selected: Model
        get() = Model.entries.firstOrNull { it.name == prefs.getString("model", null) } ?: Model.SMART
        set(value) = prefs.edit().putString("model", value.name).apply()

    fun file(model: Model) = File(dir, model.file)
    private fun part(model: Model) = File(dir, model.file + ".part")
    fun freeBytes() = dir.usableSpace

    fun start(model: Model, allowMetered: Boolean) {
        cancel()
        part(model).delete()
        val request = DownloadManager.Request(Uri.parse(model.url))
            .setTitle(context.getString(R.string.download_title))
            .setDestinationUri(Uri.fromFile(part(model)))
            .setAllowedOverMetered(allowMetered)
            .setAllowedOverRoaming(false)
        val id = downloads.enqueue(request)
        prefs.edit().putLong("download", id).putString("model", model.name).apply()
    }

    fun cancel() {
        val id = prefs.getLong("download", -1)
        if (id >= 0) downloads.remove(id)
        prefs.edit().remove("download").apply()
    }

    fun state(): State {
        if (file(selected).length() == selected.bytes) return State.Ready
        val id = prefs.getLong("download", -1)
        if (id < 0) return State.Missing
        downloads.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (c == null || !c.moveToFirst()) return State.Missing
            fun long(column: String) = c.getLong(c.getColumnIndexOrThrow(column))
            return when (long(DownloadManager.COLUMN_STATUS).toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> State.Downloaded
                DownloadManager.STATUS_FAILED -> State.Failed
                else -> State.Downloading(
                    percent = (long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR) * 100 / selected.bytes).toInt().coerceIn(0, 100),
                    waiting = long(DownloadManager.COLUMN_STATUS).toInt() != DownloadManager.STATUS_RUNNING,
                )
            }
        }
    }

    /** Confere tamanho e SHA-256 antes de aceitar. Demora alguns segundos: chame fora da thread de tela. */
    fun verify(): Boolean {
        val model = selected
        val part = part(model)
        val ok = part.length() == model.bytes && sha256(part) == model.sha256 && part.renameTo(file(model))
        cancel() // tira da lista do sistema; se não passou, também apaga o arquivo ruim
        if (!ok) part.delete()
        return ok
    }

    /** Apaga modelos de versões antigas do app, que só ocupariam espaço. */
    fun deleteRetired() {
        val current = Model.entries.map { it.file }
        dir.listFiles { f -> f.name.endsWith(".gguf") && f.name !in current }?.forEach { it.delete() }
    }

    fun delete(model: Model) = file(model).delete()

    companion object {
        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(1 shl 20)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
