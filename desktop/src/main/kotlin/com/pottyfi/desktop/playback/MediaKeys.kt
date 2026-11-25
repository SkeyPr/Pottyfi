package com.pottyfi.desktop.playback

import com.pottyfi.shared.subsonic.SharedLog
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinUser

/**
 * The keyboard's play/pause, next and previous keys, wherever focus is.
 *
 * Windows never delivers these to Java as key events - they arrive as WM_APPCOMMAND
 * or not at all - so the window's onKeyEvent could never see them. A global hotkey
 * registration does: Windows posts WM_HOTKEY to the registering thread, which pumps
 * its own message loop here.
 *
 * Registration fails if another app already owns a key (Spotify does, when running);
 * that key is then logged and left to the other app rather than fought over.
 */
object MediaKeys {

    private const val VK_MEDIA_NEXT_TRACK = 0xB0
    private const val VK_MEDIA_PREV_TRACK = 0xB1
    private const val VK_MEDIA_STOP = 0xB2
    private const val VK_MEDIA_PLAY_PAUSE = 0xB3
    private const val MOD_NOREPEAT = 0x4000

    fun start(player: PlayerController) {
        if (!System.getProperty("os.name").orEmpty().startsWith("Windows")) return

        val actions = mapOf(
            1 to (VK_MEDIA_PLAY_PAUSE to { player.togglePlayPause() }),
            2 to (VK_MEDIA_NEXT_TRACK to { player.next() }),
            3 to (VK_MEDIA_PREV_TRACK to { player.previous() }),
            4 to (VK_MEDIA_STOP to { player.pause() }),
        )

        Thread({
            val user32 = User32.INSTANCE
            // Registered on this thread because WM_HOTKEY for a null window goes to
            // the queue of the thread that registered it.
            for ((id, entry) in actions) {
                if (!user32.RegisterHotKey(null, id, MOD_NOREPEAT, entry.first)) {
                    SharedLog.w(TAG, "media key 0x${entry.first.toString(16)} is taken by another app")
                }
            }
            val msg = WinUser.MSG()
            while (user32.GetMessage(msg, null, 0, 0) > 0) {
                if (msg.message == WinUser.WM_HOTKEY) {
                    val id = msg.wParam.toInt()
                    runCatching { actions[id]?.second?.invoke() }
                        .onFailure { SharedLog.w(TAG, "media key failed: ${it.message}") }
                }
            }
        }, "media-keys").apply { isDaemon = true }.start()
    }

    private const val TAG = "MediaKeys"
}
