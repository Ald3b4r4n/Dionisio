package app.dionisio

import app.dionisio.ui.Guide
import app.dionisio.ui.TouchText
import kotlin.test.Test
import kotlin.test.assertTrue

/** No celular as explicações aparecem ao tocar e segurar: nada de teclado, mouse ou Windows. */
class TouchTextTest {
    private val forbidden = Regex("""\b(Ctrl|Shift|Alt|Esc|Enter|mouse|clique|cliques|clicar|Windows|computador|janela|ponteiro)\b""", RegexOption.IGNORE_CASE)

    @Test
    fun touchTextsSpeakOfFingersNotOfMouseOrKeyboard() {
        val bad = Guide.every.flatMap { (label, h) ->
            val a = TouchText.adapt(h)
            buildList {
                if (a.what.isBlank()) add("$label: ficou sem explicação")
                for (t in listOf(a.what, a.how, a.example)) forbidden.find(t)?.let { add("$label: \"${it.value}\" em \"$t\"") }
            }
        }
        assertTrue(bad.isEmpty(), bad.joinToString("\n"))
    }
}
