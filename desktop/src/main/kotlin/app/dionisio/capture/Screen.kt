package app.dionisio.capture

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import java.awt.Rectangle

/** Pixels copiados da tela, em BGRA opaco. [area] em pixels reais, com a origem no monitor principal. */
class Shot(val area: Rectangle, val argb: IntArray) {
    fun part(r: Rectangle): Shot {
        val c = r.intersection(area)
        val out = IntArray(c.width * c.height)
        for (y in 0 until c.height) System.arraycopy(argb, (c.y - area.y + y) * area.width + c.x - area.x, out, y * c.width, c.width)
        return Shot(c, out)
    }
}

/** Acesso direto à tela do Windows, sempre em pixels reais: o Robot do Java trabalha em escala. */
object Screen {
    private fun interface Each : Callback {
        fun invoke(hwnd: Pointer, data: Pointer?): Boolean
    }

    @Suppress("FunctionName")
    private interface User32 : Library {
        fun GetSystemMetrics(index: Int): Int
        fun GetDC(hwnd: Pointer?): Pointer
        fun ReleaseDC(hwnd: Pointer?, dc: Pointer): Int
        fun EnumWindows(each: Each, data: Pointer?): Boolean
        fun IsWindowVisible(hwnd: Pointer): Boolean
        fun IsIconic(hwnd: Pointer): Boolean
        fun GetWindowLongW(hwnd: Pointer, index: Int): Int
        fun GetAsyncKeyState(key: Int): Short
        fun SetCursorPos(x: Int, y: Int): Boolean
    }

    @Suppress("FunctionName")
    private interface Gdi32 : Library {
        fun CreateCompatibleDC(dc: Pointer): Pointer
        fun CreateCompatibleBitmap(dc: Pointer, w: Int, h: Int): Pointer
        fun SelectObject(dc: Pointer, o: Pointer): Pointer?
        fun BitBlt(to: Pointer, x: Int, y: Int, w: Int, h: Int, from: Pointer, sx: Int, sy: Int, op: Int): Boolean
        fun GetDIBits(dc: Pointer, bmp: Pointer, start: Int, lines: Int, bits: Pointer, info: Pointer, usage: Int): Int
        fun DeleteObject(o: Pointer): Boolean
        fun DeleteDC(dc: Pointer): Boolean
    }

    @Suppress("FunctionName")
    private interface Dwm : Library {
        fun DwmGetWindowAttribute(hwnd: Pointer, attribute: Int, value: Pointer, size: Int): Int
    }

    private val user by lazy { Native.load("user32", User32::class.java) }
    private val gdi by lazy { Native.load("gdi32", Gdi32::class.java) }
    private val dwm by lazy { Native.load("dwmapi", Dwm::class.java) }

    /** Todos os monitores juntos. */
    val all: Rectangle get() = Rectangle(user.GetSystemMetrics(76), user.GetSystemMetrics(77), user.GetSystemMetrics(78), user.GetSystemMetrics(79))

    fun grab(r: Rectangle): Shot {
        val screen = user.GetDC(null)
        val dc = gdi.CreateCompatibleDC(screen)
        val bmp = gdi.CreateCompatibleBitmap(screen, r.width, r.height)
        try {
            val old = gdi.SelectObject(dc, bmp)
            // SRCCOPY com CAPTUREBLT, para incluir janelas com transparência.
            check(gdi.BitBlt(dc, 0, 0, r.width, r.height, screen, r.x, r.y, 0x40CC0020)) { "O Windows não permitiu copiar a tela" }
            old?.let { gdi.SelectObject(dc, it) }
            val info = Memory(44).apply {
                clear()
                setInt(0, 40)
                setInt(4, r.width)
                // Altura negativa: linhas de cima para baixo.
                setInt(8, -r.height)
                setShort(12, 1)
                setShort(14, 32)
            }
            val bits = Memory(r.width * r.height * 4L)
            check(gdi.GetDIBits(screen, bmp, 0, r.height, bits, info, 0) == r.height) { "O Windows não devolveu a imagem da tela" }
            val px = bits.getIntArray(0, r.width * r.height)
            for (i in px.indices) px[i] = px[i] or (0xFF shl 24)
            return Shot(Rectangle(r), px)
        } finally {
            gdi.DeleteObject(bmp)
            gdi.DeleteDC(dc)
            user.ReleaseDC(null, screen)
        }
    }

    /** Janelas visíveis, da frente para o fundo, sem a sombra em volta. */
    fun windows(): List<Rectangle> {
        val out = ArrayList<Rectangle>()
        val rect = Memory(16)
        val hidden = IntByReference()
        user.EnumWindows({ h, _ ->
            // Camadas que deixam o clique passar (sobreposições de placa de vídeo, por exemplo) não contam.
            val ghost = user.GetWindowLongW(h, -20) and 0x20 != 0
            if (user.IsWindowVisible(h) && !user.IsIconic(h) && !ghost) {
                hidden.value = 0
                dwm.DwmGetWindowAttribute(h, 14, hidden.pointer, 4)
                if (hidden.value == 0 && dwm.DwmGetWindowAttribute(h, 9, rect, 16) == 0) {
                    val r = Rectangle(rect.getInt(0), rect.getInt(4), rect.getInt(8) - rect.getInt(0), rect.getInt(12) - rect.getInt(4))
                    if (r.width >= 40 && r.height >= 40) out += r
                }
            }
            true
        }, null)
        return out
    }

    /** Esc apertado em qualquer programa. */
    val escape: Boolean get() = user.GetAsyncKeyState(0x1B).toInt() != 0

    fun moveMouse(x: Int, y: Int) {
        user.SetCursorPos(x, y)
    }
}
