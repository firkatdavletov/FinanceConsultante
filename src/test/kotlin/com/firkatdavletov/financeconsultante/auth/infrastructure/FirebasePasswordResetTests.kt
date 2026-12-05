package com.firkatdavletov.financeconsultante.auth.infrastructure

import com.firkatdavletov.financeconsultante.auth.application.FirebaseAuthenticationService
import com.firkatdavletov.financeconsultante.auth.application.FirebaseAuthenticationUnavailable
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.client.RestClient
import java.net.SocketTimeoutException
import kotlin.test.assertFailsWith

class FirebasePasswordResetTests {
    private val builder = RestClient.builder().baseUrl("https://firebase.example.test")
    private val firebase = MockRestServiceServer.bindTo(builder).build()
    private val passwordReset = FirebaseRestPasswordReset(builder.build(), "test-key")
    private val mvc =
        MockMvcBuilders
            .standaloneSetup(
                FirebaseAuthenticationController(
                    Mockito.mock(FirebaseAuthenticationService::class.java),
                    { error("Unexpected email lookup") },
                    passwordReset,
                ),
            ).setControllerAdvice(FirebaseAuthenticationErrors())
            .build()

    @Test
    fun `sends a localized Firebase password reset email without authentication`() {
        firebaseRequest().andRespond(withSuccess("""{"email":"$EMAIL"}""", MediaType.APPLICATION_JSON))

        expectAccepted("  $EMAIL  ")

        firebase.verify()
    }

    @Test
    fun `an unknown or disabled account receives the same neutral response`() {
        for (code in listOf("EMAIL_NOT_FOUND", "USER_DISABLED")) {
            firebaseError(code)

            expectAccepted()

            firebase.verify()
            firebase.reset()
        }
    }

    @Test
    fun `malformed address fails before contacting Firebase`() {
        mvc
            .perform(reset("invalid"))
            .andExpect(MockMvcResultMatchers.status().isBadRequest)
            .andExpect(MockMvcResultMatchers.jsonPath("$.code").value("invalid_email"))

        firebase.verify()
    }

    @Test
    fun `Firebase can reject an email that passes local validation`() {
        firebaseError("INVALID_EMAIL")

        mvc
            .perform(reset())
            .andExpect(MockMvcResultMatchers.status().isBadRequest)
            .andExpect(MockMvcResultMatchers.jsonPath("$.code").value("invalid_email"))

        firebase.verify()
    }

    @Test
    fun `Firebase applies its rate limit without retrying delivery`() {
        firebaseError("RESET_PASSWORD_EXCEED_LIMIT : Too many attempts")
        expectRateLimited()
        firebase.verify()
        firebase.reset()

        firebaseRequest().andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS))
        expectRateLimited()
        firebase.verify()
    }

    @Test
    fun `Firebase timeouts and upstream errors are unavailable`() {
        firebaseRequest().andRespond(withException(SocketTimeoutException()))
        expectUnavailable()
        firebase.verify()
        firebase.reset()

        firebaseRequest().andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR))
        expectUnavailable()
        firebase.verify()
    }

    @Test
    fun `a missing Firebase key fails without contacting Firebase`() {
        assertFailsWith<FirebaseAuthenticationUnavailable> {
            FirebaseRestPasswordReset(builder.build(), "").send(EMAIL)
        }
        firebase.verify()
    }

    private fun firebaseRequest() =
        firebase
            .expect(requestTo("https://firebase.example.test/v1/accounts:sendOobCode?key=test-key"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(header("X-Firebase-Locale", "ru"))
            .andExpect(content().json("""{"requestType":"PASSWORD_RESET","email":"$EMAIL"}"""))

    private fun firebaseError(code: String) {
        firebaseRequest().andRespond(
            withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""{"error":{"code":400,"message":"$code"}}"""),
        )
    }

    private fun expectAccepted(email: String = EMAIL) {
        mvc
            .perform(reset(email))
            .andExpect(MockMvcResultMatchers.status().isNoContent)
            .andExpect(MockMvcResultMatchers.header().string("Cache-Control", "no-store"))
            .andExpect(MockMvcResultMatchers.content().string(""))
    }

    private fun expectUnavailable() {
        mvc
            .perform(reset())
            .andExpect(MockMvcResultMatchers.status().isServiceUnavailable)
            .andExpect(MockMvcResultMatchers.jsonPath("$.code").value("auth_unavailable"))
    }

    private fun expectRateLimited() {
        mvc
            .perform(reset())
            .andExpect(MockMvcResultMatchers.status().isTooManyRequests)
            .andExpect(MockMvcResultMatchers.jsonPath("$.code").value("password_reset_rate_limited"))
    }

    private fun reset(email: String = EMAIL) =
        post("/api/v4/auth/password-reset").contentType(MediaType.APPLICATION_JSON).content("""{"email":"$email"}""")

    private companion object {
        const val EMAIL = "user@example.test"
    }
}
