package com.ernestnguyen.cmcu.ui.common

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.ernestnguyen.cmcu.R
import java.io.IOException
import java.util.Locale

/**
 * Text for the student, kept as a resource until it's shown. Code outside composables builds these
 * instead of strings, so what's on screen is always in the app's current language, even after it changes.
 */
sealed interface UiText {
    /** Arguments may be [UiText]s themselves. */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** With no [args], [count] fills the placeholder. */
    data class Plural(@PluralsRes val id: Int, val count: Int, val args: List<Any> = emptyList()) : UiText

    /** A website's own words, shown as they are. */
    data class Raw(val text: String) : UiText {
        override fun toString() = text
    }
}

fun UiText(@StringRes id: Int, vararg args: Any): UiText = UiText.Res(id, args.toList())

fun UiText.resolve(resources: Resources): String = when (this) {
    is UiText.Res -> if (args.isEmpty()) resources.getString(id) else resources.getString(id, *args.resolve(resources))
    is UiText.Plural -> resources.getQuantityString(id, count, *(if (args.isEmpty()) arrayOf(count) else args.resolve(resources)))
    is UiText.Raw -> text
}

/** For text shown outside composition, e.g. in a snackbar; [context] should be the activity's, which has the app's language. */
fun UiText.resolve(context: Context): String = resolve(context.resources)

@Composable
@ReadOnlyComposable
fun UiText.resolve(): String = resolve(LocalResources.current)

private fun List<Any>.resolve(resources: Resources): Array<Any> =
    map { if (it is UiText) it.resolve(resources) else it }.toTypedArray()

/** "a", "a and b", "a, b and c", in the app's language. */
@Composable
@ReadOnlyComposable
fun joinedList(items: List<String>): String = when (items.size) {
    0 -> ""
    1 -> items[0]
    else -> stringResource(R.string.common_list_last, items.dropLast(1).joinToString(stringResource(R.string.common_list_separator)), items.last())
}

/** The language the app is showing, for formatting dates and numbers to match. */
@Composable
@ReadOnlyComposable
fun appLocale(): Locale = LocalConfiguration.current.locales[0]

/** An exception whose explanation is meant for the student. */
interface UserFacing {
    val text: UiText
}

/** A failure the app or a website explains to the student in [text]. */
open class UserFacingException(override val text: UiText, cause: Throwable? = null) : IOException(text.toString(), cause), UserFacing

/** What to tell the student about a failed call: the app's or the website's own words, or else [fallback]. */
fun IOException.userText(fallback: UiText): UiText = (this as? UserFacing)?.text ?: fallback

/** That [site], one of the `site_*` strings, didn't answer. */
fun unreachable(@StringRes site: Int): UiText = UiText(R.string.common_unreachable, UiText(site))

/** Why a downloaded file didn't open: nothing on the phone views files like it. */
fun noAppFor(extension: String): UiText =
    if (extension.isEmpty()) UiText(R.string.common_no_app_for_file) else UiText(R.string.common_no_app_for_type, extension.uppercase())
