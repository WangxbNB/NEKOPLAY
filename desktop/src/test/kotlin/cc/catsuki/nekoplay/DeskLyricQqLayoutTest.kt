package cc.catsuki.nekoplay

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DeskLyricQqLayoutTest {
    @Test fun `active line and next line alternate in fixed slots`() {
        val expected = listOf(0 to 1, 2 to 1, 2 to 3, 4 to 3)
        expected.forEachIndexed { index, pair ->
            val (upper, lower) = DeskLyricQqLayout.slots(index, 6)
            assertEquals(pair.first, upper)
            assertEquals(pair.second, lower)
        }
    }

    @Test fun `last line clears the other slot regardless of parity or stale index`() {
        assertEquals(DeskLyricQqLayout.Slots(2, null), DeskLyricQqLayout.slots(2, 3))
        assertEquals(DeskLyricQqLayout.Slots(null, 3), DeskLyricQqLayout.slots(12, 4))
        assertEquals(DeskLyricQqLayout.Slots(0, null), DeskLyricQqLayout.slots(-1, 1))
        assertEquals(DeskLyricQqLayout.Slots(null, null), DeskLyricQqLayout.slots(0, 0))
    }

    @Test fun `translation availability is song-wide and ignores whitespace`() {
        val missing = LyricLine(0, "line", null)
        val blank = LyricLine(1000, "line", "  ")
        assertFalse(DeskLyricQqLayout.hasTranslation(listOf(missing, blank)))
        assertTrue(DeskLyricQqLayout.hasTranslation(listOf(missing, blank.copy(tr = "译文"))))
    }

    @Test fun `font size respects width height and bilingual ratio`() {
        assertEquals(20f, DeskLyricQqLayout.baseSize(360f, 100f, false), .01f)
        assertEquals(20f, DeskLyricQqLayout.baseSize(1600f, 48f, false), .01f)
        assertEquals(20f, DeskLyricQqLayout.baseSize(1600f, 42f, true), .01f)
        assertEquals(14f, DeskLyricQqLayout.baseSize(0f, 0f, true))
        assertEquals(72f, DeskLyricQqLayout.baseSize(2000f, 500f, false))
        assertEquals(14.4f, 20f * DeskLyricQqLayout.translationScale, .01f)
    }

    @Test fun `the longest row controls uniform shrink with an eighty percent floor`() {
        assertEquals(.9f, DeskLyricQqLayout.fit(90f, 100f, 50f), .001f)
        assertEquals(.9f, DeskLyricQqLayout.fit(90f, 50f, 100f), .001f)
        assertEquals(.8f, DeskLyricQqLayout.fit(50f, 100f, 150f), .001f)
        assertEquals(1f, DeskLyricQqLayout.fit(150f, 100f, 70f))
        assertEquals(1f, DeskLyricQqLayout.fit(150f, 0f, 0f))
    }

    @Test fun `karaoke uses word timing and immediately highlights line-only lyrics`() {
        val line = LyricLine(1000, "abcd", null, listOf(Word(1000, 2000, "a"), Word(3000, 1000, "bcd")))
        assertEquals(0f, DeskLyricQqLayout.progress(line, 0))
        assertEquals(.625f, DeskLyricQqLayout.progress(line, 3500), .001f)
        assertEquals(1f, DeskLyricQqLayout.progress(line, 9000))
        assertEquals(0f, DeskLyricQqLayout.progress(line.copy(words = null), 999))
        assertEquals(1f, DeskLyricQqLayout.progress(line.copy(words = null), 1000))
    }

    @Test fun `interlude requires an explicit word ending and counts down in the last three seconds`() {
        val line = LyricLine(1000, "a", null, listOf(Word(1000, 1000, "a")))
        val next = LyricLine(15000, "b", null)
        assertEquals(0, DeskLyricQqLayout.interludeDots(line, next, 11999))
        assertEquals(3, DeskLyricQqLayout.interludeDots(line, next, 12000))
        assertEquals(2, DeskLyricQqLayout.interludeDots(line, next, 13500))
        assertEquals(1, DeskLyricQqLayout.interludeDots(line, next, 14999))
        assertEquals(0, DeskLyricQqLayout.interludeDots(line, next, 15000))
        assertEquals(0, DeskLyricQqLayout.interludeDots(line.copy(words = null), next, 12000))
    }

    @Test fun `custom palette requires five valid hex colors and explicit instrumental wording`() {
        assertEquals(5, DeskLyricQqLayout.parseColors("#ffffff,fff000,aaa111,bbbbbb,000000")?.size)
        assertEquals(null, DeskLyricQqLayout.parseColors("ffffff,fff000,aaa111,zzzzzz,000000"))
        assertTrue(DeskLyricQqLayout.isInstrumental("纯音乐，请欣赏。"))
        assertFalse(DeskLyricQqLayout.isInstrumental("We sing about instrumental music"))
    }
}
