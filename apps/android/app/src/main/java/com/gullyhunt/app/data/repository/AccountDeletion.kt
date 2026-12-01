package com.gullyhunt.app.data.repository

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.gullyhunt.app.BuildConfig
import com.gullyhunt.app.R
import com.gullyhunt.app.core.GatewayAuth
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * "Delete my account" (owner, 2 Dec 2026; a Google Play rule). Steps:
 *  1. sign in with Google again (the server accepts only a sign-in from the last 10 minutes);
 *  2. our server deletes everything stored about the player (apps/backend llm-gateway account.ts);
 *  3. the Firebase sign-in is deleted;
 *  4. everything the app kept on this phone is wiped, and the player is signed out.
 */
class AccountDeletion(
    private val http: OkHttpClient = OkHttpClient.Builder().addInterceptor(com.gullyhunt.app.core.ApiRateLimit)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build(),
    private val gatewayUrl: String = BuildConfig.AI_GATEWAY_URL,
) {
    sealed interface Outcome {
        data object Deleted : Outcome
        data object Cancelled : Outcome
        /** Something failed; nothing more was done after it (safe to try again). */
        data class Failed(val reason: Int) : Outcome
    }

    suspend fun run(activity: Activity): Outcome {
        val auth = FirebaseAuth.getInstance()
        val user = auth.currentUser ?: return Outcome.Failed(R.string.delete_failed)
        if (gatewayUrl.isBlank()) return Outcome.Failed(R.string.delete_failed)

        // 1. Fresh Google sign-in.
        try {
            val option = GetSignInWithGoogleOption.Builder(activity.getString(R.string.default_web_client_id)).build()
            val cred = CredentialManager.create(activity)
                .getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build()).credential
            if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return Outcome.Failed(R.string.delete_failed_signin)
            }
            val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
            user.reauthenticate(GoogleAuthProvider.getCredential(token, null)).await()
        } catch (_: GetCredentialCancellationException) {
            return Outcome.Cancelled
        } catch (e: Exception) {
            Log.w(TAG, "re-sign-in failed: ${e.javaClass.simpleName}")
            return Outcome.Failed(R.string.delete_failed_signin)
        }

        // 2. The server deletes the data.
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val headers = GatewayAuth.headers(refresh = true) ?: return@runCatching false
                val request = Request.Builder().url(gatewayUrl.trimEnd('/') + "/account/delete")
                    .post("{}".toRequestBody("application/json".toMediaType()))
                    .apply { headers.forEach { (k, v) -> header(k, v) } }.build()
                http.newCall(request).execute().use { it.isSuccessful }
            }.getOrDefault(false)
        }
        if (!ok) return Outcome.Failed(R.string.delete_failed)

        // 3. The sign-in itself (data is already gone, so a failure here only leaves an empty login).
        runCatching { user.delete().await() }.onFailure { Log.w(TAG, "auth delete failed: ${it.javaClass.simpleName}") }

        // 4. This phone.
        wipeLocal(activity)
        runCatching { CredentialManager.create(activity).clearCredentialState(ClearCredentialStateRequest()) }
        auth.signOut()
        return Outcome.Deleted
    }

    /** Everything the app keeps on the phone about the player (maps data is public and stays). */
    private fun wipeLocal(context: Context) {
        for (name in listOf("gullyhunt_ui", "gullyhunt_area", "gullyhunt_paheli", "gullyhunt_photo_hashes", "gullyhunt_lang")) {
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        for (dir in listOf(File(context.filesDir, "pending_checkins"), File(context.filesDir, "family_hunt"), File(context.cacheDir, "checkins"), File(context.cacheDir, "share"))) {
            runCatching { dir.deleteRecursively() }
        }
    }

    private companion object { const val TAG = "AccountDeletion" }
}
