package cc.catsuki.nekoplay

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal data class DeskLyricChord(val modifiers: Int, val key: Int, val label: String) {
    companion object {
        private val modifierNames = listOf("Ctrl" to 2, "Alt" to 1, "Shift" to 4, "Win" to 8)

        /** Deliberately excludes unmodified keys and chords with only Shift. */
        fun parse(input: String): DeskLyricChord? {
            val parts = input.split('+').map { it.trim() }
            if (parts.size !in 2..5 || parts.any { it.isEmpty() }) return null
            var flags = 0
            for (part in parts.dropLast(1)) {
                val mod = modifierNames.firstOrNull { it.first.equals(part, ignoreCase = true) }?.second ?: return null
                if ((flags and mod) != 0) return null
                flags = flags or mod
            }
            if ((flags and (1 or 2 or 8)) == 0) return null
            val key = parts.last().uppercase()
            val vk = when {
                key.length == 1 && (key[0] in 'A'..'Z' || key[0] in '0'..'9') -> key[0].code
                key.startsWith('F') -> key.drop(1).toIntOrNull()?.takeIf { it in 1..24 && it != 12 && key == "F$it" }
                    ?.plus(0x6F) ?: return null // F12 is reserved by Windows for the debugger.
                else -> return null
            }
            val label = (modifierNames.filter { (flags and it.second) != 0 }.map { it.first } + key).joinToString("+")
            return DeskLyricChord(flags, vk, label)
        }
    }
}

internal enum class DeskLyricHotkeyAction(val pref: String, val title: String, val defaultChord: String) {
    Toggle("dl_hotkey_toggle", "开关桌面歌词快捷键", ""),
    Lock("dl_hotkey_lock", "锁定／解锁桌面歌词快捷键", "Ctrl+Alt+E"),
}

internal enum class DeskLyricHotkeyStatus(val label: String) {
    Disabled("未设置"), Inactive("仅类 QQ 音乐样式启用"), Pending("正在注册"), Registered("已启用"),
    InUse("此组合键已被占用"), Invalid("快捷键格式不受支持"), Failed("Windows 未能注册此组合键"),
}

/** UI-thread settings model. Desktop supplies the native registration status. */
internal object DeskLyricHotkeys {
    var available by mutableStateOf(false)
    var shortcuts by mutableStateOf(DeskLyricHotkeyAction.entries.associateWith { it.defaultChord }); private set
    var statuses by mutableStateOf(emptyMap<DeskLyricHotkeyAction, DeskLyricHotkeyStatus>())
    var revision by mutableStateOf(0); private set

    fun load() {
        val prefs = Plat.prefs("ui")
        shortcuts = DeskLyricHotkeyAction.entries.associateWith { prefs.getString(it.pref, it.defaultChord) ?: it.defaultChord }
    }

    /** Null means the edit was saved; otherwise the previous configuration remains in effect. */
    fun configure(action: DeskLyricHotkeyAction, raw: String): String? {
        val chord = if (raw.isBlank()) "" else DeskLyricChord.parse(raw)?.label ?: return "请填写 Ctrl+Alt+E 或同类组合键"
        if (chord.isNotEmpty() && shortcuts.any { (other, value) ->
                other != action && DeskLyricChord.parse(value)?.label == chord
            }) return "两个桌面歌词操作不能使用同一快捷键"
        shortcuts = shortcuts + (action to chord)
        statuses = statuses + (action to if (chord.isEmpty()) DeskLyricHotkeyStatus.Disabled else DeskLyricHotkeyStatus.Pending)
        Plat.prefs("ui").edit().putString(action.pref, chord).apply()
        revision++
        return null
    }
}

internal fun LazyListScope.deskLyricHotkeySettings() {
    if (!DeskLyricHotkeys.available) return
    for (action in DeskLyricHotkeyAction.entries) item(key = action.pref) {
        val nav = LocalNav.current
        val current = DeskLyricHotkeys.shortcuts.getValue(action)
        val state = DeskLyricHotkeys.statuses[action] ?: DeskLyricHotkeyStatus.Pending
        NavRow(action.title, state.label, current.ifEmpty { null }) {
            nav.sheet = SheetSpec(action.title, state.label, listOf(
                SheetItem("修改组合键") {
                    nav.input = InputSpec(action.title, "例如 Ctrl+Alt+E；支持字母、数字和功能键") { raw ->
                        DeskLyricHotkeys.configure(action, raw)?.let { nav.toast = it }
                    }
                },
                SheetItem("停用快捷键") { DeskLyricHotkeys.configure(action, "") },
                SheetItem("恢复默认") { DeskLyricHotkeys.configure(action, action.defaultChord)?.let { nav.toast = it } },
            ))
        }
    }
}
