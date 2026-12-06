package com.example.dsatracker.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dsatracker.domain.model.SyncTrigger
import com.example.dsatracker.domain.model.ThemePreference
import com.example.dsatracker.domain.repository.PreferencesRepository
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.SyncRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface StartupDestination {
    data object Loading : StartupDestination
    data object Onboarding : StartupDestination
    data object MainApp : StartupDestination
}

class MainAppViewModel(
    private val userRepository: UserRepository,
    private val roadmapRepository: RoadmapRepository,
    private val progressRepository: ProgressRepository,
    preferencesRepository: PreferencesRepository,
    private val syncRepository: SyncRepository? = null,
) : ViewModel() {

    val themePreference: StateFlow<ThemePreference> = preferencesRepository.themePreference
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ThemePreference.SYSTEM,
        )

    private val _startupDestination = MutableStateFlow<StartupDestination>(StartupDestination.Loading)
    val startupDestination: StateFlow<StartupDestination> = _startupDestination.asStateFlow()

    init {
        bootstrapApp()
    }

    private fun bootstrapApp() {
        viewModelScope.launch {
            val startMillis = System.currentTimeMillis()
            // Check bundled versioned roadmap asset safely without blocking startup on error
            runCatching { roadmapRepository.initializeRoadmapAssetIfNeeded() }
            // Gracefully restore persisted Supabase session if configured & reachable; offline Room stays intact
            runCatching { userRepository.restoreCloudSessionIfAvailable() }
            val existingUser = runCatching { userRepository.getActiveUserOnce() }.getOrNull()
            if (existingUser != null) {
                runCatching { progressRepository.ensureInitialProgressForUser(existingUser.userId) }
                if (existingUser.isCloudLinked) {
                    // Non-blocking background sync: startup never stalls on network availability
                    runCatching { syncRepository?.requestBackgroundSync(SyncTrigger.APP_START) }
                }
            }

            val elapsed = System.currentTimeMillis() - startMillis
            val remainingSplashMillis = (MIN_SPLASH_DURATION_MS - elapsed).coerceAtLeast(0L)
            if (remainingSplashMillis > 0L) {
                delay(remainingSplashMillis)
            }

            _startupDestination.value = if (existingUser != null) {
                StartupDestination.MainApp
            } else {
                StartupDestination.Onboarding
            }
        }
    }

    companion object {
        private const val MIN_SPLASH_DURATION_MS = 1_000L

        fun factory(
            userRepository: UserRepository,
            roadmapRepository: RoadmapRepository,
            progressRepository: ProgressRepository,
            preferencesRepository: PreferencesRepository,
            syncRepository: SyncRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainAppViewModel(
                    userRepository = userRepository,
                    roadmapRepository = roadmapRepository,
                    progressRepository = progressRepository,
                    preferencesRepository = preferencesRepository,
                    syncRepository = syncRepository,
                ) as T
            }
        }
    }
}
