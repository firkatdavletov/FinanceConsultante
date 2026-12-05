package com.firkatdavletov.financeconsultante.auth.application

fun interface FirebaseEmailLookup {
    fun exists(email: String): Boolean
}
