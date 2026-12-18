package app.dionisio.codec

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import app.dionisio.android.AppContext
import java.io.File
import java.util.Properties
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * O resto do Dionisio trabalha com arquivos. No Android as imagens chegam como endereços (Uri)
 * do seletor do sistema: cada uma ganha uma cópia de trabalho, e gravar na cópia grava também
 * no arquivo original, na pasta que a pessoa escolheu.
 */
object Vault {
    private val ctx get() = AppContext.app
    private val links = ConcurrentHashMap<String, String>()
    private val trees = ConcurrentHashMap<String, String>()
    private val store get() = File(ctx.filesDir, "vinculos.properties")
    val dir: File get() = File(ctx.cacheDir, "abertos")

    init {
        runCatching {
            val p = Properties()
            store.reader().use { p.load(it) }
            p.stringPropertyNames().forEach { k ->
                if (k.startsWith("t:")) trees[k.drop(2)] = p.getProperty(k) else links[k] = p.getProperty(k)
            }
        }
    }

    @Synchronized
    private fun persist() = runCatching {
        val p = Properties()
        links.forEach { (k, v) -> p.setProperty(k, v) }
        trees.forEach { (k, v) -> p.setProperty("t:$k", v) }
        store.writer().use { p.store(it, "Dionisio") }
    }

    fun nameOf(uri: Uri): String = runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { '.' in it } ?: "imagem"

    /** Onde o arquivo mora, em poucas palavras, para diferenciar dois arquivos de mesmo nome. */
    fun placeOf(f: File): String? {
        val uri = uriOf(f) ?: return null
        val auth = uri.authority ?: return null
        val doc = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
        return when {
            auth == "com.android.externalstorage.documents" && doc != null ->
                doc.substringAfter(':').substringBeforeLast('/', "").ifBlank { "Armazenamento interno" }.replace("/", " › ")
            auth == "com.android.providers.downloads.documents" -> "Downloads"
            auth == "com.android.providers.media.documents" || auth == "media" -> "Galeria"
            else -> runCatching { ctx.packageManager.resolveContentProvider(auth, 0)?.loadLabel(ctx.packageManager)?.toString() }.getOrNull()
        }
    }

    private fun slot(uri: Uri) = File(dir, Integer.toHexString(uri.toString().hashCode()))

    /** Mantém o acesso ao arquivo depois que o Dionisio fecha, quando o sistema permite. */
    private fun keep(uri: Uri, write: Boolean) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or if (write) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, flags) }
            .recoverCatching { if (write) ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** Copia o conteúdo para a cópia de trabalho e devolve o arquivo. */
    fun open(uri: Uri, persist: Boolean = true): File {
        if (persist) keep(uri, true)
        val f = File(slot(uri), nameOf(uri).replace('/', '_'))
        f.parentFile!!.mkdirs()
        ctx.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
        links[f.absolutePath] = uri.toString()
        persist()
        return f
    }

    /** Destino novo escolhido em "Salvar como": a cópia nasce vazia e é gravada depois. */
    fun target(uri: Uri, fallbackName: String): File {
        keep(uri, true)
        val name = nameOf(uri).takeIf { it != "imagem" } ?: fallbackName
        val f = File(slot(uri), name.replace('/', '_'))
        f.parentFile!!.mkdirs()
        links[f.absolutePath] = uri.toString()
        persist()
        return f
    }

    /** Pasta escolhida (conversão em lote): arquivos gravados nela vão para a pasta do aparelho. */
    fun folder(tree: Uri): File {
        keep(tree, true)
        val d = File(dir, "pasta-" + Integer.toHexString(tree.toString().hashCode()))
        d.mkdirs()
        trees[d.absolutePath] = tree.toString()
        persist()
        return d
    }

    /** Conversão em lote sem pasta escolhida: o que for gravado aqui vai para Downloads/Dionisio. */
    val downloads: File get() = File(dir, "downloads").apply { mkdirs() }

    fun folderName(d: File): String {
        if (d == downloads) return "Downloads › Dionisio"
        val tree = trees[d.absolutePath]?.let(Uri::parse) ?: return d.name
        val path = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()?.substringAfter(':', "").orEmpty()
        return if (path.isBlank()) "pasta escolhida" else path.trimEnd('/').replace("/", " › ")
    }

    private fun addDownload(f: File) {
        val r = ctx.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, f.name)
            put(MediaStore.Downloads.MIME_TYPE, mime(f.extension))
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Dionisio")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = r.insert(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: throw CodecException("O Android não aceitou ${f.name} em Downloads.")
        try {
            r.openOutputStream(uri)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
            r.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            r.delete(uri, null, null)
            throw CodecException("Não foi possível gravar ${f.name} em Downloads.", e)
        }
    }

    fun uriOf(f: File): Uri? = links[f.absolutePath]?.let(Uri::parse)

    fun isFolder(d: File) = trees.containsKey(d.absolutePath)

    /** Para não sobrescrever um arquivo que já existe na pasta escolhida. */
    fun existsInTree(f: File): Boolean {
        val tree = trees[f.parentFile?.absolutePath ?: return false]?.let(Uri::parse) ?: return false
        return runCatching { child(tree, f.name) != null }.getOrDefault(false)
    }

    private fun child(tree: Uri, name: String): Uri? {
        val parent = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        ctx.contentResolver.query(parent, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) if (c.getString(1) == name) return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
        }
        return null
    }

    /** A cópia mudou: entrega o conteúdo ao arquivo do aparelho. */
    fun push(f: File) {
        val path = f.absolutePath
        var uri = links[path]?.let(Uri::parse)
        if (uri == null && f.parentFile == downloads) return addDownload(f)
        if (uri == null) {
            val tree = trees[f.parentFile?.absolutePath]?.let(Uri::parse) ?: return
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            uri = DocumentsContract.createDocument(ctx.contentResolver, parent, mime(f.extension), f.name)
                ?: throw CodecException("Não foi possível criar ${f.name} na pasta escolhida.")
            links[path] = uri.toString()
            persist()
        }
        fun write() {
            val out = runCatching { ctx.contentResolver.openOutputStream(uri, "wt") }.getOrNull() ?: ctx.contentResolver.openOutputStream(uri, "w")
            out!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        }
        try {
            try {
                write()
            } catch (e: SecurityException) {
                // Foto da galeria tirada por outro app (a câmera): o Android pede a confirmação da pessoa.
                if (!allow(uri, e)) throw e
                write()
            }
        } catch (e: SecurityException) {
            throw CodecException("O Android não deixou gravar em ${f.name}. Use Salvar como e escolha outro lugar, ou Salvar cópia na galeria, no menu.", e)
        } catch (e: Exception) {
            throw CodecException("Não foi possível gravar ${f.name} no aparelho.", e)
        }
    }

    /** Pede ao Android para alterar uma foto da galeria e espera a resposta. Chamado fora da linha da interface. */
    private fun allow(uri: Uri, e: SecurityException): Boolean {
        if (uri.authority != MediaStore.AUTHORITY || Looper.myLooper() == Looper.getMainLooper()) return false
        val act = AppContext.activity ?: return false
        val sender = when {
            Build.VERSION.SDK_INT >= 30 -> runCatching { MediaStore.createWriteRequest(ctx.contentResolver, listOf(uri)).intentSender }.getOrNull()
            else -> (e as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender
        } ?: return false
        val answer = CompletableFuture<Boolean>()
        AppContext.onMain { act.askSystem(sender) { answer.complete(it) } }
        return runCatching { answer.get(10, TimeUnit.MINUTES) }.getOrDefault(false)
    }

    /** Recentes: refaz a cópia de trabalho quando o sistema a apagou. */
    fun refresh(f: File): File? {
        if (f.isFile) return f
        val uri = uriOf(f) ?: return null
        return runCatching {
            f.parentFile!!.mkdirs()
            ctx.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
            f
        }.getOrNull()
    }

    fun mime(ext: String): String = when (ext.lowercase()) {
        "jpg", "jpeg", "jpe", "jfif" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "bmp", "dib" -> "image/bmp"
        "jxl" -> "image/jxl"
        "avif" -> "image/avif"
        "heic", "heif", "hif" -> "image/heic"
        "tif", "tiff" -> "image/tiff"
        "psd" -> "image/vnd.adobe.photoshop"
        "ico" -> "image/x-icon"
        "tga" -> "image/x-tga"
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "odt" -> "application/vnd.oasis.opendocument.text"
        "rtf" -> "application/rtf"
        "html" -> "text/html"
        "txt" -> "text/plain"
        "zip" -> "application/zip"
        else -> "application/octet-stream"
    }
}
