package com.akashtv.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.akashtv.AppGraph
import com.akashtv.BuildConfig
import com.akashtv.R
import com.akashtv.core.xtream.XtreamCredentials
import com.akashtv.data.Avatars
import com.akashtv.data.HomeLayout
import com.akashtv.data.HomeRowIds
import com.akashtv.data.ProfilePrefs
import com.akashtv.data.UserRepository
import com.akashtv.data.db.ProfileEntity
import com.akashtv.graph
import com.akashtv.player.SubtitleStyle
import com.akashtv.ui.common.Avatar
import com.akashtv.ui.common.BrandLogo
import com.akashtv.ui.common.GentleSpec
import com.akashtv.ui.common.IconTvButton
import com.akashtv.ui.common.ListRow
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.ProgressLine
import com.akashtv.ui.common.RestoreFocus
import com.akashtv.ui.common.TvButton
import com.akashtv.ui.common.TvDialog
import com.akashtv.ui.common.TvTextField
import com.akashtv.ui.common.focusKey
import com.akashtv.ui.common.tryFocus
import com.akashtv.ui.images.Images
import com.akashtv.ui.nav.Navigator
import com.akashtv.ui.start.ProfileEditor
import com.akashtv.ui.start.avatarColor
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.Dimens
import com.akashtv.ui.theme.familyFor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lets another screen open Settings on a given section, such as About from "Update available" on Home. */
object SettingsLink {
    @Volatile var open: Section? = null
}

enum class Section(val label: String, val icon: ImageVector) {
    PROFILES("Profiles", Icons.Rounded.Person),
    PLAYBACK("Playback", Icons.Rounded.PlayCircle),
    SUBTITLES("Subtitle style", Icons.Rounded.Subtitles),
    HOME("Home rows", Icons.Rounded.ViewAgenda),
    LIBRARY("Library", Icons.Rounded.LibraryBooks),
    ACCOUNT("Account", Icons.Rounded.VpnKey),
    ABOUT("About", Icons.Rounded.Info),
}

class SettingsViewModel(private val graph: AppGraph) : ViewModel() {
    val section = MutableStateFlow(Section.PROFILES)
    val profiles: StateFlow<List<ProfileEntity>> = graph.users.profiles.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val prefs: StateFlow<ProfilePrefs> = graph.users.currentPrefs.stateIn(viewModelScope, SharingStarted.Eagerly, ProfilePrefs())
    val layout: StateFlow<HomeLayout> = graph.settings.homeLayout.stateIn(viewModelScope, SharingStarted.Eagerly, HomeLayout())
    val lastSync: StateFlow<Long> = graph.settings.lastSyncFlow.stateIn(viewModelScope, SharingStarted.Eagerly, 0)
    val askWho: StateFlow<Boolean> = graph.settings.askWhoIsWatching.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val available: StateFlow<String?> = graph.updates.available.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Asks GitHub for the newest release. Nothing is downloaded. */
    fun checkNow() {
        updateState.value = "Checking..."
        viewModelScope.launch {
            val ok = graph.updates.check()
            updateState.value = when {
                !ok -> "Could not reach GitHub. Try again later."
                available.value != null -> null
                else -> "You have the latest version."
            }
        }
    }
    fun setAskWho(on: Boolean) = graph.scope.launch { graph.settings.setAskWhoIsWatching(on) }
    val counts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val note = MutableStateFlow<String?>(null)
    val updateState = MutableStateFlow<String?>(null)
    val updateProgress = MutableStateFlow(0f)
    private var updateFile: java.io.File? = null

    init {
        loadCounts()
    }

    fun loadCounts() {
        viewModelScope.launch { counts.value = withContext(Dispatchers.IO) { graph.library.counts() } }
    }

    fun prefs(change: (ProfilePrefs) -> ProfilePrefs) = viewModelScope.launch { graph.users.updatePrefs(change) }
    fun subtitle(change: (SubtitleStyle) -> SubtitleStyle) = prefs { it.copy(subtitleStyle = change(it.subtitleStyle)) }
    fun layout(change: (HomeLayout) -> HomeLayout) = viewModelScope.launch { graph.settings.setHomeLayout(change(layout.value)) }
    val current: StateFlow<ProfileEntity?> = graph.users.current

    fun addProfile(name: String, avatar: Int) = graph.scope.launch { graph.users.create(name, avatar) }

    fun editProfile(p: ProfileEntity, name: String, avatar: Int) = graph.scope.launch {
        if (name != p.name) graph.users.rename(p.id, name)
        if (avatar != p.avatar) graph.users.setAvatar(p.id, avatar)
    }

    /** Deleting the profile that is watching moves to another one, with its own recommendations. */
    fun deleteProfile(id: Long) = graph.scope.launch {
        val wasCurrent = graph.users.currentId == id
        if (graph.users.delete(id) && wasCurrent) graph.recs.refresh()
    }

    fun refreshCatalog() {
        note.value = "Refreshing the catalog..."
        graph.scope.launch {
            val stats = graph.sync.catalog()
            graph.sync.guide()
            note.value = if (stats != null) "Catalog refreshed: ${stats.titles} titles, ${stats.inserted} new, ${stats.deleted} removed." else "The refresh did not finish. Try again later."
            loadCounts()
        }
    }

    fun refreshGuide() {
        note.value = "Refreshing the TV guide..."
        graph.scope.launch {
            val g = graph.sync.guide()
            note.value = if (g != null) "Guide refreshed: ${g.programmes} programmes." else "The guide refresh did not finish."
            loadCounts()
        }
    }

    fun clearCaches(context: android.content.Context) {
        graph.scope.launch {
            withContext(Dispatchers.Main) { Images.clear(context) }
            withContext(Dispatchers.IO) {
                graph.db.cache().clear()
                runCatching { graph.session.http.cache?.evictAll() }
                java.io.File(context.cacheDir, "updates").deleteRecursively()
            }
            note.value = "Image and network caches cleared."
        }
    }

    fun checkUpdate(context: android.content.Context) {
        val f = updateFile
        if (f != null && f.exists()) {
            Updater.install(context, f)
            return
        }
        updateState.value = "Downloading..."
        viewModelScope.launch {
            when (val r = Updater.check(context, graph.session.http) { updateProgress.value = it }) {
                is Updater.Result.Newer -> {
                    updateFile = r.file
                    updateState.value = "Version ${r.versionName} is ready. Select again to install."
                    Updater.install(context, r.file)
                }
                Updater.Result.UpToDate -> updateState.value = "You have the latest version."
                is Updater.Result.Failed -> updateState.value = r.reason
            }
        }
    }

    /** Tests the typed account, or the saved one when the fields are empty. Never shows the values. */
    suspend fun testAccount(server: String, user: String, pass: String): Pair<Boolean, String> {
        val creds = if (server.isNotBlank() && user.isNotBlank() && pass.isNotBlank()) XtreamCredentials(server, user, pass)
        else graph.settings.credentialsNow() ?: return false to "No account saved."
        val acc = runCatching { graph.session.clientFor(creds).account() }.getOrNull() ?: return false to "Could not reach the server."
        if (!acc.active) return false to "This account is not active" + (acc.status?.let { " ($it)" } ?: "") + "."
        val until = acc.expiresAt?.takeIf { it > 0 }?.let { SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(it * 1000)) }
        return true to ("Account active" + (until?.let { ", valid until $it" } ?: "") + (acc.maxConnections?.let { ", $it connection" + if (it == 1) "" else "s" } ?: "") + ".")
    }

    suspend fun saveAccount(server: String, user: String, pass: String) = graph.settings.setCredentials(XtreamCredentials(server, user, pass))
}

@Composable
fun SettingsScreen(nav: Navigator, onSwitchProfile: () -> Unit, onAccountChanged: () -> Unit) {
    val graph = LocalContext.current.graph
    val vm: SettingsViewModel = viewModel { SettingsViewModel(graph) }
    SettingsLink.open?.let { vm.section.value = it; SettingsLink.open = null }
    val section by vm.section.collectAsState()
    val memory = LocalFocusMemory.current

    RestoreFocus(memory) { memory.focus("sec:${section.name}") }

    Row(Modifier.fillMaxSize().padding(start = Dimens.SidebarCollapsed + 20.dp, top = 26.dp)) {
        Column(Modifier.width(230.dp).fillMaxHeight()) {
            Text("Settings", style = MaterialTheme.typography.headlineLarge, color = AkashColors.TextPrimary, modifier = Modifier.padding(start = 16.dp))
            Spacer(Modifier.height(14.dp))
            for (s in Section.entries) {
                ListRow(
                    label = s.label,
                    icon = s.icon,
                    selected = s == section,
                    onClick = { vm.section.value = s },
                    onFocus = { vm.section.value = s },
                    modifier = Modifier.focusKey("sec:${s.name}"),
                )
            }
        }
        Spacer(Modifier.width(30.dp))
        Box(Modifier.weight(1f).fillMaxHeight().padding(end = 50.dp)) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides GentleSpec) {
                LazyColumn(contentPadding = PaddingValues(top = 56.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (section) {
                        Section.PROFILES -> profiles(vm, onSwitchProfile)
                        Section.PLAYBACK -> playback(vm)
                        Section.SUBTITLES -> subtitles(vm)
                        Section.HOME -> homeRows(vm)
                        Section.LIBRARY -> library(vm)
                        Section.ACCOUNT -> item(key = "account") { Account(vm, onAccountChanged) }
                        Section.ABOUT -> item(key = "about") { About(vm) }
                    }
                }
            }
        }
    }
}

private fun onOff(b: Boolean) = if (b) "On" else "Off"

private val languages = listOf<Pair<String?, String>>(null to "Original", "bn" to "Bangla", "en" to "English", "hi" to "Hindi")
private val subLanguages = listOf<Pair<String?, String>>(null to "Off", "en" to "English", "bn" to "Bangla", "hi" to "Hindi")

private fun <T> next(list: List<Pair<T, String>>, cur: T): T = list[(list.indexOfFirst { it.first == cur } + 1).mod(list.size)].first
private fun <T> name(list: List<Pair<T, String>>, cur: T): String = list.firstOrNull { it.first == cur }?.second ?: list.first().second

@Composable
private fun SectionTitle(text: String, sub: String? = null) {
    Column(Modifier.padding(start = 16.dp, bottom = 8.dp)) {
        Text(text, style = MaterialTheme.typography.headlineSmall, color = AkashColors.TextPrimary)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = AkashColors.TextMuted)
    }
}

private fun LazyListScope.profiles(vm: SettingsViewModel, onSwitchProfile: () -> Unit) {
    item(key = "ptitle") {
        SectionTitle("Profiles", "Up to ${UserRepository.MAX_PROFILES} profiles. Each one has its own history, My List, likes, recommendations and settings.")
    }
    item(key = "plist") {
        val profiles by vm.profiles.collectAsState()
        val current by vm.current.collectAsState()
        val memory = LocalFocusMemory.current
        var editing by remember { mutableStateOf<ProfileEntity?>(null) }
        var adding by remember { mutableStateOf(false) }
        var deleting by remember { mutableStateOf<ProfileEntity?>(null) }
        // After an add or a delete, focus goes to a row that still exists once the list has changed.
        var sizeBefore by remember { mutableIntStateOf(-1) }
        LaunchedEffect(profiles.size) {
            if (sizeBefore < 0 || profiles.size == sizeBefore) return@LaunchedEffect
            sizeBefore = -1
            repeat(5) {
                awaitFrame()
                if (memory.focus("p:add") || profiles.firstOrNull()?.let { memory.focus("p:${it.id}") } == true) return@LaunchedEffect
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (p in profiles) {
                ListRow(
                    label = p.name,
                    sub = if (p.id == current?.id) "Watching now" else null,
                    value = "Edit",
                    onClick = { editing = p },
                    modifier = Modifier.focusKey("p:${p.id}"),
                    trailing = { Spacer(Modifier.width(10.dp)); Avatar(p.name, avatarColor(p), 30.dp) },
                )
            }
            if (profiles.size < UserRepository.MAX_PROFILES) {
                ListRow(
                    "Add profile",
                    icon = Icons.Rounded.Add,
                    sub = "${profiles.size} of ${UserRepository.MAX_PROFILES} profiles used.",
                    onClick = { adding = true },
                    modifier = Modifier.focusKey("p:add"),
                )
            } else {
                Text(
                    "${UserRepository.MAX_PROFILES} of ${UserRepository.MAX_PROFILES} profiles used. Delete one to add another.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AkashColors.TextMuted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            ListRow("Switch profile", onClick = onSwitchProfile, modifier = Modifier.focusKey("p:switch"))
            val askWho by vm.askWho.collectAsState()
            ListRow(
                "Ask who is watching",
                sub = if (askWho) "The app opens on Who is watching." else "The app opens straight into the last profile.",
                value = onOff(askWho),
                onClick = { vm.setAskWho(!askWho) },
                modifier = Modifier.focusKey("p:askwho"),
            )
        }
        if (adding) {
            TvDialog(onDismiss = { adding = false }, width = 780.dp) {
                ProfileEditor(
                    title = "Add a profile",
                    saveLabel = "Save",
                    otherNames = profiles.map { it.name },
                    initialAvatar = Avatars.firstFree(profiles.map { it.avatar }),
                    onCancel = { adding = false },
                    onSave = { name, avatar ->
                        sizeBefore = profiles.size
                        vm.addProfile(name, avatar)
                        adding = false
                    },
                )
            }
        }
        editing?.let { p ->
            val canDelete = profiles.size > 1
            TvDialog(onDismiss = { editing = null }, width = 780.dp) {
                ProfileEditor(
                    title = "Edit profile",
                    saveLabel = "Save",
                    otherNames = profiles.filter { it.id != p.id }.map { it.name },
                    initialName = p.name,
                    initialAvatar = p.avatar,
                    note = if (canDelete) null else "The only profile cannot be deleted. Add another one first.",
                    onCancel = { editing = null },
                    onSave = { name, avatar ->
                        vm.editProfile(p, name, avatar)
                        editing = null
                    },
                    extraButtons = {
                        TvButton("Delete", icon = Icons.Rounded.Delete, enabled = canDelete, onClick = {
                            editing = null
                            deleting = p
                        })
                    },
                )
            }
        }
        deleting?.let { p ->
            ConfirmDelete(
                p,
                onDismiss = { deleting = null },
                onConfirm = {
                    sizeBefore = profiles.size
                    vm.deleteProfile(p.id)
                    deleting = null
                },
            )
        }
    }
}

/** The confirm step before a profile and everything it saved are deleted. Focus starts on Cancel. */
@Composable
private fun ConfirmDelete(p: ProfileEntity, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val cancel = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(10) {
            awaitFrame()
            if (cancel.tryFocus()) return@LaunchedEffect
        }
    }
    TvDialog(onDismiss = onDismiss, width = 540.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(p.name, avatarColor(p), 48.dp)
            Spacer(Modifier.width(16.dp))
            Text("Delete ${p.name}?", style = MaterialTheme.typography.headlineSmall, color = AkashColors.TextPrimary)
        }
        Spacer(Modifier.height(14.dp))
        Text(
            "This removes the watch history, Continue Watching, My List, likes and settings of this profile. It cannot be undone.",
            style = MaterialTheme.typography.bodyMedium,
            color = AkashColors.TextSecondary,
        )
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton("Cancel", onClick = onDismiss, modifier = Modifier.focusRequester(cancel))
            TvButton("Delete profile", icon = Icons.Rounded.Delete, onClick = onConfirm)
        }
    }
}

private fun LazyListScope.playback(vm: SettingsViewModel) {
    item(key = "pbtitle") { SectionTitle("Playback", "These settings belong to the profile that is watching.") }
    item(key = "pbrows") {
        val p by vm.prefs.collectAsState()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ListRow("Audio language", value = name(languages, p.audioLanguage), sub = "Original plays the title's own language.",
                onClick = { vm.prefs { it.copy(audioLanguage = next(languages, it.audioLanguage)) } }, modifier = Modifier.focusKey("pb:audio"))
            ListRow("Subtitles", value = name(subLanguages, p.subtitleLanguage),
                onClick = { vm.prefs { it.copy(subtitleLanguage = next(subLanguages, it.subtitleLanguage)) } }, modifier = Modifier.focusKey("pb:subs"))
            ListRow("Subtitles only for other languages", value = onOff(p.subtitlesOnlyForeign), sub = "Skip subtitles when the audio is English or Bangla.",
                onClick = { vm.prefs { it.copy(subtitlesOnlyForeign = !it.subtitlesOnlyForeign) } }, modifier = Modifier.focusKey("pb:foreign"))
            ListRow("Autoplay next episode", value = onOff(p.autoplayNext),
                onClick = { vm.prefs { it.copy(autoplayNext = !it.autoplayNext) } }, modifier = Modifier.focusKey("pb:autoplay"))
            ListRow("Next episode card", value = onOff(p.nextEpisodeCard), sub = "The countdown at the end of an episode.",
                onClick = { vm.prefs { it.copy(nextEpisodeCard = !it.nextEpisodeCard) } }, modifier = Modifier.focusKey("pb:nextcard"))
            ListRow("Trailer previews", value = onOff(p.trailerPreviews), sub = "Muted trailers behind the Home and details pages.",
                onClick = { vm.prefs { it.copy(trailerPreviews = !it.trailerPreviews) } }, modifier = Modifier.focusKey("pb:trailers"))
            ListRow("Hide spoilers", value = onOff(p.spoilerFree), sub = "Hide plots and stills of episodes not watched yet.",
                onClick = { vm.prefs { it.copy(spoilerFree = !it.spoilerFree) } }, modifier = Modifier.focusKey("pb:spoilers"))
        }
    }
}

private val sizes = listOf(75, 100, 125, 150, 175)
private val colours = listOf(0xFFFFFFFF to "White", 0xFFFFE14D to "Yellow", 0xFF7FE7FF to "Cyan", 0xFF9CF59C to "Green")
private val backgrounds = listOf(0 to "None", 1 to "Shadow", 2 to "Dark box")
private val positions = listOf(4, 8, 12, 18)

private fun LazyListScope.subtitles(vm: SettingsViewModel) {
    item(key = "sttitle") { SectionTitle("Subtitle style", "Bangla subtitles use Noto Sans Bengali.") }
    item(key = "strows") {
        val p by vm.prefs.collectAsState()
        val s = p.subtitleStyle
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            SubtitlePreview(s)
            Spacer(Modifier.height(10.dp))
            ListRow("Size", value = "${s.sizePercent}%", onClick = {
                vm.subtitle { it.copy(sizePercent = sizes[(sizes.indexOf(it.sizePercent) + 1).mod(sizes.size)]) }
            }, modifier = Modifier.focusKey("st:size"))
            ListRow("Colour", value = colours.firstOrNull { it.first == s.textColor }?.second ?: "White", onClick = {
                vm.subtitle { it.copy(textColor = next(colours, it.textColor)) }
            }, modifier = Modifier.focusKey("st:colour"))
            ListRow("Background", value = name(backgrounds, s.background), onClick = {
                vm.subtitle { it.copy(background = next(backgrounds, it.background)) }
            }, modifier = Modifier.focusKey("st:bg"))
            ListRow("Position", value = "${s.bottomPercent}% from the bottom", onClick = {
                vm.subtitle { it.copy(bottomPercent = positions[(positions.indexOf(it.bottomPercent) + 1).mod(positions.size)]) }
            }, modifier = Modifier.focusKey("st:pos"))
        }
    }
}

@Composable
private fun SubtitlePreview(s: SubtitleStyle) {
    Box(
        Modifier
            .fillMaxWidth(0.82f)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(10.dp))
            .background(AkashColors.Surface),
    ) {
        Image(painterResource(R.drawable.brand_splash), null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        val size = 14.sp * (s.sizePercent / 100f)
        val style = TextStyle(
            fontWeight = FontWeight.SemiBold,
            fontSize = size,
            color = Color(s.textColor),
            shadow = if (s.background == 1) Shadow(Color.Black, blurRadius = 6f) else null,
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = (s.bottomPercent * 2.4f).dp)
                .then(if (s.background == 2) Modifier.background(Color(0xB3000000)).padding(horizontal = 8.dp, vertical = 3.dp) else Modifier),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val bn = "আমি তোমার সাথে আছি।"
            val en = "I am right here with you."
            Text(bn, style = style.copy(fontFamily = familyFor(bn)))
            Text(en, style = style.copy(fontFamily = familyFor(en)))
        }
    }
}

private val rowIds = HomeRowIds.default

private fun LazyListScope.homeRows(vm: SettingsViewModel) {
    item(key = "hrtitle") { SectionTitle("Home rows", "Show or hide rows and change their order. Empty rows always stay hidden.") }
    item(key = "hrrows") {
        val layout by vm.layout.collectAsState()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (id in layout.order.filter { it in rowIds }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ListRow(
                        HomeRowIds.label(id),
                        value = if (id in layout.hidden) "Hidden" else "Shown",
                        onClick = { vm.layout { HomeOrder.toggle(it, id) } },
                        modifier = Modifier.weight(1f).focusKey("hr:$id"),
                    )
                    Spacer(Modifier.width(8.dp))
                    IconTvButton(Icons.Rounded.KeyboardArrowUp, onClick = { vm.layout { HomeOrder.move(it, id, -1) } }, modifier = Modifier.focusKey("hr:$id:up"))
                    Spacer(Modifier.width(6.dp))
                    IconTvButton(Icons.Rounded.KeyboardArrowDown, onClick = { vm.layout { HomeOrder.move(it, id, 1) } }, modifier = Modifier.focusKey("hr:$id:down"))
                }
            }
            Spacer(Modifier.height(6.dp))
            ListRow("Reset to the default order", onClick = { vm.layout { HomeOrder.reset() } }, modifier = Modifier.focusKey("hr:reset"))
        }
    }
}

private fun LazyListScope.library(vm: SettingsViewModel) {
    item(key = "lbtitle") { SectionTitle("Library", "The catalog refreshes every 12 hours and the guide every 6 hours on its own.") }
    item(key = "lbrows") {
        val context = LocalContext.current
        val graph = context.graph
        val status by graph.sync.status.collectAsState()
        val pending by graph.enrichQueue.pending.collectAsState()
        val last by vm.lastSync.collectAsState()
        val counts by vm.counts.collectAsState()
        val note by vm.note.collectAsState()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ListRow(
                "Refresh catalog now",
                sub = if (status.running) "${status.stage}..." else if (last > 0) "Last refresh ${SimpleDateFormat("d MMM, h:mm a", Locale.US).format(Date(last))}" else null,
                onClick = { if (!status.running) vm.refreshCatalog() },
                modifier = Modifier.focusKey("lb:refresh"),
            )
            if (status.running && status.total > 0) ProgressLine(status.done.toFloat() / status.total, Modifier.padding(horizontal = 16.dp))
            ListRow("Refresh TV guide now", onClick = { vm.refreshGuide() }, modifier = Modifier.focusKey("lb:guide"))
            ListRow("Clear caches", sub = "Posters and network answers download again when needed.", onClick = { vm.clearCaches(context) }, modifier = Modifier.focusKey("lb:clear"))
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = AkashColors.Accent, modifier = Modifier.padding(16.dp, 6.dp)) }
            Spacer(Modifier.height(10.dp))
            Text(
                buildString {
                    append("${counts["movies"] ?: 0} movies (${counts["moviesMatched"] ?: 0} matched), ")
                    append("${counts["shows"] ?: 0} series (${counts["showsMatched"] ?: 0} matched), ")
                    append("${counts["channels"] ?: 0} channels, ${counts["programmes"] ?: 0} guide entries.")
                    if (pending > 0) append(" Fetching art and info for $pending titles.")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = AkashColors.TextMuted,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun Account(vm: SettingsViewModel, onAccountChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf(false) }
    Column {
        SectionTitle("Account", "Your account is saved on this device. Leave the fields empty to keep it, or type a new one.")
        Column(Modifier.padding(horizontal = 16.dp)) {
            TvTextField(server, { server = it }, "Server", placeholder = "Saved", keyboardType = KeyboardType.Uri, modifier = Modifier.focusKey("ac:server"))
            Spacer(Modifier.height(12.dp))
            TvTextField(user, { user = it }, "Username", placeholder = "Saved")
            Spacer(Modifier.height(12.dp))
            TvTextField(pass, { pass = it }, "Password", placeholder = "Saved", password = true, imeAction = ImeAction.Done)
            Spacer(Modifier.height(14.dp))
            msg?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = if (ok) AkashColors.Accent else AkashColors.TextSecondary)
                Spacer(Modifier.height(10.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Test", onClick = {
                    msg = "Checking the account..."
                    scope.launch { vm.testAccount(server, user, pass).let { (good, text) -> ok = good; msg = text } }
                })
                TvButton("Save and reload", primary = true, enabled = server.isNotBlank() && user.isNotBlank() && pass.isNotBlank(), onClick = {
                    msg = "Checking the account..."
                    scope.launch {
                        val (good, text) = vm.testAccount(server, user, pass)
                        ok = good
                        msg = text
                        if (good) {
                            vm.saveAccount(server, user, pass)
                            onAccountChanged()
                        }
                    }
                })
            }
        }
    }
}

@Composable
private fun About(vm: SettingsViewModel) {
    val context = LocalContext.current
    val update by vm.updateState.collectAsState()
    val progress by vm.updateProgress.collectAsState()
    Column(Modifier.padding(horizontal = 16.dp)) {
        BrandLogo(height = 44.dp)
        Spacer(Modifier.height(10.dp))
        Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.titleMedium, color = AkashColors.TextPrimary)
        Spacer(Modifier.height(18.dp))
        val available by vm.available.collectAsState()
        if (Updater.enabled) {
            val tag = available
            if (tag != null) {
                Text("Update available: version ${tag.removePrefix("v")}", style = MaterialTheme.typography.titleMedium, color = AkashColors.Progress)
                Spacer(Modifier.height(8.dp))
                TvButton("Install", onClick = { vm.checkUpdate(context) }, primary = true, modifier = Modifier.focusKey("ab:install"))
            } else {
                TvButton("Check for update", onClick = { vm.checkNow() }, modifier = Modifier.focusKey("ab:update"))
            }
            update?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = AkashColors.TextSecondary)
                if (it.startsWith("Downloading")) ProgressLine(progress, Modifier.width(260.dp).padding(top = 6.dp))
            }
            Spacer(Modifier.height(22.dp))
        }
        Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF0D253F)).padding(horizontal = 18.dp, vertical = 14.dp)) {
            Image(painterResource(R.drawable.tmdb_logo), contentDescription = "TMDB")
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "This product uses the TMDB API but is not endorsed or certified by TMDB.",
            style = MaterialTheme.typography.bodyLarge,
            color = AkashColors.TextPrimary,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Ratings marked IMDb come from the IMDb non-commercial datasets. Ratings marked TMDB come from TMDB.",
            style = MaterialTheme.typography.bodyMedium,
            color = AkashColors.TextMuted,
        )
        Spacer(Modifier.height(16.dp))
        ListRow("Licence information", sub = "Fonts: Inter and Noto Sans Bengali, both under the SIL Open Font License.", onClick = {}, modifier = Modifier.focusKey("ab:licence"))
    }
}
