package com.pottyfi.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pottyfi.desktop.DesktopServices
import com.pottyfi.desktop.ui.library.LibraryModel
import com.pottyfi.desktop.ui.search.SearchModel
import com.pottyfi.desktop.ui.settings.SettingsModel

/**
 * Everything the window remembers that is not on disk.
 *
 * This used to be a handful of `remember`s inside the root composable, which worked
 * and had one real cost: nothing outside the composition could reach it. Checking a
 * screen meant launching the app and driving the mouse to it. Held here instead, the
 * same state can be built by the offscreen renderer, walked to any page and drawn to a
 * PNG without a window ever opening - see RenderShots.
 *
 * One instance per window, created once. The models start loading as soon as it
 * exists, so it must not be constructed inside a branch that can leave the composition
 * - a second instance would refetch the library and leave the first one's collectors
 * running on the application scope with nothing to cancel them.
 */
class AppState(start: Screen = Screen.Home) {

    val navigator = Navigator(start)

    val library = LibraryModel(DesktopServices.appScope)
    val search = SearchModel(DesktopServices.appScope)
    val settings = SettingsModel(DesktopServices.appScope)

    /**
     * Settings covers the page rather than being a destination, so it can be opened
     * from anywhere and closed back to wherever you were.
     */
    var showSettings by mutableStateOf(!DesktopServices.settings.settings.value.isConfigured)

    var queueOpen by mutableStateOf(false)

    /** The full-window player, opened from the bar. */
    var playerExpanded by mutableStateOf(false)

    /** Walk somewhere from the sidebar, which also dismisses Settings if it is up. */
    fun open(screen: Screen) {
        showSettings = false
        navigator.go(screen)
    }
}
