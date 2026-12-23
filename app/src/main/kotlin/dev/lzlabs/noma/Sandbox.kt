package dev.lzlabs.noma

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.ParcelFileDescriptor.AutoCloseInputStream
import android.os.ParcelFileDescriptor.AutoCloseOutputStream
import android.util.Base64
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class RunResult(
    val ok: Boolean,
    val output: String,
    val error: String,
    /** Módulo Python que faltou, se foi esse o problema. */
    val missing: String = "",
    val files: Map<String, ByteArray> = emptyMap(),
)

/**
 * Executa um programa num processo isolado do Android, criado para ele e descartado no fim.
 * Entrada, saída e resultado passam por três canos (pipes); o processo não recebe mais nada.
 */
class Sandbox(private val context: Context) {
    /** Bloqueia até terminar: chame fora da thread de tela. */
    fun run(language: String, code: String, files: Map<String, ByteArray>, wheels: List<ByteArray>): RunResult {
        val (jobRead, jobWrite) = ParcelFileDescriptor.createPipe()
        val (outRead, outWrite) = ParcelFileDescriptor.createPipe()
        val (resultRead, resultWrite) = ParcelFileDescriptor.createPipe()
        val binders = ArrayBlockingQueue<IBinder>(1)
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) { binders.offer(service) }
            override fun onServiceDisconnected(name: ComponentName) = Unit
        }
        try {
            val bound = context.bindService(Intent(context, SandboxService::class.java), connection, Context.BIND_AUTO_CREATE)
            val binder = (if (bound) binders.poll(20, TimeUnit.SECONDS) else null)
                ?: return RunResult(false, "", "O ambiente não abriu. Tente de novo.")
            Messenger(binder).send(Message.obtain().apply {
                data = Bundle().apply {
                    putParcelable("job", jobRead)
                    putParcelable("out", outWrite)
                    putParcelable("result", resultWrite)
                }
            })
            // Sem estas cópias, o fim da leitura chega quando o processo isolado termina, mesmo travado.
            listOf(jobRead, outWrite, resultWrite).forEach { it.close() }

            val boot = context.assets.open("boot.py").use { it.readBytes() }
            thread {
                runCatching {
                    DataOutputStream(AutoCloseOutputStream(jobWrite).buffered()).use { out ->
                        fun block(bytes: ByteArray) { out.writeInt(bytes.size); out.write(bytes) }
                        listOf(language.toByteArray(), code.toByteArray(), boot).forEach(::block)
                        out.writeInt(files.size)
                        files.forEach { (name, data) -> block(name.toByteArray()); block(data) }
                        out.writeInt(wheels.size)
                        wheels.forEach(::block)
                    }
                }
            }
            val output = java.io.ByteArrayOutputStream()
            val reader = thread {
                runCatching {
                    AutoCloseInputStream(outRead).use { input ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            // Continua lendo depois do limite, para o programa não travar escrevendo.
                            synchronized(output) { if (output.size() < MAX_OUTPUT) output.write(buffer, 0, n) }
                        }
                    }
                }
            }
            val json = runCatching { AutoCloseInputStream(resultRead).use { it.readBytes().decodeToString() } }.getOrDefault("")
            reader.join(2000)
            val text = synchronized(output) { output.toByteArray() }.decodeToString().let {
                if (it.length >= MAX_OUTPUT) it.take(MAX_OUTPUT) + "\n… (saída cortada)" else it
            }
            return parse(json, text)
        } finally {
            runCatching { context.unbindService(connection) }
            listOf(jobRead, jobWrite, outRead, outWrite, resultRead, resultWrite).forEach { runCatching { it.close() } }
        }
    }

    companion object {
        const val MAX_OUTPUT = 20_000
        const val TIME_LIMIT_S = 20

        fun parse(json: String, output: String): RunResult {
            if (json.isEmpty()) return RunResult(false, output, "O programa foi encerrado pelo Android (memória demais?).")
            val r = JSONObject(json)
            val files = r.optJSONObject("files")?.let { f ->
                f.keys().asSequence().associateWith { Base64.decode(f.getString(it), Base64.DEFAULT) }
            }.orEmpty()
            val ok = r.getInt("code") == 0
            val error = r.optString("error").ifEmpty { if (ok) "" else "O programa terminou com o código ${r.getInt("code")}." }
            return RunResult(ok, output, error, r.optString("missing"), files)
        }
    }
}

private operator fun Array<ParcelFileDescriptor>.component1() = this[0]
private operator fun Array<ParcelFileDescriptor>.component2() = this[1]

/** Roda no processo isolado (veja o AndroidManifest). Cada processo executa um programa só. */
class SandboxService : Service() {
    private val handler = Handler(Looper.getMainLooper()) { message ->
        @Suppress("DEPRECATION")
        fun pipe(name: String) = message.data.getParcelable<ParcelFileDescriptor>(name)!!
        message.data.classLoader = ParcelFileDescriptor::class.java.classLoader
        val job = pipe("job")
        val out = pipe("out")
        val result = pipe("result")
        // Pilha grande: programas recursivos são comuns.
        Thread(null, { execute(job, out, result) }, "programa", 8L * 1024 * 1024).start()
        true
    }

    override fun onBind(intent: Intent): IBinder = Messenger(handler).binder

    private fun execute(job: ParcelFileDescriptor, out: ParcelFileDescriptor, result: ParcelFileDescriptor) {
        val args = mutableListOf<ByteArray>()
        val files = mutableListOf<ByteArray>()
        val wheels = mutableListOf<ByteArray>()
        DataInputStream(AutoCloseInputStream(job).buffered()).use { input ->
            fun block() = ByteArray(input.readInt()).also(input::readFully)
            repeat(3) { args += block() }
            repeat(input.readInt()) { files += block(); files += block() }
            repeat(input.readInt()) { wheels += block() }
        }
        args += "${applicationInfo.sourceDir}/assets/stdlib".toByteArray()
        args += applicationInfo.nativeLibraryDir.toByteArray()
        val resultFd = result.detachFd()
        handler.postDelayed({
            val late = """{"code":124,"error":"Passou do limite de ${Sandbox.TIME_LIMIT_S} segundos (laço sem fim?)."}"""
            runCatching { ParcelFileDescriptor.fromFd(resultFd).use { fd -> AutoCloseOutputStream(fd).write(late.toByteArray()) } }
            Runtime.getRuntime().halt(0)
        }, Sandbox.TIME_LIMIT_S * 1000L)
        NativeBox.run(args.toTypedArray(), files.toTypedArray(), wheels.toTypedArray(), out.detachFd(), resultFd)
    }
}
