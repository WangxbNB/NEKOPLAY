package cc.catsuki.nekoplay

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DeskLyricHotkeysTest {
    @Test fun normalizesModifiersAndProducesWin32Chord() {
        assertEquals(DeskLyricChord(3, 0x45, "Ctrl+Alt+E"), DeskLyricChord.parse(" alt + CTRL + e "))
        assertEquals(DeskLyricChord(12, 0x87, "Shift+Win+F24"), DeskLyricChord.parse("Win+Shift+F24"))
        assertEquals(DeskLyricChord(2, 0x30, "Ctrl+0"), DeskLyricChord.parse("Ctrl+0"))
    }

    @Test fun rejectsPlainKeysReservedKeysAndMalformedChords() {
        listOf("", "E", "Shift+E", "Ctrl+Ctrl+E", "Ctrl++E", "Alt+F12", "Ctrl+F25", "Win+F01",
            "Meta+E", "Ctrl+中文", "Ctrl+Alt", "Ctrl+E+J").forEach { assertNull(DeskLyricChord.parse(it), it) }
    }

    @Test fun toggleDefaultsToDisabledAndLockToCtrlAltE() {
        assertEquals("", DeskLyricHotkeyAction.Toggle.defaultChord)
        assertEquals("Ctrl+Alt+E", DeskLyricHotkeyAction.Lock.defaultChord)
    }
}