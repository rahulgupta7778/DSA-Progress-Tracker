package com.example.dsatracker.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.dsatracker.di.AppContainer
import com.example.dsatracker.ui.navigation.DsaTrackerNavHost
import com.example.dsatracker.ui.theme.DsaTrackerTheme

@Composable
fun DsaTrackerApp(
    appContainer: AppContainer,
) {
    val mainViewModel: MainAppViewModel = viewModel(
        factory = MainAppViewModel.factory(
            userRepository = appContainer.userRepository,
            roadmapRepository = appContainer.roadmapRepository,
            progressRepository = appContainer.progressRepository,
            preferencesRepository = appContainer.preferencesRepository,
            syncRepository = appContainer.syncRepository,
        ),
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, appContainer.syncRepository) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> appContainer.syncRepository.onAppForegrounded()
                Lifecycle.Event.ON_STOP -> appContainer.syncRepository.onAppBackgrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            appContainer.syncRepository.onAppBackgrounded()
        }
    }

    val themePreference by mainViewModel.themePreference.collectAsStateWithLifecycle()
    val startupDestination by mainViewModel.startupDestination.collectAsStateWithLifecycle()

    DsaTrackerTheme(themePreference = themePreference) {
        DsaTrackerNavHost(
            appContainer = appContainer,
            startupDestination = startupDestination,
        )
    }
}
