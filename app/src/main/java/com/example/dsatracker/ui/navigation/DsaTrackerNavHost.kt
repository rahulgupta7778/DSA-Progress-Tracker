package com.example.dsatracker.ui.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.dsatracker.di.AppContainer
import com.example.dsatracker.domain.model.BadgeUnlockEvent
import com.example.dsatracker.ui.StartupDestination
import com.example.dsatracker.ui.components.BadgeUnlockToastOverlay
import com.example.dsatracker.ui.screens.badges.BadgesScreen
import com.example.dsatracker.ui.screens.badges.BadgesViewModel
import com.example.dsatracker.ui.screens.dashboard.DashboardScreen
import com.example.dsatracker.ui.screens.dashboard.DashboardViewModel
import com.example.dsatracker.ui.screens.onboarding.AccountCreationScreen
import com.example.dsatracker.ui.screens.onboarding.AccountCreationViewModel
import com.example.dsatracker.ui.screens.profile.ProfileScreen
import com.example.dsatracker.ui.screens.profile.ProfileViewModel
import com.example.dsatracker.ui.screens.progress.ProgressDashboardScreen
import com.example.dsatracker.ui.screens.progress.ProgressDashboardViewModel
import com.example.dsatracker.ui.screens.roadmap.PhaseDetailScreen
import com.example.dsatracker.ui.screens.roadmap.PhaseDetailViewModel
import com.example.dsatracker.ui.screens.roadmap.ProblemDetailScreen
import com.example.dsatracker.ui.screens.roadmap.ProblemDetailViewModel
import com.example.dsatracker.ui.screens.roadmap.RoadmapOverviewScreen
import com.example.dsatracker.ui.screens.roadmap.RoadmapOverviewViewModel
import com.example.dsatracker.ui.screens.roadmap.TopicProblemsScreen
import com.example.dsatracker.ui.screens.roadmap.TopicProblemsViewModel
import com.example.dsatracker.ui.screens.splash.SplashScreen

@Composable
fun DsaTrackerNavHost(
    appContainer: AppContainer,
    startupDestination: StartupDestination,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showMainChrome = currentRoute in MainNavDestination.mainRoutes ||
        ScreenRoutes.isRoadmapRoute(currentRoute)
    val accessRevokedNotice by appContainer.userRepository.accessRevokedNotice
        .collectAsStateWithLifecycle(initialValue = null)
    var activeBadgeUnlock by remember { mutableStateOf<BadgeUnlockEvent?>(null) }

    LaunchedEffect(appContainer.progressRepository) {
        appContainer.progressRepository.badgeUnlocks.collect { event ->
            activeBadgeUnlock = event
        }
    }
    val isPasswordRecoveryPending by appContainer.userRepository.isPasswordRecoveryPending
        .collectAsStateWithLifecycle(initialValue = false)

    LaunchedEffect(accessRevokedNotice, showMainChrome) {
        if (showMainChrome && !accessRevokedNotice.isNullOrBlank()) {
            navController.navigate(ScreenRoutes.ROUTE_ACCOUNT_CREATION) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(isPasswordRecoveryPending, currentRoute) {
        if (isPasswordRecoveryPending &&
            currentRoute != null &&
            currentRoute != ScreenRoutes.ROUTE_ACCOUNT_CREATION
        ) {
            navController.navigate(ScreenRoutes.ROUTE_ACCOUNT_CREATION) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(startupDestination, currentRoute) {
        if (currentRoute == ScreenRoutes.ROUTE_SPLASH) {
            when (startupDestination) {
                StartupDestination.Loading -> Unit
                StartupDestination.Onboarding -> {
                    navController.navigate(ScreenRoutes.ROUTE_ACCOUNT_CREATION) {
                        popUpTo(ScreenRoutes.ROUTE_SPLASH) { inclusive = true }
                        launchSingleTop = true
                    }
                }
                StartupDestination.MainApp -> {
                    navController.navigate(ScreenRoutes.ROUTE_HOME) {
                        popUpTo(ScreenRoutes.ROUTE_SPLASH) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    val onNavigateTab: (MainNavDestination) -> Unit = { destination ->
        if (destination == MainNavDestination.ROADMAP &&
            ScreenRoutes.isRoadmapRoute(currentRoute) &&
            currentRoute != ScreenRoutes.ROUTE_ROADMAP
        ) {
            val poppedToRoadmap = navController.popBackStack(ScreenRoutes.ROUTE_ROADMAP, inclusive = false)
            if (!poppedToRoadmap) {
                navController.navigate(destination.route) {
                    popUpTo(ScreenRoutes.ROUTE_HOME) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        } else if (currentRoute != destination.route) {
            navController.navigate(destination.route) {
                popUpTo(ScreenRoutes.ROUTE_HOME) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = if (showMainChrome) WindowInsets.safeDrawing else WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showMainChrome && !useNavigationRail) {
                    DsaBottomNavBar(
                        currentRoute = currentRoute,
                        onNavigate = onNavigateTab,
                    )
                }
            },
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize()) {
                if (showMainChrome && useNavigationRail) {
                    DsaNavigationRail(
                        currentRoute = currentRoute,
                        onNavigate = onNavigateTab,
                    )
                    VerticalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .then(
                            if (showMainChrome) {
                                Modifier.padding(innerPadding)
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = ScreenRoutes.ROUTE_SPLASH,
                        modifier = Modifier.fillMaxSize(),
                        enterTransition = {
                            val targetRoute = targetState.destination.route
                            val isDetailPush = targetRoute != null &&
                                targetRoute !in MainNavDestination.mainRoutes &&
                                targetRoute != ScreenRoutes.ROUTE_SPLASH &&
                                targetRoute != ScreenRoutes.ROUTE_ACCOUNT_CREATION
                            if (isDetailPush) {
                                fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                                    slideInHorizontally(
                                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                                        initialOffsetX = { it / 5 },
                                    )
                            } else {
                                fadeIn(animationSpec = tween(210, easing = FastOutSlowInEasing)) +
                                    slideInVertically(
                                        animationSpec = tween(210, easing = FastOutSlowInEasing),
                                        initialOffsetY = { it / 32 },
                                    )
                            }
                        },
                        exitTransition = {
                            val targetRoute = targetState.destination.route
                            val isDetailPush = targetRoute != null &&
                                targetRoute !in MainNavDestination.mainRoutes &&
                                targetRoute != ScreenRoutes.ROUTE_SPLASH &&
                                targetRoute != ScreenRoutes.ROUTE_ACCOUNT_CREATION
                            if (isDetailPush) {
                                fadeOut(animationSpec = tween(180)) +
                                    slideOutHorizontally(
                                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                                        targetOffsetX = { -it / 10 },
                                    )
                            } else {
                                fadeOut(animationSpec = tween(150))
                            }
                        },
                        popEnterTransition = {
                            fadeIn(animationSpec = tween(210, easing = FastOutSlowInEasing)) +
                                slideInHorizontally(
                                    animationSpec = tween(230, easing = FastOutSlowInEasing),
                                    initialOffsetX = { -it / 8 },
                                )
                        },
                        popExitTransition = {
                            fadeOut(animationSpec = tween(180)) +
                                slideOutHorizontally(
                                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                                    targetOffsetX = { it / 5 },
                                )
                        },
                    ) {
                    composable(ScreenRoutes.ROUTE_SPLASH) {
                        SplashScreen()
                    }

                    composable(ScreenRoutes.ROUTE_ACCOUNT_CREATION) {
                        val viewModel: AccountCreationViewModel = viewModel(
                            factory = AccountCreationViewModel.factory(appContainer.userRepository),
                        )
                        AccountCreationScreen(
                            viewModel = viewModel,
                            onAccountCreated = {
                                navController.navigate(ScreenRoutes.ROUTE_HOME) {
                                    popUpTo(ScreenRoutes.ROUTE_ACCOUNT_CREATION) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                        )
                    }

                    composable(ScreenRoutes.ROUTE_HOME) {
                        val viewModel: DashboardViewModel = viewModel(
                            factory = DashboardViewModel.factory(
                                userRepository = appContainer.userRepository,
                                progressRepository = appContainer.progressRepository,
                                syncRepository = appContainer.syncRepository,
                                preferencesRepository = appContainer.preferencesRepository,
                                appUpdateChecker = appContainer.appUpdateChecker,
                                roadmapRepository = appContainer.roadmapRepository,
                            ),
                        )
                        DashboardScreen(
                            viewModel = viewModel,
                            onOpenProblemDetail = { problemId ->
                                navController.navigate(ScreenRoutes.roadmapProblemRoute(problemId))
                            },
                        )
                    }

                    composable(ScreenRoutes.ROUTE_ROADMAP) {
                        val viewModel: RoadmapOverviewViewModel = viewModel(
                            factory = RoadmapOverviewViewModel.factory(
                                roadmapRepository = appContainer.roadmapRepository,
                                userRepository = appContainer.userRepository,
                                progressRepository = appContainer.progressRepository,
                            ),
                        )
                        RoadmapOverviewScreen(
                            viewModel = viewModel,
                            onOpenPhase = { phaseName ->
                                navController.navigate(ScreenRoutes.roadmapPhaseRoute(phaseName))
                            },
                            onOpenTopic = { phaseName, topicName ->
                                navController.navigate(
                                    ScreenRoutes.roadmapTopicRoute(
                                        phaseName = phaseName,
                                        topicName = topicName,
                                    ),
                                )
                            },
                            onOpenSearchResult = { problem ->
                                navController.navigate(
                                    ScreenRoutes.roadmapProblemRoute(problem.problemId),
                                )
                            },
                        )
                    }

                    composable(
                        route = ScreenRoutes.ROUTE_ROADMAP_PHASE,
                        arguments = listOf(
                            navArgument(ScreenRoutes.ARG_PHASE) { type = NavType.StringType },
                        ),
                    ) { entry ->
                        val encodedPhase = entry.arguments?.getString(ScreenRoutes.ARG_PHASE).orEmpty()
                        val phaseName = RouteArgCodec.decode(encodedPhase)
                        val viewModel: PhaseDetailViewModel = viewModel(
                            factory = PhaseDetailViewModel.factory(
                                phaseName = phaseName,
                                roadmapRepository = appContainer.roadmapRepository,
                                userRepository = appContainer.userRepository,
                                progressRepository = appContainer.progressRepository,
                            ),
                        )
                        PhaseDetailScreen(
                            phaseName = phaseName,
                            viewModel = viewModel,
                            onNavigateBack = { navController.popBackStack() },
                            onOpenTopic = { selectedPhase, topicName ->
                                navController.navigate(
                                    ScreenRoutes.roadmapTopicRoute(
                                        phaseName = selectedPhase,
                                        topicName = topicName,
                                    ),
                                )
                            },
                            onOpenProblemDetail = { problemId ->
                                navController.navigate(ScreenRoutes.roadmapProblemRoute(problemId))
                            },
                        )
                    }

                    composable(
                        route = ScreenRoutes.ROUTE_ROADMAP_TOPIC,
                        arguments = listOf(
                            navArgument(ScreenRoutes.ARG_PHASE) { type = NavType.StringType },
                            navArgument(ScreenRoutes.ARG_TOPIC) { type = NavType.StringType },
                            navArgument(ScreenRoutes.ARG_PROBLEM_ID) {
                                type = NavType.LongType
                                defaultValue = -1L
                            },
                        ),
                    ) { entry ->
                        val encodedPhase = entry.arguments?.getString(ScreenRoutes.ARG_PHASE).orEmpty()
                        val encodedTopic = entry.arguments?.getString(ScreenRoutes.ARG_TOPIC).orEmpty()
                        val rawHighlightId = entry.arguments?.getLong(ScreenRoutes.ARG_PROBLEM_ID) ?: -1L
                        val phaseName = RouteArgCodec.decode(encodedPhase)
                        val topicName = RouteArgCodec.decode(encodedTopic)
                        val highlightedId = rawHighlightId.takeIf { it > 0L }

                        val viewModel: TopicProblemsViewModel = viewModel(
                            factory = TopicProblemsViewModel.factory(
                                phaseName = phaseName,
                                topicName = topicName,
                                highlightedProblemId = highlightedId,
                                roadmapRepository = appContainer.roadmapRepository,
                                userRepository = appContainer.userRepository,
                                progressRepository = appContainer.progressRepository,
                            ),
                        )
                        TopicProblemsScreen(
                            phaseName = phaseName,
                            topicName = topicName,
                            viewModel = viewModel,
                            onNavigateBack = { navController.popBackStack() },
                            onOpenProblemDetail = { problemId ->
                                navController.navigate(ScreenRoutes.roadmapProblemRoute(problemId))
                            },
                        )
                    }

                    composable(
                        route = ScreenRoutes.ROUTE_ROADMAP_PROBLEM,
                        arguments = listOf(
                            navArgument(ScreenRoutes.ARG_PROBLEM_ID) { type = NavType.LongType },
                        ),
                    ) { entry ->
                        val problemId = entry.arguments?.getLong(ScreenRoutes.ARG_PROBLEM_ID) ?: -1L
                        val viewModel: ProblemDetailViewModel = viewModel(
                            factory = ProblemDetailViewModel.factory(
                                problemId = problemId,
                                roadmapRepository = appContainer.roadmapRepository,
                                userRepository = appContainer.userRepository,
                                progressRepository = appContainer.progressRepository,
                            ),
                        )
                        ProblemDetailScreen(
                            viewModel = viewModel,
                            onNavigateBack = { navController.popBackStack() },
                        )
                    }

                    composable(ScreenRoutes.ROUTE_PROGRESS) {
                        val viewModel: ProgressDashboardViewModel = viewModel(
                            factory = ProgressDashboardViewModel.factory(
                                userRepository = appContainer.userRepository,
                                progressRepository = appContainer.progressRepository,
                            ),
                        )
                        ProgressDashboardScreen(
                            viewModel = viewModel,
                            onOpenPhase = { phaseName ->
                                navController.navigate(ScreenRoutes.roadmapPhaseRoute(phaseName))
                            },
                            onOpenTopic = { phaseName, topicName ->
                                navController.navigate(
                                    ScreenRoutes.roadmapTopicRoute(
                                        phaseName = phaseName,
                                        topicName = topicName,
                                    ),
                                )
                            },
                            onOpenProblem = { problemId ->
                                navController.navigate(ScreenRoutes.roadmapProblemRoute(problemId))
                            },
                        )
                    }

                    composable(ScreenRoutes.ROUTE_BADGES) {
                        val viewModel: BadgesViewModel = viewModel(
                            factory = BadgesViewModel.factory(
                                userRepository = appContainer.userRepository,
                                progressRepository = appContainer.progressRepository,
                            ),
                        )
                        BadgesScreen(
                            viewModel = viewModel,
                            onOpenPhase = { phaseName ->
                                navController.navigate(ScreenRoutes.roadmapPhaseRoute(phaseName))
                            },
                        )
                    }

                    composable(ScreenRoutes.ROUTE_PROFILE) {
                        val viewModel: ProfileViewModel = viewModel(
                            factory = ProfileViewModel.factory(
                                userRepository = appContainer.userRepository,
                                preferencesRepository = appContainer.preferencesRepository,
                                syncRepository = appContainer.syncRepository,
                                backupRepository = appContainer.backupRepository,
                                appUpdateChecker = appContainer.appUpdateChecker,
                            ),
                        )
                        ProfileScreen(
                            viewModel = viewModel,
                            onSignedOut = {
                                navController.navigate(ScreenRoutes.ROUTE_ACCOUNT_CREATION) {
                                    popUpTo(navController.graph.id) { inclusive = true }
                                    launchSingleTop = true
                                }
                            },
                        )
                    }
                    }

                    BadgeUnlockToastOverlay(
                        event = activeBadgeUnlock,
                        onDismiss = { activeBadgeUnlock = null },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}
