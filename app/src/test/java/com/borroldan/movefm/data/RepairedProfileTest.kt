package com.borroldan.movefm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepairedProfileTest {
    private val entered = PendingProfile("u1", UserProfile("roli", "roli@example.com"))

    @Test
    fun aStoredProfileWithAUsernameIsLeftAlone() {
        assertNull(repairedProfile("u1", UserProfile("roli", "roli@example.com"), entered, "roli@example.com"))
    }

    @Test
    fun aMissingProfileIsCreatedFromTheUsernameEnteredAtRegistration() {
        assertEquals(UserProfile("roli", "roli@example.com"), repairedProfile("u1", null, entered, "roli@example.com"))
    }

    @Test
    fun anotherAccountsEnteredProfileIsNotUsed() {
        assertEquals(UserProfile("other", "other@example.com"), repairedProfile("u2", null, entered, "other@example.com"))
    }

    @Test
    fun withoutAnEnteredProfileTheEmailBeforeTheAtStandsIn() {
        assertEquals(UserProfile("someone", "someone@example.com"), repairedProfile("u1", null, null, "someone@example.com"))
    }

    @Test
    fun aStoredEmailIsKeptWhenOnlyTheUsernameIsMissing() {
        assertEquals(UserProfile("roli", "stored@example.com"), repairedProfile("u1", UserProfile("", "stored@example.com"), entered, "roli@example.com"))
    }

    @Test
    fun withNothingToGoOnNothingIsWritten() {
        assertNull(repairedProfile("u1", null, null, null))
    }
}
