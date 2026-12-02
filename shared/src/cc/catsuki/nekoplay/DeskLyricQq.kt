package cc.catsuki.nekoplay

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

internal object DeskLyricQqLayout {
    const val translationScale = .72f
    const val minimumFit = .80f
    const val customPalette = 4
    val paletteLabels = listOf("经典绿", "冰蓝", "樱粉", "琥珀", "自定义")

    data class Slots(val upper: Int?, val lower: Int?)

    /** Zero-based slot indices: row parity never changes, including on a seek. */
    fun slots(index: Int, count: Int): Slots {
        if (count <= 0) return Slots(null, null)
        val current = index.coerceIn(0, count - 1)
        val next = (current + 1).takeIf { it < count }
        return if (current % 2 == 0) Slots(current, next) else Slots(next, current)
    }

    fun hasTranslation(lines: List<LyricLine>) = lines.any { !it.tr.isNullOrBlank() }

    /** Logical-pixel size before density/font-scale conversion. Space here excludes the toolbar. */
    fun baseSize(width: Float, height: Float, bilingual: Boolean, single: Boolean = false, scale: Float = 1f): Float {
        val rows = if (single) 1.25f else if (bilingual) 2.1f else 2.4f
        return min(width / 18f * scale.coerceIn(.7f, 1.3f), height / rows).coerceIn(14f, 72f)
    }

    /** Both primary rows share this factor, even when only one is too wide. */
    fun fit(available: Float, firstWidth: Float, secondWidth: Float): Float {
        val longest = maxOf(firstWidth, secondWidth)
        return if (longest <= 0f) 1f else (available / longest).coerceIn(minimumFit, 1f)
    }

    fun progress(line: LyricLine, position: Long): Float {
        val words = line.words
        if (!words.isNullOrEmpty()) {
            val total = words.sumOf { it.s.length }
            if (total > 0) {
                var completed = 0f
                for (word in words) {
                    val part = ((position - word.t).toFloat() / word.d.coerceAtLeast(1L)).coerceIn(0f, 1f)
                    completed += word.s.length * part
                    if (part < 1f) break
                }
                return completed / total
            }
        }
        return if (position >= line.t) 1f else 0f
    }

    fun isInstrumental(text: String): Boolean = text.trim().let {
        it == "纯音乐，请欣赏" || it == "纯音乐请欣赏" || it == "纯音乐，请欣赏。" ||
            it == "纯音乐，请欣赏！" || it.equals("[instrumental]", ignoreCase = true)
    }

    /** Plain LRC has no duration, so never guess an interlude from a long line interval. */
    fun interludeDots(line: LyricLine?, next: LyricLine?, position: Long): Int {
        val last = line?.words?.lastOrNull() ?: return 0
        val nextTime = next?.t ?: return 0
        val end = last.t + last.d.coerceAtLeast(0L)
        val remaining = nextTime - position
        return if (nextTime - end >= 8000L && position >= end && remaining in 1L..3000L) {
            ((remaining + 999L) / 1000L).toInt()
        } else 0
    }

    fun parseColors(value: String): List<Color>? {
        val parts = value.split(',')
        if (parts.size != 5) return null
        return parts.map { token ->
            val hex = token.trim().removePrefix("#")
            val rgb = hex.takeIf { it.length == 6 && it.all { c -> c in '0'..'9' || c.lowercaseChar() in 'a'..'f' } }
                ?.toLongOrNull(16) ?: return null
            Color(0xFF000000 or rgb)
        }
    }
}

private data class QqInk(val first: Color, val last: Color) {
    fun apply(style: TextStyle, alpha: Float = 1f): TextStyle = if (first == last) {
        style.copy(color = first.copy(alpha = alpha))
    } else style.copy(brush = Brush.verticalGradient(listOf(first, last).map { it.copy(alpha = alpha) }), alpha = 1f)
}

private data class QqPalette(val normal: QqInk, val active: QqInk, val outline: Color)

private fun qqPalette(index: Int, colors: String): QqPalette {
    val custom = DeskLyricQqLayout.parseColors(colors)
    val base = when (index) {
        1 -> listOf(0xFFFFFFFF, 0xFFD8E9FF, 0xFFA8F4FF, 0xFF498DFF, 0xFF0E1015)
        2 -> listOf(0xFFFFFFFF, 0xFFFFE0E8, 0xFFFFC9F0, 0xFFFF528D, 0xFF0E1015)
        3 -> listOf(0xFFFFFFFF, 0xFFFFEDD1, 0xFFFFE58F, 0xFFFF9C25, 0xFF0E1015)
        else -> listOf(0xFFFFFFFF, 0xFFF1F6F3, 0xFFBAFF84, 0xFF3BD767, 0xFF0E1015)
    }.map { Color(it) }
    val c = if (index == DeskLyricQqLayout.customPalette) custom ?: base else base
    return QqPalette(QqInk(c[0], c[1]), QqInk(c[2], c[3]), c[4])
}

@Composable
fun DeskLyricQqContent(
    lines: List<LyricLine>,
    index: Int,
    fallback: String,
    position: () -> Long,
    modifier: Modifier = Modifier,
) {
    val isInstrumental = remember(lines) {
        lines.filter { it.text.isNotBlank() }.let { it.isNotEmpty() && it.all { line -> DeskLyricQqLayout.isInstrumental(line.text) } }
    }
    val single = DeskLyric.qqSingle || lines.isEmpty() || isInstrumental
    val bilingual = !single && DeskLyric.qqTranslate && remember(lines) { DeskLyricQqLayout.hasTranslation(lines) }
    val currentIndex = if (lines.isEmpty()) -1 else index.coerceIn(lines.indices)
    val current = lines.getOrNull(currentIndex)
    val slots = DeskLyricQqLayout.slots(currentIndex, lines.size)
    val next = lines.getOrNull(currentIndex + 1)
    fun lyric(i: Int?) = i?.let { lines[it].text.ifEmpty { "♪" } }.orEmpty()
    val upper = when {
        isInstrumental -> trKnown("纯音乐，请欣赏")
        current == null -> fallback
        single || bilingual -> lyric(currentIndex)
        else -> lyric(slots.upper)
    }
    val lower = if (single) "" else if (bilingual) current?.tr?.takeIf { it.isNotBlank() }.orEmpty() else lyric(slots.lower)
    val palette = remember(DeskLyric.qqPalette, DeskLyric.qqColors) { qqPalette(DeskLyric.qqPalette, DeskLyric.qqColors) }
    val countdown by remember(current, next, position) {
        androidx.compose.runtime.derivedStateOf { DeskLyricQqLayout.interludeDots(current, next, position()) }
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxSize().graphicsLayer { alpha = DeskLyric.textAlpha }) {
        val base = DeskLyricQqLayout.baseSize(maxWidth.value, maxHeight.value, bilingual, single, DeskLyric.qqBaseScale)
        // Allow for glyph overhang and stroke on both sides of each offscreen layer (#9).
        val outlineEnabled = DeskLyric.stroke
        val inset = with(density) { (base * .19f).dp + (if (outlineEnabled) 2f.toDp() else 0.dp) }
        val textWidthPx = with(density) { (maxWidth - inset * 2f).coerceAtLeast(0.dp).toPx() }
        val family = when (DeskLyric.qqFont) {
            "sans-serif" -> FontFamily.SansSerif
            "serif" -> FontFamily.Serif
            "monospace" -> FontFamily.Monospace
            else -> Typo.family
        }
        val main = TextStyle(
            fontFamily = family, fontSize = with(density) { base.dp.toSp() },
            fontWeight = FontWeight(if (DeskLyric.bold) 800 else 500),
        )
        val sub = if (bilingual) main.copy(
            fontSize = main.fontSize * DeskLyricQqLayout.translationScale,
            fontWeight = FontWeight(if (DeskLyric.bold) 600 else 400),
        ) else main
        val fit = remember(measurer, upper, lower, main, sub, textWidthPx) {
            fun width(text: String, style: TextStyle): Float = if (text.isEmpty()) 0f else
                measurer.measure(AnnotatedString(text), style, softWrap = false, maxLines = 1).size.width.toFloat()
            DeskLyricQqLayout.fit(textWidthPx, width(upper, main), width(lower, sub))
        }
        val mainFitted = main.copy(fontSize = main.fontSize * fit)
        val subFitted = sub.copy(fontSize = sub.fontSize * fit)
        val karaoke = DeskLyric.karaoke
        val fraction: () -> Float = {
            when {
                current == null -> 0f
                !karaoke -> 1f
                else -> DeskLyricQqLayout.progress(current, position())
            }
        }
        val stroke = with(density) { (base.dp.toPx() * fit * .045f).coerceIn(1f, 2f) }
        val gap = (base * fit * if (bilingual) .08f else .10f).dp
        if (single) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                DeskLyricQqRow(upper, mainFitted, TextAlign.Center, inset, palette, stroke, outlineEnabled,
                    fraction.takeIf { current != null && !isInstrumental })
            }
        } else if (bilingual) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                DeskLyricQqRow(upper, mainFitted, TextAlign.Center, inset, palette, stroke, outlineEnabled, fraction)
                Spacer(Modifier.height(gap))
                DeskLyricQqRow(lower, subFitted, TextAlign.Center, inset, palette, stroke, outlineEnabled, null, .78f)
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val active = fraction.takeIf { current != null && slots.upper == currentIndex }
                    DeskLyricQqRow(upper, mainFitted, TextAlign.Left, inset, palette, stroke, outlineEnabled, active)
                }
                Spacer(Modifier.height(gap))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val active = fraction.takeIf { current != null && slots.lower == currentIndex }
                    DeskLyricQqRow(lower, mainFitted, TextAlign.Right, inset, palette, stroke, outlineEnabled, active)
                }
            }
        }
        if (countdown > 0 && !isInstrumental) {
            val dotText = List(countdown) { "●" }.joinToString("  ")
            val dotStyle = mainFitted.copy(fontSize = mainFitted.fontSize * .28f,
                shadow = Shadow(palette.outline, Offset(0f, 1f), 3f))
            BasicText(dotText, Modifier.align(Alignment.TopCenter), palette.active.apply(dotStyle))
        }
    }
}

@Composable
private fun DeskLyricQqRow(
    value: String,
    style: TextStyle,
    align: TextAlign,
    inset: Dp,
    palette: QqPalette,
    outlinePx: Float,
    outlineEnabled: Boolean,
    fraction: (() -> Float)?,
    alpha: Float = 1f,
) {
    val text = value.ifEmpty { " " }
    val aligned = style.copy(textAlign = align)
    val anchor = when (align) {
        TextAlign.Left -> AbsoluteAlignment.CenterLeft
        TextAlign.Right -> AbsoluteAlignment.CenterRight
        else -> Alignment.Center
    }
    var layout by remember(text, aligned) { mutableStateOf<TextLayoutResult?>(null) }
    Box(Modifier.fillMaxWidth().padding(horizontal = inset), contentAlignment = anchor) {
        if (outlineEnabled && value.isNotEmpty()) {
            val outlined = aligned.copy(color = palette.outline, drawStyle = Stroke(outlinePx, join = StrokeJoin.Round),
                shadow = Shadow(palette.outline.copy(alpha = .52f), Offset(0f, outlinePx), outlinePx * 2f))
            BasicText(text, style = outlined, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
        BasicText(text, style = palette.normal.apply(aligned, alpha), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (fraction != null) layout = it })
        if (fraction != null) {
            BasicText(text, style = palette.active.apply(aligned), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.drawWithContent {
                    val f = fraction()
                    if (f <= 0f) return@drawWithContent
                    if (f >= 1f) {
                        drawContent()
                        return@drawWithContent
                    }
                    val lr = layout ?: return@drawWithContent
                    val left = lr.getLineLeft(0)
                    val edge = left + (lr.getLineRight(0) - left) * f
                    clipRect(left = -inset.toPx(), right = edge) { this@drawWithContent.drawContent() }
                })
        }
    }
}
