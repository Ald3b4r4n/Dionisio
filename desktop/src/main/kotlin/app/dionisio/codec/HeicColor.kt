package app.dionisio.codec

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer

/**
 * O codificador HEIC do Windows grava em BT.709 de faixa completa, mas não declara isso no arquivo. Sem a caixa
 * `colr/nclx`, leitores que seguem o padrão supõem BT.601 e mudam as cores. Aqui a declaração é acrescentada a cada item.
 */
object HeicColor {
    private class Box(val type: String, val at: Int, val size: Int)

    private fun boxes(b: ByteArray, from: Int, to: Int): List<Box> = buildList {
        val buf = ByteBuffer.wrap(b)
        var o = from
        while (o + 8 <= to) {
            val n = buf.getInt(o)
            require(n >= 8 && o + n <= to) { "Caixa inválida" }
            add(Box(String(b, o + 4, 4, Charsets.ISO_8859_1), o, n))
            o += n
        }
    }

    private fun box(type: String, vararg body: ByteArray): ByteArray {
        val size = 8 + body.sumOf { it.size }
        return ByteBuffer.allocate(size).putInt(size).put(type.toByteArray(Charsets.ISO_8859_1)).apply { body.forEach { put(it) } }.array()
    }

    /** Se a estrutura não for a esperada, o arquivo fica como o Windows gravou. */
    fun declare(f: File) {
        runCatching { withColor(f.readBytes()) }.getOrNull()?.let { f.writeBytes(it) }
    }

    private fun withColor(d: ByteArray): ByteArray? {
        val meta = boxes(d, 0, d.size).first { it.type == "meta" }
        val children = boxes(d, meta.at + 12, meta.at + meta.size)
        val iprp = children.first { it.type == "iprp" }
        val (ipco, ipma) = boxes(d, iprp.at + 8, iprp.at + iprp.size).let { l -> l.first { it.type == "ipco" } to l.first { it.type == "ipma" } }
        val props = boxes(d, ipco.at + 8, ipco.at + ipco.size)
        if (props.any { it.type == "colr" } || props.size >= 127) return null

        // Primárias BT.709, curva sRGB, matriz BT.709, faixa completa.
        val colr = box("colr", "nclx".toByteArray(), byteArrayOf(0, 1, 0, 13, 0, 1, 0x80.toByte()))
        val newIpco = box("ipco", d.copyOfRange(ipco.at + 8, ipco.at + ipco.size), colr)

        val src = ByteBuffer.wrap(d)
        require(src.getInt(ipma.at + 8) == 0) { "ipma de outra versão" }
        val assoc = ByteArrayOutputStream()
        assoc.write(d, ipma.at + 8, 8)
        var p = ipma.at + 16
        repeat(src.getInt(ipma.at + 12)) {
            val n = d[p + 2].toInt() and 255
            assoc.write(d, p, 2)
            assoc.write(n + 1)
            assoc.write(d, p + 3, n)
            assoc.write(props.size + 1)
            p += 3 + n
        }
        val newIprp = box("iprp", newIpco, box("ipma", assoc.toByteArray()))
        val grow = newIprp.size - iprp.size

        val body = children.map { c ->
            when (c.type) {
                "iprp" -> newIprp
                "iloc" -> shifted(d.copyOfRange(c.at, c.at + c.size), grow)
                else -> d.copyOfRange(c.at, c.at + c.size)
            }
        }
        val out = ByteArrayOutputStream(d.size + grow)
        out.write(d, 0, meta.at)
        out.write(box("meta", d.copyOfRange(meta.at + 8, meta.at + 12), *body.toTypedArray()))
        out.write(d, meta.at + meta.size, d.size - meta.at - meta.size)
        return out.toByteArray()
    }

    /** Os dados dos itens vêm depois do `meta`, que cresceu. */
    private fun shifted(b: ByteArray, grow: Int): ByteArray {
        val buf = ByteBuffer.wrap(b)
        val version = b[8].toInt()
        require(version in 0..1 && b[12].toInt() == 0x44 && b[13].toInt() == 0) { "iloc de outro tipo" }
        var p = 16
        repeat(buf.getShort(14).toInt() and 0xFFFF) {
            p += 2
            var inFile = true
            if (version == 1) {
                inFile = b[p + 1].toInt() and 15 == 0
                p += 2
            }
            p += 2
            val extents = buf.getShort(p).toInt() and 0xFFFF
            p += 2
            repeat(extents) {
                if (inFile) buf.putInt(p, buf.getInt(p) + grow)
                p += 8
            }
        }
        return b
    }
}
