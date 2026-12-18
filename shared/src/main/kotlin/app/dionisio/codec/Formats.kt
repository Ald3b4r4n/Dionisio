package app.dionisio.codec

import java.io.File
import java.io.IOException

/** Erro com mensagem pronta para mostrar ao usuário. */
class CodecException(message: String, cause: Throwable? = null) : IOException(message, cause)

enum class ImageFormat(
    val id: String,
    val label: String,
    val ext: String,
    val about: String,
    val quality: Boolean = false,
    val lossless: Boolean = false,
    val alpha: Boolean = true,
    val maxBits: Int = 8,
    val modern: Boolean = false,
    val otherExts: List<String> = emptyList(),
) {
    JXL("jxl", "JPEG XL", "jxl", "O novo JPG: menor, até 16 bits e com modo sem perda", quality = true, lossless = true, maxBits = 16, modern = true),
    AVIF("avif", "AVIF", "avif", "Arquivos muito pequenos, aceito nos navegadores", quality = true, maxBits = 12, modern = true),
    HEIC("heic", "HEIC", "heic", "O formato das fotos do iPhone", quality = true, alpha = false, modern = true, otherExts = listOf("heif", "hif")),
    WEBP("webp", "WebP", "webp", "Leve para a internet, com transparência", quality = true, lossless = true, modern = true),
    PNG("png", "PNG", "png", "Sem perda, com transparência, até 16 bits", maxBits = 16),
    JPEG("jpg", "JPEG", "jpg", "Abre em qualquer lugar", quality = true, alpha = false, otherExts = listOf("jpeg", "jpe", "jfif")),
    TIFF("tiff", "TIFF", "tiff", "Impressão e arquivo, até 16 bits", maxBits = 16, otherExts = listOf("tif")),
    PSD("psd", "Photoshop", "psd", "Imagem achatada para o Photoshop", maxBits = 16),
    BMP("bmp", "Bitmap", "bmp", "Sem compressão, como no Paint", alpha = false, otherExts = listOf("dib")),
    GIF("gif", "GIF", "gif", "Até 256 cores"),
    JP2("jp2", "JPEG 2000", "jp2", "Arquivo e cinema digital", quality = true, lossless = true, maxBits = 16, otherExts = listOf("j2k", "jpf", "jpx")),
    EXR("exr", "OpenEXR", "exr", "Ponto flutuante para efeitos e 3D", maxBits = 16),
    ICO("ico", "Ícone (ICO)", "ico", "De 16 a 256 px no mesmo arquivo"),
    TGA("tga", "Targa", "tga", "Texturas e jogos antigos"),
    QOI("qoi", "QOI", "qoi", "Sem perda e muito rápido");

    val exts: List<String> get() = listOf(ext) + otherExts

    companion object {
        fun byId(id: String?) = entries.firstOrNull { it.id == id }
        fun byFile(f: File) = entries.firstOrNull { f.extension.lowercase() in it.exts }
    }
}

data class SaveOptions(val quality: Int = 90, val lossless: Boolean = false, val sixteenBit: Boolean = false, val matte: Int = 0xFFFFFFFF.toInt())

data class OcrWord(val text: String, val x: Float, val y: Float, val w: Float, val h: Float)
data class OcrLine(val words: List<OcrWord>) {
    val text: String get() = words.joinToString(" ") { it.text }
    val x get() = words.minOf { it.x }
    val top get() = words.minOf { it.y }
    val bottom get() = words.maxOf { it.y + it.h }
    val height get() = bottom - top
}
