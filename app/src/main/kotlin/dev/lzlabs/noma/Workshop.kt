package dev.lzlabs.noma

import android.content.Context
import android.content.res.AssetManager
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** O ambiente do Noma: ferramentas e arquivos que ele guardou, e os pacotes Python instalados. */
class Workshop(root: File, private val cacheDir: File, private val assets: AssetManager?) {
    constructor(context: Context) : this(context.filesDir, context.cacheDir, context.assets)

    class PackageInfo(val name: String, val version: String, val summary: String, val url: String, val sha256: String, val size: Long, val needs: List<String>)
    class PackageError(message: String) : Exception(message)

    private val filesDir = File(root, "ambiente").apply { mkdirs() }
    private val packagesDir = File(root, "pacotes").apply { mkdirs() }

    fun files(): Map<String, ByteArray> = filesDir.walk().filter { it.isFile }
        .associate { it.relativeTo(filesDir).path to it.readBytes() }

    fun wheels(): List<ByteArray> = packageFiles().map { it.readBytes() }
    fun packageFiles(): List<File> = packagesDir.listFiles { f -> f.name.endsWith(".whl") }?.sorted().orEmpty()

    /** Guarda o que o programa escreveu. Nomes que sairiam da pasta são recusados. */
    fun save(changed: Map<String, ByteArray>): List<String> = changed.mapNotNull { (name, data) ->
        val target = File(filesDir, name).canonicalFile
        val used = filesDir.walk().filter { it.isFile && it != target }.sumOf { it.length() }
        if (!target.path.startsWith(filesDir.canonicalPath + "/") || used + data.size > MAX_BYTES) return@mapNotNull null
        target.parentFile?.mkdirs()
        runCatching { target.writeBytes(data); name }.getOrNull()
    }

    fun app(slug: String): String? = File(filesDir, "apps/$slug.html").takeIf { it.isFile }?.readText()
    fun saveApp(source: String): String {
        val slug = AppKit.slug(AppKit.title(source))
        save(mapOf("apps/$slug.html" to source.toByteArray()))
        return slug
    }

    fun delete(name: String) {
        File(filesDir, name).delete()
        File(packagesDir, name).delete()
    }

    /** Entra nas instruções do Noma, para ele saber o que já tem pronto. */
    fun describe(): String {
        val tools = files().filterKeys { it.endsWith(".py") }.entries.take(10).joinToString("\n") { (name, data) ->
            val functions = Regex("""^def (\w+\([^)]*\))""", RegexOption.MULTILINE).findAll(data.decodeToString())
                .take(5).joinToString(", ") { it.groupValues[1] }
            "- import ${name.removeSuffix(".py").replace('/', '.')}: $functions"
        }
        val packages = packageFiles().joinToString(", ") { it.name.substringBefore('-') }
        return listOfNotNull(
            tools.takeIf { it.isNotEmpty() }?.let { "Ferramentas que você já guardou:\n$it" },
            packages.takeIf { it.isNotEmpty() }?.let { "Pacotes instalados: $it" },
        ).joinToString("\n")
    }

    /** Consulta o PyPI. Só servem pacotes escritos inteiramente em Python. */
    fun find(module: String): PackageInfo {
        val name = ALIASES[module] ?: module
        if (!NAME.matches(name)) throw PackageError("Nome de pacote inválido: $name")
        val json = JSONObject(fetch("https://pypi.org/pypi/$name/json", 5_000_000).decodeToString())
        return choose(json) ?: throw PackageError("O pacote $name tem partes compiladas e não funciona aqui.")
    }

    /** Baixa o pacote e o que ele precisa, conferindo o SHA-256 publicado pelo PyPI. */
    fun install(root: PackageInfo) {
        val done = mutableMapOf<String, Pair<PackageInfo, ByteArray>>()
        fun add(info: PackageInfo) {
            if (normalize(info.name) in done) return
            if (done.size >= 15 || info.size > 15_000_000) throw PackageError("O pacote ${root.name} é grande demais para o celular.")
            val data = fetch(info.url, 15_000_000)
            val sha = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
            if (sha != info.sha256) throw PackageError("O arquivo de ${info.name} veio diferente do publicado; não instalei.")
            done[normalize(info.name)] = info to data
            info.needs.forEach { add(find(it)) }
        }
        add(root)
        // Só grava quando tudo chegou, para não deixar um pacote pela metade.
        for ((key, value) in done) {
            packageFiles().filter { normalize(it.name.substringBefore('-')) == key }.forEach { it.delete() }
            File(packagesDir, value.first.url.substringAfterLast('/')).writeBytes(value.second)
        }
    }

    /** Devolve quantos pacotes mudaram de versão. */
    fun updateAll(): Int = packageFiles().count { file ->
        val latest = find(file.name.substringBefore('-').replace('_', '-'))
        (latest.url.substringAfterLast('/') != file.name).also { if (it) install(latest) }
    }

    /** Compila um programa C para um executável do Android. */
    fun buildBinary(code: String): File {
        val assets = checkNotNull(assets)
        val abi = Build.SUPPORTED_ABIS.first { it in assets.list("crt").orEmpty() }
        val crt = File(cacheDir, "crt").apply { mkdirs() }
        for (name in assets.list("crt/$abi").orEmpty()) {
            assets.open("crt/$abi/$name").use { input -> File(crt, name).outputStream().use(input::copyTo) }
        }
        val out = File(cacheDir, "programa")
        out.delete()
        val errors = NativeBox.build(code.toByteArray(), crt.path.toByteArray(), out.path.toByteArray()).decodeToString()
        if (errors.isNotEmpty() || !out.exists()) throw PackageError(errors.ifEmpty { "Não foi possível gerar o binário." })
        return out
    }

    private fun fetch(url: String, limit: Int): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        try {
            if (connection.responseCode == 404) throw PackageError("Esse pacote não existe no PyPI.")
            if (connection.responseCode != 200) throw PackageError("O PyPI respondeu com erro ${connection.responseCode}.")
            val data = connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16384)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > limit) throw PackageError("O arquivo é grande demais.")
                }
                out.toByteArray()
            }
            return data
        } catch (e: java.io.IOException) {
            throw PackageError("Sem conexão com o PyPI. Confira a internet.")
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val MAX_BYTES = 10_000_000L
        private val NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,80}")
        private val ALIASES = mapOf("bs4" to "beautifulsoup4", "dateutil" to "python-dateutil", "docx" to "python-docx", "dotenv" to "python-dotenv")

        fun normalize(name: String) = name.lowercase().replace(Regex("[-_.]+"), "-")

        fun choose(json: JSONObject): PackageInfo? {
            val info = json.getJSONObject("info")
            val urls = json.getJSONArray("urls")
            val wheel = (0 until urls.length()).map(urls::getJSONObject)
                .firstOrNull { it.getString("filename").endsWith("-none-any.whl") && "py3" in it.getString("filename") } ?: return null
            val requires = info.optJSONArray("requires_dist")
            val needs = (0 until (requires?.length() ?: 0)).map { requires!!.getString(it) }.filter(::applies)
                .mapNotNull { Regex("^[A-Za-z0-9._-]+").find(it)?.value }
            return PackageInfo(
                info.getString("name"), info.getString("version"), info.optString("summary"), wheel.getString("url"),
                wheel.getJSONObject("digests").getString("sha256"), wheel.getLong("size"), needs,
            )
        }

        /** Dependências opcionais, de outros sistemas ou de versões antigas do Python não contam. */
        private fun applies(requirement: String): Boolean {
            val marker = requirement.substringAfter(';', "").replace("'", "\"")
            val old = Regex("""python(_full)?_version\s*<=?\s*"3\.(\d+)""").find(marker)?.let { it.groupValues[2].toInt() <= 13 } ?: false
            val otherSystem = Regex("""(sys_platform|platform_system|os_name)\s*==\s*"(win32|Windows|nt|darwin|Darwin|cygwin|emscripten)""").containsMatchIn(marker)
            return "extra" !in marker && !old && !otherSystem
        }
    }
}
