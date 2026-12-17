package app.dionisio.support

import app.dionisio.codec.ImageFormat
import app.dionisio.codec.Project
import java.io.File
import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Properties
import kotlin.concurrent.thread

object Paths {
    val isWindows = "windows" in System.getProperty("os.name").lowercase()
    private val home = File(System.getProperty("user.home"))

    val dataDir: File by lazy {
        val custom = System.getProperty("dionisio.data")
        (custom?.let(::File) ?: if (isWindows) File(System.getenv("APPDATA") ?: home.path, "Dionisio") else File(home, ".local/share/dionisio")).apply { mkdirs() }
    }
    val pictures: File by lazy { File(home, "Pictures").takeIf { it.isDirectory } ?: home }

    /** Executável do jpackage, ou null quando roda pelo Gradle. */
    val appExe: String? get() = System.getProperty("jpackage.app-path")?.takeIf { it.endsWith(".exe", true) && File(it).isFile }

    /** A versão portátil traz o marcador portatil.txt ao lado do .exe. */
    val installed: Boolean get() = appExe?.let { !File(File(it).parentFile, "portatil.txt").exists() } ?: false
}

/** Preferências em um arquivo .properties; cada alteração é gravada na hora. */
class Settings(private val file: File) {
    private val p = Properties().apply { runCatching { file.reader(Charsets.UTF_8).use { load(it) } } }

    operator fun get(key: String, default: String = ""): String = p.getProperty(key) ?: default
    operator fun set(key: String, value: String) {
        if (p.getProperty(key) == value) return
        p.setProperty(key, value)
        runCatching {
            file.absoluteFile.parentFile.mkdirs()
            file.writer(Charsets.UTF_8).use { p.store(it, "Dionisio") }
        }
    }

    fun flag(key: String, default: Boolean) = p.getProperty(key)?.toBoolean() ?: default
    fun int(key: String, default: Int) = p.getProperty(key)?.toIntOrNull() ?: default
    fun list(key: String): List<String> = this[key].split('\n').filter { it.isNotBlank() }
    fun setList(key: String, v: List<String>) { this[key] = v.joinToString("\n") }
}

/** A primeira instância abre uma porta local; as seguintes entregam seus arquivos a ela e encerram. */
class SingleInstance(private val port: Int = 47_519) {
    private var server: ServerSocket? = null

    fun acquire(args: List<String>): Boolean = try {
        server = ServerSocket(port, 10, InetAddress.getLoopbackAddress())
        true
    } catch (_: Exception) {
        val sent = runCatching {
            Socket(InetAddress.getLoopbackAddress(), port).use { s ->
                PrintWriter(s.getOutputStream().bufferedWriter(Charsets.UTF_8), true).use { w ->
                    w.println("DIONISIO")
                    if (args.isEmpty()) w.println("--show") else args.forEach { w.println(File(it).absolutePath) }
                }
            }
        }.isSuccess
        // Porta ocupada por outro programa: abre mesmo assim, sem a instância única.
        !sent
    }

    fun listen(onMessage: (List<String>) -> Unit) {
        val s = server ?: return
        thread(isDaemon = true, name = "dionisio-instance") {
            while (!s.isClosed) runCatching {
                s.accept().use { c ->
                    c.soTimeout = 5000
                    val lines = c.getInputStream().bufferedReader(Charsets.UTF_8).readLines()
                    if (lines.firstOrNull() == "DIONISIO") onMessage(lines.drop(1).filter { it.isNotBlank() })
                }
            }
        }
    }

    fun release() = runCatching { server?.close() }
}

/**
 * Registra o Dionisio em "Abrir com" e em Aplicativos padrão (usuário atual, sem administrador).
 * Não toma o lugar do programa padrão: quem decide isso é a pessoa, nas Configurações do Windows.
 */
object FileAssociations {
    private val types: Map<String, String> = ImageFormat.entries.flatMap { f -> f.exts.map { it to "Imagem ${f.label}" } }.toMap() + (Project.EXT to "Projeto do Dionisio")
    private val marker get() = File(Paths.dataDir, "file-associations.txt")

    fun ensureRegistered() {
        val exe = Paths.appExe ?: return
        if (!Paths.isWindows || !Paths.installed) return
        if (runCatching { marker.readText().trim() }.getOrNull() == exe) return
        register(exe).onSuccess { runCatching { marker.writeText(exe) } }
    }

    private fun q(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    fun script(exe: String): String {
        val icon = "\"$exe\",0"
        val open = "\"$exe\" \"%1\""
        val sb = StringBuilder("Windows Registry Editor Version 5.00\r\n\r\n")
        fun key(path: String, vararg values: Pair<String, String>) {
            sb.append("[HKEY_CURRENT_USER\\Software\\$path]\r\n")
            values.forEach { (n, v) -> sb.append(if (n == "@") "@" else q(n)).append('=').append(q(v)).append("\r\n") }
            sb.append("\r\n")
        }
        val app = "Classes\\Applications\\Dionisio.exe"
        key(app, "FriendlyAppName" to "Dionisio")
        key("$app\\DefaultIcon", "@" to icon)
        key("$app\\shell\\open\\command", "@" to open)
        key("$app\\SupportedTypes", *types.keys.map { ".$it" to "" }.toTypedArray())
        for ((ext, label) in types) {
            val id = "Dionisio.$ext"
            key("Classes\\$id", "@" to label, "FriendlyTypeName" to label)
            key("Classes\\$id\\DefaultIcon", "@" to icon)
            key("Classes\\$id\\shell\\open", "FriendlyAppName" to "Dionisio")
            key("Classes\\$id\\shell\\open\\command", "@" to open)
            key("Classes\\.$ext\\OpenWithProgids", id to "")
        }
        key("Dionisio\\Capabilities", "ApplicationName" to "Dionisio", "ApplicationDescription" to "Editor de imagens", "ApplicationIcon" to icon)
        key("Dionisio\\Capabilities\\FileAssociations", *types.keys.map { ".$it" to "Dionisio.$it" }.toTypedArray())
        key("RegisteredApplications", "Dionisio" to "Software\\Dionisio\\Capabilities")
        return sb.toString()
    }

    fun register(exe: String): Result<Unit> = runCatching {
        val file = File.createTempFile("dionisio-assoc", ".reg")
        try {
            // UTF-16 LE com BOM: o formato que o reg.exe lê com acentos.
            file.writeBytes(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + script(exe).toByteArray(Charsets.UTF_16LE))
            val p = ProcessBuilder("reg", "import", file.absolutePath).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            if (p.waitFor() != 0) error(out.trim())
        } finally {
            file.delete()
        }
        runCatching { ProcessBuilder("ie4uinit.exe", "-show").start().waitFor() }
    }

    fun openDefaultAppsSettings() {
        runCatching { ProcessBuilder("cmd", "/c", "start", "", "ms-settings:defaultapps?registeredAppUser=Dionisio").start() }
    }
}

object Format {
    fun bytes(n: Long): String = when {
        n < 1024 -> "$n B"
        n < 1024 * 1024 -> "%.1f KB".format(n / 1024.0)
        n < 1024L * 1024 * 1024 -> "%.2f MB".format(n / 1048576.0)
        else -> "%.2f GB".format(n / 1073741824.0)
    }
}
