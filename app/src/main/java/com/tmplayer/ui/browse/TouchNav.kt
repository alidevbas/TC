package com.tmplayer.ui.browse

import android.view.accessibility.AccessibilityManager
import com.tmplayer.ui.nav.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tmplayer.data.Account
import com.tmplayer.ui.components.FloatingChrome
import com.tmplayer.ui.components.LocalBottomChrome
import androidx.compose.ui.platform.testTag
import com.tmplayer.ui.components.captionStyle
import com.tmplayer.ui.components.scrimDismiss
import com.tmplayer.ui.components.swallowClicks
import com.tmplayer.ui.components.pressScale
import androidx.compose.material3.ripple
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.flow.MutableSharedFlow
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.icons.TmIcons
import com.tmplayer.ui.theme.FloatingTone
import com.tmplayer.ui.theme.hazeBar
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.tmplayer.ui.theme.Motion
import com.tmplayer.ui.theme.Tone
import com.tmplayer.ui.theme.floatingBorder
import com.tmplayer.ui.theme.rememberReducedMotion

/**
 * Where the phone's top tabs can take the viewer: Home, Reels (a tab that opens the
 * reels page), Music (a tab that opens the music page), Search (a tab that opens the search
 * page rather than a page of its own),
 * Downloads, and Profile (Settings, with the account, Sign out and About). Chats is no tab:
 * it is the page beside Home, reached by swiping from it, and Home stays lit while it is up.
 * Your lists are behind the gear at the top end of Home and of the Downloads page
 * ([YouGearButton]).
 */
internal enum class TouchDestination { Home, Chats, Reels, Music, Search, Downloads, Profile }

/**
 * What the top tabs and the popover behind the picture show and do, the same on every page
 * the tabs are on. Built once, by whatever hosts the tabs ([TouchNavHost]).
 */
@Immutable
internal class TouchNav(
    val account: Account?,
    val favoriteCount: Int,
    /** Downloads running now, the number on the Downloads tab. */
    val downloadCount: Int,
    /** "Your viewing" over the picture's menu: videos part way through, and videos watched. */
    val watchingCount: Int = 0,
    val watchedCount: Int = 0,
    val updateVersion: String?,
    val onHome: () -> Unit,
    val onChats: () -> Unit,
    /** The reels page, from the bar's Reels tab. */
    val onReels: () -> Unit = {},
    /** The music page, from the bar's Music tab. */
    val onMusic: () -> Unit = {},
    val onSearch: () -> Unit,
    /** Settings, from the gear's card (the phone), the picture's menu (the television, the desktop). */
    val onSettings: () -> Unit,
    val onFavourites: () -> Unit,
    val onDownloads: () -> Unit,
    val onHistory: (HistoryTab) -> Unit,
    val onUpdate: () -> Unit,
)

/**
 * What one page asks of the top tabs while it is the page on screen.
 *
 * @param current the tab lit for this page, or null for a page behind the gear (Favourites,
 *   History, Watch later).
 * @param hidden the tabs step out of the way for now (a selection under way) while the page
 *   still keeps its room at the top.
 * @param actions the page's own buttons, in a small pill at the foot; null for none.
 */
internal class TouchPageSpec(
    val current: TouchDestination?,
    val hidden: Boolean = false,
    val actions: (@Composable RowScope.() -> Unit)? = null,
)

/**
 * The shared state of the one top tab bar: which page is on screen ([pageKey]), what each page
 * asked of the tabs, and a search asked for from a page that has none of its own.
 *
 * One tab row for every page, rather than one per page, is what lets its highlight slide from tab
 * to tab rather than blink, and what keeps it still while the pages under it change.
 */
@Stable
internal class TouchChrome {
    var pageKey by mutableStateOf<Any?>(null)
    internal val specs = mutableStateMapOf<Any, TouchPageSpec>()

    /** Set by the Search tab on a page without a search; the browser opens its search and clears it. */
    var searchAsked by mutableStateOf(false)

    /** Set when a tab other than Search is picked while the search is open; the browser closes it and clears it. */
    var searchCloseAsked by mutableStateOf(false)

    /** The gear's card (Favourites, History, Watch later, Settings, Update) is open. */
    var youOpen by mutableStateOf(false)

    /** An update is waiting: the gear wears a dot, as the picture did. */
    var youBadge by mutableStateOf(false)

    /** A tab pressed again on its own page, for that page to go back to its top ([ScrollToTopOnReselect]). */
    internal val reselected = MutableSharedFlow<TouchDestination>(extraBufferCapacity = 1)
}

internal val LocalTouchChrome = staticCompositionLocalOf<TouchChrome?> { null }

/** The key a page reports its [TouchPageSpec] under: the screen it belongs to. */
internal val LocalTouchPageKey = staticCompositionLocalOf<Any> { DEFAULT_PAGE }

/** The bar's shared-element scope, for the search field that grows out of its magnifier. */
@OptIn(ExperimentalSharedTransitionApi::class)
internal val LocalTouchShared = staticCompositionLocalOf<SharedTransitionScope?> { null }

/**
 * Tells the top tabs what this page wants of them, for as long as the page is composed.
 * Nothing at all happens outside a [TouchNavHost].
 */
@Composable
internal fun TouchPage(spec: TouchPageSpec?) {
    val chrome = LocalTouchChrome.current ?: return
    val key = LocalTouchPageKey.current
    SideEffect {
        if (spec == null) chrome.specs.remove(key) else chrome.specs[key] = spec
    }
    DisposableEffect(chrome, key) { onDispose { chrome.specs.remove(key) } }
}

/**
 * The phone's bottom tabs, hosted once over every page: Home, Reels, Music, Search, Downloads
 * (badged with how many are running) and Profile, with the card of Favourites, History, Watch
 * later, Settings and Update behind the gear ([YouGearButton]).
 *
 * The tabs sit at the foot, over the navigation bar's room, so the pages under them keep room
 * at the foot for them: a list ends above the tabs, plus the pill of the page's own buttons when
 * it has one. How much of the screen is kept is
 * [LocalBottomChrome], which the lists under it pad their ends by. A page with no
 * [TouchPageSpec] (a chat, About) has no tabs.
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalLayoutApi::class)
@Composable
internal fun TouchNavHost(
    nav: TouchNav,
    chrome: TouchChrome,
    /** The page on screen: whatever [LocalTouchPageKey] its [TouchPage] reports under. */
    pageKey: Any,
    /** The connection banner, drawn at the foot and never over the tabs (R4, 9.1); [bannerShown] says when. */
    bannerShown: Boolean = false,
    banner: @Composable () -> Unit = {},
    /**
     * The mini player, a strip above the tabs while music plays; null where there is none.
     * It decides its own visibility, so a silent one draws nothing and keeps no room.
     */
    miniPlayer: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val reduced = rememberReducedMotion() || Motion.reduced
    // The frosted-glass state the bars blur with: the pages mark their content as its source
    // and the tabs and the actions pill blur what scrolls under them.
    val hazeState = remember { HazeState() }
    SideEffect {
        chrome.pageKey = pageKey
        chrome.youBadge = nav.updateVersion != null
    }
    val spec = chrome.specs[pageKey]

    // Back closes the card before it leaves the screen.
    BackHandler(enabled = chrome.youOpen) { chrome.youOpen = false }

    val density = LocalDensity.current
    val navigationBar = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }

    // The tabs are out when the page asks for them: a page with no spec (a chat, About) has
    // none, and a page hiding them (a selection under way) keeps its room at the foot.
    val tabsShown = spec != null && !spec.hidden
    // What the tabs keep, measured from the foot of the window: one row of tabs above the
    // navigation bar.
    val tabsFoot = if (tabsShown) TAB_BAR_HEIGHT else 0.dp
    // What the foot keeps, measured from the bottom of the window: the navigation bar, the
    // tabs, and the pill of the page's own buttons when it has one.
    val room = if (spec == null) 0.dp else navigationBar + tabsFoot + touchShellClearance(withActions = spec.actions != null)
    // The banner's own height, measured, so the pages end above it and nothing it covers is lost.
    var bannerHeight by remember { mutableStateOf(0.dp) }
    val bannerRoom = if (bannerShown) bannerHeight + BAR_GAP else 0.dp
    // Its foot: at the window's foot, above the tabs when they show, else above the navigation bar.
    val bannerFoot = navigationBar + tabsFoot + BAR_MARGIN
    // The mini player, a strip above the tabs while music plays: its own height, measured, so
    // the pages end above it and nothing it covers is lost. It sits above the banner when one
    // shows, so a connection notice never covers what is playing.
    var miniPlayerHeight by remember { mutableStateOf(0.dp) }
    val miniPlayerShown = tabsShown && miniPlayer != null
    // Nothing while the bar draws nothing: a silent player keeps no room at the foot.
    val miniPlayerRoom = if (miniPlayerShown && miniPlayerHeight > 0.dp) miniPlayerHeight + BAR_GAP else 0.dp

    // A press on the tab of the page already on screen takes that page back to its top, as a
    // tab bar does everywhere else; a press on any other tab goes there.
    fun retap(destination: TouchDestination, go: () -> Unit): () -> Unit = {
        if (spec?.current == destination) chrome.reselected.tryEmit(destination) else go()
    }

    SharedTransitionLayout(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            CompositionLocalProvider(
                LocalBottomChrome provides room + bannerRoom + miniPlayerRoom,
                com.tmplayer.ui.components.LocalBannerRoom provides bannerRoom,
                LocalTouchChrome provides chrome,
                LocalTouchShared provides this@SharedTransitionLayout,
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .hazeSource(hazeState),
                ) { content() }
            }

            // The tabs, at the foot above the navigation bar: Home, Reels, Music, Search,
            // Downloads and Profile, with the highlight sliding from tab to tab.
            AnimatedVisibility(
                visible = tabsShown,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = if (reduced) fadeIn(Motion.standard(0)) else fadeIn(Motion.standard(Motion.Fast)),
                exit = if (reduced) fadeOut(Motion.standard(0)) else fadeOut(Motion.standard(Motion.Fast)),
            ) {
                BottomTabs(
                    current = spec?.current,
                    downloading = nav.downloadCount,
                    onHome = retap(TouchDestination.Home, nav.onHome),
                    onReels = retap(TouchDestination.Reels, nav.onReels),
                    onMusic = retap(TouchDestination.Music, nav.onMusic),
                    onSearch = nav.onSearch,
                    onDownloads = retap(TouchDestination.Downloads, nav.onDownloads),
                    onProfile = retap(TouchDestination.Profile, nav.onSettings),
                    hazeState = hazeState,
                    modifier = Modifier.padding(bottom = navigationBar),
                )
            }

            // The mini player, above the tabs and above the banner when one shows, so a
            // connection notice never covers what is playing. It keeps its own room at the
            // foot (see miniPlayerRoom), measured as it draws.
            AnimatedVisibility(
                visible = miniPlayerShown,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = navigationBar + tabsFoot + BAR_MARGIN + bannerRoom)
                    .widthIn(max = 560.dp),
                enter = if (reduced) fadeIn(Motion.standard(0)) else fadeIn(Motion.standard(Motion.Fast)),
                exit = if (reduced) fadeOut(Motion.standard(0)) else fadeOut(Motion.standard(Motion.Fast)),
            ) {
                val miniPlayerDensity = LocalDensity.current
                Box(Modifier.onSizeChanged { miniPlayerHeight = with(miniPlayerDensity) { it.height.toDp() } }) {
                    miniPlayer?.invoke()
                }
            }

            // The page's own buttons, in a small pill at the bottom end, above the tab bar.
            val actions = spec?.actions
            AnimatedVisibility(
                visible = tabsShown && actions != null,
                modifier = Modifier.align(Alignment.BottomEnd),
                enter = fadeIn(Motion.standard(if (reduced) 0 else Motion.Fast)),
                exit = fadeOut(Motion.standard(if (reduced) 0 else Motion.Fast)),
            ) {
                if (actions != null) {
                    ActionsPill(
                        actions,
                        Modifier
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End + WindowInsetsSides.Bottom))
                            .padding(end = 16.dp, bottom = BAR_MARGIN + TAB_BAR_HEIGHT),
                        hazeState,
                    )
                }
            }

            // The connection banner: a card at the window's foot, above the tab bar, so a
            // tap meant for a page never lands on it.
            AnimatedVisibility(
                visible = bannerShown,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = bannerFoot)
                    .widthIn(max = 560.dp),
                enter = fadeIn(Motion.standard(if (reduced) 0 else Motion.Fast)),
                exit = fadeOut(Motion.standard(if (reduced) 0 else Motion.Fast)),
            ) {
                val bannerDensity = LocalDensity.current
                Box(Modifier.onSizeChanged { bannerHeight = with(bannerDensity) { it.height.toDp() } }) { banner() }
            }

            YouPopover(
                open = chrome.youOpen,
                reduced = reduced,
                favoriteCount = nav.favoriteCount,
                watchingCount = nav.watchingCount,
                watchedCount = nav.watchedCount,
                updateVersion = nav.updateVersion,
                onDismiss = { chrome.youOpen = false },
                onWatched = { chrome.youOpen = false; nav.onHistory(HistoryTab.Watched) },
                onFavourites = { chrome.youOpen = false; nav.onFavourites() },
                onHistory = { chrome.youOpen = false; nav.onHistory(HistoryTab.Continue) },
                onWatchLater = { chrome.youOpen = false; nav.onHistory(HistoryTab.WatchLater) },
                onSettings = { chrome.youOpen = false; nav.onSettings() },
                onUpdate = { chrome.youOpen = false; nav.onUpdate() },
            )
        }
    }
}

/** A page's own buttons, in one small floating pill. */
@Composable
private fun ActionsPill(actions: @Composable RowScope.() -> Unit, modifier: Modifier, hazeState: HazeState) {
    Row(
        modifier
            .height(ACTIONS_HEIGHT)
            .shadow(BAR_SHADOW, CircleShape)
            .clip(CircleShape)
            .hazeBar(hazeState)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = actions,
    )
}

/**
 * Takes a list back to its top when the tab of the page it is on is pressed again, as a
 * tab bar does. Only the page on screen answers ([LocalPageOnScreen]): Home and Chats stay
 * composed side by side in their pager.
 */
@Composable
internal fun ScrollToTopOnReselect(destination: TouchDestination, toTop: suspend (animate: Boolean) -> Unit) {
    val chrome = LocalTouchChrome.current ?: return
    val onScreen = LocalPageOnScreen.current
    val reduced = rememberReducedMotion() || Motion.reduced
    val action by rememberUpdatedState(toTop)
    LaunchedEffect(chrome, onScreen, destination, reduced) {
        if (!onScreen) return@LaunchedEffect
        chrome.reselected.collect { if (it == destination) action(!reduced) }
    }
}

/** Back to the top of a list: most of a long way is jumped, so the glide is short. */
internal suspend fun LazyListState.toTop(animate: Boolean) {
    if (!animate) return scrollToItem(0)
    if (firstVisibleItemIndex > TOP_GLIDE_ITEMS) scrollToItem(TOP_GLIDE_ITEMS)
    animateScrollToItem(0)
}

internal suspend fun LazyGridState.toTop(animate: Boolean) {
    if (!animate) return scrollToItem(0)
    if (firstVisibleItemIndex > TOP_GLIDE_ITEMS * 3) scrollToItem(TOP_GLIDE_ITEMS * 3)
    animateScrollToItem(0)
}

/** How many rows from the top a second press of a tab glides over; from further it jumps first. */
private const val TOP_GLIDE_ITEMS = 8

/**
 * The touch shell: the page (which draws its own title, see [PhonePageFrame]), and the search page
 * over everything while it is open. The bottom tabs are [TouchNavHost]'s, shared with Downloads;
 * this tells them which page is up and what the page's own buttons are. Outside a host (the screenshot
 * fixture) the shell hosts tabs of its own from [nav].
 *
 * The page's buttons ride in a small pill at the foot rather than in the top bar, so a large phone
 * held in one hand reaches all of them; the top keeps only the title.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun TouchBrowseShell(
    nav: TouchNav,
    selected: BrowseSection,
    searchOpen: Boolean,
    onOpenSearch: () -> Unit,
    /** Called when a tab other than Search is picked while the search is open. */
    onCloseSearch: () -> Unit = {},
    /**
     * The search page, drawn over everything while [searchOpen]. [field] goes on its search field.
     */
    searchScreen: @Composable (field: Modifier) -> Unit,
    /** The page's own buttons, in the pill at the foot. */
    actions: (@Composable RowScope.() -> Unit)? = null,
    /** The mini player, passed on to the host's own tabs (see [TouchNavHost]). */
    miniPlayer: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val host = LocalTouchChrome.current
    if (host == null) {
        val own = remember { TouchChrome() }
        TouchNavHost(nav, own, DEFAULT_PAGE, miniPlayer = miniPlayer) {
            TouchBrowseShell(nav, selected, searchOpen, onOpenSearch, onCloseSearch, searchScreen, actions, miniPlayer, content)
        }
        return
    }
    val reduced = rememberReducedMotion() || Motion.reduced

    TouchPage(
        TouchPageSpec(
            current = when {
                searchOpen -> TouchDestination.Search
                selected.isHome -> TouchDestination.Home
                selected.onChatsPage -> TouchDestination.Chats
                else -> null
            },
            actions = actions,
        ),
    )
    // The Search tab, pressed on a page (Downloads) that has no search of its own.
    LaunchedEffect(host.searchAsked) {
        if (host.searchAsked) {
            host.searchAsked = false
            onOpenSearch()
        }
    }
    // A tab other than Search, picked while the search is open: the search closes.
    LaunchedEffect(host.searchCloseAsked) {
        if (host.searchCloseAsked) {
            host.searchCloseAsked = false
            onCloseSearch()
        }
    }

    Box(Modifier.fillMaxSize()) {
        // Each page draws its own title ([PhonePageFrame]), so a title swiped in moves with its page.
        content()

        val shared = LocalTouchShared.current
        AnimatedVisibility(
            visible = searchOpen,
            enter = if (reduced) EnterTransition.None else fadeIn(Motion.standard(Motion.Normal)),
            exit = if (reduced) ExitTransition.None else fadeOut(Motion.standard(Motion.Normal)),
        ) {
            val field = if (reduced || shared == null) {
                Modifier
            } else {
                with(shared) {
                    Modifier.sharedBounds(
                        rememberSharedContentState(SEARCH_KEY),
                        animatedVisibilityScope = this@AnimatedVisibility,
                        resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                    )
                }
            }
            // Whether the field has finished growing out of the magnifier, for the keyboard to wait
            // on: a keyboard rising under a field still on its way moves the place it is going to.
            val transition = this.transition
            val entered = remember(transition) {
                { transition.currentState == androidx.compose.animation.EnterExitState.Visible && !transition.isRunning }
            }
            CompositionLocalProvider(LocalSearchEntered provides entered) { searchScreen(field) }
        }
    }
}

/** Whether the search page has finished coming in ([TouchBrowseShell]); always, outside one. */
internal val LocalSearchEntered = staticCompositionLocalOf<() -> Boolean> { { true } }

/**
 * How much a page pads the end of its list by, the navigation bar not included: the pill of the
 * page's own buttons when it has one, on its margin and with a gap above it. The tabs keep
 * nothing at the foot: they sit at the top.
 */
internal fun touchShellClearance(withActions: Boolean): Dp =
    if (withActions) BAR_MARGIN + ACTIONS_HEIGHT + BAR_GAP else 0.dp

/** Whether TalkBack, or anything else exploring the screen by touch, is on, followed as it changes. */
@Composable
internal fun rememberTouchExploration(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var on by remember { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/**
 * Which slot of the bottom bar's highlight [destination] lights: Home and Chats share the
 * first slot, because Home stays lit while the Chats page beside it is up, then Reels, Music,
 * Search, Downloads and Profile. A page behind the gear lights nothing. The one place the
 * bar's order is written down, so the bar and its tests read the same slots.
 */
internal fun barHighlightIndex(destination: TouchDestination?): Int? = when (destination) {
    TouchDestination.Home, TouchDestination.Chats -> 0
    TouchDestination.Reels -> 1
    TouchDestination.Music -> 2
    TouchDestination.Search -> 3
    TouchDestination.Downloads -> 4
    TouchDestination.Profile -> 5
    null -> null
}

/**
 * The bottom tabs: Home, Reels, Music, Search, Downloads and Profile in one floating glass
 * pill above the navigation bar, centred and inset from the screen's edges, each its icon
 * with its name under it, as a tab bar has. The current tab sits on a rounded pill in the
 * accent, which slides from tab to tab. On a page behind the gear (Favourites, History,
 * Watch later) no tab is lit. Downloads wears the number running ([downloading]). Every
 * press and the highlight are pills, round like the row they sit in.
 */
@Composable
private fun BottomTabs(
    current: TouchDestination?,
    downloading: Int,
    onHome: () -> Unit,
    onReels: () -> Unit,
    onMusic: () -> Unit,
    onSearch: () -> Unit,
    onDownloads: () -> Unit,
    onProfile: () -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val reduced = rememberReducedMotion() || Motion.reduced
    val index = barHighlightIndex(current)
    Box(
        modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp)
            .height(TAB_BAR_HEIGHT)
            .padding(horizontal = 24.dp)
            .shadow(BAR_SHADOW, CircleShape)
            .clip(CircleShape)
            .hazeBar(hazeState),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
            // One highlight under the chosen tab, sliding to the next one rather than blinking
            // off under one tab and on under another, so the row shows where the page went.
            val step = maxWidth / TAB_COUNT
            val slot = remember { Animatable((index ?: 0).toFloat()) }
            val spring = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.8f, stiffness = 500f)
            LaunchedEffect(index) {
                if (index == null) return@LaunchedEffect
                if (reduced) slot.snapTo(index.toFloat()) else slot.animateTo(index.toFloat(), spring)
            }
            val shown by androidx.compose.animation.core.animateFloatAsState(
                targetValue = if (index != null) 1f else 0f,
                animationSpec = Motion.standard(if (reduced) 0 else Motion.Fast),
                label = "tabsHighlightShown",
            )
            Box(
                Modifier
                    .offset {
                        val along = (slot.value * step.toPx()).roundToInt()
                        IntOffset(along, 0)
                    }
                    .size(step, TAB_BAR_HEIGHT - 12.dp)
                    .graphicsLayer {
                        alpha = shown
                        // Stretched a little along the way while it springs to another tab and
                        // round again as it lands: it reads as moving, not as being redrawn.
                        if (!reduced) {
                            val stretch = (kotlin.math.abs(slot.velocity) * STRETCH_PER_SPEED).coerceAtMost(STRETCH_MAX)
                            scaleX = 1f + stretch
                            scaleY = 1f - stretch / 3f
                        }
                    }
                    .clip(HIGHLIGHT_SHAPE)
                    .background(Tone.accent.copy(alpha = 0.16f)),
            )
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                BottomTabButton(TmIcons.Home, s.browseTabHome, index == 0, onHome, Modifier.weight(1f))
                BottomTabButton(TmIcons.Play, s.browseTabReels, index == 1, onReels, Modifier.weight(1f))
                BottomTabButton(TmIcons.Audio, s.browseTabMusic, index == 2, onMusic, Modifier.weight(1f))
                BottomTabButton(TmIcons.Search, s.commonSearch, index == 3, onSearch, Modifier.weight(1f))
                BottomTabButton(
                    TmIcons.Download,
                    s.navDownloads,
                    index == 4,
                    onDownloads,
                    Modifier.weight(1f),
                    badge = downloading,
                )
                BottomTabButton(TmIcons.Person, s.navProfileTab, index == 5, onProfile, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BottomTabButton(
    icon: ImageVector,
    label: String,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** A count over the icon's top end (Downloads running); 0 draws none. */
    badge: Int = 0,
) {
    val press = remember { MutableInteractionSource() }
    Column(
        modifier
            .fillMaxHeight()
            .pressScale(press)
            .clip(HIGHLIGHT_SHAPE)
            .clickable(interactionSource = press, indication = ripple(), role = Role.Tab, onClick = onClick)
            .semantics {
                // The count is read with the name ("Downloads, 2 running"), not as a stray number.
                contentDescription = if (badge > 0) "$label, $badge" else label
                selected = chosen
                this.role = Role.Tab
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // The highlight behind is the tabs' (see BottomTabs); the icon takes its colour as it lands
        // and fills in with a drop (SelectableIcon).
        val tint by androidx.compose.animation.animateColorAsState(if (chosen) Tone.accent else Tone.text, label = "tabIcon")
        Box(contentAlignment = Alignment.Center) {
            com.tmplayer.ui.components.SelectableIcon(icon, selected = chosen, tint = tint, size = 24.dp)
            if (badge > 0) {
                Text(
                    if (badge > 99) "99+" else badge.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Tone.onAccent,
                    maxLines = 1,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 10.dp, y = (-6).dp)
                        .clip(CircleShape)
                        .background(Tone.accent)
                        .border(1.5.dp, FloatingTone.menu, CircleShape)
                        .padding(horizontal = 4.dp)
                        .testTag(BAR_BADGE_TAG),
                )
            }
        }
        BarCaption(label, chosen)
    }
}
/**
 * The gear on the Downloads page: it opens the card of the viewer's own
 * lists (Favourites, History, Watch later) and Settings. Home no longer shows it: settings
 * live in the Profile tab. Nothing outside a [TouchNavHost] (no card to open). It wears a dot when an update waits.
 */
@Composable
internal fun YouGearButton(modifier: Modifier = Modifier) {
    val chrome = LocalTouchChrome.current ?: return
    val s = LocalStrings.current
    Box(modifier) {
        com.tmplayer.ui.components.FloatingEndButton(
            icon = TmIcons.Settings,
            label = s.navYou,
            onClick = { chrome.youOpen = true },
        )
        if (chrome.youBadge) {
            // Over the button's top end corner, clear of the status bar and the page's own inset.
            Box(
                Modifier
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(end = com.tmplayer.ui.components.FloatingChrome.Inset + 2.dp, top = 12.dp)
                    .size(10.dp)
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(Tone.caution)
                    .border(1.5.dp, FloatingTone.menu, CircleShape),
            )
        }
    }
}

/** A tab's name under its icon, in the accent while its page is up. */
@Composable
private fun BarCaption(text: String, chosen: Boolean) {
    val ink by androidx.compose.animation.animateColorAsState(if (chosen) Tone.accent else Tone.muted, label = "barCaption")
    // A long word steps down to fit the tab ("Einstellungen" was cut to "Einstellung…").
    // Clip, not Ellipsis, because an ellipsized line never reports an overflow and so never steps.
    // The side padding keeps it clear of the pill's rounded ends, which the button clips to and
    // which reach about 7 dp in at the caption's height.
    val style = captionStyle()
    Text(
        text,
        style = style,
        color = ink,
        maxLines = 1,
        overflow = TextOverflow.Clip,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
        modifier = Modifier.padding(top = 2.dp, start = 7.dp, end = 7.dp),
    )
}

/**
 * The viewer's own lists, behind the gear: a small card that grows out of the top end corner over a
 * dimmed screen, with Favourites, History and Watch later, then Settings (which carries the
 * account, Sign out and About) and Update when there is one. Downloads is on the tabs now, so it is
 * not here. A tap outside, Back, or picking a row closes it.
 */
@Composable
private fun YouPopover(
    open: Boolean,
    reduced: Boolean,
    favoriteCount: Int,
    watchingCount: Int,
    watchedCount: Int,
    updateVersion: String?,
    onDismiss: () -> Unit,
    onWatched: () -> Unit,
    onFavourites: () -> Unit,
    onHistory: () -> Unit,
    onWatchLater: () -> Unit,
    onSettings: () -> Unit,
    onUpdate: () -> Unit,
) {
    val s = LocalStrings.current
    AnimatedVisibility(
        visible = open,
        enter = fadeIn(Motion.standard(if (reduced) 0 else Motion.Fast)),
        exit = fadeOut(Motion.standard(if (reduced) 0 else Motion.Fast)),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(FloatingTone.scrim)
                .scrimDismiss(onDismiss),
        )
    }
    val ltr = LocalLayoutDirection.current == LayoutDirection.Ltr
    // The corner the card grows from, in screen terms: the top end one, under the gear.
    val origin = TransformOrigin(if (ltr) 1f else 0f, 0f)
    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = FloatingChrome.Button + 16.dp, end = 16.dp, start = 16.dp),
    ) {
        AnimatedVisibility(
            visible = open,
            modifier = Modifier.align(Alignment.TopEnd),
            enter = if (reduced) {
                fadeIn(Motion.standard(0))
            } else {
                fadeIn(Motion.standard(Motion.Fast)) + scaleIn(Motion.standard(Motion.Normal), initialScale = 0.85f, transformOrigin = origin)
            },
            exit = if (reduced) {
                fadeOut(Motion.standard(0))
            } else {
                fadeOut(Motion.standard(Motion.Fast)) + scaleOut(Motion.standard(Motion.Fast), targetScale = 0.9f, transformOrigin = origin)
            },
        ) {
            Column(
                Modifier
                    .widthIn(max = POPOVER_WIDTH)
                    .shadow(BAR_SHADOW, POPOVER_SHAPE)
                    .clip(POPOVER_SHAPE)
                    .background(FloatingTone.dialog)
                    .border(floatingBorder(), POPOVER_SHAPE)
                    // Taps inside the card stay inside it rather than reaching the scrim.
                    .swallowClicks()
                    .verticalScroll(rememberScrollState())
                    // The rows' own 6 dp at the sides, so the last row's fill keeps it below too.
                    .padding(vertical = 6.dp),
            ) {
                com.tmplayer.ui.components.ViewingSummary(
                    watching = watchingCount,
                    watched = watchedCount,
                    starred = favoriteCount,
                    onWatching = onHistory,
                    onWatched = onWatched,
                    onStarred = onFavourites,
                )
                HorizontalDivider(Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
                val rows = buildList<@Composable (Modifier) -> Unit> {
                    add { m -> PopoverRow(TmIcons.StarOutline, s.browseTabFavourites, favoriteCount.takeIf { it > 0 }?.toString(), modifier = m, onClick = onFavourites) }
                    add { m -> PopoverRow(TmIcons.History, s.browseTabHistory, null, modifier = m, onClick = onHistory) }
                    add { m -> PopoverRow(TmIcons.Clock, s.browseTabWatchLater, null, modifier = m, onClick = onWatchLater) }
                    add { m -> PopoverRow(TmIcons.Settings, s.navSettings, null, modifier = m, onClick = onSettings) }
                    if (updateVersion != null) {
                        // Amber, as on the television's rail and the desktop's side bar: the one row that is news.
                        add { m -> PopoverRow(TmIcons.Refresh, s.navUpdate, updateVersion, ink = Tone.caution, modifier = m, onClick = onUpdate) }
                    }
                }
                rows.take(POPOVER_LISTS).forEach { it(Modifier) }
                HorizontalDivider(Modifier.padding(horizontal = 14.dp, vertical = 2.dp))
                rows.drop(POPOVER_LISTS).forEach { it(Modifier) }
            }
        }
    }
}

@Composable
internal fun PopoverRow(
    icon: ImageVector,
    label: String,
    badge: String?,
    ink: Color = Tone.text,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val press = remember { MutableInteractionSource() }
    // A held or keyboard-focused row fills, as the desktop's popover rows do, so a press is seen
    // under the thumb and not only in the ripple round it.
    val pressed by press.collectIsPressedAsState()
    val focused by press.collectIsFocusedAsState()
    val fill by androidx.compose.animation.animateColorAsState(
        if (pressed || focused) Tone.surfaceHigh else Color.Transparent,
        com.tmplayer.ui.theme.Motion.standard(com.tmplayer.ui.theme.Motion.Fast),
        label = "popoverRowFill",
    )
    Row(
        modifier
            .fillMaxWidth()
            // A floor, not a fixed height: a thumb's 48 dp, and a longer word or a larger font grows the row.
            .heightIn(min = POPOVER_ROW)
            .padding(horizontal = 6.dp)
            // The card's 20 dp corner less the 6 dp inset, so a filled row runs parallel to it.
            .clip(RoundedCornerShape(14.dp))
            .background(fill)
            .clickable(interactionSource = press, indication = ripple(), role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp).pressScale(press))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (badge != null) {
            Text(
                badge,
                style = MaterialTheme.typography.labelMedium,
                color = if (ink == Tone.text) Tone.onAccent else ink,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (ink == Tone.text) Tone.accent else Color.Transparent)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** The test tag of the count over the Downloads button. */
internal const val BAR_BADGE_TAG = "bar-badge"

/** The key the search field's shared transition uses. */
private const val SEARCH_KEY = "search-field"

/** The bottom tabs' height: one row of tabs, icon over caption, with a little room above and below. */
internal val TAB_BAR_HEIGHT = 56.dp

/** How many tabs the top row holds: Home, Reels, Music, Search, Downloads, Profile. */
private const val TAB_COUNT = 6

/** The search field's height, and the room the search page keeps at the foot for it. */
internal val BAR_HEIGHT = 64.dp

/** Between the foot's pill or banner and the navigation bar (or the screen's edge). */
internal val BAR_MARGIN = 16.dp

/** Between the banner and whatever a list puts last, or a pill floating above it. */
internal val BAR_GAP = 8.dp

/** The highlight under the chosen tab, and the shape a press ripples in: a pill, as the row is. */
private val HIGHLIGHT_SHAPE = CircleShape

/** The pill of a page's own buttons at the foot: one row of 48 dp buttons. */
internal val ACTIONS_HEIGHT = 48.dp

/** The key a page reports under when nothing names it, which is the page outside any host. */
internal const val DEFAULT_PAGE = "page"

// The tab bar floats as glass: the haze blur does the depth, so the drop shadow stays a soft
// anchor rather than the heavy shadow a hard-edged pill would need (Liquid Glass rule: blur and
// specular edges, not shadows).
internal val BAR_SHADOW = 4.dp
private val POPOVER_WIDTH = 208.dp
internal val POPOVER_ROW = 48.dp

/** The popover's rows before the divider: the three lists; Settings and Update come after it. */
private const val POPOVER_LISTS = 3
private val POPOVER_SHAPE = RoundedCornerShape(20.dp)

/** The highlight's spring: quick, with a little give as it lands. */
private val BAR_SPRING = androidx.compose.animation.core.spring<IntOffset>(
    dampingRatio = 0.82f,
    stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
)

/** How much the highlight stretches per tab a second it is moving, and the most it stretches. */
private const val STRETCH_PER_SPEED = 0.025f
private const val STRETCH_MAX = 0.14f
