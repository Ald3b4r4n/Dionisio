package app.dionisio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** Contador de campos em edição; desliga os atalhos de uma tecla. */
val LocalTyping = staticCompositionLocalOf<(Int) -> Unit> { {} }

/** Nome, atalho e explicação ao passar o mouse. O atalho vem no fim do texto: "Salvar (Ctrl+S)". */
@Composable
fun Tip(text: String, modifier: Modifier = Modifier, help: Help? = Guide[text], side: Side = Side.BELOW, content: @Composable () -> Unit) =
    Box(modifier.hint(text, help, Guide.shortcut(text), side, always = true)) { content() }

@Composable
fun IconBtn(
    icon: ImageVector, tip: String, modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true,
    size: Dp = 34.dp, iconSize: Dp = 20.dp, tint: Color = Color.Unspecified, help: Help? = Guide[tip], side: Side = Side.BELOW, onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    Tip(tip, modifier, help, side) {
        Box(
            Modifier.size(if (TOUCH) maxOf(size, 40.dp) else size).clip(RoundedCornerShape(8.dp))
                .background(if (selected) pal.accent else if (hover && enabled) pal.ice else Color.Transparent)
                .clickable(source, null, enabled, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = tip },
            contentAlignment = Alignment.Center,
        ) {
            val c = if (selected) pal.onAccent else if (tint != Color.Unspecified) tint else pal.ink
            Icon(icon, null, Modifier.size(iconSize).alpha(if (enabled) 1f else 0.32f), tint = c)
        }
    }
}

/** Ícone com o nome embaixo, para o celular: ninguém precisa adivinhar o desenho. */
@Composable
fun LabelBtn(icon: ImageVector, label: String, modifier: Modifier = Modifier, selected: Boolean = false, enabled: Boolean = true, help: Help? = Guide[label], onClick: () -> Unit) {
    Column(
        modifier.hint(label, help, side = Side.ABOVE, always = true).alpha(if (enabled) 1f else 0.35f).clip(RoundedCornerShape(10.dp)).background(if (selected) pal.accent else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(vertical = 5.dp, horizontal = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val c = if (selected) pal.onAccent else pal.ink
        Icon(icon, null, Modifier.size(22.dp), tint = c)
        Text(label, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, letterSpacing = 0.sp), color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

enum class Btn { PRIMARY, SOFT, GHOST, DANGER }

@Composable
fun AppButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, kind: Btn = Btn.SOFT, enabled: Boolean = true, help: Help? = Guide[text], onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val bg = when (kind) {
        Btn.PRIMARY -> pal.accent.copy(alpha = if (hover) 0.88f else 1f)
        Btn.SOFT -> if (hover) pal.iceStrong.copy(alpha = 0.55f) else pal.ice
        Btn.GHOST, Btn.DANGER -> if (hover) pal.ice else Color.Transparent
    }
    val fg = when (kind) { Btn.PRIMARY -> pal.onAccent; Btn.DANGER -> pal.danger; else -> pal.ink }
    Row(
        modifier.hint(text, help).heightIn(min = 34.dp).alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(9.dp)).background(bg)
            .clickable(source, null, enabled, role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(17.dp), tint = fg)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1)
    }
}

/** Controle deslizante fino com trilho de gelo. */
@Composable
fun Slide(value: Float, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, center: Float? = null, onDone: () -> Unit = {}, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    val p = pal
    Box(
        modifier.height(24.dp).pointerInput(range) {
            val r = 8.dp.toPx()
            fun at(x: Float) = change(range.start + ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f) * (range.endInclusive - range.start))
            detectDragGestures(onDragStart = { at(it.x) }, onDragEnd = { done() }, onDragCancel = { done() }) { c, _ -> c.consume(); at(c.position.x) }
        }.pointerInput(range) {
            val r = 8.dp.toPx()
            detectTapGestures { change(range.start + ((it.x - r) / (size.width - 2 * r)).coerceIn(0f, 1f) * (range.endInclusive - range.start)); done() }
        }.drawBehind {
            val r = 8.dp.toPx()
            val w = size.width - 2 * r
            fun x(v: Float) = r + (v - range.start) / (range.endInclusive - range.start) * w
            val y = size.height / 2
            val h = 4.dp.toPx()
            drawRoundRect(p.line, Offset(r, y - h / 2), Size(w, h), CornerRadius(h / 2))
            val a = x(center ?: range.start)
            val b = x(value.coerceIn(range.start, range.endInclusive))
            drawRoundRect(p.iceStrong, Offset(minOf(a, b), y - h / 2), Size(kotlin.math.abs(b - a), h), CornerRadius(h / 2))
            drawCircle(p.accent, r * 0.88f, Offset(b, y))
            drawCircle(p.card, r * 0.38f, Offset(b, y))
        },
    )
}

@Composable
fun LabeledSlide(label: String, value: Float, range: ClosedFloatingPointRange<Float>, text: String, center: Float? = null, onDone: () -> Unit = {}, help: Help? = Guide[label], onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().hint(label, help, side = Side.RIGHT)) {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = pal.soft)
            Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        Slide(value, range, Modifier.fillMaxWidth(), center, onDone, onChange)
    }
}

@Composable
fun Field(
    value: String, modifier: Modifier = Modifier, suffix: String? = null, singleLine: Boolean = true, placeholder: String = "",
    enabled: Boolean = true, onEnter: () -> Unit = {}, onFocusLost: () -> Unit = {}, onChange: (String) -> Unit,
) {
    val typing = LocalTyping.current
    var focused by remember { mutableStateOf(false) }
    var field by remember { mutableStateOf(TextFieldValue(value)) }
    if (field.text != value) field = field.copy(value, TextRange(value.length))
    DisposableEffect(Unit) { onDispose { if (focused) typing(-1) } }
    Row(
        modifier.alpha(if (enabled) 1f else 0.5f).clip(RoundedCornerShape(8.dp)).background(pal.card)
            .border(1.dp, if (focused) pal.accent else pal.line, RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f, fill = true)) {
            if (value.isEmpty()) Text(placeholder, color = pal.faint, maxLines = 1)
            BasicTextField(
                field, { field = it; if (it.text != value) onChange(it.text) }, enabled = enabled, singleLine = singleLine,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = pal.ink), cursorBrush = SolidColor(pal.accent),
                keyboardActions = KeyboardActions { onEnter() },
                modifier = Modifier.fillMaxWidth().onPreviewKeyEvent {
                    if (singleLine && it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) { onEnter(); true } else false
                }.onFocusChanged {
                    if (it.isFocused != focused) {
                        focused = it.isFocused
                        typing(if (focused) 1 else -1)
                        if (focused) field = field.copy(selection = TextRange(0, if (singleLine) field.text.length else 0)) else onFocusLost()
                    }
                },
            )
        }
        if (suffix != null) Text(suffix, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall, color = pal.faint)
    }
}

/** Campo numérico: aceita vírgula, confirma ao sair ou com Enter, e as setas somam 1. */
@Composable
fun NumberField(value: Float, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, suffix: String? = null, decimals: Int = 0, live: Boolean = false, enabled: Boolean = true, onChange: (Float) -> Unit) {
    fun show(v: Float) = if (decimals == 0) v.roundToInt().toString() else "%.${decimals}f".format(v).trimEnd('0').trimEnd(',', '.')
    var text by remember(value) { mutableStateOf(show(value)) }
    val focus = LocalFocusManager.current
    fun parse() = text.trim().replace(',', '.').toFloatOrNull()
    fun commit() {
        val v = parse()?.coerceIn(range)
        if (v == null) text = show(value) else {
            text = show(v)
            if (v != value) onChange(v)
        }
    }
    Field(
        text,
        modifier.onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown || (it.key != Key.DirectionUp && it.key != Key.DirectionDown)) return@onPreviewKeyEvent false
            onChange(((parse() ?: value) + if (it.key == Key.DirectionUp) 1 else -1).coerceIn(range))
            true
        },
        suffix, enabled = enabled, onEnter = { commit(); if (!live) focus.clearFocus() }, onFocusLost = { commit() },
    ) { s ->
        text = s.filter { it.isDigit() || it in ",.-" }.take(8)
        if (live) parse()?.takeIf { it in range }?.let { if (it != value) onChange(it) }
    }
}

@Composable
fun Toggle(label: String, checked: Boolean, modifier: Modifier = Modifier, about: String? = null, enabled: Boolean = true, help: Help? = Guide[label], onChange: (Boolean) -> Unit) {
    Row(modifier.hint(label, help, side = if (about != null) Side.RIGHT else Side.BELOW).alpha(if (enabled) 1f else 0.45f).clip(RoundedCornerShape(8.dp)).clickable(enabled = enabled, role = Role.Switch) { onChange(!checked) }.padding(vertical = 3.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(if (about != null) Modifier.weight(1f) else Modifier) {
            Text(label)
            if (about != null) Text(about, style = MaterialTheme.typography.bodySmall, color = pal.soft)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(38.dp, 24.dp), contentAlignment = Alignment.Center) {
            Switch(
                checked, null, Modifier.scale(0.68f), enabled = enabled,
                colors = SwitchDefaults.colors(checkedTrackColor = pal.accent, checkedThumbColor = pal.onAccent, uncheckedTrackColor = pal.card, uncheckedThumbColor = pal.faint, uncheckedBorderColor = pal.faint),
            )
        }
    }
}

/** Botões lado a lado com uma opção marcada. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, help: ((T) -> Help?)? = null, onSelect: (T) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(9.dp)).background(pal.ice.copy(alpha = 0.6f)).padding(3.dp)) {
        options.forEach { (v, label) ->
            val on = v == selected
            Box(
                Modifier.hint(label, if (help != null) help(v) else Guide[label]).clip(RoundedCornerShape(7.dp)).background(if (on) pal.card else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(v) }.padding(horizontal = 11.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) pal.accent else pal.soft, maxLines = 1) }
        }
    }
}

/** Lista suspensa. [row] desenha cada opção, [label] resume a escolhida e [help] explica cada uma. */
@Composable
fun <T> Picker(
    options: List<T>, selected: T, modifier: Modifier = Modifier, label: (T) -> String, leading: (@Composable (T) -> Unit)? = null,
    row: @Composable RowScope.(T) -> Unit = { Text(label(it), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis) }, help: ((T) -> Help?)? = null, onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(pal.card).border(1.dp, if (open) pal.accent else pal.line, RoundedCornerShape(8.dp))
                .clickable(role = Role.DropdownList) { open = true }.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                leading(selected)
                Spacer(Modifier.width(8.dp))
            }
            Text(label(selected), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ArrowDropDown, null, Modifier.size(18.dp), tint = pal.soft)
        }
        Popup(open, { open = false }) {
            options.forEach { o ->
                Row(
                    (if (help != null) Modifier.hint(label(o), help(o), side = Side.RIGHT) else Modifier).fillMaxWidth().clickable { open = false; onSelect(o) }.background(if (o == selected) pal.ice else Color.Transparent).padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leading != null) {
                        leading(o)
                        Spacer(Modifier.width(10.dp))
                    }
                    row(o)
                }
            }
        }
    }
}

@Composable
fun Popup(open: Boolean, onDismiss: () -> Unit, width: Dp = 220.dp, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        open, onDismiss, Modifier.widthIn(min = width, max = 380.dp).heightIn(max = 560.dp), offset = DpOffset(0.dp, 4.dp),
        containerColor = pal.card, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, pal.line), tonalElevation = 0.dp, content = content,
    )
}

@Composable
fun MenuRow(text: String, icon: ImageVector? = null, shortcut: String = "", checked: Boolean = false, enabled: Boolean = true, help: Help? = Guide[text], onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    Row(
        Modifier.hint(text, help, shortcut, Side.RIGHT).fillMaxWidth().alpha(if (enabled) 1f else 0.38f).padding(horizontal = 6.dp).clip(RoundedCornerShape(6.dp)).background(if (hover && enabled) pal.ice else Color.Transparent)
            .clickable(source, null, enabled, onClick = onClick).padding(horizontal = 8.dp, vertical = if (TOUCH) 11.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(26.dp)) {
            if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(17.dp), tint = pal.accent)
            else if (icon != null) Icon(icon, null, Modifier.size(17.dp), tint = pal.soft)
        }
        Text(text, Modifier.weight(1f), maxLines = 1)
        if (shortcut.isNotEmpty()) Text(shortcut, Modifier.padding(start = 24.dp), style = MaterialTheme.typography.labelMedium, color = pal.faint)
    }
}

@Composable
fun MenuLine() = Box(Modifier.fillMaxWidth().padding(vertical = 5.dp).height(1.dp).background(pal.line))

@Composable
fun VLine(height: Dp = 22.dp) = Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(height).background(pal.line))

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.titleSmall, color = pal.ink)

@Composable
fun AppCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(pal.card).border(1.dp, pal.line, RoundedCornerShape(14.dp)), content = content)
}

/** Cartão de opção (formato, predefinição, tema). [title] e [help] aparecem ao passar o mouse. */
@Composable
fun Choice(selected: Boolean, modifier: Modifier = Modifier, title: String, help: Help? = Guide[title], onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.hint(title, help, side = Side.RIGHT).clip(RoundedCornerShape(10.dp)).background(if (selected) pal.ice else pal.card)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) pal.accent else pal.line, RoundedCornerShape(10.dp))
            .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        content = content,
    )
}

@Composable
fun Swatch(color: Color, size: Dp, modifier: Modifier = Modifier, selected: Boolean = false, tip: String? = null, onClick: () -> Unit) {
    val body = @Composable {
        Box(
            Modifier.size(size).clip(CircleShape).background(pal.checkB).background(color).border(if (selected) 2.dp else 1.dp, if (selected) pal.accent else pal.ink.copy(alpha = 0.18f), CircleShape).clickable(onClick = onClick),
        )
    }
    if (tip != null) Tip(tip, modifier) { body() } else Box(modifier) { body() }
}

/** Janela interna sobre a tela, com título, conteúdo rolável e botões. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun Sheet(title: String, width: Dp = 460.dp, onClose: () -> Unit, scroll: Boolean = true, buttons: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val frame = remember { Frame() }
    Box(
        Modifier.padding(if (TOUCH) 8.dp else 20.dp).widthIn(max = width).onGloballyPositioned { frame.at = it }.clip(RoundedCornerShape(18.dp)).background(pal.panel).border(1.dp, pal.line, RoundedCornerShape(18.dp))
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        CompositionLocalProvider(LocalFrame provides frame) { Column(Modifier.padding(if (TOUCH) 16.dp else 22.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(14.dp))
            Column(Modifier.weight(1f, fill = false).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            Spacer(Modifier.height(18.dp))
            // No celular os botões quebram linha em vez de sair da tela.
            if (TOUCH) androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically, content = buttons,
            ) else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = buttons)
        } }
    }
}

@Composable
fun LabeledRow(label: String, modifier: Modifier = Modifier, help: Help? = Guide[label], content: @Composable RowScope.() -> Unit) {
    Row(modifier.hint(label, help, side = Side.RIGHT).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(112.dp), color = pal.soft)
        content()
    }
}
