package com.akashtv.ui.details

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.akashtv.data.db.TitleEntity
import com.akashtv.graph
import com.akashtv.ui.common.ListRow
import com.akashtv.ui.common.NamePlaceholder
import com.akashtv.ui.common.TvButton
import com.akashtv.ui.common.TvDialog
import com.akashtv.ui.common.TvTextField
import com.akashtv.ui.common.tryFocus
import com.akashtv.ui.images.Images
import com.akashtv.ui.theme.AkashColors
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.util.Locale

/** One choice in the Fix match list, from the stored candidates or from a TMDB search. */
data class MatchChoice(val tmdbId: Long, val name: String, val year: Int?, val poster: String?, val note: String)

/**
 * Fix match: the stored candidates plus a TMDB search. The pick is saved as a user override,
 * which always wins over automatic matching and survives every re-sync.
 */
@Composable
fun FixMatchDialog(title: TitleEntity, onDismiss: () -> Unit, onFixed: (Long) -> Unit) {
    val graph = LocalContext.current.graph
    val scope = rememberCoroutineScope()
    val isTv = title.kind == com.akashtv.data.db.Kind.SERIES
    var stored by remember { mutableStateOf<List<MatchChoice>>(emptyList()) }
    var found by remember { mutableStateOf<List<MatchChoice>?>(null) }
    var query by remember { mutableStateOf(title.providerName.ifBlank { title.name }) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val firstRow = remember { FocusRequester() }
    val searchField = remember { FocusRequester() }

    LaunchedEffect(title.id) {
        stored = graph.library.candidates(title.id).map {
            MatchChoice(it.tmdbId, it.name, it.year, it.poster, "Score ${String.format(Locale.US, "%.0f", it.score * 100)}" + if (it.tmdbId == title.tmdbId) ", current" else "")
        }
        kotlinx.coroutines.android.awaitFrame()
        if (!firstRow.tryFocus()) searchField.tryFocus()
    }

    fun search() {
        if (query.isBlank() || busy) return
        busy = true
        status = "Searching TMDB..."
        scope.launch {
            // The TMDB cache reads the database, so the search must stay off the main thread.
            val r = runCatching { withContext(Dispatchers.IO) { graph.enricher.searchTmdb(query, isTv) } }
                .onFailure { Log.w("AkashFixMatch", "TMDB search failed", it) }
                .getOrNull()
            busy = false
            found = r?.take(12)?.map { MatchChoice(it.id, it.displayTitle, it.year, it.posterPath, if (it.voteCount > 0) "TMDB ${String.format(Locale.US, "%.1f", it.voteAverage)}" else "TMDB") }
            status = when {
                r == null -> "TMDB did not answer. Try again."
                r.isEmpty() -> "No results for that name."
                else -> null
            }
        }
    }

    fun apply(c: MatchChoice) {
        if (busy) return
        busy = true
        status = "Saving ${c.name}..."
        scope.launch {
            // Runs on the app scope so the fix finishes even if the dialog closes.
            val newId = graph.scope.async { graph.enricher.applyUserChoice(title.id, c.tmdbId) }.await()
            busy = false
            onFixed(newId)
        }
    }

    TvDialog(onDismiss = onDismiss, width = 640.dp) {
        Text("Fix match", style = MaterialTheme.typography.headlineMedium, color = AkashColors.TextPrimary)
        Spacer(Modifier.height(4.dp))
        Text(
            "Provider name: ${title.providerName}. Pick the right title. Your choice stays after every refresh.",
            style = MaterialTheme.typography.bodyMedium,
            color = AkashColors.TextSecondary,
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            TvTextField(
                query, { query = it }, "Search TMDB",
                modifier = Modifier.weight(1f),
                imeAction = ImeAction.Search,
                onDone = { search() },
                focusRequester = searchField,
            )
            Spacer(Modifier.width(12.dp))
            TvButton("Search", onClick = { search() }, enabled = !busy)
        }
        status?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, style = MaterialTheme.typography.labelLarge, color = AkashColors.TextMuted)
        }
        Spacer(Modifier.height(10.dp))
        val list = found ?: stored
        Text(
            if (found != null) "Search results" else if (stored.isEmpty()) "No stored candidates. Search above." else "Best candidates",
            style = MaterialTheme.typography.labelLarge,
            color = AkashColors.TextMuted,
        )
        Spacer(Modifier.height(6.dp))
        LazyColumn(Modifier.height(268.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(list, key = { it.tmdbId }) { c ->
                ListRow(
                    label = c.name + (c.year?.let { " ($it)" } ?: ""),
                    sub = c.note,
                    onClick = { apply(c) },
                    modifier = if (c == list.first()) Modifier.focusRequester(firstRow) else Modifier,
                    trailing = {
                        Box(Modifier.padding(start = 10.dp).size(34.dp, 50.dp).clip(RoundedCornerShape(4.dp))) {
                            NamePlaceholder("")
                            Images.posterSmall(c.poster)?.let {
                                AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                        }
                    },
                )
            }
        }
    }
}
