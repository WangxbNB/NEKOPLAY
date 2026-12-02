package cc.catsuki.nekoplay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.win32.StdCallLibrary
import java.awt.EventQueue
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Registers only selected chords via Win32; no hook or listener for general keyboard input. */
@Composable
internal fun BindWinDeskLyricHotkeys() {
    if (!System.getProperty("os.name", "").startsWith("Windows", ignoreCase = true)) return
    val worker = remember { WinDeskLyricHotkeyWorker() }
    DisposableEffect(worker) {
        DeskLyricHotkeys.load()
        DeskLyricHotkeys.available = true
        worker.start()
        onDispose {
            worker.stop()
            DeskLyricHotkeys.available = false
            DeskLyricHotkeys.statuses = emptyMap()
        }
    }
    val bindings = DeskLyricHotkeys.shortcuts
    val active = DeskLyric.qqStyle && Features.on("desk")
    val revision = DeskLyricHotkeys.revision
    SideEffect { worker.update(active, bindings, revision) }
}

private class WinDeskLyricHotkeyWorker {
    @Suppress("FunctionName")
    private interface User32 : StdCallLibrary {
        fun RegisterHotKey(hwnd: Pointer?, id: Int, modifiers: Int, vk: Int): Boolean
        fun UnregisterHotKey(hwnd: Pointer?, id: Int): Boolean
        fun PeekMessageW(message: Msg, hwnd: Pointer?, min: Int, max: Int, remove: Int): Boolean
        fun GetMessageW(message: Msg, hwnd: Pointer?, min: Int, max: Int): Int
        fun PostThreadMessageW(thread: Int, message: Int, wParam: Pointer?, lParam: Pointer?): Boolean
    }

    @Suppress("FunctionName")
    private interface Kernel32 : StdCallLibrary {
        fun GetCurrentThreadId(): Int
    }

    @Structure.FieldOrder("hwnd", "message", "wParam", "lParam", "time", "x", "y", "lPrivate")
    class Msg : Structure() {
        @JvmField var hwnd: Pointer? = null
        @JvmField var message = 0
        @JvmField var wParam: Pointer? = null
        @JvmField var lParam: Pointer? = null
        @JvmField var time = 0
        @JvmField var x = 0
        @JvmField var y = 0
        @JvmField var lPrivate = 0
    }

    private data class Config(val active: Boolean, val bindings: Map<DeskLyricHotkeyAction, String>, val revision: Int)
    private data class Request(val generation: Long, val config: Config)
    private data class Registration(val action: DeskLyricHotkeyAction, val chord: DeskLyricChord)
    private data class Endpoint(val native: User32, val thread: Int)
    private val generation = AtomicLong()
    private val latest = AtomicReference<Request?>()
    @Volatile private var endpoint: Endpoint? = null
    @Volatile private var closed = false
    @Volatile private var unavailable = false

    fun start() {
        Thread({ run() }, "win-desk-lyric-hotkeys").apply { isDaemon = true }.start()
    }

    fun stop() {
        closed = true
        wake()
    }

    fun update(active: Boolean, bindings: Map<DeskLyricHotkeyAction, String>, revision: Int) {
        if (closed) return
        val config = Config(active, bindings, revision)
        if (config == latest.get()?.config) return
        val request = Request(generation.incrementAndGet(), config)
        latest.set(request)
        if (unavailable) publish(request, failureStatuses(config)) else wake()
    }

    private fun wake() {
        endpoint?.let { it.native.PostThreadMessageW(it.thread, WM_REFRESH, null, null) }
    }

    private fun publish(request: Request, states: Map<DeskLyricHotkeyAction, DeskLyricHotkeyStatus>) {
        EventQueue.invokeLater {
            if (!closed && request.generation == latest.get()?.generation) DeskLyricHotkeys.statuses = states
        }
    }

    private fun failureStatuses(config: Config) = DeskLyricHotkeyAction.entries.associateWith { action ->
        when {
            config.bindings[action].isNullOrBlank() -> DeskLyricHotkeyStatus.Disabled
            !config.active -> DeskLyricHotkeyStatus.Inactive
            else -> DeskLyricHotkeyStatus.Failed
        }
    }

    private fun run() {
        @Suppress("TooGenericExceptionCaught")
        try {
            val user = Native.load("user32", User32::class.java)
            val kernel = Native.load("kernel32", Kernel32::class.java)
            val msg = Msg()
            user.PeekMessageW(msg, null, 0, 0, 0) // Create the thread queue before exposing its ID.
            endpoint = Endpoint(user, kernel.GetCurrentThreadId())
            val registered = mutableMapOf<Int, Registration>()
            var config: Request? = null
            try {
                while (!closed) {
                    val request = latest.get()
                    if (request != null && config?.generation != request.generation) {
                        config = request
                        val statuses = register(user, request.config, registered)
                        publish(request, statuses)
                    }
                    if (closed || user.GetMessageW(msg, null, 0, 0) <= 0) break
                    if (msg.message != WM_HOTKEY) continue
                    val registration = registered[(Pointer.nativeValue(msg.wParam)).toInt()] ?: continue
                    // A queued WM_HOTKEY may predate a rebinding; validate the actual chord too.
                    val payload = Pointer.nativeValue(msg.lParam).toInt()
                    if ((payload and 0xF) != registration.chord.modifiers || (payload ushr 16) != registration.chord.key) continue
                    val generation = config?.generation ?: continue
                    EventQueue.invokeLater {
                        if (!closed && generation == latest.get()?.generation) dispatch(registration.action)
                    }
                }
            } finally {
                registered.keys.forEach { user.UnregisterHotKey(null, it) }
            }
        } catch (_: LinkageError) {
            // Older/unsupported runtime; expose an error in settings, not a startup failure.
        } catch (_: Exception) {
            // Same fallback if the native message queue cannot be initialized.
        } finally {
            endpoint = null
            unavailable = true
            latest.get()?.let { publish(it, failureStatuses(it.config)) }
        }
    }

    private fun register(user: User32, config: Config, registered: MutableMap<Int, Registration>): Map<DeskLyricHotkeyAction, DeskLyricHotkeyStatus> {
        val requested = config.bindings.mapValues { DeskLyricChord.parse(it.value) }
        registered.entries.removeIf { (id, binding) ->
            val keep = config.active && requested[binding.action] == binding.chord
            if (!keep) user.UnregisterHotKey(null, id)
            !keep
        }
        val seen = mutableSetOf<DeskLyricChord>()
        return DeskLyricHotkeyAction.entries.associateWith { action ->
            val chord = requested[action]
            val id = action.ordinal + 1
            when {
                config.bindings[action].isNullOrBlank() -> DeskLyricHotkeyStatus.Disabled
                !config.active -> DeskLyricHotkeyStatus.Inactive
                chord == null -> DeskLyricHotkeyStatus.Invalid
                !seen.add(chord) -> DeskLyricHotkeyStatus.InUse
                registered[id]?.chord == chord -> DeskLyricHotkeyStatus.Registered
                user.RegisterHotKey(null, id, chord.modifiers or MOD_NOREPEAT, chord.key) -> {
                    registered[id] = Registration(action, chord)
                    DeskLyricHotkeyStatus.Registered
                }
                Native.getLastError() == ERROR_HOTKEY_ALREADY_REGISTERED -> DeskLyricHotkeyStatus.InUse
                else -> DeskLyricHotkeyStatus.Failed
            }
        }
    }

    private fun dispatch(action: DeskLyricHotkeyAction) {
        if (!DeskLyric.qqStyle || !Features.on("desk")) return
        when (action) {
            DeskLyricHotkeyAction.Toggle -> DeskLyric.on = !DeskLyric.on
            DeskLyricHotkeyAction.Lock -> {
                if (!DeskLyric.on) return
                DeskLyric.locked = !DeskLyric.locked
            }
        }
        DeskLyric.save()
    }

    private companion object {
        const val WM_HOTKEY = 0x0312
        const val WM_REFRESH = 0x8013
        const val MOD_NOREPEAT = 0x4000
        const val ERROR_HOTKEY_ALREADY_REGISTERED = 1409
    }
}
