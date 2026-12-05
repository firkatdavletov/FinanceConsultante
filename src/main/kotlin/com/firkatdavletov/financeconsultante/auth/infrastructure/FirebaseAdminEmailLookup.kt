package com.firkatdavletov.financeconsultante.auth.infrastructure

import com.firkatdavletov.financeconsultante.auth.application.FirebaseAuthenticationUnavailable
import com.firkatdavletov.financeconsultante.auth.application.FirebaseEmailLookup
import com.google.firebase.auth.AuthErrorCode
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException

class FirebaseAdminEmailLookup(
    private val auth: () -> FirebaseAuth,
) : FirebaseEmailLookup {
    override fun exists(email: String): Boolean =
        try {
            auth().getUserByEmail(email)
            true
        } catch (error: FirebaseAuthException) {
            if (error.authErrorCode != AuthErrorCode.USER_NOT_FOUND) throw FirebaseAuthenticationUnavailable()
            false
        }
}
