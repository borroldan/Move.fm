package com.borroldan.movefm.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** What the app keeps about a user besides the login: a username and the e-mail address (no full name). */
data class UserProfile(val username: String = "", val email: String = "")

/** A profile entered at registration for the account [uid], kept on the device until it is saved. */
data class PendingProfile(val uid: String, val profile: UserProfile)

private const val DATABASE_TIMEOUT_MS = 10_000L
private const val TAG = "MoveFmAuth"

/**
 * The profile to write for the account [uid] when the stored one ([stored], null if there is none)
 * lacks a username; null if nothing needs writing. The username entered at registration on this
 * device ([pending]) comes first; without it, the part of the e-mail address before the @ stands in.
 */
internal fun repairedProfile(uid: String, stored: UserProfile?, pending: PendingProfile?, accountEmail: String?): UserProfile? {
    if (!stored?.username.isNullOrBlank()) return null
    val entered = pending?.takeIf { it.uid == uid }?.profile
    val email = stored?.email?.takeIf { it.isNotBlank() } ?: entered?.email?.takeIf { it.isNotBlank() } ?: accountEmail.orEmpty()
    val username = entered?.username?.takeIf { it.isNotBlank() } ?: email.substringBefore('@')
    return if (username.isBlank()) null else UserProfile(username, email)
}

@Singleton
class AuthRepository @Inject constructor(
    private val auth: FirebaseAuth,
    private val settings: SettingsRepository,
) {
    val isLoggedIn: Boolean get() = auth.currentUser != null

    /** Logs in; a profile missing from the database (a failed save at registration) is created afterwards. */
    suspend fun logIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email, password).await()
        runCatching { repairProfile() }.onFailure { Log.w(TAG, "The missing profile could not be created", it) }
    }

    /**
     * Creates the account, then stores the profile. The password is handled only by Firebase
     * Authentication. A failed profile write does not fail the registration: the profile stays on the
     * device and is saved at the next login or when the account card is opened.
     */
    suspend fun register(profile: UserProfile, password: String) {
        val uid = auth.createUserWithEmailAndPassword(profile.email, password).await().user?.uid ?: return
        settings.setPendingProfile(PendingProfile(uid, profile))
        runCatching { withTimeout(DATABASE_TIMEOUT_MS) { userNode(uid).setValue(profile).await() } }
            .onSuccess { settings.setPendingProfile(null) }
            .onFailure { Log.w(TAG, "The profile could not be saved at registration", it) }
    }

    /**
     * The logged-in user's profile; one missing from the database is created first. Returns null if
     * nobody is logged in or the database cannot be reached.
     */
    suspend fun profile(): UserProfile? {
        if (auth.currentUser == null) return null
        return runCatching { repairProfile() ?: readProfile() }.getOrNull()
    }

    fun logOut() = auth.signOut()

    /** Writes the profile if the database has none (or one without a username); returns what it wrote. */
    private suspend fun repairProfile(): UserProfile? {
        val user = auth.currentUser ?: return null
        val pending = settings.pendingProfile.first()
        val repaired = repairedProfile(user.uid, readProfile(), pending, user.email)
        if (repaired != null) {
            // Only these two fields: the user's node also holds the history and the Spotify connection.
            withTimeout(DATABASE_TIMEOUT_MS) {
                userNode(user.uid).updateChildren(mapOf("username" to repaired.username, "email" to repaired.email)).await()
            }
            Log.i(TAG, "Created the missing profile")
        }
        if (pending?.uid == user.uid) settings.setPendingProfile(null)
        return repaired
    }

    /** The stored profile, or null if the database has none for the logged-in user. */
    private suspend fun readProfile(): UserProfile? {
        val uid = auth.currentUser?.uid ?: return null
        val snapshot = withTimeout(DATABASE_TIMEOUT_MS) { userNode(uid).get().await() }
        if (!snapshot.hasChild("username") && !snapshot.hasChild("email")) return null
        return UserProfile(
            username = snapshot.child("username").value?.toString().orEmpty(),
            email = snapshot.child("email").value?.toString().orEmpty(),
        )
    }
}
