package com.elcomp.medicationorganizer.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import com.elcomp.medicationorganizer.core.reminders.LocalReminders
import com.elcomp.medicationorganizer.core.reminders.ReminderController
import com.elcomp.medicationorganizer.core.reminders.ReminderSyncEffect
import com.elcomp.medicationorganizer.core.reminders.rememberReminderPlatform
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.MockScenario
import com.elcomp.medicationorganizer.core.session.SessionState
import com.elcomp.medicationorganizer.core.session.SessionTokenStore
import com.elcomp.medicationorganizer.core.time.ObserveDeviceTimeChanges
import com.elcomp.medicationorganizer.core.ui.AppLoadingState
import com.elcomp.medicationorganizer.features.auth.presentation.AuthFlow
import com.elcomp.medicationorganizer.features.organizers.presentation.rememberOrganizerAssignments
import com.elcomp.medicationorganizer.features.profile.data.DemoPreferencesStore
import com.elcomp.medicationorganizer.features.profile.data.reflectsEdits
import com.elcomp.medicationorganizer.features.profile.presentation.AccountUiState
import kotlinx.coroutines.async

data class AppLaunchConfig(
    val settings: ApiSettings = ApiSettings.Mock(),
    val invalidConfiguration: Boolean = false,
)

fun resolveAppLaunchConfig(
    mode: String?,
    baseUrl: String?,
    mockScenario: String?,
): AppLaunchConfig = try {
    val settings = when (mode?.trim()?.uppercase()) {
        null -> {
            require(baseUrl == null && mockScenario == null)
            ApiSettings.Mock()
        }
        "MOCK" -> {
            require(baseUrl == null)
            val scenario = mockScenario?.trim()?.uppercase()?.let(MockScenario::valueOf)
                ?: MockScenario.NORMAL
            ApiSettings.Mock(scenario)
        }
        "LIVE" -> {
            require(mockScenario == null)
            ApiSettings.Live(requireNotNull(baseUrl).trim())
        }
        else -> throw IllegalArgumentException("Unsupported API mode")
    }
    AppLaunchConfig(settings)
} catch (_: IllegalArgumentException) {
    AppLaunchConfig(invalidConfiguration = true)
}

@Composable
fun App(
    launchConfig: AppLaunchConfig = AppLaunchConfig(),
    sessionStore: SessionTokenStore? = null,
    demoPreferencesStore: DemoPreferencesStore? = null,
) {
    val services = remember(launchConfig.settings, sessionStore, demoPreferencesStore) {
        AppServices.create(launchConfig.settings, sessionStore, demoPreferencesStore)
    }
    DisposableEffect(services) {
        onDispose(services::close)
    }
    App(services, launchConfig.invalidConfiguration)
}

/** The host owns and closes these services. */
@Composable
fun App(services: AppServices, invalidConfiguration: Boolean) {
    ObserveDeviceTimeChanges(services.session::onDeviceTimeChanged)
    LaunchedEffect(services) {
        services.session.restore()
        services.session.monitorExpiry()
    }

    val session by services.session.state.collectAsState()
    val reminderPlatform = rememberReminderPlatform()
    val reminders = remember(reminderPlatform) { ReminderController(reminderPlatform) }
    LaunchedEffect(reminders, session) {
        // An ended session (sign-out, expiry, rejected token) must not leave another account's reminders behind.
        // A cold start without a session keeps them until the next sign-in replans the whole set.
        if ((session as? SessionState.SignedOut)?.reason != null) reminders.platform.cancelAll()
    }
    CompositionLocalProvider(LocalReminders provides reminders) {
        AppContent(services, invalidConfiguration, session)
    }
}

@Composable
private fun AppContent(services: AppServices, invalidConfiguration: Boolean, session: SessionState) {
    when (val current = session) {
        SessionState.Restoring -> AppTheme {
            Surface {
                Box(
                    modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AppLoadingState()
                }
            }
        }
        is SessionState.SignedOut -> AppTheme {
            AuthFlow(services, current.reason) {
                AppModeStatus(services.settings, invalidConfiguration)
            }
        }
        is SessionState.SignedIn -> key(services, current.generation) {
            SignedInApp(services, invalidConfiguration)
        }
    }
}

@Composable
private fun SignedInApp(services: AppServices, invalidConfiguration: Boolean) {
    val profileRepository = services.profile
    val preferencesRepository = services.preferences
    val dataRevision by services.demoRevision.collectAsState()
    LocalReminders.current?.let { ReminderSyncEffect(it, services, dataRevision) }
    val scope = rememberCoroutineScope()
    var savingPreferences by remember { mutableStateOf(false) }
    val assignments = rememberOrganizerAssignments(services.assignments, services.organizers)
    var retry by remember { mutableIntStateOf(0) }
    var account by remember { mutableStateOf<AccountUiState>(AccountUiState.Loading()) }
    LaunchedEffect(services, retry) {
        account = AccountUiState.Loading(account.preferences)
        account = try {
            AccountUiState.Ready(profileRepository?.profile(), preferencesRepository.preferences())
        } catch (_: ApiException) {
            AccountUiState.Failed(account.preferences)
        }
    }

    AppTheme(account.preferences) {
        AppNavigation(
            settings = services.settings,
            invalidConfiguration = invalidConfiguration,
            account = account,
            dataRevision = dataRevision,
            savingPreferences = savingPreferences,
            demo = services.demo,
            organizers = services.organizers,
            organizerLayouts = services.organizerLayouts,
            assignments = assignments,
            onRetry = { retry++ },
            onSaveDisplayName = { name ->
                val profile = requireNotNull(profileRepository).updateDisplayName(name)
                val current = account as AccountUiState.Ready
                account = current.copy(profile = profile)
            },
            onSavePreferences = save@ { draft ->
                val previous = account as? AccountUiState.Ready ?: return@save false
                if (savingPreferences) return@save false
                savingPreferences = true
                // Leaving Settings must not cancel an in-flight write or its reconciliation.
                scope.async {
                    try {
                        val saved = preferencesRepository.savePreferences(previous.preferences, draft)
                        val current = account as AccountUiState.Ready
                        account = current.copy(preferences = saved, preferencesSaveFailed = false)
                        true
                    } catch (failure: ApiException) {
                        if (failure.error == ApiError.UNAUTHORIZED) return@async false
                        val current = account as AccountUiState.Ready
                        if (services.settings is ApiSettings.Live) {
                            // The server applies each field separately. Only a read confirms what stuck.
                            try {
                                val observed = preferencesRepository.preferences()
                                val confirmed = observed.reflectsEdits(previous.preferences, draft)
                                account = (account as AccountUiState.Ready).copy(
                                    preferences = observed,
                                    preferencesSaveFailed = !confirmed,
                                )
                                confirmed
                            } catch (_: ApiException) {
                                account = AccountUiState.Failed(current.preferences)
                                false
                            }
                        } else {
                            account = current.copy(preferencesSaveFailed = true)
                            false
                        }
                    } finally {
                        savingPreferences = false
                    }
                }.await()
            },
            onSignOut = services.session::signOut,
        )
    }
}
