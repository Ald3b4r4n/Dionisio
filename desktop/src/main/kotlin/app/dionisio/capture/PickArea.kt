package app.dionisio.capture

import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Cursor
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsConfiguration
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Area
import java.awt.image.BufferedImage
import javax.swing.JComponent
import javax.swing.JFrame
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine

/** Área de um monitor em pixels reais. */
fun GraphicsConfiguration.pixels(): Rectangle {
    val k = defaultTransform.scaleX
    return Rectangle((bounds.x * k).roundToInt(), (bounds.y * k).roundToInt(), (bounds.width * k).roundToInt(), (bounds.height * k).roundToInt())
}

/** Monitor onde está o ponteiro. */
fun currentScreen(): Rectangle = (MouseInfo.getPointerInfo()?.device ?: GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice).defaultConfiguration.pixels()

/** Mostra a tela congelada e escurecida para marcar uma parte ou clicar numa janela. */
object PickArea {
    /** Devolve a área em pixels reais, ou null se a pessoa desistir. Chamar na thread da interface. */
    suspend fun pick(shot: Shot, windows: List<Rectangle>, text: String): Rectangle? = suspendCancellableCoroutine { cont ->
        val image = BufferedImage(shot.area.width, shot.area.height, BufferedImage.TYPE_INT_RGB)
        image.setRGB(0, 0, shot.area.width, shot.area.height, shot.argb, 0, shot.area.width)
        val frames = ArrayList<JFrame>()
        fun finish(r: Rectangle?) {
            frames.forEach { it.dispose() }
            frames.clear()
            if (cont.isActive) cont.resume(r)
        }
        for (d in GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices) {
            val gc = d.defaultConfiguration
            val f = JFrame(gc)
            f.isUndecorated = true
            f.type = java.awt.Window.Type.UTILITY
            f.isAlwaysOnTop = true
            f.contentPane = View(image, shot.area, gc.pixels(), gc.defaultTransform.scaleX, windows, text, ::finish)
            f.bounds = gc.bounds
            f.addKeyListener(object : KeyAdapter() {
                override fun keyPressed(e: KeyEvent) {
                    if (e.keyCode == KeyEvent.VK_ESCAPE) finish(null)
                }
            })
            frames += f
        }
        cont.invokeOnCancellation { java.awt.EventQueue.invokeLater { finish(null) } }
        frames.toList().forEach { it.isVisible = true }
        frames.firstOrNull()?.let {
            it.toFront()
            it.requestFocus()
        }
    }

    private class View(
        private val image: BufferedImage,
        private val area: Rectangle,
        private val screen: Rectangle,
        private val k: Double,
        windows: List<Rectangle>,
        private val text: String,
        private val done: (Rectangle?) -> Unit,
    ) : JComponent() {
        private val windows = windows.map { it.intersection(screen) }.filter { it.width > 30 && it.height > 30 }
        private var from: Point? = null
        private var at: Point? = null

        private fun real(e: MouseEvent) = Point(screen.x + (e.x * k).roundToInt().coerceIn(0, screen.width), screen.y + (e.y * k).roundToInt().coerceIn(0, screen.height))

        /** Parte arrastada ou, sem arraste, a janela sob o ponteiro. */
        private fun target(): Rectangle? {
            val b = at ?: return null
            val a = from
            if (a != null && max(abs(a.x - b.x), abs(a.y - b.y)) > 5) return Rectangle(min(a.x, b.x), min(a.y, b.y), abs(a.x - b.x), abs(a.y - b.y)).takeIf { it.width > 0 && it.height > 0 }
            return windows.firstOrNull { it.contains(b) } ?: screen
        }

        init {
            cursor = Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR)
            val m = object : MouseAdapter() {
                private fun move(e: MouseEvent) {
                    at = real(e)
                    repaint()
                }
                override fun mouseMoved(e: MouseEvent) = move(e)
                override fun mouseDragged(e: MouseEvent) = move(e)
                override fun mouseExited(e: MouseEvent) {
                    if (from == null) at = null
                    repaint()
                }
                override fun mousePressed(e: MouseEvent) {
                    if (e.button != MouseEvent.BUTTON1) return done(null)
                    from = real(e)
                    move(e)
                }
                override fun mouseReleased(e: MouseEvent) {
                    if (from == null) return
                    at = real(e)
                    done(target())
                }
            }
            addMouseListener(m)
            addMouseMotionListener(m)
        }

        override fun paintComponent(g0: Graphics) {
            val g = g0.create() as Graphics2D
            // Coordenadas em pixels reais, com a origem no canto deste monitor.
            g.scale(1 / k, 1 / k)
            g.translate(-screen.x, -screen.y)
            g.drawImage(image, area.x, area.y, null)
            val t = target()
            val shade = Area(screen)
            t?.let { shade.subtract(Area(it)) }
            g.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.48f)
            g.color = Color(0x0F161C)
            g.fill(shade)
            g.composite = AlphaComposite.SrcOver
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            val u = k.toFloat()
            t?.let {
                g.stroke = BasicStroke(2 * u)
                g.color = Color(0xA9CBDD)
                g.draw(it)
                val below = it.y + it.height + 34 * u < screen.y + screen.height
                tag(g, "${it.width} × ${it.height} px", it.x + 2f, if (below) it.y + it.height + 8 * u else it.y + it.height - 34 * u, 12 * u)
            }
            if (from == null) {
                g.font = Font("Segoe UI", Font.PLAIN, (15 * u).roundToInt())
                val w = g.fontMetrics.stringWidth(text) + 28 * u
                tag(g, text, screen.x + (screen.width - w) / 2, screen.y + 26 * u, 15 * u)
            }
            g.dispose()
        }

        private fun tag(g: Graphics2D, s: String, x: Float, y: Float, size: Float) {
            g.font = Font("Segoe UI", Font.PLAIN, size.roundToInt())
            val m = g.fontMetrics
            val pad = size * 0.93f
            val w = m.stringWidth(s) + pad * 2
            val h = m.height + size * 0.7f
            g.color = Color(0xFBF8F1)
            g.fillRoundRect(x.roundToInt(), y.roundToInt(), w.roundToInt(), h.roundToInt(), size.roundToInt(), size.roundToInt())
            g.color = Color(0x1F2A33)
            g.drawString(s, x + pad, y + size * 0.35f + m.ascent)
        }
    }
}
