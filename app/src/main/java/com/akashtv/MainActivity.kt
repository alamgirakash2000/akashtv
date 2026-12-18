package com.akashtv

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.akashtv.ui.AppRoot
import com.akashtv.ui.common.Play
import com.akashtv.ui.search.DeepLink
import com.akashtv.ui.theme.AkashTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        readSearch(intent)
        setContent {
            AkashTheme { AppRoot() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readSearch(intent)
    }

    override fun onResume() {
        super.onResume()
        Play.playerOpen = false
    }

    /** Fire TV search and akashtv://search?q=... links open the Search page with the words typed in. */
    private fun readSearch(intent: Intent?) {
        val q = when (intent?.action) {
            Intent.ACTION_SEARCH -> intent.getStringExtra(SearchManager.QUERY)
            Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme == "akashtv" && it.host == "search" }?.getQueryParameter("q")
            else -> null
        }
        if (!q.isNullOrBlank()) DeepLink.query.value = q
    }
}
