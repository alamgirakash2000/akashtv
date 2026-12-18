package com.akashtv.ui.start

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.akashtv.data.Avatars
import com.akashtv.data.ProfileNames
import com.akashtv.ui.common.Avatar
import com.akashtv.ui.common.FocusCard
import com.akashtv.ui.common.FocusMemory
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.TvButton
import com.akashtv.ui.common.TvTextField
import com.akashtv.ui.search.SearchKeyboard
import com.akashtv.ui.theme.AkashColors
import kotlinx.coroutines.android.awaitFrame

/**
 * Name and colour of a profile. The name is typed on the big on-screen keyboard with the
 * D-pad. OK on the name field opens the system keyboard instead, and the Fire TV phone app
 * can type into it too. Used for the first profile, the Add profile tile and Settings.
 */
@Composable
fun ProfileEditor(
    title: String,
    saveLabel: String,
    otherNames: List<String>,
    onSave: (name: String, avatar: Int) -> Unit,
    modifier: Modifier = Modifier,
    sub: String? = null,
    initialName: String = "",
    initialAvatar: Int = 0,
    note: String? = null,
    onCancel: (() -> Unit)? = null,
    extraButtons: @Composable RowScope.() -> Unit = {},
) {
    var name by remember { mutableStateOf(initialName) }
    var avatar by remember { mutableIntStateOf(initialAvatar.mod(Avatars.colors.size)) }
    var tried by remember { mutableStateOf(false) }
    val problem = ProfileNames.problem(name, otherNames)
    // Own focus memory, so the keys do not mix with the page behind.
    val memory = remember { FocusMemory() }

    if (onCancel != null) BackHandler(onBack = onCancel)

    LaunchedEffect(Unit) {
        // A dialog window needs a few frames before it can take focus.
        repeat(10) {
            awaitFrame()
            if (memory.focus("k:A")) return@LaunchedEffect
        }
    }

    CompositionLocalProvider(LocalFocusMemory provides memory) {
        Column(modifier) {
            Text(title, style = MaterialTheme.typography.headlineLarge, color = AkashColors.TextPrimary)
            if (sub != null) {
                Spacer(Modifier.height(6.dp))
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = AkashColors.TextSecondary)
            }
            Spacer(Modifier.height(22.dp))
            Row {
                SearchKeyboard(
                    onKey = { name = ProfileNames.type(name, it) },
                    onSpace = { name = ProfileNames.space(name) },
                    onDelete = { name = ProfileNames.delete(name) },
                    onClear = { name = "" },
                )
                Spacer(Modifier.width(40.dp))
                Column(Modifier.width(350.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Avatar(name.trim(), Color(Avatars.colors[avatar]), 56.dp)
                        Spacer(Modifier.width(14.dp))
                        TvTextField(
                            value = name,
                            onValueChange = { name = ProfileNames.fromField(it) },
                            label = "Name",
                            placeholder = "Type a name",
                            imeAction = ImeAction.Done,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text("Colour", style = MaterialTheme.typography.labelMedium, color = AkashColors.TextMuted)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Avatars.colors.forEachIndexed { i, c ->
                            FocusCard(
                                onClick = { avatar = i },
                                width = 34.dp,
                                height = 34.dp,
                                shape = CircleShape,
                                focusScale = 1.15f,
                            ) {
                                Box(Modifier.fillMaxSize().background(Color(c)), contentAlignment = Alignment.Center) {
                                    if (i == avatar) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, tint = AkashColors.Navy, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    // Only complain once there is something to complain about.
                    val shown = problem?.takeIf { tried || name.isNotBlank() }
                    Text(shown ?: " ", style = MaterialTheme.typography.bodyMedium, color = AkashColors.Dawn)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton(saveLabel, primary = true, onClick = {
                            tried = true
                            if (problem == null) onSave(ProfileNames.clean(name), avatar)
                        })
                        if (onCancel != null) TvButton("Cancel", onClick = onCancel)
                        extraButtons()
                    }
                    if (note != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(note, style = MaterialTheme.typography.bodySmall, color = AkashColors.TextMuted)
                    }
                }
            }
        }
    }
}
