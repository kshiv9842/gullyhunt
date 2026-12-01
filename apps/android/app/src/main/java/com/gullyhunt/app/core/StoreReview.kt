package com.gullyhunt.app.core

import android.app.Activity
import android.util.Log
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.tasks.await

/**
 * Google Play's in-app review card, after a player gives 4–5 in the feedback sheet (owner,
 * 1 Dec 2026). Play decides whether it actually shows (it limits how often); nothing to do
 * when it doesn't. Only works for installs from Google Play.
 */
object StoreReview {
    suspend fun ask(activity: Activity) {
        try {
            val manager = ReviewManagerFactory.create(activity)
            val info = manager.requestReviewFlow().await()
            manager.launchReviewFlow(activity, info).await()
        } catch (e: Exception) {
            Log.i("StoreReview", "review card unavailable: ${e.javaClass.simpleName}")
        }
    }
}
