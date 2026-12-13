package com.neodesk.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import com.neodesk.core.designsystem.theme.NeoDeskTheme
import com.neodesk.feature.agent.presentation.OutboxScreen
import com.neodesk.feature.auth.presentation.DisclosureScreen
import com.neodesk.feature.auth.presentation.ManagedConfigErrorScreen
import com.neodesk.feature.auth.presentation.SignInScreen
import com.neodesk.feature.chat.presentation.ChatThreadScreen
import com.neodesk.feature.chat.presentation.ConversationListScreen
import com.neodesk.feature.governance.presentation.ActivityScreen
import com.neodesk.feature.governance.presentation.AuditEntryDetailScreen
import com.neodesk.feature.knowledge.presentation.DocumentViewerScreen
import com.neodesk.feature.knowledge.presentation.IngestionProgressScreen
import com.neodesk.feature.knowledge.presentation.KnowledgeScreen
import com.neodesk.feature.settings.presentation.AboutScreen
import com.neodesk.feature.settings.presentation.DeleteMyDataScreen
import com.neodesk.feature.settings.presentation.OfflineModelScreen
import com.neodesk.feature.settings.presentation.PrivacyScreen
import com.neodesk.feature.settings.presentation.SettingsScreen
import com.neodesk.feature.settings.presentation.SettingsViewModel
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.Serializable
import androidx.hilt.navigation.compose.hiltViewModel

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { false }
        enableEdgeToEdge()
        setContent {
            val settings: SettingsViewModel = hiltViewModel()
            val prefs by settings.prefs.collectAsStateWithLifecycle()
            NeoDeskTheme(dynamicColor = prefs.useDynamicColor) {
                NeoDeskNav()
            }
        }
    }
}

@Serializable data object SignInRoute
@Serializable data object DisclosureRoute
@Serializable data object ChatRoute
@Serializable data class ThreadRoute(val conversationId: String)
@Serializable data object KnowledgeRoute
@Serializable data class ViewerRoute(val documentId: String, val chunk: String = "")
@Serializable data class IngestionRoute(val batchId: String)
@Serializable data object ActivityRoute
@Serializable data class AuditRoute(val auditId: String)
@Serializable data object SettingsRoute
@Serializable data object PrivacyRoute
@Serializable data object OfflineModelRoute
@Serializable data object DeleteRoute
@Serializable data object AboutRoute
@Serializable data object OutboxRoute
@Serializable data object ManagedErrorRoute

@Composable
private fun NeoDeskNav() {
    val nav = rememberNavController()
    val destinations = listOf(ChatRoute to "Chat", KnowledgeRoute to "Knowledge", ActivityRoute to "Activity", SettingsRoute to "Settings")
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    NavigationSuiteScaffold(
        navigationSuiteItems = {
            destinations.forEach { (route, label) ->
                item(
                    selected = false,
                    onClick = {
                        nav.navigate(route) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = {
                        Icon(
                            when (label) {
                                "Chat" -> Icons.AutoMirrored.Outlined.List
                                "Knowledge" -> Icons.Outlined.Search
                                "Activity" -> Icons.Outlined.Info
                                else -> Icons.Outlined.Settings
                            },
                            contentDescription = label,
                        )
                    },
                    label = { Text(label) },
                )
            }
        },
    ) {
        NavHost(navController = nav, startDestination = SignInRoute, modifier = Modifier.padding()) {
            composable<SignInRoute> { SignInScreen(onSignedIn = { nav.navigate(DisclosureRoute) }) }
            composable<DisclosureRoute> {
                val settings: SettingsViewModel = hiltViewModel()
                DisclosureScreen { offline ->
                    settings.acceptDisclosure(offline)
                    nav.navigate(ChatRoute) { popUpTo(SignInRoute) { inclusive = true } }
                }
            }
            composable<ManagedErrorRoute> { ManagedConfigErrorScreen() }
            composable<ChatRoute> {
                ConversationListScreen(
                    onOpen = { nav.navigate(ThreadRoute(it)) },
                    onNew = { nav.navigate(ThreadRoute("new")) },
                )
            }
            composable<ThreadRoute>(
                deepLinks = listOf(navDeepLink<ThreadRoute>(basePath = "neodesk://app/chat")),
            ) { entry ->
                ChatThreadScreen(
                    conversationId = entry.toRoute<ThreadRoute>().conversationId,
                    onStarted = { id -> nav.navigate(ThreadRoute(id)) { popUpTo(ChatRoute) } },
                )
            }
            composable<KnowledgeRoute> { KnowledgeScreen(onOpen = { nav.navigate(ViewerRoute(it)) }) }
            composable<ViewerRoute>(
                deepLinks = listOf(navDeepLink<ViewerRoute>(basePath = "neodesk://app/knowledge/document")),
            ) { entry ->
                val route = entry.toRoute<ViewerRoute>()
                DocumentViewerScreen(route.documentId, route.chunk.ifBlank { null })
            }
            composable<IngestionRoute>(
                deepLinks = listOf(navDeepLink<IngestionRoute>(basePath = "neodesk://app/knowledge/ingestion")),
            ) { IngestionProgressScreen(it.toRoute<IngestionRoute>().batchId) }
            composable<ActivityRoute> { ActivityScreen(onOpen = { id -> nav.navigate(AuditRoute(id)) }) }
            composable<AuditRoute>(
                deepLinks = listOf(navDeepLink<AuditRoute>(basePath = "neodesk://app/activity")),
            ) { AuditEntryDetailScreen(it.toRoute<AuditRoute>().auditId) }
            composable<SettingsRoute> {
                SettingsScreen(
                    onPrivacy = { nav.navigate(PrivacyRoute) },
                    onOfflineModel = { nav.navigate(OfflineModelRoute) },
                    onDelete = { nav.navigate(DeleteRoute) },
                )
            }
            composable<PrivacyRoute> { PrivacyScreen() }
            composable<OfflineModelRoute>(
                deepLinks = listOf(navDeepLink<OfflineModelRoute>(basePath = "neodesk://app/settings/offline-model")),
            ) { OfflineModelScreen() }
            composable<DeleteRoute> { DeleteMyDataScreen {} }
            composable<AboutRoute> { AboutScreen() }
            composable<OutboxRoute>(
                deepLinks = listOf(navDeepLink<OutboxRoute>(basePath = "neodesk://app/agent/outbox")),
            ) { OutboxScreen() }
        }
    }
    }
}
