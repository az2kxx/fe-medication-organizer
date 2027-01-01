package com.elcomp.medicationorganizer.features.organizers.data

import com.elcomp.medicationorganizer.core.demo.TimeOfDay
import com.elcomp.medicationorganizer.core.network.ApiClient
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.apiJson
import com.elcomp.medicationorganizer.core.network.configureApiClient
import com.elcomp.medicationorganizer.core.network.liveHttpClient
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import com.elcomp.medicationorganizer.features.auth.data.dto.RegisterRequest
import com.elcomp.medicationorganizer.features.organizers.data.dto.OrganizerLayoutResponse
import com.elcomp.medicationorganizer.features.organizers.domain.layoutRows
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

class LiveOrganizerSmokeTest {
    private val origin = "http://127.0.0.1:8080"

    @Test
    fun accountsKeepSeparateAssignmentsAndDefaultsAfterSignIn() {
        // A direct JUnit run from the IDE must not write to a local database by accident.
        assumeTrue(System.getProperty("fe21LiveOrganizers") == "true")
        val services = AppServices.create(ApiSettings.Live(origin))
        try {
            runBlocking { services.verifyAssignments() }
        } finally {
            services.close()
        }
    }

    private suspend fun AppServices.verifyAssignments() {
        val first = registerAndSignIn()
        val created = createModel()
        val repo = organizerLayouts
        val model = repo.catalog().single { it.productCode == created.productCode }
        assertEquals(created.id, model.id)
        assertTrue(model.active)
        val home = repo.assign(model.id, "Dom")
        val spare = repo.assign(model.id, null)
        assertNotEquals(home.id, spare.id)
        repo.setDefault(home.id, true)
        assertEquals(home.id, repo.assignedOrganizers().single { it.isDefault }.id)
        repo.setDefault(spare.id, true)
        session.signOut()

        val second = registerAndSignIn()
        val travel = repo.assign(model.id, "Wyjazd")
        repo.setDefault(travel.id, true)
        val savedTravel = repo.assignedOrganizers().single()
        assertEquals(travel.id, savedTravel.id)
        assertEquals(model.id, savedTravel.organizerModelId)
        assertEquals("Wyjazd", savedTravel.displayName)
        assertTrue(savedTravel.isDefault)
        session.signOut()

        signIn(first)
        val mine = repo.assignedOrganizers()
        assertEquals(2, mine.size)
        assertEquals(mapOf(home.id to "Dom", spare.id to null), mine.associate { it.id to it.displayName })
        assertTrue(mine.all { it.active && it.organizerModelId == model.id })
        val primary = mine.single { it.isDefault }
        assertEquals(spare.id, primary.id)
        val row = repo.model(primary.organizerModelId).layoutRows().single()
        assertEquals(1, row.dayOfWeek)
        assertEquals(listOf(0, 1), row.compartments.map { it.positionIndex })
        assertEquals(listOf(TimeOfDay.MORNING, TimeOfDay.EVENING), row.compartments.map { it.timeOfDay })
        assertEquals(model.layoutRows().single(), row)
        assertEquals(created.compartments.sortedBy { it.positionIndex }.map { it.id }, row.compartments.map { it.id })

        repo.setDefault(primary.id, false)
        val cleared = repo.assignedOrganizers()
        assertEquals(mine.map { it.copy(isDefault = false) }.toSet(), cleared.toSet())
        session.signOut()

        signIn(second)
        assertEquals(savedTravel, repo.assignedOrganizers().single())
    }

    private suspend fun AppServices.registerAndSignIn(): LoginRequest {
        val email = "fe21-${UUID.randomUUID()}@example.test"
        val password = UUID.randomUUID().toString().replace("-", "")
        auth.register(RegisterRequest(email, password, "FE21 smoke"))
        val login = LoginRequest(email, password)
        signIn(login)
        assertTrue(organizerLayouts.assignedOrganizers().isEmpty())
        return login
    }

    // Only the test seeds the catalog. All reads and assignment writes use the app repository.
    private suspend fun AppServices.createModel(): OrganizerLayoutResponse {
        val fixture = checkNotNull(javaClass.getResource("/fixtures/organizers/backend-create-model.json"))
        val payload = apiJson.parseToJsonElement(fixture.readText().replace("SUFFIX", UUID.randomUUID().toString()))
        val client = liveHttpClient { configureApiClient() }
        try {
            return ApiClient(client, origin, session).post("/api/organizers", payload, requiresSession = true)
        } finally {
            client.close()
        }
    }
}
