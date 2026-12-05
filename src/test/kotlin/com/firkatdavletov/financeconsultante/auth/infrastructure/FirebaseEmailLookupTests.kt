package com.firkatdavletov.financeconsultante.auth.infrastructure

import com.firkatdavletov.financeconsultante.auth.application.FirebaseAuthenticationService
import com.google.firebase.ErrorCode
import com.google.firebase.auth.AuthErrorCode
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.UserRecord
import org.junit.jupiter.api.Test
import org.mockito.Mockito
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders

class FirebaseEmailLookupTests {
    private val auth = Mockito.mock(FirebaseAuth::class.java)
    private val email = "user@example.test"
    private val mvc =
        MockMvcBuilders
            .standaloneSetup(
                FirebaseAuthenticationController(
                    Mockito.mock(FirebaseAuthenticationService::class.java),
                    FirebaseAdminEmailLookup { auth },
                    { error("Unexpected password reset") },
                ),
            ).setControllerAdvice(FirebaseAuthenticationErrors())
            .build()

    @Test
    fun `existing Firebase account returns true without a token`() {
        Mockito.`when`(auth.getUserByEmail(email)).thenReturn(Mockito.mock(UserRecord::class.java))
        mvc
            .perform(lookup("  $email  "))
            .andExpect(status().isOk)
            .andExpect(header().string("Cache-Control", "no-store"))
            .andExpect(jsonPath("$.exists").value(true))
        Mockito.verify(auth).getUserByEmail(email)
    }

    @Test
    fun `only a missing Firebase user returns false`() {
        Mockito.`when`(auth.getUserByEmail(email)).thenThrow(failure(AuthErrorCode.USER_NOT_FOUND))
        mvc
            .perform(lookup(email))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.exists").value(false))
    }

    @Test
    fun `invalid input stops before Firebase`() {
        mvc
            .perform(lookup("invalid"))
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("invalid_email"))
        Mockito.verifyNoInteractions(auth)
    }

    @Test
    fun `a Firebase failure returns 503`() {
        Mockito.`when`(auth.getUserByEmail(email)).thenThrow(failure(AuthErrorCode.CERTIFICATE_FETCH_FAILED))
        mvc
            .perform(lookup(email))
            .andExpect(status().isServiceUnavailable)
            .andExpect(jsonPath("$.code").value("auth_unavailable"))
            .andExpect(jsonPath("$.exists").doesNotExist())
    }

    private fun lookup(value: String) =
        post("/api/v4/auth/email-exists").contentType("application/json").content("""{"email":"$value"}""")

    private fun failure(code: AuthErrorCode) =
        FirebaseAuthException(ErrorCode.UNKNOWN, "Synthetic failure", null, null, code)
}
