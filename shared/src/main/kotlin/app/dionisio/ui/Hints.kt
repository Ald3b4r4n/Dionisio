package app.dionisio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.areAnyPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import kotlinx.coroutines.delay

/** De que lado do item o cartão aparece, quando há espaço. */
enum class Side { BELOW, ABOVE, RIGHT, LEFT }

/** O item sob o ponteiro. */
class Hint(val title: String, val help: Help?, val shortcut: String, val side: Side, val area: IntRect, val frame: IntRect)

/** Guarda sobre quais itens o ponteiro está; o mais interno decide a explicação. */
class Hints {
    private class Entry(val owner: Any, val make: () -> Hint)

    private val over = ArrayList<Entry>()
    private var target by mutableStateOf<Entry?>(null)
    private var hiddenAt = 0L

    var shown by mutableStateOf<Hint?>(null)
        private set

    /** No toque: o cartão veio de segurar o dedo e fica até o próximo toque. */
    var held by mutableStateOf(false)
        private set
    private val pressed = ArrayList<Entry>()
    private var press by mutableStateOf(0)

    /** Dedo pousou num item com explicação; [press] identifica o toque. */
    fun pressStart(owner: Any, make: () -> Hint) {
        if (held) return
        pressed.removeAll { it.owner === owner }
        pressed += Entry(owner, make)
        press++
    }

    fun pressEnd(owner: Any) {
        pressed.removeAll { it.owner === owner }
    }

    /** Fecha o cartão aberto por toque. */
    fun dismiss() {
        held = false
        shown = null
    }

    fun enter(owner: Any, make: () -> Hint) {
        over.removeAll { it.owner === owner }
        over += Entry(owner, make)
        target = over.last()
    }

    /** Também vale para o clique: quem já decidiu não precisa mais da explicação. */
    fun leave(owner: Any) {
        if (over.removeAll { it.owner === owner }) target = over.lastOrNull()
    }

    @Composable
    fun Watch() {
        if (TOUCH) {
            val p = press
            LaunchedEffect(p) {
                if (p == 0) return@LaunchedEffect
                delay(480)
                // O item mais interno (menor) é o que o dedo quis perguntar.
                val hint = pressed.map { it.make() }.minByOrNull { it.area.width.toLong() * it.area.height } ?: return@LaunchedEffect
                pressed.clear()
                held = true
                shown = hint
            }
            return
        }
        val t = target
        LaunchedEffect(t) {
            if (shown != null) hiddenAt = System.currentTimeMillis()
            shown = null
            if (t == null) return@LaunchedEffect
            // Passeando de um item a outro, a próxima explicação vem logo.
            delay(if (System.currentTimeMillis() - hiddenAt < 400) 140 else 520)
            shown = t.make()
        }
    }
}

val LocalHints = staticCompositionLocalOf { Hints() }
val LocalExplain = staticCompositionLocalOf { true }

/** Janela ou painel em volta do item: ao lado dele, o cartão não cobre as outras opções. */
class Frame {
    var at: LayoutCoordinates? = null
}

val LocalFrame = staticCompositionLocalOf<Frame?> { null }

private fun LayoutCoordinates?.area() = this?.takeIf { it.isAttached }?.let { IntRect(it.positionInWindow().round(), it.size) }

/**
 * Explica o item ao passar o mouse. Sem [help], só aparece algo se [always] for true: o nome e o
 * atalho, para botões que são apenas um ícone.
 */
@Composable
fun Modifier.hint(title: String, help: Help? = Guide[title], shortcut: String = "", side: Side = Side.BELOW, always: Boolean = false): Modifier {
    Guide.onHint?.invoke(title, help != null)
    val text = help?.takeIf { LocalExplain.current }
    val hints = LocalHints.current
    val owner = remember { Any() }
    val at = remember { Frame() }
    val frame = LocalFrame.current
    val active by rememberUpdatedState(text != null || always)
    val make by rememberUpdatedState {
        val area = at.at.area() ?: IntRect.Zero
        Hint(Guide.name(title), text, shortcut, side, area, frame?.at.area() ?: area)
    }
    DisposableEffect(hints) { onDispose { hints.leave(owner) } }
    if (TOUCH) return onGloballyPositioned { at.at = it }.pointerInput(hints) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                when (e.type) {
                    PointerEventType.Press -> if (active && e.changes.size == 1) hints.pressStart(owner) { make() }
                    PointerEventType.Move -> if (e.changes.any { (it.position - it.previousPosition).getDistance() > viewConfiguration.touchSlop / 2 }) hints.pressEnd(owner)
                    PointerEventType.Release -> {
                        hints.pressEnd(owner)
                        // O dedo que pediu a explicação não aciona o botão ao sair.
                        if (hints.held) e.changes.forEach { it.consume() }
                    }
                }
            }
        }
    }
    return onGloballyPositioned { at.at = it }.pointerInput(hints) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                when (e.type) {
                    // Arrastando algo por cima, a pessoa não está perguntando o que é.
                    PointerEventType.Enter -> if (active && !e.buttons.areAnyPressed) hints.enter(owner) { make() }
                    PointerEventType.Exit, PointerEventType.Press, PointerEventType.Scroll -> hints.leave(owner)
                }
            }
        }
    }
}

/**
 * Procura um lugar em que o cartão caiba inteiro sem cobrir o item. Em janelas e painéis, tenta
 * primeiro fora deles e depois a borda oposta, para não esconder as opções vizinhas.
 */
internal class Beside(private val h: Hint, private val gap: Int, private val edge: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val w = popupContentSize.width
        val t = popupContentSize.height
        val a = h.area
        val f = h.frame
        val maxX = maxOf(edge, windowSize.width - w - edge)
        val maxY = maxOf(edge, windowSize.height - t - edge)
        // Cada candidato é ajustado só no eixo em que pode deslizar ao longo do item.
        fun column(y: Int) = IntOffset(a.left.coerceIn(edge, maxX), y)
        fun row(x: Int) = IntOffset(x, a.top.coerceIn(edge, maxY))
        val below = column(a.bottom + gap)
        val above = column(a.top - gap - t)
        val right = row(f.right + gap)
        val left = row(f.left - gap - w)
        val outside = if (f == a) emptyList() else listOf(column(f.bottom + gap), column(f.top - gap - t), row(if (a.center.x < windowSize.width / 2) maxX else edge))
        val order = when (h.side) {
            Side.BELOW -> listOf(below, above, right, left)
            Side.ABOVE -> listOf(above, below, right, left)
            Side.RIGHT -> listOf(right, left) + outside + below + above
            Side.LEFT -> listOf(left, right) + outside + below + above
        }
        return order.firstOrNull { it.x in edge..maxX && it.y in edge..maxY && !IntRect(it, popupContentSize).overlaps(a) }
            ?: IntOffset(order[0].x.coerceIn(edge, maxX), order[0].y.coerceIn(edge, maxY))
    }
}

@Composable
fun HintCard(h: Hint) {
    val d = LocalDensity.current
    Popup(remember(h, d) { with(d) { Beside(h, 6.dp.roundToPx(), 2.dp.roundToPx()) } }) {
        val help = h.help?.let { if (TOUCH) TouchText.adapt(it) else it }
        if (help == null) {
            Text(
                if (h.shortcut.isEmpty() || TOUCH) h.title else "${h.title} (${h.shortcut})", style = MaterialTheme.typography.labelMedium, color = pal.card,
                modifier = Modifier.widthIn(max = 260.dp).clip(RoundedCornerShape(6.dp)).background(pal.ink).padding(horizontal = 9.dp, vertical = 5.dp),
            )
        } else {
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier.padding(2.dp).shadow(10.dp, shape).clip(shape).background(pal.card).border(1.dp, pal.iceStrong, shape).width(312.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(h.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = pal.ink)
                    if (h.shortcut.isNotEmpty() && !TOUCH) Text(
                        h.shortcut, Modifier.padding(start = 10.dp).clip(RoundedCornerShape(5.dp)).background(pal.ice).padding(horizontal = 7.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = pal.accent,
                    )
                }
                Text(help.what, style = MaterialTheme.typography.bodyMedium, color = pal.ink)
                if (help.how.isNotEmpty()) Text(help.how, style = MaterialTheme.typography.bodySmall, color = pal.soft)
                if (help.example.isNotEmpty()) Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = pal.accent)) { append("Exemplo: ") }
                        append(help.example)
                    },
                    style = MaterialTheme.typography.bodySmall, color = pal.ink,
                )
            }
        }
    }
}
