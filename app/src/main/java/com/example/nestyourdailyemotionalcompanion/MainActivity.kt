package com.example.nestyourdailyemotionalcompanion

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.example.nestyourdailyemotionalcompanion.data.local.NestDatabase
import com.example.nestyourdailyemotionalcompanion.data.repository.AuthRepositoryImpl
import com.example.nestyourdailyemotionalcompanion.data.repository.WellnessRepositoryImpl
import com.example.nestyourdailyemotionalcompanion.data.repository.NestRepositoryImpl
import com.example.nestyourdailyemotionalcompanion.data.repository.UserPreferencesRepository
import com.example.nestyourdailyemotionalcompanion.data.remote.RetrofitClient
import com.example.nestyourdailyemotionalcompanion.data.local.entity.ConversationType
import com.example.nestyourdailyemotionalcompanion.ui.navigation.Destination
import com.example.nestyourdailyemotionalcompanion.ui.screens.*
import com.example.nestyourdailyemotionalcompanion.ui.theme.NestYourDailyEmotionalCompanionTheme
import com.example.nestyourdailyemotionalcompanion.ui.viewmodel.*
import com.example.nestyourdailyemotionalcompanion.worker.SurveyScheduler
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState

@OptIn(ExperimentalPermissionsApi::class)
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        // Initialize Scheduling
        SurveyScheduler.scheduleDailyCheckins(applicationContext)

        val database = NestDatabase.getDatabase(applicationContext)
        val repository = WellnessRepositoryImpl(database.wellnessDao())
        val authRepository = AuthRepositoryImpl()
        val preferencesRepository = UserPreferencesRepository(applicationContext)
        val nestRepository = NestRepositoryImpl(RetrofitClient.nestApi, preferencesRepository)
        
        val surveyViewModel = SurveyViewModel(repository, authRepository)
        val dashboardViewModel = DashboardViewModel(repository, authRepository)
        val authViewModel = AuthViewModel(authRepository)

        val openSurvey = intent.getBooleanExtra("OPEN_SURVEY", false)

        setContent {
            NestYourDailyEmotionalCompanionTheme {
                val organizerViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
                    OrganizerViewModel(repository, authRepository)
                }
                val runtimeConfigViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
                    RuntimeConfigViewModel(nestRepository)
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
                        if (openSurvey) Destination.Survey else Destination.Dashboard
                    } else {
                        Destination.Login
                    }
                )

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
                                onToday = { backStack.add(Destination.Today) },
                                onTasks = { backStack.add(Destination.Tasks) },
                                onEvents = { backStack.add(Destination.Events) },
                                onMemories = { backStack.add(Destination.Memories) },
                                onNavigateToConversations = { backStack.add(Destination.Conversations) }
                            )
                        }
                        entry<Destination.Survey> {
                            SurveyScreen(
                                viewModel = surveyViewModel,
                                onComplete = { backStack.removeLastOrNull() }
                            )
                        }
                        entry<Destination.AICompanion> {
                            val localCompanionViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
                                CompanionViewModel(application, repository, authRepository, nestRepository)
                            }
                            CompanionScreen(
                                viewModel = localCompanionViewModel,
                                onBack = { backStack.removeLastOrNull() }
                            )
                        }
                        entry<Destination.TextCompanion> {
                            val localCompanionViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
                                CompanionViewModel(
                                    application,
                                    repository,
                                    authRepository,
                                    nestRepository,
                                    ConversationType.TEXT
                                )
                            }
                            CompanionScreen(
                                viewModel = localCompanionViewModel,
                                onBack = { backStack.removeLastOrNull() },
                                isTextMode = true
                            )
                        }
                        entry<Destination.BrainDump> {
                            val brainDumpViewModel = androidx.lifecycle.viewmodel.compose.viewModel {
                                BrainDumpViewModel(repository, authRepository, nestRepository)
                            }
                            BrainDumpScreen(
                                viewModel = brainDumpViewModel,
                                onBack = { backStack.removeLastOrNull() }
                            )
                        }
                        entry<Destination.Today> { TodayScreen(organizerViewModel) { backStack.removeLastOrNull() } }
                        entry<Destination.Tasks> { TasksScreen(organizerViewModel) { backStack.removeLastOrNull() } }
                        entry<Destination.Events> { EventsScreen(organizerViewModel) { backStack.removeLastOrNull() } }
                        entry<Destination.Memories> { MemoriesScreen(organizerViewModel) { backStack.removeLastOrNull() } }
                        entry<Destination.Conversations> {
                            ConversationsScreen(
                                viewModel = dashboardViewModel,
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
