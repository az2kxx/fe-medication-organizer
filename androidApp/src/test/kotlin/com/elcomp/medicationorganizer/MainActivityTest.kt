package com.elcomp.medicationorganizer

import android.Manifest
import android.content.pm.PackageManager
import androidx.lifecycle.Lifecycle
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import com.elcomp.medicationorganizer.core.ui.AppSubmitButton
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowActivity
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "pl-rPL-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainActivityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launcherShowsWelcomeWithoutRequestingAName() {
        assertEventuallyDisplayed(hasTestTag("welcome-screen"))
        composeRule.onNodeWithText("Witaj w EL COMP").assertIsDisplayed()
        composeRule.onNodeWithText("Tryb demo (MOCK)").assertIsDisplayed()
        composeRule.onNodeWithText("Wypróbuj demo").assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        startFromWelcome()
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h640dp")
    fun launcherUsesEnglishResources() {
        assertEventuallyDisplayed(hasText("Welcome to EL COMP"))
        composeRule.onNodeWithText("Demo mode (MOCK)").assertIsDisplayed()
        composeRule.onNodeWithText("Try the demo").assertIsDisplayed()
    }

    @Test
    fun demoRegistrationRequiresLoginAndProfileStaysWithItsAccount() {
        val email = "ola@example.org"
        val password = "test-password"
        openAuthRegistration()
        replaceField("auth-email", email)
        replaceField("auth-password", password)
        replaceField("auth-display-name", "Ola")
        submitAuth()

        assertEventuallyDisplayed(hasTestTag("auth-login"))
        composeRule.onNodeWithText("Konto zostało utworzone. Zaloguj się.").assertIsDisplayed()
        assertFieldValue("auth-email", email)
        assertFieldValue("auth-password", "")
        composeRule.onNodeWithTag("tab-today").assertDoesNotExist()

        replaceField("auth-password", password)
        submitAuth()
        assertEventuallyDisplayed(hasTestTag("screen-today"))

        openSettings()
        composeRule.onNodeWithTag("navigation-open-profile").performScrollTo().performClick()
        waitForNode(hasTestTag("profile-name"))
        assertEventuallyDisplayed(hasTestTag("profile-email") and hasText(email, substring = true))
        replaceField("profile-name", "Tymczasowa nazwa")
        composeRule.onNodeWithTag("profile-submit").performScrollTo().performClick()
        assertEventuallyDisplayed(hasText("Nazwa wyświetlana: Tymczasowa nazwa"))

        composeRule.activityRule.scenario.recreate()

        assertEventuallyDisplayed(hasTestTag("screen-settings"))
        assertEventuallyDisplayed(hasText("Nazwa wyświetlana: Tymczasowa nazwa"))
        signOut()

        assertEventuallyDisplayed(hasTestTag("auth-login"))
        composeRule.onNodeWithTag("tab-today").assertDoesNotExist()
        assertFieldValue("auth-password", "")

        replaceField("auth-email", email)
        replaceField("auth-password", password)
        submitAuth()
        assertEventuallyDisplayed(hasTestTag("screen-today"))
        openSettings()
        assertEventuallyDisplayed(hasText("Nazwa wyświetlana: Tymczasowa nazwa"))

        signOut()
        replaceField("auth-email", "alex@example.com")
        replaceField("auth-password", "example-password")
        submitAuth()
        assertEventuallyDisplayed(hasTestTag("screen-today"))
        openSettings()
        assertEventuallyDisplayed(hasTestTag("profile-email") and hasText("alex@example.com", substring = true))
        composeRule.onNodeWithText("Nazwa wyświetlana: Tymczasowa nazwa").assertDoesNotExist()
    }

    @Test
    fun loginRejectsWrongPasswordAndAllowsRetry() {
        openAuthLogin()
        replaceField("auth-email", "alex@example.com")
        replaceField("auth-password", "wrong-password")
        submitAuth()

        assertEventuallyDisplayed(hasText("Sprawdź adres e-mail i hasło."))
        composeRule.onNodeWithTag("auth-login").assertIsDisplayed()
        composeRule.onNodeWithTag("tab-today").assertDoesNotExist()

        replaceField("auth-password", "example-password")
        submitAuth()
        assertEventuallyDisplayed(hasTestTag("screen-today"))
    }

    @Test
    fun activityRecreationKeepsDemoSessionAndHistoryTab() {
        startFromWelcome()
        composeRule.onNodeWithTag("tab-history").performClick()
        assertEventuallyDisplayed(hasTestTag("screen-history"))

        composeRule.activityRule.scenario.recreate()

        assertEventuallyDisplayed(hasTestTag("screen-history"))
        composeRule.onNodeWithTag("tab-history").assertIsSelected()
        composeRule.onNodeWithTag("welcome-screen").assertDoesNotExist()
    }

    @Test
    fun activityRecreationKeepsAnUnsavedProfileDraft() {
        startFromWelcome()
        openSettings()
        composeRule.onNodeWithTag("navigation-open-profile").performScrollTo().performClick()
        waitForNode(hasTestTag("profile-name"))
        replaceField("profile-name", "Niezapisana nazwa")

        composeRule.activityRule.scenario.recreate()

        assertEventuallyDisplayed(hasTestTag("profile-screen"))
        waitForNode(hasTestTag("profile-name"))
        assertFieldValue("profile-name", "Niezapisana nazwa")
    }

    @Test
    fun activityRecreationKeepsUnsavedAccessibilityPreferences() {
        startFromWelcome()
        openSettings()
        waitForNode(hasTestTag("preferences-high-contrast"))
        composeRule.onNodeWithTag("preferences-high-contrast").performScrollTo().performClick()
        composeRule.onNodeWithTag("preferences-text-175").performScrollTo().performClick()

        composeRule.activityRule.scenario.recreate()

        assertEventuallyDisplayed(hasTestTag("screen-settings"))
        waitForNode(hasTestTag("preferences-high-contrast"))
        composeRule.onNodeWithTag("preferences-high-contrast").performScrollTo().assertIsOn()
        composeRule.onNodeWithTag("preferences-text-175").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("preferences-save").performScrollTo().assertIsEnabled()
    }

    @Test
    fun registrationReportsConflictOnEmailField() {
        openAuthRegistration()
        replaceField("auth-email", "alex@example.com")
        replaceField("auth-password", "example-password")
        submitAuth()

        val error = "Konto z tym adresem e-mail już istnieje."
        assertEventuallyDisplayed(hasText(error))
        composeRule.onNodeWithTag("auth-register").assertIsDisplayed()
        composeRule.onNodeWithTag("auth-email")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, error))
        composeRule.onNodeWithTag("tab-today").assertDoesNotExist()
    }

    @Test
    fun profileDisplaysAccountEmailAnnouncesBlankNameErrorAndSavesValidName() {
        startFromWelcome()
        openSettings()
        assertEventuallyDisplayed(hasTestTag("profile-email") and hasText("alex@example.com", substring = true))
        composeRule.onNodeWithTag("navigation-open-profile").performScrollTo().performClick()
        waitForNode(hasTestTag("profile-name"))
        assertEventuallyDisplayed(hasTestTag("profile-email") and hasText("alex@example.com", substring = true))
        composeRule.onNodeWithTag("profile-email").assert(!hasSetTextAction())

        val name = composeRule.onNodeWithTag("profile-name")
        val submit = composeRule.onNodeWithTag("profile-submit")
        name.performScrollTo().performTextReplacement("   ")
        submit.performScrollTo().performClick()

        val error = "Wpisz nazwę wyświetlaną."
        composeRule.onNodeWithTag("profile-screen").assertIsDisplayed()
        composeRule.onNodeWithText(error).assertIsDisplayed()
        name.assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, error))

        name.performTextReplacement("  Ola  ")
        submit.performScrollTo().performClick()
        assertEventuallyDisplayed(hasTestTag("screen-settings"))
        assertEventuallyDisplayed(hasText("Nazwa wyświetlana: Ola"))
        pressSystemBack()
        composeRule.onNodeWithTag("screen-today").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "pl-rPL-w320dp-h470dp", fontScale = 2f)
    fun demoPreferencesSaveAndRestoreWithLargeSystemText() {
        startFromWelcome()
        openSettings()
        for (tag in listOf("preferences-simplified", "preferences-high-contrast", "preferences-text-200")) {
            waitForNode(hasTestTag(tag))
            composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        }
        composeRule.onNodeWithTag("preferences-save").performScrollTo().performClick()
        waitForNode(hasTestTag("preferences-saved"))
        composeRule.onNodeWithTag("preferences-saved").performScrollTo().assertIsDisplayed()
        pressSystemBack()
        assertSimplifiedToday()

        // Finish this host so the next activity starts with fresh in-memory services.
        composeRule.activityRule.scenario.close()
        ActivityScenario.launch(MainActivity::class.java).use {
            startFromWelcome()
            assertSimplifiedToday()
            composeRule.onNodeWithTag("tab-history").assertIsDisplayed()
            openSettings()
            waitForNode(hasTestTag("preferences-simplified"))
            composeRule.onNodeWithTag("preferences-simplified").performScrollTo().assertIsOn()
            composeRule.onNodeWithTag("preferences-high-contrast").performScrollTo().assertIsOn()
            composeRule.onNode(hasTestTag("preferences-text-200") and hasText("200%"))
                .performScrollTo()
                .assertIsSelected()
        }
    }

    @Test
    fun submitButtonBlocksAnotherTapUntilSavingCompletes() {
        val saveComplete = CompletableDeferred<Unit>()
        var submissions = 0
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                AppSubmitButton(
                    text = "Zapisz formularz",
                    onSubmit = {
                        submissions += 1
                        saveComplete.await()
                    },
                )
            }
        }

        val submit = composeRule.onNodeWithText("Zapisz formularz")
        submit.assertIsEnabled().performClick()
        composeRule.onNodeWithText("Zapisywanie…").assertIsNotEnabled().performTouchInput { click() }
        composeRule.runOnIdle { assertEquals(1, submissions) }

        saveComplete.complete(Unit)
        submit.assertIsEnabled()
    }

    @Test
    fun organizerOpensPreparationAndBothBackActionsReturnToOrganizer() {
        startFromWelcome()
        waitForTodayContent()
        composeRule.onNodeWithTag("today-open-organizer").performScrollTo().assertIsEnabled().performClick()
        composeRule.onNodeWithTag("screen-organizer").assertIsDisplayed()
        assertSelectedModel(1, "ELC-7X2-DEMO", 14)
        openPreparation()
        composeRule.onNodeWithTag("preparation-back-organizer").performScrollTo().performClick()
        composeRule.onNodeWithTag("screen-organizer").assertIsDisplayed()

        assertSelectedModel(1, "ELC-7X2-DEMO", 14)
        openPreparation()
        pressSystemBack()
        composeRule.onNodeWithTag("screen-organizer").assertIsDisplayed()
    }

    @Test
    fun organizerCatalogSearchesByCodeShowsLayoutAndBlocksInactiveModel() {
        startFromWelcome()
        composeRule.onNodeWithTag("tab-organizer").performClick()
        openManualCatalog()
        assertEventuallyDisplayed(hasTestTag("screen-organizer-catalog"))
        waitForNode(hasTestTag("organizer-model-4"))

        composeRule.onNodeWithTag("organizer-search").performScrollTo().performClick()
        composeRule.onNodeWithText("Wpisz kod produktu.").assertExists()

        replaceField("organizer-code", "BRAK-123")
        composeRule.onNodeWithTag("organizer-search").performScrollTo().performClick()
        waitForNode(hasTestTag("organizer-search-empty"))
        composeRule.onNodeWithText("Brak modelu o kodzie BRAK-123", substring = true).assertExists()

        replaceField("organizer-code", " elc-7x3 ")
        composeRule.onNodeWithTag("organizer-search").performScrollTo().performClick()
        waitForNode(hasTestTag("organizer-model-2"))
        composeRule.onNodeWithTag("organizer-model-1").assertDoesNotExist()
        composeRule.onNodeWithTag("organizer-model-2").performScrollTo().performClick()

        waitForNode(hasTestTag("organizer-details"))
        composeRule.onNodeWithText("Kasetka tygodniowa 7×3").assertExists()
        composeRule.onAllNodes(hasTestTag("organizer-layout-row")).assertCountEquals(7)
        composeRule.onNodeWithTag("organizer-compartment-102")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Pon. południe, Poniedziałek, Południe")))
        composeRule.onNodeWithTag("organizer-select").performScrollTo().assertIsEnabled().performClick()
        composeRule.onNodeWithTag("organizer-confirm").assertExists()
        composeRule.onNodeWithTag("organizer-assignment-name").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("organizer-assign").performScrollTo().assertIsEnabled()

        pressSystemBack()
        composeRule.onNodeWithTag("organizer-details").assertExists()
        pressSystemBack()
        waitForNode(hasTestTag("organizer-model-2"))
        composeRule.onNodeWithTag("organizer-show-all").performScrollTo().performClick()
        waitForNode(hasTestTag("organizer-model-4"))
        composeRule.onNodeWithTag("organizer-model-4").performScrollTo().performClick()

        waitForNode(hasTestTag("organizer-details"))
        composeRule.onNodeWithTag("organizer-inactive").assertExists()
        composeRule.onNodeWithTag("organizer-select").performScrollTo().assertIsNotEnabled()

        pressSystemBack()
        waitForNode(hasTestTag("organizer-model-4"))
        pressSystemBack()
        waitForNode(hasTestTag("organizer-scan-intro"))
        pressSystemBack()
        composeRule.onNodeWithTag("screen-organizer").assertIsDisplayed()
    }

    @Test
    fun addOrganizerWithoutCameraExplainsAndFallsBackToManualSelection() {
        shadowOf(composeRule.activity.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, false)
        openAddOrganizer()
        waitForNode(hasTestTag("organizer-scan-unavailable"))
        composeRule.onNodeWithText("Aparat jest niedostępny").assertExists()

        composeRule.onNodeWithTag("organizer-choose-manually").performScrollTo().performClick()
        waitForNode(hasTestTag("organizer-model-1"))
        pressSystemBack()
        waitForNode(hasTestTag("organizer-scan-intro"))
        pressSystemBack()
        composeRule.onNodeWithTag("screen-organizer").assertIsDisplayed()
    }

    @Test
    fun deniedCameraPermissionExplainsAndKeepsManualSelection() {
        shadowOf(composeRule.activity.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        openAddOrganizer()
        denyCameraRequest()

        composeRule.onNodeWithText("Brak dostępu do aparatu").assertExists()
        composeRule.onNodeWithTag("organizer-choose-manually").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun cameraAccessGrantedInSettingsResumesScanningOnReturn() {
        shadowOf(composeRule.activity.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        openAddOrganizer()
        denyCameraRequest()

        // The user leaves for the system settings, enables the camera and comes back to the same screen.
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        shadowOf(composeRule.activity.application).grantPermissions(Manifest.permission.CAMERA)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        // Robolectric has neither a camera nor ML Kit, so the scanner falls through to its "camera unavailable" state.
        waitForNode(hasTestTag("organizer-scan-unavailable"))
        composeRule.onNodeWithTag("organizer-scan-permission").assertDoesNotExist()
    }

    @Test
    fun retryAfterDeniedCameraAccessAsksForThePermissionAgain() {
        shadowOf(composeRule.activity.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        openAddOrganizer()
        val first = denyCameraRequest()

        composeRule.onNodeWithTag("organizer-scan-permission-retry").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(composeRule.activity).lastRequestedPermission !== first
        }
        val second = shadowOf(composeRule.activity).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.CAMERA), second.requestedPermissions.toList())
        composeRule.onNodeWithTag("organizer-choose-manually").performScrollTo().assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "pl-rPL-w320dp-h470dp", fontScale = 2f)
    fun organizerCatalogStepsOpenWithTheirHeadingVisibleWithLargeText() {
        startFromWelcome()
        composeRule.onNodeWithTag("tab-organizer").performClick()
        openManualCatalog()
        waitForNode(hasTestTag("organizer-model-4"))
        composeRule.onNodeWithTag("organizer-model-2").performScrollTo().performClick()

        waitForNode(hasTestTag("organizer-details"))
        composeRule.onNodeWithTag("organizer-model-name").assertIsDisplayed()
        composeRule.onNodeWithTag("organizer-select").performScrollTo().performClick()

        composeRule.onNodeWithTag("organizer-confirm-title").assertIsDisplayed()

        pressSystemBack()
        composeRule.onNodeWithTag("organizer-model-name").assertIsDisplayed()
        composeRule.onNodeWithTag("organizer-back-catalog").performScrollTo().performClick()
        waitForNode(hasTestTag("organizer-catalog-intro"))
        composeRule.onNodeWithTag("organizer-catalog-intro").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-rUS-w360dp-h640dp")
    fun organizerCatalogUsesEnglishDayAndTimeNames() {
        startFromWelcome()
        composeRule.onNodeWithTag("tab-organizer").performClick()
        openManualCatalog()
        waitForNode(hasTestTag("organizer-model-3"))
        composeRule.onNodeWithTag("organizer-model-3").performScrollTo().performClick()
        waitForNode(hasTestTag("organizer-details"))
        composeRule.onNodeWithText("Compartment layout").assertExists()
        composeRule.onNodeWithTag("organizer-compartment-204")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("noc, Night")))
    }

    @Test
    fun organizerSelectionIsIndependentOfDefaultAndRestoresAcrossRecreation() {
        startFromWelcome()
        composeRule.onNodeWithTag("tab-organizer").performClick()
        assertSelectedModel(1, "ELC-7X2-DEMO", 14)
        openAssignment(101)
        composeRule.onNodeWithTag("assignment-set-default").performScrollTo().performClick()
        waitForNode(hasText("Aktywna · Domyślna"))

        pressSystemBack()
        pressSystemBack()
        assertSelectedModel(1, "ELC-7X2-DEMO", 14)
        openAssignments()
        composeRule.onNodeWithTag("assignment-use-101").performScrollTo().performClick()
        assertSelectedModel(101, "ELC-7X3", 21)

        composeRule.activityRule.scenario.recreate()
        assertSelectedModel(101, "ELC-7X3", 21)
        openPreparation()
        assertEventuallyDisplayed(hasTestTag("preparation-assignment-101"))

        composeRule.onNodeWithTag("tab-today").performClick()
        assertEventuallyDisplayed(hasTestTag("plan-assignment-101"))
        openSettings()
        waitForNode(hasTestTag("preferences-simplified"))
        composeRule.onNodeWithTag("preferences-simplified").performScrollTo().performClick()
        composeRule.onNodeWithTag("preferences-save").performScrollTo().performClick()
        waitForNode(hasTestTag("preferences-saved"))
        pressSystemBack()
        waitForNode(hasText("Brak oczekujących dawek"))
        composeRule.onNodeWithText("08:00").assertDoesNotExist()
    }

    @Test
    fun organizerAssignmentCanBeNamedRenamedDeactivatedAndRemoved() {
        startFromWelcome()
        composeRule.onNodeWithTag("tab-organizer").performClick()
        openManualCatalog()
        waitForNode(hasTestTag("organizer-model-3"))
        composeRule.onNodeWithTag("organizer-model-3").performScrollTo().performClick()
        waitForNode(hasTestTag("organizer-select"))
        composeRule.onNodeWithTag("organizer-select").performScrollTo().performClick()
        replaceField("organizer-assignment-name", "  Kasetka dzienna  ")
        composeRule.onNodeWithTag("organizer-assign").performScrollTo().performClick()
        assertSelectedModel(102, "ELC-1X4", 4)
        composeRule.onNodeWithText("Kasetka dzienna").assertExists()

        openAssignment(102)
        replaceField("assignment-name", "Kasetka podróżna")
        composeRule.onNodeWithTag("assignment-save-name").performScrollTo().performClick()
        waitForNode(hasText("Kasetka podróżna"))
        composeRule.onNodeWithTag("assignment-toggle-active").performScrollTo().performClick()
        waitForNode(hasText("Nieaktywna"))

        pressSystemBack()
        composeRule.onNodeWithTag("assignment-use-102").assertDoesNotExist()
        pressSystemBack()
        assertSelectedModel(1, "ELC-7X2-DEMO", 14)
        openAssignment(102)
        composeRule.onNodeWithTag("assignment-remove").performScrollTo().performClick()
        composeRule.onNodeWithTag("assignment-remove-confirm").performClick()
        assertEventuallyDisplayed(hasTestTag("screen-organizer-assignments"))
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasTestTag("assignment-102"))
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()
        }
    }

    @Test
    fun addingMedicationValidatesDatesAndRefreshesTheList() {
        startFromWelcome()
        val newMedication = "Lek testowy"
        val medications = composeRule.onNodeWithTag("tab-medications")
        medications.performClick()
        waitForNode(hasTestTag("medications-list"))
        composeRule.onNodeWithText(newMedication).assertDoesNotExist()
        composeRule.onNodeWithTag("medications-add").performScrollTo().performClick()
        assertEventuallyDisplayed(hasTestTag("screen-medication-add"))

        replaceField("medication-name", newMedication)
        replaceField("medication-dose-amount", "0,5")
        replaceField("medication-dose-unit", "tabletki")
        replaceField("medication-start-date", "2026-02-30")
        val save = composeRule.onNodeWithTag("medication-save")
        save.performScrollTo().performClick()
        composeRule.onNodeWithTag("medication-start-date").performScrollTo().assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Error, "Wpisz istniejącą datę w formacie RRRR-MM-DD."),
        )

        replaceField("medication-start-date", "2026-11-02")
        replaceField("medication-end-date", "2026-11-01")
        save.performScrollTo().performClick()
        composeRule.onNodeWithTag("medication-end-date").performScrollTo().assert(
            SemanticsMatcher.expectValue(SemanticsProperties.Error, "Data końca nie może być wcześniejsza niż data początku."),
        )

        replaceField("medication-end-date", "2026-11-03")
        save.performScrollTo().performClick()
        assertEventuallyDisplayed(hasTestTag("screen-medications"))
        waitForNode(hasText(newMedication))
        composeRule.onNodeWithText(newMedication).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("tab-history").performClick()
        composeRule.onNodeWithTag("screen-history").assertIsDisplayed()
        medications.performClick()
        waitForNode(hasText(newMedication))
        composeRule.onNodeWithText(newMedication).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun bottomTabsOpenSectionsDirectlyAndExposeSelection() {
        startFromWelcome()
        composeRule.onNodeWithTag("tab-today").assertIsSelected()
        for (section in listOf("organizer", "medications", "history", "today")) {
            val tab = composeRule.onNodeWithTag("tab-$section")
            tab.assertIsDisplayed().assertIsNotSelected().performClick()
            composeRule.onNodeWithTag("screen-$section").assertIsDisplayed()
            tab.assertIsSelected()
        }
    }

    @Test
    @Config(qualifiers = "pl-rPL-w320dp-h470dp", fontScale = 2f)
    fun welcomeAndBottomTabsRemainReachableWithLargeTextOnSmallScreen() {
        assertEquals(2f, composeRule.activity.resources.configuration.fontScale, 0f)
        startFromWelcome()
        for (section in listOf("today", "organizer", "medications", "history")) {
            composeRule.onNodeWithTag("tab-$section").assertIsDisplayed()
        }
        composeRule.onNodeWithTag("tab-history").performClick().assertIsSelected()
        composeRule.onNodeWithTag("screen-history").assertIsDisplayed()
    }

    private fun startFromWelcome() {
        assertEventuallyDisplayed(hasTestTag("welcome-screen"))
        composeRule.onNodeWithTag("welcome-start").performScrollTo().assertIsDisplayed().performClick()
        assertEventuallyDisplayed(hasTestTag("screen-today"))
    }

    private fun openAuthLogin() {
        assertEventuallyDisplayed(hasTestTag("welcome-screen"))
        composeRule.onNodeWithTag("welcome-login").performScrollTo().performClick()
        composeRule.onNodeWithTag("auth-login").assertIsDisplayed()
    }

    private fun openAuthRegistration() {
        openAuthLogin()
        composeRule.onNodeWithTag("auth-open-register").performScrollTo().performClick()
        composeRule.onNodeWithTag("auth-register").assertIsDisplayed()
    }

    private fun replaceField(tag: String, value: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performTextReplacement(value)
    }

    private fun assertFieldValue(tag: String, value: String) {
        composeRule.onNodeWithTag(tag)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(value)))
    }

    private fun submitAuth() {
        composeRule.onNodeWithTag("auth-submit").performScrollTo().performClick()
    }

    private fun waitForNode(matcher: SemanticsMatcher) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
    }

    private fun assertEventuallyDisplayed(matcher: SemanticsMatcher) {
        waitForNode(matcher)
        composeRule.onNode(matcher).assertIsDisplayed()
    }

    private fun waitForTodayContent() {
        // The summary changes the position of both actions. New accounts have no organizer yet.
        waitForNode(hasTestTag("simplified-dose") or hasText("Brak aktywnej kasetki"))
    }

    private fun openSettings() {
        waitForTodayContent()
        composeRule.onNodeWithTag("today-open-settings").performScrollTo().performClick()
        assertEventuallyDisplayed(hasTestTag("screen-settings"))
    }

    private fun signOut() {
        composeRule.onNodeWithTag("settings-sign-out").performScrollTo().performClick()
        assertEventuallyDisplayed(hasTestTag("auth-login"))
    }

    private fun assertSimplifiedToday() {
        waitForNode(hasTestTag("simplified-dose"))
        composeRule.onNodeWithTag("simplified-dose").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("today-open-plan").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("today-open-organizer").performScrollTo().assertIsDisplayed()
    }

    private fun openPreparation() {
        waitForNode(hasTestTag("organizer-open-preparation"))
        composeRule.onNodeWithTag("organizer-open-preparation")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .performClick()
        composeRule.onNodeWithTag("screen-preparation").assertIsDisplayed()
    }

    private fun assertSelectedModel(assignmentId: Long, productCode: String, compartments: Int) {
        // The card appears before its model details load and move the buttons below it.
        assertEventuallyDisplayed(
            hasTestTag("selected-assignment-$assignmentId") and
                hasAnyDescendant(hasText("Kod produktu: $productCode")) and
                hasAnyDescendant(hasText("Liczba przegródek: $compartments")),
        )
    }

    private fun openAssignments() {
        composeRule.onNodeWithTag("organizer-open-assignments").performScrollTo().performClick()
        assertEventuallyDisplayed(hasTestTag("screen-organizer-assignments"))
    }

    private fun openAssignment(id: Long) {
        openAssignments()
        waitForNode(hasTestTag("assignment-edit-$id"))
        composeRule.onNodeWithTag("assignment-edit-$id").performScrollTo().performClick()
        assertEventuallyDisplayed(hasTestTag("screen-organizer-assignment"))
    }

    private fun openAddOrganizer() {
        startFromWelcome()
        composeRule.onNodeWithTag("tab-organizer").performClick()
        composeRule.onNodeWithTag("organizer-add").performScrollTo().performClick()
        waitForNode(hasTestTag("organizer-scan-intro"))
    }

    /** Answers the scanner's camera request with a denial and waits for the explanation. */
    private fun denyCameraRequest(): ShadowActivity.PermissionsRequest {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            shadowOf(composeRule.activity).lastRequestedPermission != null
        }
        val request = shadowOf(composeRule.activity).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.CAMERA), request.requestedPermissions.toList())
        composeRule.runOnIdle {
            composeRule.activity.onRequestPermissionsResult(
                request.requestCode,
                request.requestedPermissions,
                intArrayOf(PackageManager.PERMISSION_DENIED),
            )
        }
        waitForNode(hasTestTag("organizer-scan-permission"))
        return request
    }

    /** The manual choice is offered in every scanner state, with or without a camera. */
    private fun openManualCatalog() {
        composeRule.onNodeWithTag("organizer-add").performScrollTo().performClick()
        waitForNode(hasTestTag("organizer-choose-manually"))
        composeRule.onNodeWithTag("organizer-choose-manually").performScrollTo().performClick()
    }

    private fun pressSystemBack() {
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
    }
}
