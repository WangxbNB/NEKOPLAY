package cc.catsuki.nekoplay

import java.awt.Point
import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals

class DeskLyricResizeTest {
    @Test fun eightDirectionsMoveOnlySelectedEdges() {
        val start = Rectangle(100, 200, 860, 170)
        for (xSide in -1..1) for (ySide in -1..1) {
            if (xSide == 0 && ySide == 0) continue
            val result = qqLyricResizeBounds(start, 24, 16, xSide, ySide)
            assertEquals(if (xSide < 0) 124 else 100, result.x)
            assertEquals(if (xSide > 0) 984 else 960, result.x + result.width)
            assertEquals(if (ySide < 0) 216 else 200, result.y)
            assertEquals(if (ySide > 0) 386 else 370, result.y + result.height)
        }
    }

    @Test fun oppositeEdgesStayAnchoredAtMinimumSize() {
        val start = Rectangle(-1000, 200, 860, 170)
        val result = qqLyricResizeBounds(start, 800, 130, -1, -1)
        assertEquals(Rectangle(start.x + start.width - QQ_LYRIC_MIN_WIDTH, 238, QQ_LYRIC_MIN_WIDTH, QQ_LYRIC_MIN_HEIGHT), result)
    }

    @Test fun leftAndUpperMonitorsUseTheirOwnCoordinateSystems() {
        val primary = LyricDisplay("main", Rectangle(0, 0, 1920, 1080))
        val left = LyricDisplay("left", Rectangle(-1280, 0, 1280, 1024))
        val above = LyricDisplay("above", Rectangle(0, -900, 1600, 900))
        val displays = listOf(primary, left, above)
        assertEquals(left, lyricDisplayAt(Point(-10, 100), displays))
        assertEquals(above, lyricDisplayAt(Point(100, -10), displays))
        assertEquals(left, lyricDisplayAt(Point(-1290, 100), displays))
        assertEquals(Rectangle(-1240, -130, 860, 170),
            qqLyricVisibleBounds(Rectangle(-1240, -400, 860, 170), left.bounds, snap = false))
    }

    @Test fun snapOnlyWhenRequestedAndAllowTheTaskbarArea() {
        val screen = Rectangle(0, 0, 1920, 1080)
        val near = Rectangle(1054, 914, 860, 170)
        assertEquals(near, qqLyricVisibleBounds(near, screen, snap = false))
        assertEquals(Rectangle(1060, 910, 860, 170), qqLyricVisibleBounds(near, screen, snap = true))
        assertEquals(Rectangle(1880, 1040, 860, 170),
            qqLyricVisibleBounds(Rectangle(2000, 1500, 860, 170), screen, snap = false))
    }

    @Test fun resetUsesPrimaryDisplayCenterAndDefaultSize() {
        assertEquals(Rectangle(530, 760, 860, 170), qqLyricDefaultBounds(Rectangle(0, 0, 1920, 1080)))
        assertEquals(Rectangle(0, 80, 640, 170), qqLyricDefaultBounds(Rectangle(0, 0, 640, 400)))
    }

    @Test fun resizeCannotExceedDisplayDimensions() {
        val initial = Rectangle(100, 100, 860, 170)
        assertEquals(Rectangle(100, 100, 1280, 720),
            qqLyricResizeBounds(initial, 2000, 2000, 1, 1, 1280, 720))
    }
}
