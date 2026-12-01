package com.gullyhunt.app.core

import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await

/**
 * Headers every call to our server carries: the player's Firebase ID token and an App Check
 * token (the server checks both). Null when not signed in.
 */
object GatewayAuth {
    suspend fun headers(refresh: Boolean = false): Map<String, String>? {
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        val id = user.getIdToken(refresh).await().token ?: return null
        val appCheck = runCatching { FirebaseAppCheck.getInstance().getAppCheckToken(refresh).await().token }.getOrNull().orEmpty()
        return mapOf("Authorization" to "Bearer $id", "X-Firebase-AppCheck" to appCheck)
    }
}
