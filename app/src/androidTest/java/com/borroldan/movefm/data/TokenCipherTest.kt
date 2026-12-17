package com.borroldan.movefm.data

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on a device or emulator, because the key lives in the Android Keystore. */
@RunWith(AndroidJUnit4::class)
class TokenCipherTest {
    private val cipher = TokenCipher()
    private val secret = """{"refresh_token":"example-refresh-token"}"""

    @Test
    fun decryptReturnsTheOriginalText() {
        assertEquals(secret, cipher.decrypt(cipher.encrypt(secret)))
    }

    @Test
    fun ciphertextDoesNotContainThePlainText() {
        val encrypted = cipher.encrypt(secret)
        val bytes = String(Base64.decode(encrypted, Base64.NO_WRAP), Charsets.ISO_8859_1)
        assertFalse(bytes.contains("example-refresh-token"))
    }

    @Test
    fun encryptingTwiceGivesDifferentCiphertexts() {
        // A fresh IV per encryption, so equal tokens cannot be recognised from the stored data.
        assertNotEquals(cipher.encrypt(secret), cipher.encrypt(secret))
    }

    @Test
    fun tamperedCiphertextIsRejected() {
        val bytes = Base64.decode(cipher.encrypt(secret), Base64.NO_WRAP)
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 1).toByte()
        assertThrows(Exception::class.java) { cipher.decrypt(Base64.encodeToString(bytes, Base64.NO_WRAP)) }
    }
}
