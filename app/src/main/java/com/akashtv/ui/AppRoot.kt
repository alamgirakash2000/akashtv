package com.akashtv.ui

import android.app.Activity
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.akashtv.ui.common.KeyLatency
import com.akashtv.ui.common.Play
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.akashtv.data.db.Kind
import com.akashtv.graph
import com.akashtv.ui.browse.BrowseScreen
import com.akashtv.ui.common.LocalEnqueuer
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.VisibleEnqueuer
import com.akashtv.ui.common.tryFocus
import com.akashtv.ui.details.DetailsScreen
import com.akashtv.ui.details.PersonScreen
import com.akashtv.ui.home.HomeScreen
import com.akashtv.ui.live.LiveScreen
import com.akashtv.ui.mylist.MyListScreen
import com.akashtv.ui.nav.Entry
import com.akashtv.ui.nav.Navigator
import com.akashtv.ui.nav.Route
import com.akashtv.ui.search.DeepLink
import com.akashtv.ui.search.SearchScreen
import com.akashtv.ui.settings.SettingsScreen
import com.akashtv.ui.shell.Sidebar
import com.akashtv.ui.start.CreateProfileScreen
import com.akashtv.ui.start.FirstSyncScreen
import com.akashtv.ui.start.LoginScreen
import com.akashtv.ui.start.ProfilePicker
import com.akashtv.ui.start.SplashScreen
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.Dimens

enum class Stage { SPLASH, LOGIN, CREATE_PROFILE, SYNC, PROFILES, MAIN }

object StartRoute {
    /** Where the app opens. With "Ask who is watching" off it goes straight into the last profile. */
    fun decide(signedIn: Boolean, hasProfiles: Boolean, hasCatalog: Boolean, askWho: Boolean, lastProfileExists: Boolean): Stage =
        when {
            !signedIn -> Stage.LOGIN
            !hasProfiles -> Stage.CREATE_PROFILE
            !hasCatalog -> Stage.SYNC
            !askWho && lastProfileExists -> Stage.MAIN
            else -> Stage.PROFILES
        }

    /** Makes [id] the profile watching and gets Home's data ready. */
    suspend fun enter(graph: com.akashtv.AppGraph, id: Long) {
        StartTiming.once("profile picked")
        graph.users.select(id)
        // Saved Top Picks show at once and are worked out again once Home has settled.
        if (graph.recs.loadSaved(id)) graph.sync.afterHome { graph.recs.refresh() } else graph.recs.refresh()
    }
}

object StartTiming {
    /** Time from process start to the first frame of a screen, for the performance numbers. */
    fun log(what: String) {
        val ms = SystemClock.uptimeMillis() - Process.getStartUptimeMillis()
        Log.i("AkashPerf", "$what ${ms}ms after process start")
    }

    private val logged = HashSet<String>()

    /** Like [log], but only the first time in this process. */
    fun once(what: String) {
        if (synchronized(logged) { logged.add(what) }) log(what)
    }
}

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val graph = context.graph
    var stage by remember { mutableStateOf(Stage.SPLASH) }
    var autoPick by remember { mutableStateOf(true) }
    // The first profile is made before the first sync, so that sync goes straight on to Home.
    var homeAfterSync by remember { mutableStateOf(false) }
    var firstProfile by remember { mutableStateOf(true) }
    var pickerFocus by remember { mutableStateOf<Long?>(null) }
    val enqueuer = remember { VisibleEnqueuer(graph) }
    val navigator = remember { Navigator() }
    val scope = rememberCoroutineScope()

    fun goHome() {
        pickerFocus = null
        navigator.select(Route.Home)
        stage = Stage.MAIN
    }

    fun createFirst() {
        firstProfile = true
        stage = Stage.CREATE_PROFILE
    }

    LaunchedEffect(Unit) {
        val lastId = graph.settings.lastProfileId.first()
        val next = StartRoute.decide(
            signedIn = graph.settings.credentialsNow() != null,
            hasProfiles = graph.users.hasProfiles(),
            hasCatalog = graph.sync.hasCatalog(),
            askWho = graph.settings.askWhoIsWatchingNow(),
            lastProfileExists = lastId != null && graph.users.profilesNow().any { it.id == lastId },
        )
        // Home's rows load from the saved database while the picker is on screen.
        if (next == Stage.PROFILES || next == Stage.MAIN) graph.library.warm()
        if (next == Stage.MAIN && lastId != null) {
            StartRoute.enter(graph, lastId)
            goHome()
        } else {
            stage = next
        }
        // The splash bitmap behind the window is not needed once Compose draws.
        (context as? Activity)?.window?.setBackgroundDrawable(null)
    }
    // Home is never shown while no profile exists.
    LaunchedEffect(stage) {
        if ((stage == Stage.PROFILES || stage == Stage.MAIN) && !graph.users.hasProfiles()) createFirst()
    }

    CompositionLocalProvider(LocalEnqueuer provides enqueuer) {
        Box(Modifier.fillMaxSize().background(AkashColors.Background)) {
            when (stage) {
                Stage.SPLASH -> SplashScreen()
                Stage.LOGIN -> LoginScreen(onSignedIn = {
                    scope.launch { if (graph.users.hasProfiles()) stage = Stage.SYNC else createFirst() }
                })
                Stage.CREATE_PROFILE -> CreateProfileScreen(
                    first = firstProfile,
                    onCreated = { id ->
                        scope.launch {
                            if (firstProfile) {
                                graph.users.select(id)
                                graph.recs.refresh()
                                if (graph.sync.hasCatalog()) {
                                    goHome()
                                } else {
                                    homeAfterSync = true
                                    stage = Stage.SYNC
                                }
                            } else {
                                pickerFocus = id
                                autoPick = false
                                stage = Stage.PROFILES
                            }
                        }
                    },
                    onCancel = if (firstProfile) null else ({ autoPick = false; stage = Stage.PROFILES }),
                )
                Stage.SYNC -> FirstSyncScreen(
                    onDone = {
                        if (homeAfterSync && graph.users.current.value != null) {
                            homeAfterSync = false
                            goHome()
                        } else {
                            autoPick = false
                            stage = Stage.PROFILES
                        }
                    },
                    onChangeAccount = { stage = Stage.LOGIN },
                )
                Stage.PROFILES -> {
                    LaunchedEffect(Unit) { StartTiming.log("profiles shown") }
                    ProfilePicker(
                        autoPick = autoPick,
                        focusId = pickerFocus,
                        onPicked = { goHome() },
                        onAdd = {
                            firstProfile = false
                            stage = Stage.CREATE_PROFILE
                        },
                    )
                }
                Stage.MAIN -> MainShell(
                    navigator = navigator,
                    onSwitchProfile = { autoPick = false; stage = Stage.PROFILES },
                    onAccountChanged = { stage = Stage.SYNC },
                )
            }
        }
    }
}

@Composable
fun MainShell(navigator: Navigator, onSwitchProfile: () -> Unit, onAccountChanged: () -> Unit) {
    val context = LocalContext.current
    val graph = context.graph
    val holder = rememberSaveableStateHolder()
    val profile by graph.users.current.collectAsState()
    var sidebarFocused by remember { mutableStateOf(false) }
    val content = remember { FocusRequester() }
    LaunchedEffect(navigator) { navigator.onRemoved = { holder.removeState(it.stateKey) } }

    val pushed = navigator.stack.lastOrNull()
    val link by DeepLink.query.collectAsState()

    // Back from the player: focus goes back to the card that was played.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME && Play.restoreFocusOnReturn) {
                Play.restoreFocusOnReturn = false
                scope.launch {
                    awaitFrame()
                    val memory = navigator.current.focus
                    val key = memory.lastKey
                    val ok = memory.restore()
                    Log.i("AkashUi", "back from player, focus on $key restored=$ok")
                }
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(link) { if (link != null) navigator.select(Route.Search) }

    BackHandler {
        when {
            navigator.pop() -> Unit
            sidebarFocused -> content.tryFocus()
            navigator.top != Route.Home -> navigator.select(Route.Home)
            else -> (context as? Activity)?.finish()
        }
    }

    Box(Modifier.fillMaxSize().onPreviewKeyEvent { KeyLatency.onKey(it.nativeKeyEvent, scope); false }) {
        if (pushed == null) {
            val entry = navigator.topEntry(navigator.top)
            Box(
                Modifier
                    .fillMaxSize()
                    .focusRequester(content)
                    .focusRestorer()
                    .focusGroup(),
            ) {
                EntryHost(entry, holder) { Screen(entry, navigator, onSwitchProfile, onAccountChanged) }
            }
            Sidebar(
                selected = navigator.top,
                profile = profile,
                onSelect = { r ->
                    if (r == navigator.top) content.tryFocus() else navigator.select(r)
                },
                onProfile = onSwitchProfile,
                modifier = Modifier.onFocusChanged { sidebarFocused = it.hasFocus },
            )
        } else {
            val alpha = remember(pushed) { Animatable(0f) }
            LaunchedEffect(pushed) { alpha.animateTo(1f, tween(180)) }
            Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }) {
                EntryHost(pushed, holder) { Screen(pushed, navigator, onSwitchProfile, onAccountChanged) }
            }
        }
    }
}

@Composable
private fun EntryHost(entry: Entry, holder: androidx.compose.runtime.saveable.SaveableStateHolder, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalViewModelStoreOwner provides entry,
        LocalFocusMemory provides entry.focus,
    ) {
        holder.SaveableStateProvider(entry.stateKey) { content() }
    }
}

@Composable
private fun Screen(entry: Entry, nav: Navigator, onSwitchProfile: () -> Unit, onAccountChanged: () -> Unit) {
    when (val r = entry.route) {
        Route.Home -> HomeScreen(nav)
        Route.Movies -> BrowseScreen(Kind.MOVIE, nav)
        Route.Series -> BrowseScreen(Kind.SERIES, nav)
        Route.Live -> LiveScreen(nav)
        Route.MyList -> MyListScreen(nav)
        Route.Search -> SearchScreen(nav)
        Route.Settings -> SettingsScreen(nav, onSwitchProfile = onSwitchProfile, onAccountChanged = onAccountChanged)
        is Route.Details -> DetailsScreen(r.titleId, nav)
        is Route.Person -> PersonScreen(r.personId, r.name, nav)
    }
}
