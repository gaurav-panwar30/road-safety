package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AltRoute
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.filled.AddAlert
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.outlined.AddAlert
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.auth.AuthScreen
import com.example.core.configureAppCheck
import com.example.data.SmartRoadRepository
import com.example.ui.screens.AiAndIotHubScreen
import com.example.ui.screens.AuthorityControlRoomScreen
import com.example.ui.screens.ExploreRoutesScreen
import com.example.ui.screens.MyReportsScreen
import com.example.ui.screens.ReportHazardScreen
import com.example.ui.theme.SmartRoadTheme
import com.example.viewmodel.AiSensorViewModel
import com.example.viewmodel.AuthorityViewModel
import com.example.viewmodel.NavigationViewModel
import com.example.viewmodel.ReportsViewModel
import com.example.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

sealed class SmartRoadRoute(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    data object Explore : SmartRoadRoute("explore", "Explore", Icons.AutoMirrored.Filled.AltRoute, Icons.AutoMirrored.Outlined.AltRoute)
    data object Report : SmartRoadRoute("report", "Report", Icons.Filled.AddAlert, Icons.Outlined.AddAlert)
    data object MyReports : SmartRoadRoute("my_reports", "Reports", Icons.AutoMirrored.Filled.ListAlt, Icons.AutoMirrored.Outlined.ListAlt)
    data object Authority : SmartRoadRoute("authority", "Control", Icons.Filled.AdminPanelSettings, Icons.Outlined.AdminPanelSettings)
    data object AiIot : SmartRoadRoute("ai_iot", "AI & IoT", Icons.Filled.AutoAwesome, Icons.Outlined.AutoAwesome)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check with launch intent before rendering UI or creating ViewModels
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            SmartRoadTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppContent()
                }
            }
        }
    }
}

@Composable
fun AppContent() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var exploreAsGuest by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser != null) {
                exploreAsGuest = false
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    when {
        user != null -> {
            key(user.uid) {
                SmartRoadAuthenticatedApp(currentUserId = user.uid)
            }
        }
        exploreAsGuest -> {
            BackHandler { exploreAsGuest = false }
            SmartRoadGuestMapApp(onRequestSignIn = { exploreAsGuest = false })
        }
        else -> {
            AuthScreen(
                onAuthSuccess = {
                    exploreAsGuest = false
                    currentUser = Firebase.auth.currentUser
                },
                onExploreAsGuest = { exploreAsGuest = true }
            )
        }
    }
}

@Composable
fun SmartRoadGuestMapApp(onRequestSignIn: () -> Unit) {
    val guestNavViewModel: NavigationViewModel = viewModel(
        key = "guest_map",
        factory = viewModelFactory {
            initializer { NavigationViewModel(repository = null, currentUserId = null) }
        }
    )
    Scaffold(contentWindowInsets = WindowInsets.safeDrawing) { innerPadding ->
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ExploreRoutesScreen(
                navViewModel = guestNavViewModel,
                reportsViewModel = null,
                onNavigateToReport = onRequestSignIn,
                onRequestSignIn = onRequestSignIn
            )
        }
    }
}

@Composable
fun SmartRoadAuthenticatedApp(currentUserId: String) {
    val navController = rememberNavController()
    val tabs = remember {
        listOf(
            SmartRoadRoute.Explore,
            SmartRoadRoute.Report,
            SmartRoadRoute.MyReports,
            SmartRoadRoute.Authority,
            SmartRoadRoute.AiIot
        )
    }

    val factory = remember(currentUserId) {
        viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val repo = SmartRoadRepository(FirebaseFirestore.getInstance(dbId))
                NavigationViewModel(repo, currentUserId)
            }
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val repo = SmartRoadRepository(FirebaseFirestore.getInstance(dbId))
                ReportsViewModel(repo, currentUserId)
            }
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val repo = SmartRoadRepository(FirebaseFirestore.getInstance(dbId))
                AuthorityViewModel(repo, currentUserId)
            }
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val repo = SmartRoadRepository(FirebaseFirestore.getInstance(dbId))
                AiSensorViewModel(repo, currentUserId)
            }
        }
    }

    val navViewModel: NavigationViewModel = viewModel(key = currentUserId, factory = factory)
    val reportsViewModel: ReportsViewModel = viewModel(key = currentUserId, factory = factory)
    val authorityViewModel: AuthorityViewModel = viewModel(key = currentUserId, factory = factory)
    val aiSensorViewModel: AiSensorViewModel = viewModel(key = currentUserId, factory = factory)

    LaunchedEffect(currentUserId) {
        val user = Firebase.auth.currentUser
        if (user != null) {
            val dbId = navController.context.getString(R.string.firestore_database_id)
            SmartRoadRepository(FirebaseFirestore.getInstance(dbId)).ensureUserProfile(user)
        }
    }

    val isAuthority by authorityViewModel.isAuthority.collectAsStateWithLifecycle()
    val notificationsState by reportsViewModel.notificationsState.collectAsStateWithLifecycle()
    val unreadNotifications = (notificationsState as? UiState.Success)?.data?.count { !it.read } ?: 0

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: SmartRoadRoute.Explore.route

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    if (tab == SmartRoadRoute.AiIot && unreadNotifications > 0) {
                                        BadgedBox(badge = { Badge { Text("$unreadNotifications") } }) {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail {
                        tabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(tab.route) },
                                icon = {
                                    if (tab == SmartRoadRoute.AiIot && unreadNotifications > 0) {
                                        BadgedBox(badge = { Badge { Text("$unreadNotifications") } }) {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        }
                                    } else {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    }
                                },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = SmartRoadRoute.Explore.route,
                    modifier = Modifier.weight(1f)
                ) {
                    composable(SmartRoadRoute.Explore.route) {
                        ExploreRoutesScreen(
                            navViewModel = navViewModel,
                            reportsViewModel = reportsViewModel,
                            onNavigateToReport = { navigateToTab(SmartRoadRoute.Report.route) }
                        )
                    }
                    composable(SmartRoadRoute.Report.route) {
                        ReportHazardScreen(
                            reportsViewModel = reportsViewModel,
                            aiSensorViewModel = aiSensorViewModel,
                            onOpenMyReports = { navigateToTab(SmartRoadRoute.MyReports.route) }
                        )
                    }
                    composable(SmartRoadRoute.MyReports.route) {
                        MyReportsScreen(reportsViewModel = reportsViewModel)
                    }
                    composable(SmartRoadRoute.Authority.route) {
                        AuthorityControlRoomScreen(authorityViewModel = authorityViewModel)
                    }
                    composable(SmartRoadRoute.AiIot.route) {
                        AiAndIotHubScreen(
                            aiSensorViewModel = aiSensorViewModel,
                            reportsViewModel = reportsViewModel,
                            isAuthority = isAuthority,
                            onNavigateToReport = { navigateToTab(SmartRoadRoute.Report.route) }
                        )
                    }
                }
            }
        }
    }
}
