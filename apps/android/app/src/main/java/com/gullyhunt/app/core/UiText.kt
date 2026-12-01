package com.gullyhunt.app.core

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * User-facing text from places without a Context (ViewModel, repositories), resolved in the UI
 * so it follows the app language (Hindi default, English). Use [Raw] only for text that is
 * already localized (e.g. AI feedback that comes in both languages).
 */
sealed interface UiText {
    data class Res(@param:StringRes val id: Int, val args: List<Any> = emptyList()) : UiText
    data class Raw(val text: String) : UiText
    /** Something the player did worked: shown as a green ✓ toast (owner, 30 Nov 2026). */
    data class Success(val inner: UiText) : UiText
    /** Something failed: shown as a red toast. */
    data class Failure(val inner: UiText) : UiText

    companion object {
        fun of(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())
        fun success(@StringRes id: Int, vararg args: Any): UiText = Success(Res(id, args.toList()))
        fun failure(@StringRes id: Int, vararg args: Any): UiText = Failure(Res(id, args.toList()))
    }
}

/** How a message is shown: success (green ✓), failure (red) or plain info. */
enum class NoticeKind { SUCCESS, FAILURE, INFO }

val UiText.kind: NoticeKind get() = when (this) {
    is UiText.Success -> NoticeKind.SUCCESS
    is UiText.Failure -> NoticeKind.FAILURE
    else -> NoticeKind.INFO
}

@Composable
fun UiText.asString(): String = when (this) {
    is UiText.Res -> stringResource(id, *args.toTypedArray())
    is UiText.Raw -> text
    is UiText.Success -> inner.asString()
    is UiText.Failure -> inner.asString()
}

/** For non-composable callers (snackbars from a LaunchedEffect). */
fun UiText.resolve(context: Context): String = when (this) {
    is UiText.Res -> context.getString(id, *args.toTypedArray())
    is UiText.Raw -> text
    is UiText.Success -> inner.resolve(context)
    is UiText.Failure -> inner.resolve(context)
}
