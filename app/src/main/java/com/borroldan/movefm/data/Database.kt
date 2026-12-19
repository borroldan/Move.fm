package com.borroldan.movefm.data

import com.borroldan.movefm.data.spotify.SpotifyNotConnectedException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.Query
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/*
 * Helpers shared by the repositories that use the Realtime Database. Every user's data lives under
 * "Users/{uid}", and the security rules let each user read and write only their own node.
 */

/** The node of the user [uid]. Looked up lazily: getInstance() throws if the project has no database URL configured. */
internal fun userNode(uid: String): DatabaseReference = FirebaseDatabase.getInstance().getReference("Users").child(uid)

/** The logged-in user's node; throws [SpotifyNotConnectedException] if nobody is logged in. */
internal fun FirebaseAuth.userNode(): DatabaseReference =
    userNode(currentUser?.uid ?: throw SpotifyNotConnectedException("not logged in"))

/** The query's value read with [read], and again after every change; fails if the database refuses access. */
internal fun <T> Query.values(read: (DataSnapshot) -> T): Flow<T> = callbackFlow {
    val listener = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
            trySend(read(snapshot))
        }

        override fun onCancelled(error: DatabaseError) {
            close(error.toException())
        }
    }
    addValueEventListener(listener)
    awaitClose { removeEventListener(listener) }
}
