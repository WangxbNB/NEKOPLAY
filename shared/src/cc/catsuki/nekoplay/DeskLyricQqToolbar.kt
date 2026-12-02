package cc.catsuki.nekoplay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
internal fun QqLyricToolbar(
    playing: Boolean, hasTranslation: Boolean, notice: String,
    show: () -> Unit, settings: () -> Unit, nudge: (Long) -> Unit, close: () -> Unit,
) {
    @Composable fun Btn(label: String, enabled: Boolean = true, active: Boolean = false, action: () -> Unit) {
        Box(Modifier.size(23.dp, 28.dp).then(if (enabled) Modifier.press(.92f) { action() } else Modifier)
            .background(if (active) Color(0xFF285744) else Color.Transparent), contentAlignment = Alignment.Center) {
            T(label, 11, Color.White.copy(alpha = if (enabled) 1f else .4f), 700, mono = true)
        }
    }
    Btn("N", action = show)
    Btn("◀") { Engine.prev() }
    Btn(if (playing) "Ⅱ" else "▶") { Engine.toggle() }
    Btn("▶|") { Engine.next() }
    Btn("译", hasTranslation, DeskLyric.qqTranslate && hasTranslation) { DeskLyric.qqTranslate = !DeskLyric.qqTranslate; DeskLyric.save() }
    Btn("音", enabled = false) { }
    Btn("A−") { DeskLyric.qqBaseScale = (DeskLyric.qqBaseScale - .05f).coerceAtLeast(.8f); DeskLyric.save() }
    Btn("A+") { DeskLyric.qqBaseScale = (DeskLyric.qqBaseScale + .05f).coerceAtMost(1.2f); DeskLyric.save() }
    Btn("色") { DeskLyric.qqPalette = (DeskLyric.qqPalette + 1) % 4; DeskLyric.save() }
    Btn("−.5") { nudge(-500) }
    Btn("+.5") { nudge(500) }
    Btn("锁") { DeskLyric.locked = true; DeskLyric.save() }
    Btn("⚙", action = settings)
    Btn("×", action = close)
    if (notice.isNotEmpty()) Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) { T(notice, 10, Color.White, mono = true, lines = 1) }
}
