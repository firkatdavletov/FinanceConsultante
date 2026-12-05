package com.firkatdavletov.financeconsultante.auth.infrastructure

import com.firkatdavletov.financeconsultante.auth.application.FirebaseAuthenticationUnavailable
import com.firkatdavletov.financeconsultante.auth.application.FirebasePasswordReset
import com.firkatdavletov.financeconsultante.auth.application.InvalidPasswordResetEmail
import com.firkatdavletov.financeconsultante.auth.application.PasswordResetRateLimited
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.client.RestClientResponseException

internal class FirebaseRestPasswordReset(
    private val client: RestClient,
    private val webApiKey: String,
) : FirebasePasswordReset {
    override fun send(email: String) {
        if (webApiKey.isBlank()) throw FirebaseAuthenticationUnavailable()
        val accepted =
            try {
                client
                    .post()
                    .uri("/v1/accounts:sendOobCode?key={key}", webApiKey)
                    .header("X-Firebase-Locale", "ru")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(mapOf("requestType" to "PASSWORD_RESET", "email" to email))
                    .retrieve()
                    .toBodilessEntity()
                    .statusCode
                    .is2xxSuccessful
            } catch (failure: RestClientResponseException) {
                return handleFirebaseFailure(failure)
            } catch (_: RestClientException) {
                false
            }
        if (!accepted) throw FirebaseAuthenticationUnavailable()
    }

    private fun handleFirebaseFailure(failure: RestClientResponseException) {
        val code = if (failure.statusCode == HttpStatus.BAD_REQUEST) firebaseErrorCode(failure) else null
        val rateLimited = code == "TOO_MANY_ATTEMPTS_TRY_LATER" || code == "RESET_PASSWORD_EXCEED_LIMIT"
        val error =
            when {
                failure.statusCode == HttpStatus.TOO_MANY_REQUESTS || rateLimited -> PasswordResetRateLimited()
                code == "EMAIL_NOT_FOUND" || code == "USER_DISABLED" -> return
                code == "INVALID_EMAIL" -> InvalidPasswordResetEmail()
                else -> FirebaseAuthenticationUnavailable()
            }
        throw error
    }

    private fun firebaseErrorCode(failure: RestClientResponseException): String? =
        try {
            failure
                .getResponseBodyAs(FirebaseErrorResponse::class.java)
                ?.error
                ?.message
                ?.substringBefore(':')
                ?.trim()
        } catch (_: RestClientException) {
            null
        }

    private data class FirebaseErrorResponse(
        val error: FirebaseError? = null,
    )

    private data class FirebaseError(
        val message: String? = null,
    )
}
