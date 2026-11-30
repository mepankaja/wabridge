package com.nxthub.wabridge.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.nxthub.wabridge.presentation.broadcast.BroadcastScreen
import com.nxthub.wabridge.presentation.broadcast.QueueScreen
import com.nxthub.wabridge.presentation.contacts.ContactEditScreen
import com.nxthub.wabridge.presentation.contacts.ContactsScreen
import com.nxthub.wabridge.presentation.contacts.ImportScreen
import com.nxthub.wabridge.presentation.dashboard.HomeScreen
import com.nxthub.wabridge.presentation.groups.GroupAddMembersScreen
import com.nxthub.wabridge.presentation.groups.GroupDetailScreen
import com.nxthub.wabridge.presentation.groups.GroupEditScreen
import com.nxthub.wabridge.presentation.groups.GroupsScreen
import com.nxthub.wabridge.presentation.history.HistoryScreen
import com.nxthub.wabridge.presentation.settings.SettingsScreen
import com.nxthub.wabridge.presentation.templates.TemplateEditScreen
import com.nxthub.wabridge.presentation.templates.TemplatesScreen

object Routes {
    const val HOME = "home"
    const val CONTACTS = "contacts"
    const val GROUPS = "groups"
    const val BROADCAST = "broadcast"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val IMPORT = "import"
    const val TEMPLATES = "templates"

    const val CONTACT_EDIT = "contact_edit/{id}"
    const val GROUP_EDIT = "group_edit/{id}"
    const val GROUP_DETAIL = "group/{id}"
    const val GROUP_ADD = "group_add/{id}"
    const val QUEUE = "queue/{id}"
    const val DRAFT = "draft/{id}"
    const val TEMPLATE_EDIT = "template_edit/{id}"

    fun contactEdit(id: Long?) = "contact_edit/${id ?: -1L}"
    fun groupEdit(id: Long?) = "group_edit/${id ?: -1L}"
    fun groupDetail(id: Long) = "group/$id"
    fun groupAdd(id: Long) = "group_add/$id"
    fun queue(id: Long) = "queue/$id"
    fun draft(id: Long) = "draft/$id"
    fun templateEdit(id: Long?) = "template_edit/${id ?: -1L}"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab(Routes.HOME, "Home", Icons.Filled.Home),
    Tab(Routes.CONTACTS, "Contacts", Icons.Filled.Contacts),
    Tab(Routes.GROUPS, "Groups", Icons.Filled.Groups),
    Tab(Routes.BROADCAST, "Broadcast", Icons.Filled.Campaign),
    Tab(Routes.HISTORY, "History", Icons.Filled.History)
)

fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun AppRoot(launchCampaign: Long?, onLaunchConsumed: () -> Unit, onLogout: () -> Unit) {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val backEntry by nav.currentBackStackEntryAsState()
    val route = backEntry?.destination?.route
    val showBar = TABS.any { it.route == route }

    LaunchedEffect(launchCampaign) {
        if (launchCampaign != null) {
            nav.navigate(Routes.queue(launchCampaign))
            onLaunchConsumed()
        }
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (showBar) {
                NavigationBar(containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)) {
                    TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = { if (route != tab.route) nav.navigateTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(padding),
            enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(220)) { it / 14 } },
            exitTransition = { fadeOut(tween(160)) },
            popEnterTransition = { fadeIn(tween(220)) },
            popExitTransition = { fadeOut(tween(160)) + slideOutHorizontallyCompat() }
        ) {
            composable(Routes.HOME) { HomeScreen(nav) }
            composable(Routes.CONTACTS) { ContactsScreen(nav, snackbar) }
            composable(Routes.GROUPS) { GroupsScreen(nav) }
            composable(Routes.BROADCAST) { BroadcastScreen(nav, snackbar, draftId = null) }
            composable(Routes.HISTORY) { HistoryScreen(nav, snackbar) }
            composable(Routes.SETTINGS) { SettingsScreen(nav, snackbar, onLogout) }
            composable(Routes.IMPORT) { ImportScreen(nav, snackbar) }
            composable(Routes.TEMPLATES) { TemplatesScreen(nav) }

            composable(Routes.CONTACT_EDIT, listOf(navArgument("id") { type = NavType.LongType })) {
                ContactEditScreen(nav, snackbar, it.arguments?.getLong("id") ?: -1L)
            }
            composable(Routes.GROUP_EDIT, listOf(navArgument("id") { type = NavType.LongType })) {
                GroupEditScreen(nav, it.arguments?.getLong("id") ?: -1L)
            }
            composable(Routes.GROUP_DETAIL, listOf(navArgument("id") { type = NavType.LongType })) {
                GroupDetailScreen(nav, snackbar, it.arguments?.getLong("id") ?: -1L)
            }
            composable(Routes.GROUP_ADD, listOf(navArgument("id") { type = NavType.LongType })) {
                GroupAddMembersScreen(nav, it.arguments?.getLong("id") ?: -1L)
            }
            composable(Routes.QUEUE, listOf(navArgument("id") { type = NavType.LongType })) {
                QueueScreen(nav, snackbar, it.arguments?.getLong("id") ?: -1L)
            }
            composable(Routes.DRAFT, listOf(navArgument("id") { type = NavType.LongType })) {
                BroadcastScreen(nav, snackbar, draftId = it.arguments?.getLong("id"))
            }
            composable(Routes.TEMPLATE_EDIT, listOf(navArgument("id") { type = NavType.LongType })) {
                TemplateEditScreen(nav, snackbar, it.arguments?.getLong("id") ?: -1L)
            }
        }
    }
}

private fun slideOutHorizontallyCompat() = androidx.compose.animation.slideOutHorizontally(tween(160)) { it / 14 }
