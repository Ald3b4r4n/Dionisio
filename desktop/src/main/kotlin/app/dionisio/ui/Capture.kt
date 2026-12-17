package app.dionisio.ui

import app.dionisio.capture.PickArea
import app.dionisio.capture.Screen
import app.dionisio.capture.Shot
import app.dionisio.capture.Stitch
import app.dionisio.capture.currentScreen
import app.dionisio.codec.WinBridge
import app.dionisio.engine.Depth
import app.dionisio.engine.Document
import app.dionisio.engine.Geometry
import app.dionisio.engine.imageFromArgb
import java.awt.Frame
import java.awt.Rectangle
import java.awt.Robot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CaptureKind(val label: String, val about: String) {
    PART("Uma parte ou uma janela", "Arraste para marcar um pedaço da tela, ou clique numa janela"),
    SCREEN("A tela inteira", "Copia tudo o que aparece no monitor"),
    SCROLL("Uma página que rola", "Desce a página sozinho e junta tudo numa imagem comprida"),
}

/** Captura da tela: esconde o Dionisio, copia o que foi pedido e abre numa aba nova. */
class Capture(private val ed: Editor) {
    private var running = false

    fun start(kind: CaptureKind, seconds: Int) {
        if (running || ed.busy != null) return
        if (!WinBridge.isWindows) return ed.toast("A captura de tela funciona apenas no Windows")
        ed.actions.commitAll()
        ed.dialog = null
        running = true
        val frame = ed.frame
        ed.scope.launch {
            try {
                val shot = try {
                    frame?.let { it.extendedState = it.extendedState or Frame.ICONIFIED }
                    // Tempo da animação do Windows ao minimizar, mais a espera pedida.
                    delay(450 + seconds * 1000L)
                    take(kind)
                } finally {
                    frame?.let { bringBack(it) }
                }
                if (shot != null) open(shot)
            } catch (e: Throwable) {
                ed.fail("Não foi possível capturar a tela", e)
            } finally {
                running = false
            }
        }
    }

    private fun bringBack(f: Frame) {
        f.extendedState = f.extendedState and Frame.ICONIFIED.inv()
        // O Windows só traz para a frente quem pede assim.
        f.isAlwaysOnTop = true
        f.toFront()
        f.requestFocus()
        f.isAlwaysOnTop = false
    }

    private suspend fun take(kind: CaptureKind): Shot? {
        if (kind == CaptureKind.SCREEN) return currentScreen().let { r -> withContext(Dispatchers.IO) { Screen.grab(r) } }
        val (all, windows) = withContext(Dispatchers.IO) { Screen.grab(Screen.all) to Screen.windows() }
        val scroll = kind == CaptureKind.SCROLL
        val area = PickArea.pick(all, windows, if (scroll) "Clique na janela da página, ou marque só a parte que rola. Depois, Esc para a rolagem" else "Arraste para marcar uma parte, ou clique numa janela. Esc desiste") ?: return null
        if (!scroll) return all.part(area)
        delay(250)
        return withContext(Dispatchers.IO) { page(area) }
    }

    private fun page(r: Rectangle): Shot {
        val robot = Robot()
        Screen.moveMouse(r.x + r.width / 2, r.y + r.height / 2)
        Thread.sleep(150)
        fun settled(): IntArray {
            var a = Screen.grab(r).argb
            // Espera a rolagem suave terminar; um vídeo na página não segura mais que isto.
            repeat(14) {
                Thread.sleep(70)
                val b = Screen.grab(r).argb
                if (changed(a, b) < 0.002f) return b
                a = b
            }
            return a
        }
        val (h, px) = Stitch.run(
            r.width, r.height, Geometry.MAX_SIDE - r.height, ::settled,
            scroll = {
                robot.mouseWheel(it)
                Thread.sleep(160)
            },
            stopped = { Screen.escape },
            onLost = { ed.scope.launch { ed.toast("A página mudou durante a rolagem: confira o fim da captura") } },
        )
        return Shot(Rectangle(r.x, r.y, r.width, h), px)
    }

    private fun changed(a: IntArray, b: IntArray): Float {
        var n = 0
        var i = 0
        while (i < a.size) {
            if (a[i] != b[i]) n++
            i += 7
        }
        return n * 7f / a.size
    }

    private fun open(s: Shot) {
        imageFromArgb(s.area.width, s.area.height, s.argb).use { img ->
            ed.add(Document.fromImage(img, Depth.EIGHT, "Captura de tela", opaque = true).also { it.markDirty() })
        }
        if (ed.message == null) ed.toast("Marque com setas (Formas) e com Números em sequência (N)")
    }
}
