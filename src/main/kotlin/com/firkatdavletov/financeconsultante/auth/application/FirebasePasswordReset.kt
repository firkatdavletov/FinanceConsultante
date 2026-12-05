package com.firkatdavletov.financeconsultante.auth.application

fun interface FirebasePasswordReset {
    fun send(email: String)
}

class PasswordResetRateLimited : RuntimeException()

class InvalidPasswordResetEmail : RuntimeException()
