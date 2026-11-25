package com.pottyfi.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import com.pottyfi.desktop.ui.library.LibraryTab

/** What a detail page is showing. Enough to fetch it; never the data itself. */
sealed interface CollectionRef {
    val key: String

    data class OfAlbum(val id: String, val name: String) : CollectionRef {
        override val key get() = "album:$id"
    }

    data class OfPlaylist(val id: String, val name: String) : CollectionRef {
        override val key get() = "playlist:$id"
    }

    /**
     * Artists are referenced by name, not id.
     *
     * Navidrome indexes the artist tag verbatim, so "Drake", "Drake, 21 Savage" and
     * "Yeat, Drake" are separate rows and no single id holds everything Drake is on.
     * The name is the only thing that identifies the person.
     */
    data class OfArtist(val name: String) : CollectionRef {
        override val key get() = "artist:${name.lowercase()}"
    }
}

sealed interface Screen {
    data object Home : Screen
    data object Search : Screen
    data object Ask : Screen
    data class Library(val tab: LibraryTab) : Screen
    data class Collection(val ref: CollectionRef) : Screen
    data object Settings : Screen
}

/**
 * Where you are, and how you got there.
 *
 * A plain stack rather than a navigation library: there are four destinations and the
 * only requirement is that Back returns to the grid you came from, with its scroll
 * position and filter intact.
 */
class Navigator(start: Screen = Screen.Home) {

    // Home is always underneath, even when starting somewhere else, so Back from a
    // deep start has somewhere to go.
    private val stack = listOfNotNull(Screen.Home, start.takeIf { it != Screen.Home })
        .toMutableStateList()

    var current by mutableStateOf(start)
        private set

    val canGoBack: Boolean get() = stack.size > 1

    fun go(screen: Screen) {
        // Re-selecting the destination you are already on should do nothing, or the
        // back stack fills with duplicates of the same page.
        if (screen == current) return
        stack += screen
        current = screen
    }

    /**
     * Replaces the top of the stack instead of growing it.
     *
     * For switching library tabs: Back from an album should return to the grid, not
     * walk back through every tab visited on the way there.
     */
    fun replace(screen: Screen) {
        if (screen == current) return
        stack[stack.lastIndex] = screen
        current = screen
    }

    fun back() {
        if (!canGoBack) return
        stack.removeAt(stack.lastIndex)
        current = stack.last()
    }
}
