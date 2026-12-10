package com.example.dsatracker.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Person
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R

object ScreenRoutes {
    const val ROUTE_SPLASH = "splash"
    const val ROUTE_ACCOUNT_CREATION = "account_creation"
    const val ROUTE_HOME = "home"
    const val ROUTE_ROADMAP = "roadmap"
    const val ROUTE_PROGRESS = "progress"
    const val ROUTE_BADGES = "badges"
    const val ROUTE_PROFILE = "profile"

    const val ARG_PHASE = "phaseHex"
    const val ARG_TOPIC = "topicHex"
    const val ARG_PROBLEM_ID = "problemId"

    const val ROUTE_ROADMAP_PHASE = "roadmap/phase/{$ARG_PHASE}"
    const val ROUTE_ROADMAP_TOPIC = "roadmap/topic/{$ARG_PHASE}/{$ARG_TOPIC}?$ARG_PROBLEM_ID={$ARG_PROBLEM_ID}"
    const val ROUTE_ROADMAP_PROBLEM = "roadmap/problem/{$ARG_PROBLEM_ID}"

    fun roadmapPhaseRoute(phaseName: String): String =
        "roadmap/phase/${RouteArgCodec.encode(phaseName)}"

    fun roadmapTopicRoute(
        phaseName: String,
        topicName: String,
        highlightProblemId: Long = -1L,
    ): String =
        "roadmap/topic/${RouteArgCodec.encode(phaseName)}/${RouteArgCodec.encode(topicName)}?$ARG_PROBLEM_ID=$highlightProblemId"

    fun roadmapProblemRoute(problemId: Long): String =
        "roadmap/problem/$problemId"

    fun isRoadmapRoute(route: String?): Boolean =
        route == ROUTE_ROADMAP || route?.startsWith("roadmap/") == true
}

enum class MainNavDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    HOME(
        route = ScreenRoutes.ROUTE_HOME,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
        testTag = "nav_item_home",
    ),
    ROADMAP(
        route = ScreenRoutes.ROUTE_ROADMAP,
        labelRes = R.string.nav_roadmap,
        selectedIcon = Icons.AutoMirrored.Filled.ListAlt,
        unselectedIcon = Icons.AutoMirrored.Outlined.ListAlt,
        testTag = "nav_item_roadmap",
    ),
    PROGRESS(
        route = ScreenRoutes.ROUTE_PROGRESS,
        labelRes = R.string.nav_progress,
        selectedIcon = Icons.Filled.Insights,
        unselectedIcon = Icons.Outlined.Insights,
        testTag = "nav_item_progress",
    ),
    BADGES(
        route = ScreenRoutes.ROUTE_BADGES,
        labelRes = R.string.nav_badges,
        selectedIcon = Icons.Filled.EmojiEvents,
        unselectedIcon = Icons.Outlined.EmojiEvents,
        testTag = "nav_item_badges",
    ),
    PROFILE(
        route = ScreenRoutes.ROUTE_PROFILE,
        labelRes = R.string.nav_profile,
        selectedIcon = Icons.Filled.Person,
        unselectedIcon = Icons.Outlined.Person,
        testTag = "nav_item_profile",
    );

    companion object {
        val mainRoutes: Set<String> = entries.map { it.route }.toSet()
    }
}
