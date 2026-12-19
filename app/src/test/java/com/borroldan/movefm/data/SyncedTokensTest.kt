package com.borroldan.movefm.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncedTokensTest {
    private val aliceTokens = SpotifyTokens("alice-refresh", "alice-access", 1L, ownerUid = "alice")

    @Test
    fun anotherAccountsTokensAreReplacedByTheLoggedInAccountsOwn() {
        assertEquals(SpotifyTokens("bob-refresh", ownerUid = "bob"), syncedTokens("bob", aliceTokens, "bob-refresh"))
    }

    @Test
    fun anotherAccountsTokensAreDroppedWhenTheLoggedInAccountHasNone() {
        assertNull(syncedTokens("bob", aliceTokens, null))
    }

    @Test
    fun anotherAccountsUnuploadedRotatedTokenIsNeverKeptForTheLoggedInAccount() {
        assertNull(syncedTokens("bob", aliceTokens.copy(pendingUpload = true), null))
    }

    @Test
    fun anUnuploadedRotatedTokenWaitsForItsOwnerAfterLoggingOut() {
        val pending = aliceTokens.copy(pendingUpload = true)
        assertEquals(pending, syncedTokens(null, pending, null))
        assertEquals(pending, syncedTokens("alice", pending, "older-refresh"))
    }

    @Test
    fun otherTokensAreClearedWhenNobodyIsLoggedIn() {
        assertNull(syncedTokens(null, aliceTokens, null))
        assertNull(syncedTokens(null, aliceTokens.copy(pendingUpload = true, ownerUid = null), null))
    }

    @Test
    fun theOwnersTokensAreKeptWhileTheStoredTokenMatches() {
        assertEquals(aliceTokens, syncedTokens("alice", aliceTokens, "alice-refresh"))
    }

    @Test
    fun aTokenChangedOnAnotherDeviceIsTakenOver() {
        assertEquals(SpotifyTokens("new-refresh", ownerUid = "alice"), syncedTokens("alice", aliceTokens, "new-refresh"))
    }

    @Test
    fun tokensFromOlderBuildsAreAdoptedByTheLoggedInAccount() {
        assertEquals(aliceTokens, syncedTokens("alice", aliceTokens.copy(ownerUid = null), "alice-refresh"))
    }
}
