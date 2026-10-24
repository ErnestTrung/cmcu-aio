package com.ernestnguyen.cmcu.auth

import android.net.Uri
import android.webkit.WebView
import kotlinx.coroutines.CoroutineScope

/**
 * One school site's part of the shared Microsoft sign-in.
 *
 * Both sites use the school's Microsoft tenant but each has its own app there, so each runs its
 * own authorize round trip and gets its own session. They run one after another in the same
 * WebView, whose Microsoft cookies let every round trip after the first finish without the user.
 */
interface SiteSignIn {
    /** Shown while this site signs in. */
    val siteName: String

    /**
     * Starts signing in to the site in [web]. [finish] is called once, on the main thread, with
     * null when the site's session has been stored, or else the reason it couldn't be.
     */
    fun start(web: WebView, scope: CoroutineScope, finish: (failure: String?) -> Unit): Attempt

    interface Attempt {
        /** [url] is about to load; true means the attempt took it over and it shouldn't load. */
        fun intercept(url: Uri): Boolean = false

        fun pageFinished(web: WebView, url: Uri) {}

        /** The sign-in is being abandoned; [start]'s finish won't be listened to anymore. */
        fun cancel() {}
    }
}
