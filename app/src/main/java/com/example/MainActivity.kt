package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.example.dsatracker.data.remote.SupabaseConfig
import com.example.dsatracker.ui.DsaTrackerApp
import io.github.jan.supabase.auth.handleDeeplinks
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as DsaTrackerApplication).appContainer
        handleSupabaseAuthDeepLink(intent)

        setContent {
            DsaTrackerApp(appContainer = appContainer)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSupabaseAuthDeepLink(intent)
    }

    private fun handleSupabaseAuthDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (!data.scheme.equals(SupabaseConfig.AUTH_REDIRECT_SCHEME, ignoreCase = true)) return

        val appContainer = (application as DsaTrackerApplication).appContainer
        val client = appContainer.supabaseClientProvider.getClientOrNull() ?: return
        runCatching {
            client.handleDeeplinks(intent) {
                lifecycleScope.launch {
                    appContainer.userRepository.onCloudAuthCallbackReceived()
                }
            }
        }
    }
}
