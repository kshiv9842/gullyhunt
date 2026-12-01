package com.gullyhunt.app.core

import android.util.Log
import com.gullyhunt.app.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

/**
 * Debug builds only: checks App Check and Gemini once at start-up and logs the result
 * (tag "SelfCheck"), so a tester's logcat shows why riddles/photo checks fail. No user data.
 */
object DebugSelfCheck {
    private const val TAG = "SelfCheck"

    fun run() {
        if (!BuildConfig.DEBUG) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val t0 = System.currentTimeMillis()
            try {
                withTimeout(20_000) { FirebaseAppCheck.getInstance().getAppCheckToken(false).await() }
                Log.i(TAG, "App Check OK in ${System.currentTimeMillis() - t0} ms")
            } catch (e: Exception) {
                Log.w(TAG, "App Check FAIL after ${System.currentTimeMillis() - t0} ms: ${e.javaClass.simpleName}: ${e.message}")
            }
            val t1 = System.currentTimeMillis()
            if (BuildConfig.AI_GATEWAY_URL.isNotBlank()) {
                // One tiny request through the whole path: login + App Check → server → AI.
                if (com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null) {
                    Log.i(TAG, "AI server: skipped (not signed in yet)")
                    return@launch
                }
                try {
                    val gw = com.gullyhunt.app.data.repository.AiGatewayClient(
                        okhttp3.OkHttpClient.Builder().addInterceptor(com.gullyhunt.app.core.ApiRateLimit).readTimeout(45, java.util.concurrent.TimeUnit.SECONDS).build(),
                    )
                    val schema = com.gullyhunt.app.data.repository.AiGatewayClient.obj(
                        "ok" to com.gullyhunt.app.data.repository.AiGatewayClient.bool("Always true"),
                    )
                    gw.generateJson("Reply with {\"ok\": true}", schema, 0.0)
                    Log.i(TAG, "AI server OK in ${System.currentTimeMillis() - t1} ms")
                } catch (e: Exception) {
                    Log.w(TAG, "AI server FAIL after ${System.currentTimeMillis() - t1} ms: ${e.message?.take(160)}")
                }
                return@launch
            }
            try {
                val text = withTimeout(45_000) {
                    Firebase.ai.generativeModel(modelName = MODEL).generateContent("Reply with the single word OK").text
                }
                Log.i(TAG, "Gemini $MODEL OK in ${System.currentTimeMillis() - t1} ms: ${text?.take(20)}")
            } catch (e: Exception) {
                Log.w(TAG, "Gemini $MODEL FAIL after ${System.currentTimeMillis() - t1} ms: ${e.javaClass.simpleName}: ${e.message?.take(300)}")
            }
        }
    }

    private const val MODEL = "gemini-3.8-flash"
}
