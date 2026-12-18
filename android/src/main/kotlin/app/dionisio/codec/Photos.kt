package app.dionisio.codec

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Size
import app.dionisio.android.AppContext
import app.dionisio.engine.Depth
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect

/** Uma foto da galeria do aparelho. [taken] em milissegundos; [changed] muda quando a foto é gravada de novo. */
data class Photo(val uri: Uri, val name: String, val album: String, val taken: Long, val changed: Long) {
    /** Identifica a miniatura: depois de uma edição, a antiga não serve mais. */
    val version: String get() = "$uri@$changed"
}

/** A galeria do Android (MediaStore): permissão, lista de fotos, miniaturas e gravação. */
object Photos {
    enum class Access { NONE, SOME, ALL }

    private val ctx get() = AppContext.app

    /** O que pedir ao Android. No 14 ou mais novo, a pessoa também pode liberar só algumas fotos. */
    val permissions: Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
        Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun has(p: String) = ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    val access: Access
        get() = when {
            has(permissions[0]) -> Access.ALL
            Build.VERSION.SDK_INT >= 34 && has(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> Access.SOME
            else -> Access.NONE
        }

    val collection: Uri get() = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

    /** Todas as fotos do aparelho e do cartão de memória, da mais nova para a mais antiga. */
    fun list(): List<Photo> {
        val out = ArrayList<Photo>()
        val cols = arrayOf(
            MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN, MediaStore.Images.Media.DATE_MODIFIED, MediaStore.Images.Media.VOLUME_NAME,
        )
        ctx.contentResolver.query(collection, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val volume = c.getString(5) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volume), c.getLong(0))
                val taken = c.getLong(3).takeIf { it > 0 } ?: (c.getLong(4) * 1000)
                out += Photo(uri, c.getString(1) ?: "imagem", albumName(c.getString(2)), taken, c.getLong(4))
            }
        }
        out.sortByDescending { it.taken }
        return out
    }

    /** As pastas do próprio Android têm nome em inglês. */
    private fun albumName(folder: String?) = when (folder) {
        null -> "Outras"
        "Camera" -> "Câmera"
        "Screenshots" -> "Capturas de tela"
        "Download" -> "Downloads"
        "Pictures" -> "Imagens"
        else -> folder
    }

    fun thumbnail(uri: Uri, side: Int): Bitmap? = runCatching { ctx.contentResolver.loadThumbnail(uri, Size(side, side), null) }.getOrNull()

    private val decoding = Mutex()

    /** JPEG XL, PSD e outros formatos que o Android não lê: abre pelo Dionisio, uma foto por vez, e guarda a miniatura. */
    suspend fun ownThumbnail(p: Photo, side: Int): Bitmap? = decoding.withLock {
        val dir = File(ctx.cacheDir, "miniaturas").apply { mkdirs() }
        val id = UUID.nameUUIDFromBytes(p.version.toByteArray()).toString()
        val kept = File(dir, "$id.webp")
        if (kept.isFile) BitmapFactory.decodeFile(kept.path)?.let { return it }
        val copy = File(dir, "$id.${p.name.substringAfterLast('.', "img")}")
        try {
            val size = ctx.contentResolver.openAssetFileDescriptor(p.uri, "r")?.use { it.length } ?: return null
            if (size > MAX_OWN) return null
            ctx.contentResolver.openInputStream(p.uri)!!.use { input -> copy.outputStream().use { input.copyTo(it) } }
            val state = Codecs.open(copy).document.state
            val k = minOf(1f, side.toFloat() / minOf(state.width, state.height))
            state.flatten(Depth.EIGHT, 0xFFFFFFFF.toInt()).use { full ->
                val w = maxOf(1, (full.width * k).toInt())
                val h = maxOf(1, (full.height * k).toInt())
                Depth.EIGHT.surface(w, h).use { s ->
                    s.canvas.drawImageRect(full, Rect(0f, 0f, full.width.toFloat(), full.height.toFloat()), Rect(0f, 0f, w.toFloat(), h.toFloat()), FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
                    s.makeImageSnapshot().use { Codecs.toBitmap(it) }
                }
            }.also { b -> kept.outputStream().use { @Suppress("DEPRECATION") b.compress(Bitmap.CompressFormat.WEBP, 85, it) } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null // Arquivo estragado ou grande demais: a galeria mostra só o formato.
        } finally {
            copy.delete()
        }
    }

    private const val MAX_OWN = 80L * 1024 * 1024

    /** Foto nova em Imagens/Dionisio. */
    fun add(f: File) {
        val r = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, f.name)
            put(MediaStore.Images.Media.MIME_TYPE, Vault.mime(f.extension))
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Dionisio")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = r.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: throw CodecException("A galeria não aceitou a foto nova.")
        try {
            r.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
            r.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            r.delete(uri, null, null)
            throw CodecException("Não foi possível gravar na galeria.", e)
        }
    }
}
