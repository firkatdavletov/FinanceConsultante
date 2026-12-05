package com.firkatdavletov.financeconsultante.auth.infrastructure

import com.firkatdavletov.financeconsultante.auth.application.EmailNotVerified
import com.firkatdavletov.financeconsultante.auth.application.FirebaseAuthenticationService
import com.firkatdavletov.financeconsultante.auth.application.FirebaseAuthenticationUnavailable
import com.firkatdavletov.financeconsultante.auth.application.FirebaseEmailLookup
import com.firkatdavletov.financeconsultante.auth.application.FirebasePasswordReset
import com.firkatdavletov.financeconsultante.auth.application.InvalidFirebaseToken
import com.firkatdavletov.financeconsultante.auth.application.InvalidPasswordResetEmail
import com.firkatdavletov.financeconsultante.auth.application.PasswordResetRateLimited
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.http.CacheControl
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.bind.annotation.RestControllerAdvice

@RestController
@ConditionalOnProperty(prefix = "app.firebase-auth", name = ["enabled"], havingValue = "true")
class FirebaseAuthenticationController(
    private val service: FirebaseAuthenticationService,
    private val emailLookup: FirebaseEmailLookup,
    private val passwordReset: FirebasePasswordReset,
) {
    @PostMapping("/api/v4/auth/firebase")
    fun authenticate(
        @RequestHeader(HttpHeaders.AUTHORIZATION, required = false) authorization: String?,
    ) = ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.authenticate(authorization))

    @PostMapping("/api/v4/auth/email-exists")
    fun emailExists(
        @RequestBody request: EmailAddressRequest,
    ): ResponseEntity<EmailLookupResponse> {
        val result = EmailLookupResponse(emailLookup.exists(validateEmail(request.email)))
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result)
    }

    @PostMapping("/api/v4/auth/password-reset")
    fun requestPasswordReset(
        @RequestBody request: EmailAddressRequest,
    ): ResponseEntity<Void> {
        passwordReset.send(validateEmail(request.email))
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build()
    }

    private fun validateEmail(value: String?): String {
        val email = value.orEmpty().trim()
        if (email.length > MAX_EMAIL_LENGTH || !EMAIL_PATTERN.matches(email)) throw InvalidAuthEmail()
        return email
    }

    private companion object {
        const val MAX_EMAIL_LENGTH = 254
        val EMAIL_PATTERN = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
    }
}

data class EmailAddressRequest(
    val email: String? = null,
)

data class EmailLookupResponse(
    val exists: Boolean,
)

private class InvalidAuthEmail : RuntimeException()

@RestControllerAdvice(assignableTypes = [FirebaseAuthenticationController::class])
class FirebaseAuthenticationErrors {
    @ExceptionHandler(InvalidAuthEmail::class, InvalidPasswordResetEmail::class)
    fun invalidEmail(): ResponseEntity<Map<String, String>> =
        ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(mapOf("code" to "invalid_email"))

    @ExceptionHandler(PasswordResetRateLimited::class)
    fun passwordResetRateLimited(): ResponseEntity<Map<String, String>> =
        ResponseEntity
            .status(HttpStatus.TOO_MANY_REQUESTS)
            .cacheControl(CacheControl.noStore())
            .body(mapOf("code" to "password_reset_rate_limited"))

    @ExceptionHandler(EmailNotVerified::class)
    fun emailNotVerified(): ResponseEntity<Map<String, String>> =
        ResponseEntity
            .status(HttpStatus.FORBIDDEN)
            .cacheControl(CacheControl.noStore())
            .body(mapOf("code" to "email_not_verified"))

    @ExceptionHandler(InvalidFirebaseToken::class)
    fun unauthorized(): ResponseEntity<Map<String, String>> =
        ResponseEntity
            .status(HttpStatus.UNAUTHORIZED)
            .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
            .cacheControl(CacheControl.noStore())
            .body(mapOf("code" to "unauthorized"))

    @ExceptionHandler(FirebaseAuthenticationUnavailable::class)
    fun unavailable(): ResponseEntity<Map<String, String>> =
        ResponseEntity
            .status(HttpStatus.SERVICE_UNAVAILABLE)
            .cacheControl(CacheControl.noStore())
            .body(mapOf("code" to "auth_unavailable"))
}
