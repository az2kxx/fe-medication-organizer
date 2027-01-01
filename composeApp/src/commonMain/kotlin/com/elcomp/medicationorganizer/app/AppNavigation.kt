package com.elcomp.medicationorganizer.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.elcomp.medicationorganizer.core.demo.DemoRepository
import com.elcomp.medicationorganizer.core.demo.DoseOccurrence
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.MockScenario
import com.elcomp.medicationorganizer.core.session.SessionStorageException
import com.elcomp.medicationorganizer.core.ui.AppActionButton
import com.elcomp.medicationorganizer.core.ui.AppEmptyState
import com.elcomp.medicationorganizer.core.ui.AppErrorState
import com.elcomp.medicationorganizer.core.ui.AppLoadingState
import com.elcomp.medicationorganizer.core.ui.AppSubmitButton
import com.elcomp.medicationorganizer.features.history.presentation.IntakeHistoryContent
import com.elcomp.medicationorganizer.features.intake.presentation.DoseIntakeContent
import com.elcomp.medicationorganizer.features.medications.presentation.MedicationDetailsContent
import com.elcomp.medicationorganizer.features.schedules.presentation.MedicationScheduleContent
import com.elcomp.medicationorganizer.features.medications.presentation.AddMedicationContent
import com.elcomp.medicationorganizer.features.medications.presentation.MedicationListContent
import com.elcomp.medicationorganizer.features.medications.data.MedicationRepository
import com.elcomp.medicationorganizer.features.medications.presentation.LiveMedicationForm
import com.elcomp.medicationorganizer.features.plan.presentation.PlanContent
import com.elcomp.medicationorganizer.features.organizers.data.OrganizerCatalogRepository
import com.elcomp.medicationorganizer.features.organizers.data.OrganizerLayoutRepository
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerModelDetails
import com.elcomp.medicationorganizer.features.organizers.presentation.AssignmentListStatus
import com.elcomp.medicationorganizer.features.organizers.presentation.AssignedOrganizerLayout
import com.elcomp.medicationorganizer.features.organizers.presentation.LiveAssignmentChanges
import com.elcomp.medicationorganizer.features.organizers.presentation.LiveOrganizerPicker
import com.elcomp.medicationorganizer.features.organizers.presentation.LiveAssignedLayout
import com.elcomp.medicationorganizer.features.organizers.presentation.NoSelectedAssignment
import com.elcomp.medicationorganizer.features.organizers.presentation.OrganizerAssignmentDetailsContent
import com.elcomp.medicationorganizer.features.organizers.presentation.OrganizerAssignmentList
import com.elcomp.medicationorganizer.features.organizers.presentation.OrganizerAssignmentListContent
import com.elcomp.medicationorganizer.features.organizers.presentation.OrganizerAssignmentState
import com.elcomp.medicationorganizer.features.organizers.presentation.OrganizerCatalogFlow
import com.elcomp.medicationorganizer.features.organizers.presentation.SelectedOrganizerModel
import com.elcomp.medicationorganizer.features.organizers.presentation.assignmentName
import com.elcomp.medicationorganizer.features.organizers.presentation.scheduleAssignmentNames
import com.elcomp.medicationorganizer.features.preparation.presentation.PreparationContent
import com.elcomp.medicationorganizer.features.profile.data.AccessibilityPreferences
import com.elcomp.medicationorganizer.features.profile.presentation.AccessibilitySettings
import com.elcomp.medicationorganizer.features.profile.presentation.AccountUiState
import com.elcomp.medicationorganizer.features.profile.presentation.ProfileForm
import com.elcomp.medicationorganizer.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlinx.serialization.json.Json

private enum class Destination(val tag: String, val title: StringResource, val tab: MainTab? = null) {
    Today("screen-today", Res.string.navigation_today, MainTab.Today),
    Plan("screen-plan", Res.string.plan_title, MainTab.Today),
    Organizer("screen-organizer", Res.string.navigation_organizer, MainTab.Organizer),
    DigitalOrganizer("screen-digital-organizer", Res.string.navigation_compartments, MainTab.Organizer),
    OrganizerCatalog("screen-organizer-catalog", Res.string.organizer_catalog_title, MainTab.Organizer),
    OrganizerAssignments("screen-organizer-assignments", Res.string.assignment_list_title, MainTab.Organizer),
    OrganizerAssignment("screen-organizer-assignment", Res.string.assignment_details_title, MainTab.Organizer),
    Medications("screen-medications", Res.string.navigation_medications, MainTab.Medications),
    AddMedication("screen-medication-add", Res.string.medication_add_title, MainTab.Medications),
    MedicationDetails("screen-medication-details", Res.string.medication_details_title, MainTab.Medications),
    MedicationSchedule("screen-medication-schedule", Res.string.schedule_title, MainTab.Medications),
    Preparation("screen-preparation", Res.string.navigation_preparation, MainTab.Organizer),
    History("screen-history", Res.string.navigation_history, MainTab.History),
    Settings("screen-settings", Res.string.navigation_settings, MainTab.Today),
    Profile("profile-screen", Res.string.profile_title),
}

private fun MainTab.destination(): Destination = when (this) {
    MainTab.Today -> Destination.Today
    MainTab.Organizer -> Destination.Organizer
    MainTab.Medications -> Destination.Medications
    MainTab.History -> Destination.History
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun AppNavigation(
    settings: ApiSettings,
    invalidConfiguration: Boolean,
    account: AccountUiState,
    dataRevision: Long,
    savingPreferences: Boolean,
    demo: DemoRepository?,
    medications: MedicationRepository,
    organizers: OrganizerCatalogRepository?,
    organizerLayouts: OrganizerLayoutRepository,
    assignments: OrganizerAssignmentState?,
    onRetry: () -> Unit,
    onSaveDisplayName: suspend (String) -> Unit,
    onSavePreferences: suspend (AccessibilityPreferences) -> Boolean,
    onSignOut: suspend () -> Unit,
) {
    val mutationScope = rememberCoroutineScope()
    val mutations = remember(mutationScope) { MutationRunner(mutationScope) }
    val liveChanges = remember(organizerLayouts, mutations) { LiveAssignmentChanges(mutations) }
    val profileSave = remember(mutationScope) { MutationRunner(mutationScope) }
    var medicationId by rememberSaveable { mutableStateOf<Long?>(null) }
    var routeName by rememberSaveable { mutableStateOf(Destination.Today.name) }
    var editingAssignmentId by rememberSaveable { mutableStateOf<Long?>(null) }
    var catalogFromAssignments by rememberSaveable { mutableStateOf(false) }
    var liveAssignmentId by rememberSaveable { mutableStateOf<Long?>(null) }
    var liveMedicationRevision by remember { mutableStateOf(0L) }
    val medicationRevision = if (demo == null) liveMedicationRevision else dataRevision
    suspend fun saveMedication(write: suspend () -> Unit) {
        mutations.run {
            write()
            if (demo == null) liveMedicationRevision++
        }
    }
    val route = Destination.entries.firstOrNull { it.name == routeName } ?: Destination.Today
    val planState = key(route) { rememberSaveableStateHolder() }
    val scrollState = key(route) { rememberScrollState() }
    var intakeSnapshot by rememberSaveable { mutableStateOf<String?>(null) }
    var historyEndDate by rememberSaveable { mutableStateOf<String?>(null) }
    val intake = remember(intakeSnapshot) { intakeSnapshot?.let { Json.decodeFromString<DoseOccurrence>(it) } }

    fun reportDose(dose: DoseOccurrence) {
        intakeSnapshot = Json.encodeToString(dose)
    }

    if (demo != null && intake != null) {
        Surface(Modifier.fillMaxSize()) {
            DoseIntakeContent(
                demo = demo,
                occurrence = intake,
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                onClose = { intakeSnapshot = null },
                onRecorded = { historyEndDate = intake.scheduledDate },
            )
        }
        return
    }
    val ready = account as? AccountUiState.Ready
    val preferences = account.preferences
    val assignmentList = assignments?.list as? OrganizerAssignmentList.Ready
    val selected = assignments?.takeUnless { it.busy }?.selected
    val selectedModelName = selected?.let { assignmentList?.models?.get(it.organizerModelId)?.name }

    fun navigate(destination: Destination) {
        if (route == Destination.History && destination != route) historyEndDate = null
        routeName = destination.name
    }

    val backDestination = when (route) {
        Destination.Today -> null
        Destination.Preparation, Destination.OrganizerAssignments, Destination.DigitalOrganizer -> Destination.Organizer
        Destination.OrganizerAssignment -> Destination.OrganizerAssignments
        Destination.OrganizerCatalog ->
            if (catalogFromAssignments) Destination.OrganizerAssignments else Destination.Organizer
        Destination.Profile -> Destination.Settings
        Destination.AddMedication, Destination.MedicationDetails -> Destination.Medications
        Destination.MedicationSchedule -> Destination.MedicationDetails
        else -> Destination.Today
    }
    BackHandler(enabled = backDestination != null) {
        backDestination?.let(::navigate)
    }

    val tab = route.tab
    // With tabs the bottom bar already reserves the keyboard area via safeDrawing.
    // Adding IME padding to the scrolling content would subtract that height a second time.
    val contentInsets = if (tab == null) {
        WindowInsets.safeDrawing
    } else {
        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            key(route) {
                val title = stringResource(route.title)
                if (route == Destination.MedicationSchedule && medicationId != null) {
                    Column(Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(contentInsets).testTag(route.tag)) {
                        val items = assignmentList?.items.orEmpty()
                        if (assignments != null && assignmentList == null) {
                            AssignmentListStatus(assignments)
                            SecondaryAction(Res.string.medication_back, "schedule-back-loading") { navigate(Destination.MedicationDetails) }
                        } else {
                            val names = assignmentList?.scheduleAssignmentNames().orEmpty()
                            MedicationScheduleContent(medications, medicationId!!, items, names, selected?.id, mutations.busy, ::saveMedication,
                                onSaved = { navigate(Destination.MedicationDetails) }, onBack = { navigate(Destination.MedicationDetails) })
                        }
                    }
                } else Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(contentInsets)
                        .verticalScroll(scrollState)
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                        .testTag(route.tag)
                        .semantics { paneTitle = title },
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        title,
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    AppModeStatus(settings, invalidConfiguration)
                    when (route) {
                        Destination.Today -> {
                            val onOrganizer = { navigate(Destination.Organizer) }
                            if (selected != null) {
                                Text(
                                    stringResource(
                                        Res.string.assignment_selected_for_plan,
                                        assignmentName(selected, selectedModelName),
                                    ),
                                    modifier = Modifier.testTag("plan-assignment-${selected.id}"),
                                )
                            }
                            when {
                                demo == null && preferences.simplifiedMode -> {
                                    Text(
                                        stringResource(Res.string.simplified_live_plan_unavailable),
                                        modifier = Modifier.testTag("simplified-live-plan"),
                                    )
                                    TodayOrganizerButton(onOrganizer)
                                }
                                demo == null -> TodayContent(ready?.profile?.displayName.orEmpty(), onOrganizer)
                                selected != null -> {
                                    val displayName = ready?.profile?.displayName
                                    if (!preferences.simplifiedMode && !displayName.isNullOrBlank()) {
                                        Text(stringResource(Res.string.today_greeting, displayName), style = MaterialTheme.typography.titleLarge)
                                    }
                                    TodayDoseSummary(demo, selected.id, dataRevision, ::reportDose)
                                    val onPlan = { navigate(Destination.Plan) }
                                    if (preferences.simplifiedMode) {
                                        TodayOrganizerButton(onOrganizer)
                                        SecondaryAction(Res.string.plan_open, "today-open-plan", onPlan)
                                    } else {
                                        AppActionButton(
                                            text = stringResource(Res.string.plan_open),
                                            onClick = onPlan,
                                            modifier = Modifier.fillMaxWidth().testTag("today-open-plan"),
                                        )
                                        SecondaryAction(Res.string.today_open_organizer, "today-open-organizer", onOrganizer)
                                    }
                                }
                                assignments != null && assignmentList == null -> AssignmentListStatus(assignments)
                                assignments?.busy == true -> AppLoadingState()
                                else -> {
                                    NoSelectedAssignment()
                                    TodayOrganizerButton(onOrganizer)
                                }
                            }
                            SecondaryAction(Res.string.navigation_settings, "today-open-settings") {
                                navigate(Destination.Settings)
                            }
                        }
                        Destination.Plan -> when {
                            assignments != null && assignmentList == null -> AssignmentListStatus(assignments)
                            assignments?.busy == true -> AppLoadingState()
                            demo != null && selected != null && assignmentList != null -> {
                                PlanOrganizerPicker(selected, assignmentList, assignments::select)
                                planState.SaveableStateProvider("plan") {
                                    PlanContent(demo, selected, dataRevision, ::reportDose)
                                }
                            }
                            else -> {
                                NoSelectedAssignment()
                                TodayOrganizerButton { navigate(Destination.Organizer) }
                            }
                        }
                        Destination.Organizer -> {
                            fun openCatalog() {
                                catalogFromAssignments = false
                                navigate(Destination.OrganizerCatalog)
                            }
                            if (assignments == null) {
                                Text(stringResource(Res.string.preparation_live_unavailable))
                                LiveOrganizerPicker(
                                    repository = organizerLayouts,
                                    changes = liveChanges,
                                    selectedId = liveAssignmentId,
                                    onSelect = { liveAssignmentId = it },
                                    onOpen = { id ->
                                        liveAssignmentId = id
                                        navigate(Destination.DigitalOrganizer)
                                    },
                                )
                            } else {
                                AppActionButton(
                                    text = stringResource(Res.string.organizer_open_layout),
                                    onClick = { navigate(Destination.DigitalOrganizer) },
                                    enabled = selected != null,
                                    modifier = Modifier.fillMaxWidth().testTag("organizer-open-layout"),
                                )
                                AppActionButton(
                                    text = stringResource(Res.string.organizer_open_preparation),
                                    onClick = { navigate(Destination.Preparation) },
                                    enabled = selected != null,
                                    modifier = Modifier.fillMaxWidth().testTag("organizer-open-preparation"),
                                )
                                SecondaryAction(Res.string.assignment_manage, "organizer-open-assignments") {
                                    navigate(Destination.OrganizerAssignments)
                                }
                                SecondaryAction(Res.string.organizer_choose_model, "organizer-open-catalog", ::openCatalog)
                                when {
                                    assignmentList == null -> AssignmentListStatus(assignments)
                                    selected != null && organizers != null ->
                                        SelectedOrganizerModel(selected, organizers, selectedModelName)
                                    assignments.busy -> AppLoadingState()
                                    else -> NoSelectedAssignment()
                                }
                            }
                        }
                        Destination.DigitalOrganizer -> {
                            when {
                                assignments == null -> LiveAssignedLayout(organizerLayouts, liveAssignmentId)
                                assignmentList == null -> AssignmentListStatus(assignments)
                                assignments.busy -> AppLoadingState()
                                selected != null -> AssignedOrganizerLayout(organizerLayouts, demo, selected, dataRevision)
                                else -> NoSelectedAssignment()
                            }
                            SecondaryAction(Res.string.preparation_back_organizer, "layout-back-organizer") {
                                navigate(Destination.Organizer)
                            }
                        }
                        Destination.OrganizerCatalog -> if (organizers != null) {
                            val assign: (suspend (OrganizerModelDetails, String?) -> Unit)? =
                                if (assignments == null) null else { model, name ->
                                    assignments.assign(model.id, name)
                                    navigate(Destination.Organizer)
                                }
                            OrganizerCatalogFlow(organizers, assignmentBusy = assignments?.busy == true, onAssign = assign)
                        } else {
                            Text(
                                stringResource(Res.string.organizer_catalog_live_unavailable),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Destination.OrganizerAssignments -> {
                            if (assignments != null) {
                                OrganizerAssignmentListContent(
                                    state = assignments,
                                    onAdd = {
                                        catalogFromAssignments = true
                                        navigate(Destination.OrganizerCatalog)
                                    },
                                    onSelected = { navigate(Destination.Organizer) },
                                    onEdit = { id ->
                                        editingAssignmentId = id
                                        navigate(Destination.OrganizerAssignment)
                                    },
                                )
                            }
                            SecondaryAction(Res.string.preparation_back_organizer, "assignments-back-organizer") {
                                navigate(Destination.Organizer)
                            }
                        }
                        Destination.OrganizerAssignment -> {
                            if (assignments != null) {
                                OrganizerAssignmentDetailsContent(assignments, editingAssignmentId) {
                                    navigate(Destination.OrganizerAssignments)
                                }
                            }
                            SecondaryAction(Res.string.assignment_back_list, "assignment-back-list") {
                                navigate(Destination.OrganizerAssignments)
                            }
                        }
                        Destination.Preparation -> {
                            when {
                                demo == null -> Text(stringResource(Res.string.preparation_live_unavailable))
                                assignments == null -> AppEmptyState(
                                    title = stringResource(Res.string.preparation_empty_title),
                                    message = stringResource(Res.string.preparation_empty_message),
                                )
                                assignmentList == null -> AssignmentListStatus(assignments)
                                selected != null -> PreparationContent(
                                    demo = demo,
                                    assignment = selected,
                                    modelName = selectedModelName,
                                    busy = mutations.busy,
                                    mutate = mutations::run,
                                    revision = dataRevision,
                                )
                                assignments.busy -> AppLoadingState()
                                else -> NoSelectedAssignment()
                            }
                            SecondaryAction(
                                Res.string.preparation_back_organizer,
                                "preparation-back-organizer",
                            ) { navigate(Destination.Organizer) }
                        }
                        Destination.Medications -> MedicationListContent(
                            medications, revision = medicationRevision,
                            onOpen = { id -> medicationId = id; navigate(Destination.MedicationDetails) },
                            onAdd = { navigate(Destination.AddMedication) },
                        )
                        Destination.AddMedication -> {
                            val back = { navigate(Destination.Medications) }
                            if (demo == null) {
                                LiveMedicationForm(
                                    organizerLayouts, liveAssignmentId, mutations.busy,
                                    onSave = { request -> saveMedication { medications.createMedication(request) } },
                                    onOrganizer = { navigate(Destination.Organizer) }, onBack = back,
                                )
                            } else {
                                AddMedicationContent(
                                    isSaving = mutations.busy,
                                    onSave = { request -> saveMedication { medications.createMedication(request) } },
                                    onSaved = back, onBack = back,
                                )
                            }
                        }
                        Destination.MedicationDetails -> if (medicationId != null) {
                            MedicationDetailsContent(medications, medicationId!!, mutations.busy, ::saveMedication,
                                onSchedule = { id -> medicationId = id; navigate(Destination.MedicationSchedule) },
                                onBack = { navigate(Destination.Medications) }, organizers = assignmentList?.items.orEmpty(),
                                organizerNames = assignmentList?.scheduleAssignmentNames().orEmpty(), revision = medicationRevision)
                        }
                        Destination.MedicationSchedule -> Unit
                        Destination.History -> if (demo != null) {
                            IntakeHistoryContent(demo, dataRevision, initialEndDate = historyEndDate)
                        } else {
                            Text(stringResource(Res.string.history_live_unavailable))
                        }
                        Destination.Settings -> SettingsContent(
                            account = account,
                            scaleRange = if (settings is ApiSettings.Live) AccessibilityPreferences.LiveTextScales
                                else AccessibilityPreferences.SupportedTextScales,
                            savingPreferences = savingPreferences,
                            onProfile = { navigate(Destination.Profile) },
                            onRetry = onRetry,
                            onSavePreferences = onSavePreferences,
                            onSignOut = onSignOut,
                        )
                        Destination.Profile -> {
                            ready?.profile?.let { profile ->
                                ProfileForm(
                                    email = profile.email,
                                    initialName = profile.displayName.orEmpty(),
                                    onSave = { name ->
                                        profileSave.run { onSaveDisplayName(name) }
                                        navigate(Destination.Settings)
                                    },
                                    saving = profileSave.busy,
                                )
                            }
                            SecondaryAction(Res.string.navigation_back_settings, "navigation-back-settings") {
                                navigate(Destination.Settings)
                            }
                        }
                    }
                }
            }
            if (tab != null) {
                AppBottomNavigation(
                    selected = tab,
                    textScale = preferences.textScale,
                    onSelect = { navigate(it.destination()) },
                )
            }
        }
    }
}

@Composable
private fun SettingsContent(
    account: AccountUiState,
    scaleRange: IntRange,
    savingPreferences: Boolean,
    onProfile: () -> Unit,
    onRetry: () -> Unit,
    onSavePreferences: suspend (AccessibilityPreferences) -> Boolean,
    onSignOut: suspend () -> Unit,
) {
    var signOutFailed by remember { mutableStateOf(false) }
    when (account) {
        is AccountUiState.Loading -> AppLoadingState()
        is AccountUiState.Failed -> AppErrorState(
            message = stringResource(Res.string.settings_load_failed),
            onRetry = onRetry,
        )
        is AccountUiState.Ready -> {
            val profile = account.profile
            if (profile != null) {
                Text(
                    stringResource(Res.string.profile_email, profile.email),
                    modifier = Modifier.testTag("profile-email"),
                )
                val displayName = profile.displayName
                Text(
                    if (displayName.isNullOrBlank()) stringResource(Res.string.profile_name_missing)
                    else stringResource(Res.string.profile_name_summary, displayName),
                )
                SecondaryAction(Res.string.navigation_open_profile, "navigation-open-profile", onProfile)
            }
            AccessibilitySettings(
                current = account.preferences,
                scaleRange = scaleRange,
                isSaving = savingPreferences,
                saveFailed = account.preferencesSaveFailed,
                onSave = onSavePreferences,
            )
        }
    }
    if (signOutFailed) {
        AppErrorState(message = stringResource(Res.string.auth_logout_failed))
    }
    AppSubmitButton(
        text = stringResource(Res.string.auth_logout),
        onSubmit = {
            signOutFailed = false
            try {
                onSignOut()
            } catch (_: SessionStorageException) {
                signOutFailed = true
            }
        },
        modifier = Modifier.fillMaxWidth().testTag("settings-sign-out"),
    )
}

@Composable
private fun TodayContent(displayName: String, onOrganizer: () -> Unit) {
    if (displayName.isNotBlank()) {
        Text(stringResource(Res.string.today_greeting, displayName), style = MaterialTheme.typography.titleLarge)
    }
    Text(stringResource(Res.string.today_description), style = MaterialTheme.typography.bodyLarge)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(Res.string.today_first_step_title),
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            Text(stringResource(Res.string.today_first_step_description), style = MaterialTheme.typography.bodyLarge)
            TodayOrganizerButton(onOrganizer)
        }
    }
}

@Composable
private fun TodayOrganizerButton(onOrganizer: () -> Unit) {
    AppActionButton(
        text = stringResource(Res.string.today_open_organizer),
        onClick = onOrganizer,
        modifier = Modifier.fillMaxWidth().testTag("today-open-organizer"),
    )
}

@Composable
internal fun AppModeStatus(settings: ApiSettings, invalidConfiguration: Boolean) {
    Text(
        stringResource(if (settings is ApiSettings.Mock) Res.string.app_mode_mock else Res.string.app_mode_live),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val scenarioLabel = when ((settings as? ApiSettings.Mock)?.scenario) {
        MockScenario.EMPTY -> Res.string.app_scenario_empty
        MockScenario.SLOW -> Res.string.app_scenario_slow
        MockScenario.OFFLINE -> Res.string.app_scenario_offline
        MockScenario.API_ERROR -> Res.string.app_scenario_api_error
        MockScenario.NORMAL, null -> null
    }
    if (scenarioLabel != null) {
        Text(stringResource(scenarioLabel), style = MaterialTheme.typography.labelLarge)
    }
    if (invalidConfiguration) {
        AppErrorState(message = stringResource(Res.string.app_configuration_warning))
    }
}

@Composable
private fun SecondaryAction(text: StringResource, tag: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(tag),
    ) {
        Text(stringResource(text), style = MaterialTheme.typography.titleMedium)
    }
}
