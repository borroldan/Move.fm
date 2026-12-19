package com.borroldan.movefm.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/** What the app keeps about a user besides the login: a username and the e-mail address (no full name). */
data class UserProfile(val username: String = "", val email: String = "")

private const val DATABASE_TIMEOUT_MS = 10_000L

@Singleton
class AuthRepository @Inject constructor(private val auth: FirebaseAuth) {
    val isLoggedIn: Boolean get() = auth.currentUser != null

    suspend fun logIn(email: String, password: String) {
        auth.signInWithEmailAndPassword(email, password).await()
    }

    /**
     * Creates the account, then stores the profile. The password is handled only by Firebase
     * Authentication. A failed profile write does not fail the registration.
     */
    suspend fun register(profile: UserProfile, password: String) {
        val uid = auth.createUserWithEmailAndPassword(profile.email, password).await().user?.uid ?: return
        runCatching { withTimeout(DATABASE_TIMEOUT_MS) { userNode(uid).setValue(profile).await() } }
    }

    /** Returns null if nobody is logged in or the database cannot be reached. */
    suspend fun profile(): UserProfile? {
        val uid = auth.currentUser?.uid ?: return null
        return runCatching {
            val snapshot = withTimeout(DATABASE_TIMEOUT_MS) { userNode(uid).get().await() }
            UserProfile(
                username = snapshot.child("username").value?.toString().orEmpty(),
                email = snapshot.child("email").value?.toString().orEmpty(),
            )
        }.getOrNull()
    }

    fun logOut() = auth.signOut()

    // Looked up lazily: getInstance() throws if the project has no database URL configured.
    private fun userNode(uid: String) = FirebaseDatabase.getInstance().getReference("Users").child(uid)
}
