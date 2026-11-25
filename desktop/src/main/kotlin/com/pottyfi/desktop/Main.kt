package com.pottyfi.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.FilterNone
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.pottyfi.desktop.playback.AutoRadio
import com.pottyfi.desktop.ui.AppState
import com.pottyfi.desktop.ui.CollectionRef
import com.pottyfi.desktop.ui.Navigator
import com.pottyfi.desktop.ui.Screen
import com.pottyfi.desktop.ui.chat.ChatScreen
import com.pottyfi.desktop.ui.detail.CollectionModel
import com.pottyfi.desktop.ui.detail.CollectionScreen
import com.pottyfi.desktop.ui.home.HomeScreen
import com.pottyfi.desktop.ui.library.LibraryModel
import com.pottyfi.desktop.ui.library.LibraryScreen
import com.pottyfi.desktop.ui.library.LibraryTab
import com.pottyfi.desktop.ui.onHover
import com.pottyfi.desktop.ui.player.NowPlayingBar
import com.pottyfi.desktop.ui.player.NowPlayingScreen
import com.pottyfi.desktop.ui.player.QueuePanel
import com.pottyfi.desktop.ui.search.SearchModel
import com.pottyfi.desktop.ui.search.SearchScreen
import com.pottyfi.desktop.ui.settings.SettingsModel
import com.pottyfi.desktop.ui.settings.SettingsScreen
import com.pottyfi.desktop.ui.theme.AmbientThemeEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pottyfi.desktop.ui.theme.Sizes
import com.pottyfi.desktop.ui.theme.Space
import com.pottyfi.desktop.ui.theme.AppTheme
import com.pottyfi.desktop.ui.theme.PottyFiTheme

/**
 * PottyFi for the desktop.
 *
 * Shares its data layer with the Android app through :shared rather than
 * reimplementing it, so a fix to the Subsonic client, the search passes, the artist
 * merging or the twenty palettes lands on both.
 */
fun main() {
    DesktopServices.init()
    // Keeps the queue from simply stopping: when it runs low, more of the same is
    // appended from the library. Started once, never stopped.
    AutoRadio(DesktopServices.appScope).start()
    // Before the first frame: the palette is read off disk and the window should open
    // already wearing it, not flash a default and then correct itself.
    AppTheme.init()
    // Hardware play/pause/next/prev. Touching the player here also restores last
    // session's track before the first frame, so the bar opens already showing it.
    com.pottyfi.desktop.playback.MediaKeys.start(DesktopServices.player)
    application {
        val state = rememberWindowState(size = DpSize(1240.dp, 820.dp))
        Window(
            onCloseRequest = {
                // Exact position, not the last 5-second checkpoint.
                DesktopServices.player.saveSession()
                exitApplication()
            },
            state = state,
            title = "PottyFi",
            icon = painterResource("pottyfi.png"),
            // No OS title bar. The white strip it painted sat above a dark app and
            // could not be themed; the app draws its own, in the palette, below.
            undecorated = true,
            // Fullscreen is fullscreen: no grabbing an edge and dragging it smaller.
            resizable = state.placement != WindowPlacement.Maximized,
            // Space is claimed here, before the focused control - see Typing.
            onPreviewKeyEvent = { event ->
                if (event.key == Key.Spacebar && !com.pottyfi.desktop.ui.Typing.active) {
                    if (event.type == KeyEventType.KeyDown) DesktopServices.player.togglePlayPause()
                    true // KeyUp too, or a focused button would fire on release
                } else {
                    false
                }
            },
            // Keyboard control, handled at the window so it works whatever has focus
            // - except a text field, which gets first refusal on the space bar.
            onKeyEvent = { event -> handleShortcut(event) },
        ) {
            PottyFiTheme {
                Zoomable {
                    // The title bar floats over the app rather than sitting above it,
                    // and has no fill: over the pages it shows the window backdrop, and
                    // the full player draws right up to the top edge underneath it.
                    Box(
                        Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    ) {
                        App(topInset = com.pottyfi.desktop.ui.theme.Sizes.titleBar)
                        WindowTitleBar(state = state, onClose = {
                            DesktopServices.player.saveSession()
                            exitApplication()
                        })
                    }
                }
            }
        }
    }
}

/**
 * Scales the whole interface.
 *
 * Compose sizes everything in dp against the screen's density, which on a 1080p
 * display at 125% leaves a music app showing about five albums across. Overriding the
 * density is the one knob that makes everything - type, covers, padding, grid columns
 * - shrink together and stay in proportion; scaling font size alone just makes the
 * labels small and the covers still enormous.
 */
@Composable
internal fun Zoomable(content: @Composable () -> Unit) {
    val zoom by AppTheme.zoomState
    val base = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = base.density * zoom,
            fontScale = base.fontScale,
        ),
        content = content,
    )
}

/**
 * The app's own title bar.
 *
 * Draggable like the real one, with the three window buttons; close is red on hover
 * because that is the one mistake worth making obvious.
 */
@Composable
private fun WindowScope.WindowTitleBar(
    state: WindowState,
    onClose: () -> Unit,
) {
    val maximised = state.placement == WindowPlacement.Maximized
    // Fades with the full player's idle chrome; always 1 outside it.
    val hudAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (com.pottyfi.desktop.ui.player.PlayerHud.idle) 0f else 1f,
        androidx.compose.animation.core.tween(700),
    )

    // Reads the placement at call time, never the `maximised` value above. That one
    // is captured once by pointerInput(Unit) and never re-read, so double-click
    // maximised fine and then refused to restore - it was still looking at the
    // placement from the composition where the handler was first armed.
    fun toggleMaximise() {
        state.placement =
            if (state.placement == WindowPlacement.Maximized) {
                WindowPlacement.Floating
            } else {
                WindowPlacement.Maximized
            }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .graphicsLayer { alpha = hudAlpha }
            // The player can't see the mouse up here (the bar sits on top of it), so
            // movement over the bar counts as activity too.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        com.pottyfi.desktop.ui.player.PlayerHud.poke()
                    }
                }
            }
            // Double-click to maximise and back, the way every window does it.
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { toggleMaximise() })
            }
            // Dragging is handled here rather than with WindowDraggableArea, because
            // that one cannot do the half of this that matters: pulling a maximised
            // window down has to restore it *and* keep it under the cursor, which
            // means repositioning it mid-gesture.
            .pointerInput(Unit) {
                var pointerStart: java.awt.Point? = null
                var windowStart: java.awt.Point? = null
                // Where along the bar the grab happened, kept until the window has
                // actually shrunk. Restoring is not synchronous: reading the width
                // immediately after setting Floating still returns the maximised one,
                // which put the window at x=0 instead of under the cursor.
                var recentreFraction: Double? = null
                // The width while still maximised. Moving the window before the
                // restore has actually taken effect fights it, and the window stays
                // maximised but wanders - so nothing is touched until the width
                // changes, which is the only reliable sign it has shrunk.
                var widthBeforeRestore = 0

                detectDragGestures(
                    onDragStart = {
                        val pointer = java.awt.MouseInfo.getPointerInfo()?.location
                        if (pointer == null) return@detectDragGestures

                        if (state.placement == WindowPlacement.Maximized) {
                            widthBeforeRestore = window.width
                            recentreFraction =
                                (pointer.x - window.x).toDouble() / widthBeforeRestore.coerceAtLeast(1)
                            state.placement = WindowPlacement.Floating
                        }

                        pointerStart = pointer
                        windowStart = java.awt.Point(window.x, window.y)
                    },
                    // Aero snap, which an undecorated window loses: drop it on the top
                    // edge of the screen and it goes back to full screen, so a drag
                    // down to restore can be undone the same way it was done.
                    onDragEnd = {
                        val pointer = java.awt.MouseInfo.getPointerInfo()?.location
                        val screenTop = window.graphicsConfiguration?.bounds?.y ?: 0
                        if (pointer != null && pointer.y <= screenTop + 2) {
                            state.placement = WindowPlacement.Maximized
                        }
                        recentreFraction = null
                    },
                    onDrag = { _, _ ->
                        // Absolute pointer position, not accumulated deltas: the
                        // window moves under the cursor during the drag, so deltas
                        // measured against it drift.
                        val now = java.awt.MouseInfo.getPointerInfo()?.location
                            ?: return@detectDragGestures

                        val fraction = recentreFraction
                        if (fraction != null) {
                            // Still the maximised width: the restore has not landed,
                            // so leave the window alone this tick.
                            if (window.width == widthBeforeRestore) return@detectDragGestures
                            // It has shrunk. Put it under the cursor and treat this
                            // as the new origin for the rest of the drag.
                            window.setLocation(
                                (now.x - window.width * fraction).toInt(),
                                now.y - TITLE_GRAB_OFFSET,
                            )
                            recentreFraction = null
                            pointerStart = now
                            windowStart = java.awt.Point(window.x, window.y)
                            return@detectDragGestures
                        }

                        val start = pointerStart ?: return@detectDragGestures
                        val origin = windowStart ?: return@detectDragGestures
                        window.setLocation(
                            origin.x + (now.x - start.x),
                            origin.y + (now.y - start.y),
                        )
                    },
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "PottyFi",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 18.dp),
        )
        Spacer(Modifier.weight(1f))
        TitleBarButton(Icons.Rounded.Remove, "Minimise", { state.isMinimized = true })
        TitleBarButton(
            if (maximised) Icons.Rounded.FilterNone else Icons.Rounded.CropSquare,
            if (maximised) "Restore" else "Maximise",
            ::toggleMaximise,
        )
        TitleBarButton(Icons.Rounded.Close, "Close", onClose, danger = true)
    }
}

/** Where the title bar sits under the cursor after a drag-to-restore. */
private const val TITLE_GRAB_OFFSET = 18

@Composable
private fun TitleBarButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    danger: Boolean = false,
) {
    var hovered by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(width = 46.dp, height = 38.dp)
            .background(
                when {
                    hovered && danger -> Color(0xFFC42B1C)
                    hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> Color.Transparent
                }
            )
            .onHover { hovered = it }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (hovered && danger) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
    }
}

/**
 * The whole app below the title bar.
 *
 * Takes its state rather than creating it, so the offscreen renderer can hand in one
 * it has already walked to a particular page. The window just uses the default.
 */
@Composable
internal fun App(
    state: AppState = remember { AppState() },
    /** Room left for the floating title bar; the full player ignores it on purpose. */
    topInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val settings by DesktopServices.settings.settings.collectAsState()
    val navigator = state.navigator

    // Repaints the app in the colours of whatever is playing. No-op unless the
    // Ambient palette is the one selected.
    AmbientThemeEffect()

    // No fill of its own: the window paints the backdrop (with the accent wash) so the
    // title bar and the gutters around the content read as one transparent frame.
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(top = topInset)) {
        Row(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.sm),
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            Sidebar(
                // While Settings is up it is covering the page, so the sidebar has to
                // dismiss it as well as navigate. Without this, clicking Home from
                // Settings silently did nothing and the only way out was the small
                // "Done" link at the bottom of the form.
                current = if (state.showSettings) null else navigator.current,
                onHome = { state.open(Screen.Home) },
                onSearch = { state.open(Screen.Search) },
                onAsk = { state.open(Screen.Ask) },
                onLibrary = { state.open(Screen.Library(it)) },
                onSettings = { state.showSettings = true },
                settingsOpen = state.showSettings,
            )

            // The content sits on its own raised surface with a gap around it, which
            // stops the window reading as one flat slab and gives the sidebar
            // somewhere to be.
            Surface(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                color = MaterialTheme.colorScheme.background,
            ) {
            Box(Modifier.fillMaxSize()) {
                // Nothing to browse until the server is known, so an unconfigured
                // client has no way out of the form.
                AnimatedContent(
                    targetState = state.showSettings || !settings.isConfigured,
                    transitionSpec = { pageTransition() },
                    label = "settings",
                ) { showForm ->
                when {
                    showForm -> SettingsScreen(
                        model = state.settings,
                        onDone = if (settings.isConfigured) ({ state.showSettings = false }) else null,
                    )

                    else -> Content(navigator, state.library, state.search)
                }
                }
            }

            }

            if (state.queueOpen) {
                Surface(
                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                    color = MaterialTheme.colorScheme.background,
                ) { QueuePanel(onClose = { state.queueOpen = false }) }
            }
        }

        // Outside everything: changing a setting or walking to another page should
        // never silence what is already playing.
        NowPlayingBar(
            onToggleQueue = { state.queueOpen = !state.queueOpen },
            queueOpen = state.queueOpen,
            onExpand = { state.playerExpanded = true },
        )
    }

        // Over everything, including the bar it was opened from.
        //
        // Slides up from where the bar is and sinks back into it, which is what makes
        // the two feel like one thing at two sizes rather than two screens swapping.
        // The fade is quicker than the slide on the way out so the page is gone before
        // it has finished travelling - a full-opacity panel sliding down reads as slow
        // even when it is not.
        AnimatedVisibility(
            visible = state.playerExpanded,
            enter = slideInVertically(
                animationSpec = tween(320, easing = FastOutSlowInEasing),
                initialOffsetY = { it },
            ) + fadeIn(tween(180)),
            exit = slideOutVertically(
                animationSpec = tween(260, easing = FastOutSlowInEasing),
                targetOffsetY = { it },
            ) + fadeOut(tween(140)),
        ) {
            Surface(Modifier.fillMaxSize()) {
                NowPlayingScreen(onCollapse = { state.playerExpanded = false })
            }
        }
    }
}

@Composable
private fun Content(
    navigator: Navigator,
    libraryModel: LibraryModel,
    searchModel: SearchModel,
) {
    Box(Modifier.fillMaxSize()) {
        // A soft fade with a slight lift between pages, instead of a hard cut.
        AnimatedContent(
            targetState = navigator.current,
            transitionSpec = { pageTransition() },
            modifier = Modifier.fillMaxSize(),
            label = "page",
        ) { screen ->
        when (screen) {
            Screen.Home -> HomeScreen(
                model = libraryModel,
                onOpen = { navigator.go(Screen.Collection(it)) },
            )

            Screen.Search -> SearchScreen(
                model = searchModel,
                onOpen = { navigator.go(Screen.Collection(it)) },
                artistPhotos = libraryModel.artistPhotos.collectAsState().value,
                onRequestPhoto = libraryModel::requestArtistPhoto,
            )

            Screen.Ask -> ChatScreen(session = DesktopServices.chat)

            is Screen.Library -> LibraryScreen(
                model = libraryModel,
                tab = screen.tab,
                onSelectTab = { navigator.replace(Screen.Library(it)) },
                onOpen = { navigator.go(Screen.Collection(it)) },
            )

            is Screen.Collection -> {
                // Keyed on the ref so walking to another album builds a new model
                // rather than showing the previous one's tracks while it loads.
                val model = remember(screen.ref.key) {
                    CollectionModel(
                        scope = DesktopServices.appScope,
                        ref = screen.ref,
                        allAlbums = { libraryModel.state.value.allAlbums },
                    )
                }
                CollectionScreen(
                    model = model,
                    ref = screen.ref,
                    onOpenArtist = { navigator.go(Screen.Collection(CollectionRef.OfArtist(it))) },
                    onGone = { navigator.back() },
                )
            }

            Screen.Settings -> Unit
        }
        }

        // Only on a page you drilled into. The top-level destinations put their own
        // title in this corner, and the button landed on top of it; the sidebar is
        // already the way back to any of those.
        if (navigator.canGoBack && navigator.current is Screen.Collection) {
            Surface(
                onClick = navigator::back,
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.45f),
                modifier = Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = 14.dp).size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.ArrowBack,
                        contentDescription = "Back",
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

/**
 * The nav rail.
 *
 * Its own dark panel beside the content rather than tabs across the top: it is always
 * there, it does not move when you navigate, and it leaves the whole width of the page
 * for covers.
 */
@Composable
private fun Sidebar(
    /** Null while Settings is covering the page, so nothing else looks selected. */
    current: Screen?,
    onHome: () -> Unit,
    onSearch: () -> Unit,
    onAsk: () -> Unit,
    onLibrary: (LibraryTab) -> Unit,
    onSettings: () -> Unit,
    settingsOpen: Boolean,
) {
    Column(
        modifier = Modifier.width(Sizes.sidebar).fillMaxHeight().padding(vertical = Space.md),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.sm),
            modifier = Modifier.padding(start = Space.lg, top = Space.xs, bottom = Space.lg),
        ) {
            Image(
                painterResource("pottyfi.png"),
                contentDescription = null,
                modifier = Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)),
            )
            Text(
                "PottyFi",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        NavItem("Home", Icons.Rounded.Home, current is Screen.Home, onHome)
        NavItem("Search", Icons.Rounded.Search, current is Screen.Search, onSearch)
        NavItem("Ask", Icons.Rounded.AutoAwesome, current is Screen.Ask, onAsk)

        Spacer(Modifier.height(Space.xl))
        Text(
            "YOUR LIBRARY",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = Space.xl, bottom = Space.sm),
        )

        LibraryTab.entries.forEach { tab ->
            NavItem(
                label = tab.label,
                icon = when (tab) {
                    LibraryTab.Playlists -> Icons.Rounded.LibraryMusic
                    LibraryTab.Albums -> Icons.Rounded.Album
                    LibraryTab.Artists -> Icons.Rounded.Person
                },
                selected = current is Screen.Library && current.tab == tab,
                onClick = { onLibrary(tab) },
            )
        }

        Spacer(Modifier.weight(1f))
        NavItem("Settings", Icons.Rounded.Settings, selected = settingsOpen, onClick = onSettings)
    }
}

@Composable
private fun NavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }
    val tint = when {
        selected -> MaterialTheme.colorScheme.primary
        hovered -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.sm)
            .clip(RoundedCornerShape(8.dp))
            .background(
                when {
                    selected -> MaterialTheme.colorScheme.surfaceContainerHigh
                    hovered -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    else -> Color.Transparent
                }
            )
            .onHover { hovered = it }
            .clickable(onClick = onClick)
            .padding(start = Space.md, end = Space.md, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = tint,
        )
    }
}


/**
 * Window-level keyboard control.
 *
 * Media keys first, since a keyboard that has them should just work. Space is the
 * usual play/pause, but only when nothing is being typed into - otherwise searching
 * for "the weeknd" would pause the music four times.
 *
 * Returns true when the key was consumed, which is what stops it reaching the focused
 * control underneath.
 */
private fun handleShortcut(event: KeyEvent): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val player = DesktopServices.player

    when (event.key) {
        Key.MediaPlay, Key.MediaPause, Key.MediaPlayPause -> {
            player.togglePlayPause(); return true
        }
        Key.MediaNext -> { player.next(); return true }
        Key.MediaPrevious -> { player.previous(); return true }
        Key.MediaStop -> { player.stop(); return true }
    }

    // A text field consumes the event before it reaches here, so anything still
    // arriving means focus is not in one.
    // Ctrl +/- / Ctrl+0, the zoom keys every app has. Both the main row and the
    // numpad, and Equals because that is the unshifted key people actually press
    // when they mean "+".
    if (event.isCtrlPressed) {
        when (event.key) {
            Key.Equals, Key.Plus, Key.NumPadAdd -> {
                AppTheme.setZoom(AppTheme.zoom + 0.1f); return true
            }
            Key.Minus, Key.NumPadSubtract -> {
                AppTheme.setZoom(AppTheme.zoom - 0.1f); return true
            }
            Key.Zero, Key.NumPad0 -> { AppTheme.setZoom(1f); return true }
        }
    }

    return when {
        event.key == Key.Spacebar -> { player.togglePlayPause(); true }
        event.key == Key.DirectionRight && event.isCtrlPressed -> { player.next(); true }
        event.key == Key.DirectionLeft && event.isCtrlPressed -> { player.previous(); true }
        else -> false
    }
}

/**
 * Page to page: the old page fades out quickly while the new one fades in and rises a
 * few dp into place. Short enough that clicking around never feels like waiting.
 */
private fun <T> AnimatedContentTransitionScope<T>.pageTransition(): ContentTransform =
    (fadeIn(tween(240, delayMillis = 70, easing = FastOutSlowInEasing)) +
        slideInVertically(tween(300, easing = FastOutSlowInEasing)) { it / 40 } +
        scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 0.985f))
        .togetherWith(fadeOut(tween(110)))
        .using(SizeTransform(clip = false))
