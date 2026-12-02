package cc.catsuki.nekoplay

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import java.awt.Cursor
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Point
import java.awt.Rectangle
import java.awt.Window

internal const val QQ_LYRIC_MIN_WIDTH = 460
internal const val QQ_LYRIC_MIN_HEIGHT = 132
internal val qqLyricResizeBand = 8.dp
// An exactly transparent Win32 layered-window pixel can be omitted from hit testing.
internal val qqLyricHitTint = Color(0x01000000)

internal data class LyricDisplay(val id: String, val bounds: Rectangle)

internal fun lyricDisplays() = GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map {
    LyricDisplay(it.iDstring, it.defaultConfiguration.bounds)
}

internal fun lyricPrimaryDisplay() = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.let {
    LyricDisplay(it.iDstring, it.defaultConfiguration.bounds)
}

internal fun lyricDisplayAt(point: Point, displays: List<LyricDisplay>): LyricDisplay =
    displays.firstOrNull { it.bounds.contains(point) } ?: displays.minBy { screen ->
        val r = screen.bounds
        val dx = (point.x - point.x.coerceIn(r.x, r.x + r.width)).toDouble()
        val dy = (point.y - point.y.coerceIn(r.y, r.y + r.height)).toDouble()
        dx * dx + dy * dy
    }

internal fun qqLyricVisibleBounds(window: Rectangle, screen: Rectangle, snap: Boolean): Rectangle {
    fun axis(value: Int, size: Int, start: Int, span: Int): Int {
        val visible = minOf(40, size, span)
        val endAligned = start + span - size
        val candidate = when {
            snap && kotlin.math.abs(value - start) <= 12 -> start
            snap && kotlin.math.abs(value - endAligned) <= 12 -> endAligned
            else -> value
        }
        return candidate.coerceIn(start + visible - size, start + span - visible)
    }
    return Rectangle(axis(window.x, window.width, screen.x, screen.width),
        axis(window.y, window.height, screen.y, screen.height), window.width, window.height)
}

internal fun qqLyricDefaultBounds(screen: Rectangle): Rectangle {
    val width = minOf(860, screen.width)
    val height = minOf(170, screen.height)
    return Rectangle(screen.x + (screen.width - width) / 2,
        screen.y + (screen.height - height - 150).coerceAtLeast(0), width, height)
}

internal fun restoreQqLyricGeometry(): Rectangle {
    val prefs = Plat.prefs("ui")
    val screens = lyricDisplays()
    val primary = lyricPrimaryDisplay()
    val saved = DeskLyric.qqMonitor
    if (saved.isNotEmpty() && screens.none { it.id == saved }) return qqLyricDefaultBounds(primary.bounds)
    val x = prefs.getInt("dl_qq_x", DeskLyric.x)
    val y = prefs.getInt("dl_qq_y", DeskLyric.y)
    val screen = screens.firstOrNull { it.id == saved } ?: if (x == -1 && y == -1) primary else lyricDisplayAt(Point(x, y), screens)
    val size = screen.bounds
    val width = DeskLyric.qqWidth.coerceIn(minOf(size.width, QQ_LYRIC_MIN_WIDTH), size.width)
    val height = DeskLyric.qqHeight.coerceIn(minOf(size.height, QQ_LYRIC_MIN_HEIGHT), size.height)
    val pos = if (saved.isEmpty() && x == -1 && y == -1) {
        Point(size.x + (size.width - width) / 2, size.y + (size.height - height - 150).coerceAtLeast(0))
    } else Point(x, y)
    return qqLyricVisibleBounds(Rectangle(pos.x, pos.y, width, height), size, snap = false)
}

internal fun saveQqLyricGeometry(bounds: Rectangle, screen: LyricDisplay) {
    DeskLyric.qqWidth = bounds.width
    DeskLyric.qqHeight = bounds.height
    DeskLyric.qqMonitor = screen.id
    DeskLyric.save()
    Plat.prefs("ui").edit().putInt("dl_qq_x", bounds.x).putInt("dl_qq_y", bounds.y).apply()
}

/** Main-pass down lets child buttons consume first. Resize edges are sibling hit targets above this area. */
@Composable
internal fun Modifier.qqLyricMove(window: Window, onFinish: (LyricDisplay) -> Unit): Modifier =
    qqLyricWindowGesture(window, 0, 0, onFinish)

/** Separate edge and corner targets, drawn above the lyric overlay but outside its controls. */
@Composable
internal fun BoxScope.QqLyricResizeEdges(window: Window, onResizeEnd: (LyricDisplay) -> Unit) {
    val edge = qqLyricResizeBand
    val corner = edge * 2
    QqLyricResizeEdge(window, Modifier.align(Alignment.TopCenter).fillMaxWidth().height(edge), 0, -1, Cursor.N_RESIZE_CURSOR, onResizeEnd)
    QqLyricResizeEdge(window, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(edge), 0, 1, Cursor.S_RESIZE_CURSOR, onResizeEnd)
    QqLyricResizeEdge(window, Modifier.align(Alignment.CenterStart).fillMaxHeight().width(edge), -1, 0, Cursor.W_RESIZE_CURSOR, onResizeEnd)
    QqLyricResizeEdge(window, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(edge), 1, 0, Cursor.E_RESIZE_CURSOR, onResizeEnd)
    QqLyricResizeEdge(window, Modifier.align(Alignment.TopStart).size(corner), -1, -1, Cursor.NW_RESIZE_CURSOR, onResizeEnd)
    QqLyricResizeEdge(window, Modifier.align(Alignment.TopEnd).size(corner), 1, -1, Cursor.NE_RESIZE_CURSOR, onResizeEnd)
    QqLyricResizeEdge(window, Modifier.align(Alignment.BottomStart).size(corner), -1, 1, Cursor.SW_RESIZE_CURSOR, onResizeEnd)
    QqLyricResizeEdge(window, Modifier.align(Alignment.BottomEnd).size(corner), 1, 1, Cursor.SE_RESIZE_CURSOR, onResizeEnd)
}

@Composable
private fun QqLyricResizeEdge(window: Window, modifier: Modifier, xSide: Int, ySide: Int, cursor: Int, onResizeEnd: (LyricDisplay) -> Unit) {
    Box(modifier.pointerHoverIcon(PointerIcon(Cursor(cursor)))
        .qqLyricWindowGesture(window, xSide, ySide, onResizeEnd))
}

@Composable
private fun Modifier.qqLyricWindowGesture(window: Window, xSide: Int, ySide: Int, onFinish: (LyricDisplay) -> Unit): Modifier {
    val finish by rememberUpdatedState(onFinish)
    val move = xSide == 0 && ySide == 0
    return pointerInput(window, xSide, ySide) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = if (move) PointerEventPass.Main else PointerEventPass.Initial)
            if (!currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            val start = MouseInfo.getPointerInfo()?.location ?: return@awaitEachGesture
            val initial = window.bounds
            val displays = lyricDisplays()
            var screen = lyricDisplayAt(start, displays)
            var changed = false
            var released = false
            down.consume()
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    change.consume()
                    val pressed = change.pressed
                    released = !pressed
                    val pointer = MouseInfo.getPointerInfo()?.location
                    if (pointer != null) {
                        screen = lyricDisplayAt(pointer, displays)
                        val dx = pointer.x - start.x
                        val dy = pointer.y - start.y
                        if (!changed && dx == 0 && dy == 0) continue
                        val raw = if (move) Rectangle(initial.x + dx, initial.y + dy, initial.width, initial.height)
                        else qqLyricResizeBounds(initial, dx, dy, xSide, ySide, screen.bounds.width, screen.bounds.height)
                        val next = qqLyricVisibleBounds(raw, screen.bounds, snap = move && !pressed)
                        if (next != window.bounds) {
                            window.bounds = next
                            if (move && !changed) window.cursor = Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR)
                            changed = true
                        }
                    }
                } while (pressed)
            } finally {
                if (move && changed) window.cursor = Cursor.getDefaultCursor()
                if (changed && released) finish(screen)
            }
        }
    }
}

/** Keep the edge opposite the mouse anchored, including when hitting the minimum size. */
internal fun qqLyricResizeBounds(initial: Rectangle, dx: Int, dy: Int, xSide: Int, ySide: Int,
                                maxWidth: Int = 4096, maxHeight: Int = 2160): Rectangle {
    val width = if (xSide == 0) initial.width else (initial.width + xSide * dx).coerceIn(minOf(QQ_LYRIC_MIN_WIDTH, maxWidth), maxWidth)
    val height = if (ySide == 0) initial.height else (initial.height + ySide * dy).coerceIn(minOf(QQ_LYRIC_MIN_HEIGHT, maxHeight), maxHeight)
    val x = if (xSide < 0) initial.x + initial.width - width else initial.x
    val y = if (ySide < 0) initial.y + initial.height - height else initial.y
    return Rectangle(x, y, width, height)
}
