package com.ttaweb.podcatch

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ttaweb.podcatch.ui.PodcatchApp
import com.ttaweb.podcatch.ui.theme.PodcatchTheme

class MainActivity : ComponentActivity() {

    private val container: AppContainer get() = (application as PodcatchApplication).container

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* Playback works either way. */ }

    /** A feed URL another app sent us, waiting to be turned into a subscription. */
    private var pendingFeedUrl by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingFeedUrl = feedUrlFrom(intent)

        // Without this the media notification is silently dropped on Android 13+, which
        // costs the lock-screen controls.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        container.playerController.connect()

        setContent {
            PodcatchTheme {
                PodcatchApp(
                    container = container,
                    sharedFeedUrl = pendingFeedUrl,
                    onSharedFeedHandled = { pendingFeedUrl = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        feedUrlFrom(intent)?.let { pendingFeedUrl = it }
    }

    override fun onDestroy() {
        // Releasing the controller does not stop playback: the service keeps the player.
        if (isFinishing) container.playerController.release()
        super.onDestroy()
    }

    /** Pulls a feed URL out of a share or a `podcast://` style link, if there is one. */
    private fun feedUrlFrom(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                ?.trim()
                ?.substringAfterLast(' ')
                ?.takeIf { it.startsWith("http", ignoreCase = true) }

            else -> null
        }
    }
}
