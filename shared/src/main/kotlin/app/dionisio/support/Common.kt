package app.dionisio.support

import java.io.File
import java.util.Properties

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

object Format {
    fun bytes(n: Long): String = when {
        n < 1024 -> "$n B"
        n < 1024 * 1024 -> "%.1f KB".format(n / 1024.0)
        n < 1024L * 1024 * 1024 -> "%.2f MB".format(n / 1048576.0)
        else -> "%.2f GB".format(n / 1073741824.0)
    }
}
