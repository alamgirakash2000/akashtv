package com.akashtv.player.ui

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.akashtv.player.PlayerController
import com.akashtv.ui.theme.AkashTheme

/** Video at the bottom, every overlay above it. The order here is the stacking order. */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(c: PlayerController) {
    AkashTheme {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        useController = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        c.attachView(this)
                    }
                },
                update = { view ->
                    view.player = c.player
                    view.setKeepContentOnPlayerReset(c.isLive)
                },
                modifier = Modifier.fillMaxSize(),
            )
            val lift = c.controlsVisible || c.nextCard != null
            LaunchedEffect(lift) { c.liftSubtitles(lift) }
            Buffering(c)
            if (c.isLive) {
                LiveBanner(c)
            } else {
                InfoBar(c)
                Controls(c)
                SeekIndicators(c)
            }
            PauseFlash(c)
            PauseScreen(c)
            NextEpisodeCard(c)
            StatsOverlay(c)
            PanelShade(c)
            TracksPanel(c)
            MenuPanel(c)
            GuidePanel(c)
            ResumeDialog(c)
            ReconnectPill(c)
            ToastPill(c)
            ErrorScreen(c)
        }
    }
}
