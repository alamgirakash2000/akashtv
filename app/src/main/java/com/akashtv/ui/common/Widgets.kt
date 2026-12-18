package com.akashtv.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.akashtv.R
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.familyFor

private val Pill = RoundedCornerShape(50)

/** Pill button. White when focused, like Netflix. */
@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
    onFocus: (() -> Unit)? = null,
    compact: Boolean = false,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocus?.invoke() },
        shape = ClickableSurfaceDefaults.shape(Pill),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        border = ClickableSurfaceDefaults.border(),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) Color(0x33FFFFFF) else Color(0x1FFFFFFF),
            contentColor = AkashColors.TextPrimary,
            focusedContainerColor = Color.White,
            focusedContentColor = AkashColors.Navy,
            pressedContainerColor = Color(0xFFE6E6E6),
            pressedContentColor = AkashColors.Navy,
            disabledContainerColor = Color(0x10FFFFFF),
            disabledContentColor = AkashColors.TextMuted,
        ),
    ) {
        Row(
            Modifier.padding(horizontal = if (compact) 14.dp else 20.dp, vertical = if (compact) 8.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(if (compact) 18.dp else 22.dp))
                if (text.isNotEmpty()) Spacer(Modifier.width(8.dp))
            }
            if (text.isNotEmpty()) {
                Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
            }
        }
    }
}

/** Round icon-only button, for Like, Dislike and the menu. */
@Composable
fun IconTvButton(icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier, selected: Boolean = false, onFocus: (() -> Unit)? = null) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(44.dp).onFocusChanged { if (it.isFocused) onFocus?.invoke() },
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) AkashColors.Accent.copy(alpha = 0.35f) else Color(0x1FFFFFFF),
            contentColor = if (selected) AkashColors.Accent else AkashColors.TextPrimary,
            focusedContainerColor = Color.White,
            focusedContentColor = AkashColors.Navy,
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
        }
    }
}

/** Small selectable chip for filters, seasons and sort. */
@Composable
fun TvChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocus: (() -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.onFocusChanged { if (it.isFocused) onFocus?.invoke() },
        shape = ClickableSurfaceDefaults.shape(Pill),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        border = ClickableSurfaceDefaults.border(
            border = if (selected) Border(BorderStroke(1.5.dp, AkashColors.Accent), shape = Pill) else Border.None,
            focusedBorder = Border.None,
        ),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) AkashColors.Accent.copy(alpha = 0.18f) else Color(0x14FFFFFF),
            contentColor = if (selected) AkashColors.TextPrimary else AkashColors.TextSecondary,
            focusedContainerColor = Color.White,
            focusedContentColor = AkashColors.Navy,
        ),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(text, style = MaterialTheme.typography.labelLarge.copy(fontFamily = familyFor(text)), maxLines = 1)
        }
    }
}

/** A list row with a label on the left and an optional value on the right. */
@Composable
fun ListRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    sub: String? = null,
    selected: Boolean = false,
    icon: ImageVector? = null,
    onFocus: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) onFocus?.invoke() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0x1AFFFFFF) else Color.Transparent,
            contentColor = if (selected) AkashColors.TextPrimary else AkashColors.TextSecondary,
            focusedContainerColor = Color.White,
            focusedContentColor = AkashColors.Navy,
        ),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall.copy(fontFamily = familyFor(label)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub != null) {
                    Text(sub, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }
            if (value != null) {
                Spacer(Modifier.width(12.dp))
                Text(value, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            trailing?.invoke()
        }
    }
}

/** "IMDb 7.8" badge in the IMDb yellow. */
@Composable
fun ImdbBadge(rating: Double, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.clip(RoundedCornerShape(3.dp)).background(AkashColors.Imdb).padding(horizontal = 5.dp, vertical = 1.dp)) {
            Text("IMDb", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold), color = Color.Black)
        }
        Spacer(Modifier.width(6.dp))
        Text(String.format(java.util.Locale.US, "%.1f", rating), style = MaterialTheme.typography.labelLarge, color = AkashColors.TextPrimary)
    }
}

/** A row of small facts separated by dots: year, runtime, rating and so on. */
@Composable
fun MetaRow(parts: List<String>, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        var first = true
        if (leading != null) {
            leading()
            first = false
        }
        for (p in parts) {
            if (!first) Text("  ·  ", style = MaterialTheme.typography.labelLarge, color = AkashColors.TextMuted)
            first = false
            Text(p, style = MaterialTheme.typography.labelLarge.copy(fontFamily = familyFor(p)), color = AkashColors.TextSecondary, maxLines = 1)
        }
    }
}

@Composable
fun BrandLogo(modifier: Modifier = Modifier, height: Dp = 28.dp) {
    Image(
        painter = painterResource(R.drawable.brand_logo),
        contentDescription = "AkashTV",
        contentScale = ContentScale.Fit,
        modifier = modifier.height(height).width(height * 4.08f),
    )
}

/** Full screen dialog with a dark backdrop. Back closes it. */
@Composable
fun TvDialog(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = 560.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler(onBack = onDismiss)
        Box(Modifier.fillMaxSize().background(Color(0xB3000000)), contentAlignment = Alignment.Center) {
            Column(
                modifier
                    .widthIn(max = width)
                    .clip(RoundedCornerShape(18.dp))
                    .background(AkashColors.Surface)
                    .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(18.dp))
                    .padding(26.dp),
                content = content,
            )
        }
    }
}

/**
 * Text input that works with the D-pad. Focus lands on a plain surface, so Up and Down move
 * between fields like any other item. OK starts editing and opens the system keyboard (the
 * Fire TV phone app can type into it too). Enter or the keyboard's Next key ends editing and
 * moves on. Back ends editing and stays.
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    focusRequester: FocusRequester = remember { FocusRequester() },
) {
    var editing by remember { mutableStateOf(false) }
    // -1 nothing to do, 0 stay on the field, 1 move to the next field, 2 done
    var after by remember { mutableStateOf(-1) }
    val fieldRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    fun finish(next: Int) {
        keyboard?.hide()
        after = next
        editing = false
    }

    LaunchedEffect(editing) {
        kotlinx.coroutines.android.awaitFrame()
        if (editing) {
            fieldRequester.tryFocus()
            keyboard?.show()
        } else if (after != -1) {
            focusRequester.tryFocus()
            when (after) {
                1 -> focusManager.moveFocus(FocusDirection.Down)
                2 -> onDone()
            }
            after = -1
        }
    }

    val shape = RoundedCornerShape(10.dp)
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = AkashColors.TextMuted)
        Spacer(Modifier.height(6.dp))
        if (!editing) {
            Surface(
                onClick = { editing = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).focusRequester(focusRequester),
                shape = ClickableSurfaceDefaults.shape(shape),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
                border = ClickableSurfaceDefaults.border(
                    border = Border(BorderStroke(1.dp, Color(0x22FFFFFF)), shape = shape),
                    focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = shape),
                ),
                glow = ClickableSurfaceDefaults.glow(),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color(0x12FFFFFF),
                    focusedContainerColor = Color(0x26FFFFFF),
                    contentColor = AkashColors.TextPrimary,
                    focusedContentColor = AkashColors.TextPrimary,
                ),
            ) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), contentAlignment = Alignment.CenterStart) {
                    val shown = if (password) "•".repeat(value.length) else value
                    Text(
                        shown.ifEmpty { placeholder },
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = familyFor(shown)),
                        color = if (shown.isEmpty()) AkashColors.TextMuted else AkashColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium.copy(color = AkashColors.TextPrimary, fontFamily = familyFor(value)),
                cursorBrush = SolidColor(AkashColors.Accent),
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (password) KeyboardType.Password else keyboardType,
                    imeAction = imeAction,
                    autoCorrectEnabled = false,
                ),
                keyboardActions = KeyboardActions(
                    onNext = { finish(1) },
                    onDone = { finish(2) },
                    onSearch = { finish(2) },
                    onGo = { finish(2) },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(fieldRequester)
                    .onPreviewKeyEvent { e ->
                        when {
                            !e.isDown() -> false
                            e.isBack() -> { finish(0); true }
                            e.key == Key.DirectionDown -> { finish(1); true }
                            e.key == Key.DirectionUp -> { finish(0); true }
                            else -> false
                        }
                    },
                decorationBox = { inner ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clip(shape)
                            .background(Color(0x26FFFFFF))
                            .border(2.dp, AkashColors.Accent, shape)
                            .padding(PaddingValues(horizontal = 16.dp, vertical = 13.dp)),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(placeholder, style = MaterialTheme.typography.titleMedium, color = AkashColors.TextMuted)
                        }
                        inner()
                    }
                },
            )
        }
    }
}

/** Small round avatar with the first letter of the name. */
@Composable
fun Avatar(name: String, color: Color, size: Dp, modifier: Modifier = Modifier, ring: Boolean = false) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(color)
            .then(if (ring) Modifier.border(2.dp, Color.White, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.take(1).uppercase(),
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.42f).let { androidx.compose.ui.unit.TextUnit(it, androidx.compose.ui.unit.TextUnitType.Sp) }),
            color = AkashColors.Navy,
        )
    }
}

/** Centered message for empty screens. */
@Composable
fun EmptyMessage(title: String, sub: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = AkashColors.TextPrimary)
        if (sub != null) {
            Spacer(Modifier.height(8.dp))
            Text(sub, style = MaterialTheme.typography.bodyMedium, color = AkashColors.TextMuted)
        }
    }
}

/** Runs [block] once after the first frame of a screen. */
@Composable
fun AfterFirstFrame(block: () -> Unit) {
    LaunchedEffect(Unit) {
        kotlinx.coroutines.android.awaitFrame()
        block()
    }
}
