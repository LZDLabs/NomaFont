package dev.lzlabs.noma

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Conversa com a oficina: o computador do Noma na nuvem, que cria, compila, testa e assina o APK. */
class Workbench(private val url: String = URL_WORKBENCH) {
    /** O que o celular guarda para acompanhar e, depois, mudar um app. */
    data class Order(val id: String, val secret: String) {
        override fun toString() = "$id $secret"
        companion object {
            fun parse(text: String): Order? = text.split(' ').takeIf { it.size == 2 }?.let { Order(it[0], it[1]) }
        }
    }

    class Progress(val state: String, val steps: List<String>, val name: String, val error: String, val apk: String)

    fun create(request: String, previous: Order?): Order {
        val body = JSONObject().put("acao", "criar").put("pedido", request)
        previous?.let { body.put("anterior", it.id).put("segredoAnterior", it.secret) }
        val answer = call(body)
        return Order(answer.getString("id"), answer.getString("segredo"))
    }

    fun look(order: Order): Progress {
        val o = call(JSONObject().put("acao", "ver").put("id", order.id).put("segredo", order.secret))
        val steps = o.optJSONArray("passos")
        fun text(key: String) = if (o.isNull(key)) "" else o.optString(key)
        return Progress(text("estado"), (0 until (steps?.length() ?: 0)).map { steps!!.getString(it) }, text("nome"), text("erro"), text("apk"))
    }

    /** Baixa o APK pronto. */
    fun fetch(order: Order, target: File) {
        val address = look(order).apk.ifEmpty { throw Cloud.CloudError("O APK não está mais guardado na nuvem.") }
        val part = File(target.path + ".parte")
        try {
            URL(address).openStream().use { input -> part.outputStream().use(input::copyTo) }
        } catch (e: IOException) {
            throw Cloud.CloudError("O download do APK falhou. Confira a internet.")
        }
        part.renameTo(target)
    }

    private fun call(body: JSONObject): JSONObject {
        val open = URL(url).openConnection() as HttpURLConnection
        try {
            open.requestMethod = "POST"
            open.doOutput = true
            open.connectTimeout = 10_000
            open.readTimeout = 30_000
            open.setRequestProperty("Content-Type", "application/json")
            open.setRequestProperty("Authorization", "Bearer ${Cloud.PUBLIC_KEY}")
            open.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = open.responseCode
            val text = (if (code == 200) open.inputStream else open.errorStream)?.use { it.readBytes().decodeToString() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrDefault(JSONObject())
            if (code != 200) throw Cloud.CloudError(json.optString("error").ifEmpty { "A oficina respondeu com erro $code." }, code)
            return json
        } catch (e: IOException) {
            throw Cloud.CloudError("Sem conexão com a oficina. Confira a internet.")
        } finally {
            open.disconnect()
        }
    }

    companion object {
        const val URL_WORKBENCH = "https://egoktalkrnlhfrglkzcx.supabase.co/functions/v1/oficina"

        /** Entrega o APK ao instalador do Android, que pede a confirmação da pessoa. */
        fun install(context: Context, apk: File) {
            val installer = context.packageManager.packageInstaller
            val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
            installer.openSession(id).use { session ->
                session.openWrite("app", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val done = PendingIntent.getBroadcast(context, id, Intent(context, InstallReceiver::class.java), flags)
                session.commit(done.intentSender)
            }
        }
    }
}

/** Recebe do Android o andamento da instalação. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> notify(context, context.getString(R.string.installed))
            PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> notify(context, context.getString(R.string.install_failed, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()))
        }
    }

    private fun notify(context: Context, text: String) = (context.applicationContext as NomaApp).tell(text)
}
