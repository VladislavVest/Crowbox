package com.vladislavvest.crowbox.data

import java.security.MessageDigest

/** Секретные папки: пароль хранится только как отпечаток (хеш), сам пароль нигде не лежит. */
object Secret {
    fun hash(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + ":" + pin).toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun validPin(pin: String) = pin.length in 4..8 && pin.all(Char::isDigit)
}
