package com.akashtv.ui.start

import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.akashtv.R
import com.akashtv.core.xtream.XtreamCredentials
import com.akashtv.data.sync.SyncStats
import com.akashtv.graph
import com.akashtv.ui.common.BrandLogo
import com.akashtv.ui.common.ProgressLine
import com.akashtv.ui.common.TvButton
import com.akashtv.ui.common.TvTextField
import com.akashtv.ui.common.tryFocus
import com.akashtv.ui.theme.AkashColors
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The branded night sky behind the splash, login and first sync. */
@Composable
fun SkyBackground(dim: Float = 0f, content: @Composable BoxScope.() -> Unit = {}) {
    Box(Modifier.fillMaxSize().background(AkashColors.Navy)) {
        Image(
            painter = painterResource(R.drawable.brand_splash),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        if (dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dim)))
        content()
    }
}

@Composable
fun SplashScreen() {
    SkyBackground {
        BrandLogo(Modifier.align(Alignment.Center), height = 108.dp)
    }
}

/** First-run login: server, username, password and a Test button. */
@Composable
fun LoginScreen(onSignedIn: () -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var ok by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }

    suspend fun test(): Boolean {
        if (server.isBlank() || user.isBlank() || pass.isBlank()) {
            message = "Fill in the server, username and password."
            ok = false
            return false
        }
        busy = true
        message = "Checking the account..."
        val result = runCatching { graph.session.clientFor(XtreamCredentials(server, user, pass)).account() }
        busy = false
        val acc = result.getOrNull()
        return if (acc == null) {
            message = "Could not reach the server. Check the address and try again."
            ok = false
            false
        } else if (!acc.active) {
            message = "The server answered, but this account is not active" + (acc.status?.let { " ($it)" } ?: "") + "."
            ok = false
            false
        } else {
            val until = acc.expiresAt?.takeIf { it > 0 }?.let { SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(it * 1000)) }
            message = buildString {
                append("Account active")
                if (until != null) append(", valid until $until")
                acc.maxConnections?.let { append(", $it connection" + if (it == 1) "" else "s") }
                append(".")
            }
            ok = true
            true
        }
    }

    LaunchedEffect(Unit) { first.tryFocus() }

    SkyBackground(dim = 0.35f) {
        Row(Modifier.fillMaxSize().padding(horizontal = 80.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BrandLogo(height = 64.dp)
                Spacer(Modifier.height(26.dp))
                Text("Sign in", style = MaterialTheme.typography.displaySmall, color = AkashColors.TextPrimary)
                Spacer(Modifier.height(10.dp))
                Text(
                    "Enter the details of your IPTV account. They stay on this device.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = AkashColors.TextSecondary,
                )
            }
            Spacer(Modifier.width(60.dp))
            Column(
                Modifier
                    .width(400.dp)
                    .clip(MaterialTheme.shapes.large)
                    .background(Color(0xCC0B1026))
                    .padding(28.dp),
            ) {
                TvTextField(server, { server = it; ok = false }, "Server", placeholder = "http://example.com:8080", keyboardType = KeyboardType.Uri, focusRequester = first)
                Spacer(Modifier.height(16.dp))
                TvTextField(user, { user = it; ok = false }, "Username")
                Spacer(Modifier.height(16.dp))
                TvTextField(pass, { pass = it; ok = false }, "Password", password = true, imeAction = ImeAction.Done)
                Spacer(Modifier.height(18.dp))
                message?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = if (ok) AkashColors.Accent else AkashColors.TextSecondary)
                    Spacer(Modifier.height(14.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton("Test", onClick = { if (!busy) scope.launch { test() } }, enabled = !busy)
                    TvButton("Sign in", primary = true, enabled = !busy, onClick = {
                        if (!busy) scope.launch {
                            if (test()) {
                                graph.settings.setCredentials(XtreamCredentials(server, user, pass))
                                onSignedIn()
                            }
                        }
                    })
                }
            }
        }
    }
}

/** The branded first sync. Shows each step and moves on to the profiles when done. */
@Composable
fun FirstSyncScreen(onDone: () -> Unit, onChangeAccount: () -> Unit) {
    val graph = LocalContext.current.graph
    val status by graph.sync.status.collectAsState()
    var job by remember { mutableStateOf<Deferred<SyncStats?>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val retry = remember { FocusRequester() }

    LaunchedEffect(attempt) {
        failed = false
        val j = graph.scope.async { graph.sync.catalog() }
        job = j
        // A failed sync must show Retry here and never close the app.
        val stats = try {
            j.await()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e("AkashSync", "first sync failed", t)
            null
        }
        if (stats != null) {
            graph.scope.launch {
                graph.sync.guide()
                graph.sync.meta(force = false)
            }
            onDone()
        } else {
            failed = true
        }
    }
    LaunchedEffect(failed) { if (failed) retry.tryFocus() }

    val steps = listOf("Categories", "Live channels", "Movies", "Series", "Finishing")
    val stageIndex = steps.indexOf(status.stage).let { if (it < 0) 0 else it }
    val target = when {
        status.total > 0 -> (status.done.toFloat() / status.total).coerceIn(0f, 1f) * 0.92f + 0.04f
        else -> 0.03f
    }
    val progress by animateFloatAsState(target, tween(600), label = "sync")

    SkyBackground(dim = 0.25f) {
        Column(
            Modifier.align(Alignment.Center).width(520.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BrandLogo(height = 84.dp)
            Spacer(Modifier.height(34.dp))
            Text(
                if (failed) "Could not load your library" else "Getting your library ready",
                style = MaterialTheme.typography.headlineMedium,
                color = AkashColors.TextPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (failed) status.error ?: "Something went wrong." else "This happens once. Later updates run quietly in the background.",
                style = MaterialTheme.typography.bodyMedium,
                color = AkashColors.TextSecondary,
            )
            Spacer(Modifier.height(26.dp))
            if (!failed) {
                ProgressLine(progress, height = 6.dp, color = AkashColors.Accent)
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    steps.drop(1).forEachIndexed { i, s ->
                        val done = i + 1 < stageIndex
                        val now = i + 1 == stageIndex
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (done) AkashColors.Accent else if (now) Color.White else AkashColors.TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                s,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (now) FontWeight.Bold else FontWeight.Medium),
                                color = if (now || done) AkashColors.TextPrimary else AkashColors.TextMuted,
                            )
                        }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvButton("Try again", onClick = { attempt++ }, primary = true, modifier = Modifier.focusRequester(retry))
                    TvButton("Change account", onClick = onChangeAccount)
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(120.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000)))),
        )
        if (!failed) {
            Text(
                "Movies and series get posters, ratings and trailers over the next half hour.",
                style = MaterialTheme.typography.labelLarge,
                color = AkashColors.TextSecondary,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp),
            )
        }
    }
}
