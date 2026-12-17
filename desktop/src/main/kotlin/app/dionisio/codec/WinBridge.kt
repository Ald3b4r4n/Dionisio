package app.dionisio.codec

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class OcrWord(val text: String, val x: Float, val y: Float, val w: Float, val h: Float)
data class OcrLine(val words: List<OcrWord>) {
    val text: String get() = words.joinToString(" ") { it.text }
    val x get() = words.minOf { it.x }
    val top get() = words.minOf { it.y }
    val bottom get() = words.maxOf { it.y + it.h }
    val height get() = bottom - top
}

/** Recursos do Windows acessados pelo script win/dionisio.ps1 (PowerShell 5.1, que traz o WinRT). */
object WinBridge {
    val isWindows = "windows" in System.getProperty("os.name").lowercase()

    private fun call(action: String, input: File? = null, output: File? = null, value: String = "", timeout: Long = 180): List<String> {
        if (!isWindows) throw CodecException("Recurso disponível apenas no Windows.")
        val script = File.createTempFile("dionisio-", ".ps1")
        try {
            WinBridge::class.java.getResourceAsStream("/win/dionisio.ps1")!!.use { s -> script.outputStream().use { s.copyTo(it) } }
            val cmd = mutableListOf("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", script.path, "-Action", action)
            input?.let { cmd += listOf("-In", it.absolutePath) }
            output?.let { cmd += listOf("-Out", it.absolutePath) }
            if (value.isNotEmpty()) cmd += listOf("-Value", value)
            val p = ProcessBuilder(cmd).start()
            p.outputStream.close()
            var err = ""
            val t = thread(isDaemon = true) { err = p.errorStream.bufferedReader(Charsets.UTF_8).readText() }
            val out = p.inputStream.bufferedReader(Charsets.UTF_8).readLines()
            if (!p.waitFor(timeout, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                throw CodecException("O Windows demorou demais para responder.")
            }
            t.join(2000)
            if (p.exitValue() != 0 || (err.isNotBlank() && out.isEmpty())) {
                // "script : mensagem" em várias linhas, seguida da localização do erro.
                val msg = err.substringAfter("ps1 : ").substringBefore("+ CategoryInfo").substringBefore("\n    +").replace(Regex("\\s+"), " ").trim()
                throw CodecException(msg.ifEmpty { "código ${p.exitValue()}" })
            }
            return out
        } finally {
            script.delete()
        }
    }

    fun encodeHeic(png: File, target: File, quality: Int) {
        try {
            call("heic", png, target, quality.toString())
        } catch (e: CodecException) {
            throw CodecException("O codificador HEIC do Windows não está disponível. Instale \"Extensões de Imagem HEIF\" e \"Extensões de Vídeo HEVC\" pela Microsoft Store, ou salve em AVIF ou JPEG XL.", e)
        }
    }

    /** Idiomas com OCR instalado: etiqueta e nome. */
    fun ocrLanguages(): List<Pair<String, String>> =
        call("ocrlangs").mapNotNull { l -> l.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }

    fun ocr(png: File, language: String = ""): List<OcrLine> {
        val lines = LinkedHashMap<String, MutableList<OcrWord>>()
        for (l in call("ocr", png, value = language)) {
            val f = l.split('\t', limit = 6)
            if (f.size != 6) continue
            lines.getOrPut(f[0]) { mutableListOf() } += OcrWord(f[5], f[1].toFloat(), f[2].toFloat(), f[3].toFloat(), f[4].toFloat())
        }
        return lines.values.map { OcrLine(it) }
    }

    /** Abre a janela de digitalização do Windows. Devolve false se o usuário cancelar. */
    fun scan(target: File): Boolean = try {
        call("scan", output = target, timeout = 1800).lastOrNull() == "ok"
    } catch (e: CodecException) {
        throw CodecException("Nenhum scanner ou câmera compatível foi encontrado.", e)
    }

    /** [style]: fill, fit, center ou tile. */
    fun setWallpaper(image: File, style: String) {
        call("wallpaper", image, value = style)
    }
}
