package com.example.nestyourdailyemotionalcompanion

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.*
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nestyourdailyemotionalcompanion.data.local.NestDatabase
import com.example.nestyourdailyemotionalcompanion.data.repository.AuthRepositoryImpl
import com.example.nestyourdailyemotionalcompanion.data.repository.WellnessRepositoryImpl
import com.example.nestyourdailyemotionalcompanion.data.repository.NestRepositoryImpl
import com.example.nestyourdailyemotionalcompanion.data.repository.UserPreferencesRepository
import com.example.nestyourdailyemotionalcompanion.data.remote.RetrofitClient
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationType
import com.example.nestyourdailyemotionalcompanion.ui.navigation.Destination
import com.example.nestyourdailyemotionalcompanion.ui.components.NestTab
import com.example.nestyourdailyemotionalcompanion.ui.screens.*
import com.example.nestyourdailyemotionalcompanion.ui.theme.NestYourDailyEmotionalCompanionTheme
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.*
import com.example.nestyourdailyemotionalcompanion.worker.ReminderScheduler
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState

@OptIn(ExperimentalPermissionsApi::class)
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        ReminderScheduler.ensureDailyReminder(applicationContext)

        val database = NestDatabase.getDatabase(applicationContext)
        val repository = WellnessRepositoryImpl(database.wellnessDao())
        val authRepository = AuthRepositoryImpl()
        val preferencesRepository = UserPreferencesRepository(applicationContext)
        val nestRepository = NestRepositoryImpl(RetrofitClient.nestApi, preferencesRepository)
        
        val openSurvey = intent.getBooleanExtra("OPEN_SURVEY", false)
        val openToday = intent.getBooleanExtra("OPEN_TODAY", false)

        setContent {
            val appearanceViewModel = viewModel { AppearanceViewModel(preferencesRepository) }
            val appearanceMode by appearanceViewModel.mode.collectAsStateWithLifecycle()
            NestYourDailyEmotionalCompanionTheme(appearanceMode) {
                val rootView = LocalView.current
                val useDarkSystemIcons = MaterialTheme.colorScheme.background.luminance() > 0.5f
                SideEffect {
                    WindowCompat.getInsetsController(window, rootView).apply {
                        isAppearanceLightStatusBars = useDarkSystemIcons
                        isAppearanceLightNavigationBars = useDarkSystemIcons
                    }
                }
                val surveyViewModel = viewModel { SurveyViewModel(repository, authRepository) }
                val dashboardViewModel = viewModel {
                    DashboardViewModel(repository, authRepository, nestRepository, preferencesRepository)
                }
                val authViewModel = viewModel { AuthViewModel(authRepository) }
                val organizerViewModel = viewModel {
                    OrganizerViewModel(repository, authRepository)
                }
                val runtimeConfigViewModel = viewModel {
                    RuntimeConfigViewModel(nestRepository)
                }
                val profileViewModel = viewModel { ProfileViewModel(preferencesRepository, authRepository) }
                val profileState by profileViewModel.state.collectAsStateWithLifecycle()
                val organizerState by organizerViewModel.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(organizerState.tasks, organizerState.events) {
                    ReminderScheduler.scheduleOrganizerReminders(
                        applicationContext, organizerState.tasks, organizerState.events
                    )
                }
                val notificationPermissionState = rememberPermissionState(Manifest.permission.POST_NOTIFICATIONS)
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !notificationPermissionState.status.isGranted
                    ) {
                        notificationPermissionState.launchPermissionRequest()
                    }
                }
                val initialUser by authRepository.authState.collectAsState(initial = null)
                
                val backStack = rememberNavBackStack(
                    if (initialUser != null) {
                        when {
                            openSurvey -> Destination.Survey
                            openToday -> Destination.Today
                            else -> Destination.Dashboard
                        }
                    } else {
                        Destination.Login
                    }
                )
                val returnToDashboard: () -> Unit = {
                    while (backStack.isNotEmpty() && backStack.lastOrNull() != Destination.Dashboard) {
                        backStack.removeLastOrNull()
                    }
                    if (backStack.lastOrNull() != Destination.Dashboard) {
                        backStack.clear()
                        backStack.add(Destination.Dashboard)
                    }
                }
                val navigateTab: (NestTab) -> Unit = { tab ->
                    val target = when (tab) {
                        NestTab.HOME -> Destination.Dashboard
                        NestTab.TALK -> Destination.AICompanion
                        NestTab.NOTEBOOK -> Destination.BrainDump
                        NestTab.PLAN -> Destination.Today
                        NestTab.INSIGHTS -> Destination.Insights
                    }
                    if (backStack.lastOrNull() != target) {
                        returnToDashboard()
                        if (target != Destination.Dashboard) backStack.add(target)
                    }
                }

                // Listen for auth state changes to navigate
                LaunchedEffect(initialUser) {
                    if (initialUser == null) {
                        if (!backStack.any { it == Destination.Login }) {
                            backStack.clear()
                            backStack.add(Destination.Login)
                        }
                    } else if (backStack.any { it == Destination.Login }) {
                        backStack.clear()
                        backStack.add(Destination.Dashboard)
                    }
                }

                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .safeDrawingPadding()
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                NavDisplay(
                    backStack = backStack,
                    onBack = { backStack.removeLastOrNull() },
                    entryProvider = entryProvider {
                        entry<Destination.Login> {
                            LoginScreen(
                                viewModel = authViewModel,
                                onNavigateToRegister = { backStack.add(Destination.Register) },
                                onLoginSuccess = { 
                                    backStack.clear()
                                    backStack.add(Destination.Dashboard) 
                                }
                            )
                        }
                        entry<Destination.Register> {
                            RegisterScreen(
                                viewModel = authViewModel,
                                onNavigateToLogin = { backStack.removeLastOrNull() },
                                onRegisterSuccess = { 
                                    backStack.clear()
                                    backStack.add(Destination.Dashboard) 
                                }
                            )
                        }
                        entry<Destination.Dashboard> {
                            DashboardScreen(
                                viewModel = dashboardViewModel,
                                onStartSurvey = {
                                    surveyViewModel.resetSurvey()
                                    backStack.add(Destination.Survey)
                                },
                                onTalkToAI = { backStack.add(Destination.AICompanion) },
                                onTextChat = { backStack.add(Destination.TextCompanion) },
                                onBrainDump = { backStack.add(Destination.BrainDump) },
                                organizerViewModel = organizerViewModel,
                                runtimeConfigViewModel = runtimeConfigViewModel,
                                appearanceMode = appearanceMode,
                                onAppearanceMode = appearanceViewModel::setMode,
                                onToday = { backStack.add(Destination.Today) },
                                onTasks = { backStack.add(Destination.Tasks) },
                                onEvents = { backStack.add(Destination.Events) },
                                onMemories = { backStack.add(Destination.Memories) },
                                onInsights = { backStack.add(Destination.Insights) },
                                onNavigateToConversations = { backStack.add(Destination.Conversations) },
                                preferredName = profileState.effectiveName,
                                profilePhotoUri = profileState.photoUri,
                                onProfile = { backStack.add(Destination.Profile) }
                            )
                        }
                        entry<Destination.Survey> {
                            SurveyScreen(
                                viewModel = surveyViewModel,
                                onComplete = { backStack.removeLastOrNull() }
                            )
                        }
                        entry<Destination.AICompanion> {
                            val localCompanionViewModel = viewModel {
                                CompanionViewModel(application, repository, authRepository, nestRepository, preferencesRepository = preferencesRepository)
                            }
                            CompanionScreen(
                                viewModel = localCompanionViewModel,
                                onBack = { backStack.removeLastOrNull() },
                                onTab = navigateTab
                            )
                        }
                        entry<Destination.TextCompanion> {
                            val localCompanionViewModel = viewModel {
                                CompanionViewModel(
                                    application,
                                    repository,
                                    authRepository,
                                    nestRepository,
                                    ConversationType.TEXT,
                                    preferencesRepository
                                )
                            }
                            CompanionScreen(
                                viewModel = localCompanionViewModel,
                                onBack = returnToDashboard,
                                isTextMode = true
                            )
                        }
                        entry<Destination.BrainDump> {
                            val brainDumpViewModel = viewModel {
                                BrainDumpViewModel(repository, authRepository, nestRepository)
                            }
                            BrainDumpScreen(
                                viewModel = brainDumpViewModel,
                                onBack = { backStack.removeLastOrNull() },
                                onTab = navigateTab
                            )
                        }
                        entry<Destination.Today> {
                            val suggestion by dashboardViewModel.feedSuggestion.collectAsStateWithLifecycle()
                            TodayScreen(
                                organizerViewModel,
                                { backStack.removeLastOrNull() },
                                navigateTab,
                                suggestion,
                                onTasks = { backStack.add(Destination.Tasks) },
                                onEvents = { backStack.add(Destination.Events) },
                                onMemories = { backStack.add(Destination.Memories) }
                            )
                        }
                        entry<Destination.Tasks> { TasksScreen(organizerViewModel) { backStack.removeLastOrNull() } }
                        entry<Destination.Events> { EventsScreen(organizerViewModel) { backStack.removeLastOrNull() } }
                        entry<Destination.Memories> { MemoriesScreen(organizerViewModel) { backStack.removeLastOrNull() } }
                        entry<Destination.Conversations> {
                            ConversationsScreen(
                                viewModel = dashboardViewModel,
                                onBack = { backStack.removeLastOrNull() }
                            )
                        }
                        entry<Destination.Insights> {
                            InsightsScreen(dashboardViewModel, navigateTab)
                        }
                        entry<Destination.Profile> {
                            ProfileScreen(
                                profileViewModel,
                                dashboardViewModel,
                                runtimeConfigViewModel,
                                appearanceMode,
                                appearanceViewModel::setMode,
                                onBack = { backStack.removeLastOrNull() }
                            )
                        }
                    },
                    transitionSpec = {
                        slideInHorizontally(
                            initialOffsetX = { it },
                            animationSpec = tween(400)
                        ) togetherWith slideOutHorizontally(
                            targetOffsetX = { -it },
                            animationSpec = tween(400)
                        )
                    },
                    popTransitionSpec = {
                        slideInHorizontally(
                            initialOffsetX = { -it },
                            animationSpec = tween(400)
                        ) togetherWith slideOutHorizontally(
                            targetOffsetX = { it },
                            animationSpec = tween(400)
                        )
                    },
                    predictivePopTransitionSpec = {
                        slideInHorizontally(
                            initialOffsetX = { -it },
                            animationSpec = tween(400)
                        ) togetherWith slideOutHorizontally(
                            targetOffsetX = { it },
                            animationSpec = tween(400)
                        )
                    }
                )
                }
            }
        }
    }
}
