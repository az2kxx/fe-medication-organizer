package com.elcomp.medicationorganizer.core.session

import com.elcomp.medicationorganizer.core.network.ApiError
import com.elcomp.medicationorganizer.core.network.ApiException
import com.elcomp.medicationorganizer.core.network.ApiSettings
import com.elcomp.medicationorganizer.core.network.AppServices
import com.elcomp.medicationorganizer.core.network.apiJson
import com.elcomp.medicationorganizer.features.auth.data.dto.LoginRequest
import com.elcomp.medicationorganizer.features.auth.data.dto.RegisterRequest
import com.elcomp.medicationorganizer.features.auth.data.dto.TokenResponse
import com.elcomp.medicationorganizer.features.profile.data.AccessibilityPreferences
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

class LiveAccountSmokeTest {
    @Test
    fun preferencesSurviveSignInAndStayWithTheirOwner() = withBackend {
        val first = registerAccount()
        signIn(first)
        val defaults = AccessibilityPreferences.Default
        assertEquals(defaults, preferences.preferences())

        val saved = fixture<AccessibilityPreferences>("preferences/live-response.json")
        assertEquals(saved, preferences.savePreferences(defaults, saved))
        // A second client saves a larger font while the first still displays 250%.
        val larger = saved.copy(textScale = 300)
        val other = AppServices.create(settings)
        try {
            other.signIn(first)
            assertEquals(saved, other.preferences.preferences())
            assertEquals(larger, other.preferences.savePreferences(saved, larger))
        } finally {
            other.close()
        }
        val large = larger.copy(simplifiedMode = true)
        assertEquals(large, preferences.savePreferences(saved, saved.copy(simplifiedMode = true)))
        session.signOut()

        val second = registerAccount()
        signIn(second)
        assertEquals(defaults, preferences.preferences())
        session.signOut()

        signIn(first)
        assertEquals(large, preferences.preferences())
        assertEquals(defaults, preferences.savePreferences(large, defaults))
        assertEquals(defaults, preferences.preferences())
    }

    @Test
    fun protectedReadRejectsFixtureTokenAndAllowsFreshLogin() = withBackend {
        session.signIn { fixture<TokenResponse>("auth/login-response.json") }
        val error = assertFailsWith<ApiException> { preferences.preferences() }
        assertEquals(401, error.statusCode)
        assertEquals(ApiError.UNAUTHORIZED, error.error)
        assertEquals(SessionState.SignedOut(SignOutReason.UNAUTHORIZED), session.state.value)

        val malformed = assertFailsWith<ApiException> {
            auth.register(RegisterRequest(randomEmail(), "short"))
        }
        assertEquals(400, malformed.statusCode)
        assertEquals(ApiError.INVALID_REQUEST, malformed.error)
        val account = registerAccount()
        val conflict = assertFailsWith<ApiException> {
            auth.register(RegisterRequest(account.email, account.password))
        }
        assertEquals(409, conflict.statusCode)
        assertEquals(ApiError.CONFLICT, conflict.error)
        val invalid = assertFailsWith<ApiException> {
            signIn(LoginRequest(account.email, "incorrect-password"))
        }
        assertEquals(401, invalid.statusCode)
        assertEquals(ApiError.UNAUTHORIZED, invalid.error)
        assertIs<SessionState.SignedOut>(session.state.value)
        signIn(account)
        assertIs<SessionState.SignedIn>(session.state.value)
        assertEquals(AccessibilityPreferences.Default, preferences.preferences())
    }

    private fun withBackend(test: suspend AppServices.() -> Unit) {
        // Also guard direct JUnit runs from an IDE.
        assumeTrue(System.getProperty("fe21LiveSmoke") == "true")
        val services = AppServices.create(ApiSettings.Live("http://127.0.0.1:8080"))
        try {
            assertNull(services.demo)
            runBlocking { services.test() }
        } finally {
            services.close()
        }
    }

    private fun randomEmail() = "fe21-${UUID.randomUUID()}@example.test"

    private suspend fun AppServices.registerAccount(): LoginRequest {
        val email = randomEmail()
        val password = UUID.randomUUID().toString().replace("-", "")
        val user = auth.register(RegisterRequest(email, password, "FE21 smoke"))
        assertTrue(user.id > 0 && user.enabled)
        assertEquals(email, user.email)
        return LoginRequest(email, password)
    }

    private inline fun <reified T> fixture(path: String): T =
        apiJson.decodeFromString(checkNotNull(javaClass.getResource("/fixtures/$path")).readText())
}
