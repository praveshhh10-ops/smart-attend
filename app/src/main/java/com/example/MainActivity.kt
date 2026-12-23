package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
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
import com.example.data.AttendanceRepository
import com.example.data.UiState
import com.example.data.WorkspaceMode
import com.example.data.authStateFlow
import com.example.data.signOutUser
import com.example.ui.AttendProViewModel
import com.example.ui.components.AttendProBottomBar
import com.example.ui.components.AttendProTab
import com.example.ui.components.AttendProTopAppBar
import com.example.ui.components.NotificationsBottomSheet
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.LeaderboardScreen
import com.example.ui.screens.MarkAttendanceScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ReportsAnalyticsScreen
import com.example.ui.screens.StudentsScreen
import com.example.ui.screens.WelcomeAuthScreen
import com.example.ui.theme.AttendProTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AttendProTheme {
                AttendProRoot()
            }
        }
    }
}

@Composable
private fun AttendProRoot() {
    val auth = remember { Firebase.auth }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        WelcomeAuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            val viewModel: AttendProViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        AttendProViewModel(
                            repository = AttendanceRepository(db),
                            currentUserId = user.uid,
                            authDisplayName = user.displayName ?: "Priya Nair",
                            authEmail = user.email.orEmpty()
                        )
                    }
                }
            )
            AttendProMainShell(viewModel = viewModel)
        }
    }
}

@Composable
private fun AttendProMainShell(viewModel: AttendProViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: AttendProTab.HOME.route

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val studentsState by viewModel.studentsState.collectAsStateWithLifecycle()
    val auditLogsState by viewModel.auditLogsState.collectAsStateWithLifecycle()
    val unreadCount by viewModel.unreadNotificationCount.collectAsStateWithLifecycle()
    val dashboardMetrics by viewModel.dashboardMetrics.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedClassFilter by viewModel.selectedClassFilter.collectAsStateWithLifecycle()
    val markState by viewModel.markState.collectAsStateWithLifecycle()
    val selectedReportPeriod by viewModel.selectedReportPeriod.collectAsStateWithLifecycle()
    val reportStats by viewModel.reportStats.collectAsStateWithLifecycle()
    val exportStatus by viewModel.exportStatus.collectAsStateWithLifecycle()
    val userMessage by viewModel.userMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showNotificationsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(userMessage) {
        userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val profile = (profileState as? UiState.Success)?.data
    val students = (studentsState as? UiState.Success)?.data.orEmpty()
    val auditLogs = (auditLogsState as? UiState.Success)?.data.orEmpty()

    val navigateToTab: (AttendProTab) -> Unit = { tab ->
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            AttendProTopAppBar(
                schoolName = profile?.schoolName ?: "Oakridge High School",
                workspaceMode = profile?.resolvedMode() ?: WorkspaceMode.TEACHER,
                unreadCount = unreadCount,
                onToggleRole = viewModel::toggleWorkspaceMode,
                onNotificationsClick = { showNotificationsSheet = true }
            )
        },
        bottomBar = {
            AttendProBottomBar(
                currentRoute = currentRoute,
                onTabSelected = navigateToTab
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isInitialError = studentsState is UiState.Error
            val isInitialLoading = studentsState is UiState.Loading && students.isEmpty()

            if (isInitialLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (isInitialError) {
                val msg = (studentsState as UiState.Error).message
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            } else {
                NavHost(
                    navController = navController,
                    startDestination = AttendProTab.HOME.route,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(AttendProTab.HOME.route) {
                        HomeDashboardScreen(
                            profile = profile,
                            metrics = dashboardMetrics,
                            students = students,
                            recentLogs = auditLogs,
                            onQuickMarkRoll = { navigateToTab(AttendProTab.ATTENDANCE) },
                            onQuickStudents = { navigateToTab(AttendProTab.STUDENTS) },
                            onQuickReports = { navigateToTab(AttendProTab.REPORTS) },
                            onOpenLeaderboard = { navController.navigate("leaderboard") }
                        )
                    }
                    composable("leaderboard") {
                        LeaderboardScreen(
                            students = students,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable(AttendProTab.STUDENTS.route) {
                        StudentsScreen(
                            students = students,
                            searchQuery = searchQuery,
                            selectedClassFilter = selectedClassFilter,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onClassFilterChange = viewModel::selectClassFilter,
                            onAddStudent = viewModel::addStudent,
                            onUpdateStudent = viewModel::updateStudent,
                            onDeleteStudent = viewModel::deleteStudent
                        )
                    }
                    composable(AttendProTab.ATTENDANCE.route) {
                        MarkAttendanceScreen(
                            allStudents = students,
                            state = markState,
                            onSelectDate = viewModel::selectAttendanceDate,
                            onSelectClass = viewModel::selectAttendanceClass,
                            onSetStatus = viewModel::setStudentStatus,
                            onMarkAllPresent = viewModel::markAllPresent,
                            onSaveAttendance = viewModel::saveAttendance
                        )
                    }
                    composable(AttendProTab.REPORTS.route) {
                        ReportsAnalyticsScreen(
                            selectedPeriod = selectedReportPeriod,
                            stats = reportStats,
                            exportStatus = exportStatus,
                            onSelectPeriod = viewModel::selectReportPeriod,
                            onExportPdf = { viewModel.exportPdf(context) },
                            onExportCsv = { viewModel.exportCsv(context) },
                            onOpenLeaderboard = { navController.navigate("leaderboard") }
                        )
                    }
                    composable(AttendProTab.PROFILE.route) {
                        ProfileScreen(
                            profile = profile,
                            authEmail = viewModel.authEmail,
                            isBusy = isBusy,
                            onSaveProfile = viewModel::updateProfile,
                            onReloadDemoRoster = viewModel::reloadDemoRoster,
                            onSignOut = {
                                signOutUser(credentialManager, scope)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showNotificationsSheet) {
        NotificationsBottomSheet(
            logs = auditLogs,
            onMarkRead = viewModel::markLogRead,
            onMarkAllRead = viewModel::markAllNotificationsRead,
            onDismiss = { showNotificationsSheet = false }
        )
    }
}
