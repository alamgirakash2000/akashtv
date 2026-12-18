package com.akashtv.ui.start

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.akashtv.data.Avatars
import com.akashtv.data.UserRepository
import com.akashtv.data.db.ProfileEntity
import com.akashtv.graph
import com.akashtv.ui.common.Avatar
import com.akashtv.ui.common.BrandLogo
import com.akashtv.ui.common.FocusCard
import com.akashtv.ui.common.tryFocus
import com.akashtv.ui.theme.AkashColors
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

fun avatarColor(p: ProfileEntity): Color = Color(Avatars.colors[p.avatar.mod(Avatars.colors.size)])

/** When the picker may start the last used profile on its own. */
object PickerCountdown {
    const val MS = 3000

    /**
     * Only while nobody has touched the remote, the Add profile tile is not focused and the
     * last used profile still exists.
     */
    fun runs(autoPick: Boolean, keyPressed: Boolean, addFocused: Boolean, lastId: Long?, ids: List<Long>): Boolean =
        autoPick && !keyPressed && !addFocused && lastId != null && lastId in ids
}

/**
 * Who is watching? Shows the profiles and an Add profile tile while there are fewer than 3.
 * The last used profile is picked after 3 seconds unless a key is pressed.
 */
@Composable
fun ProfilePicker(autoPick: Boolean, focusId: Long?, onPicked: () -> Unit, onAdd: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val profiles by graph.users.profiles.collectAsState(initial = emptyList())
    var lastId by remember { mutableStateOf<Long?>(null) }
    var lastLoaded by remember { mutableStateOf(false) }
    var keyPressed by remember { mutableStateOf(false) }
    var addFocused by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf(false) }
    val ring = remember { Animatable(0f) }
    val requesters = remember { HashMap<Long, FocusRequester>() }
    val canAdd = profiles.size < UserRepository.MAX_PROFILES
    val countdown = !picked && PickerCountdown.runs(autoPick, keyPressed, addFocused, lastId, profiles.map { it.id })

    fun pick(id: Long) {
        if (picked) return
        picked = true
        scope.launch {
            com.akashtv.ui.StartRoute.enter(graph, id)
            onPicked()
        }
    }

    LaunchedEffect(Unit) {
        lastId = graph.settings.lastProfileId.first()
        lastLoaded = true
    }
    // First focus: the profile just added, else the last used one, else the first.
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(profiles, lastLoaded) {
        if (placed || !lastLoaded || profiles.isEmpty()) return@LaunchedEffect
        val want = focusId ?: lastId
        repeat(5) {
            awaitFrame()
            val ok = (want?.let { requesters[it] } ?: requesters[profiles.first().id])?.tryFocus() == true
            if (ok) {
                placed = true
                return@LaunchedEffect
            }
        }
    }
    LaunchedEffect(countdown) {
        ring.snapTo(0f)
        val id = lastId
        if (!countdown || id == null) return@LaunchedEffect
        ring.animateTo(1f, tween(PickerCountdown.MS, easing = LinearEasing))
        pick(id)
    }

    SkyBackground(dim = 0.45f) {
        Column(
            Modifier
                .fillMaxSize()
                .onPreviewKeyEvent { keyPressed = true; false },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BrandLogo(height = 40.dp)
            Spacer(Modifier.height(30.dp))
            Text("Who is watching?", style = MaterialTheme.typography.displaySmall, color = AkashColors.TextPrimary)
            Spacer(Modifier.height(40.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                for (p in profiles) {
                    val req = requesters.getOrPut(p.id) { FocusRequester() }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(152.dp)) {
                            if (countdown && p.id == lastId) {
                                Canvas(Modifier.size(150.dp)) {
                                    drawArc(
                                        color = AkashColors.Accent,
                                        startAngle = -90f,
                                        sweepAngle = 360f * ring.value,
                                        useCenter = false,
                                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                                    )
                                }
                            }
                            FocusCard(
                                onClick = { pick(p.id) },
                                modifier = Modifier.focusRequester(req),
                                width = 128.dp,
                                height = 128.dp,
                                shape = CircleShape,
                                focusScale = 1.1f,
                            ) {
                                Avatar(p.name, avatarColor(p), 128.dp)
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(p.name, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = AkashColors.TextPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (countdown && p.id == lastId) "Starting..." else " ",
                            style = MaterialTheme.typography.labelMedium,
                            color = AkashColors.TextMuted,
                        )
                    }
                }
                if (canAdd && profiles.isNotEmpty()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(152.dp)) {
                            FocusCard(
                                onClick = onAdd,
                                modifier = Modifier.onFocusChanged { addFocused = it.hasFocus },
                                width = 128.dp,
                                height = 128.dp,
                                shape = CircleShape,
                                focusScale = 1.1f,
                            ) {
                                Box(
                                    Modifier.fillMaxSize().border(2.dp, Color(0x40FFFFFF), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(60.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("Add profile", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold), color = AkashColors.TextSecondary)
                        Spacer(Modifier.height(4.dp))
                        Text(" ", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

/**
 * Create your profile. Shown after login while no profile exists, and from the Add profile
 * tile. Saving makes the profile and hands back its id.
 */
@Composable
fun CreateProfileScreen(first: Boolean, onCreated: (Long) -> Unit, onCancel: (() -> Unit)?) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    // null until the database answers, so the default colour skips the ones in use.
    val profiles by graph.users.profiles.collectAsState(initial = null)
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }

    SkyBackground(dim = 0.6f) {
        val list = profiles ?: return@SkyBackground
        ProfileEditor(
            title = if (first) "Create your profile" else "Add a profile",
            sub = if (first) "Type your name and pick a colour. You can add up to 3 profiles later."
            else "Each profile has its own history, My List and recommendations.",
            saveLabel = if (first) "Save and start" else "Save",
            otherNames = list.map { it.name },
            initialAvatar = Avatars.firstFree(list.map { it.avatar }),
            note = note,
            onCancel = onCancel,
            onSave = { name, avatar ->
                if (!busy) {
                    busy = true
                    scope.launch {
                        val p = graph.users.create(name, avatar)
                        busy = false
                        if (p != null) onCreated(p.id) else note = "There are already 3 profiles."
                    }
                }
            },
            modifier = Modifier.align(Alignment.Center),
        )
    }
}
