package com.torapp.i18n

import android.content.Context
import androidx.annotation.StringRes

private lateinit var appContext: Context

/** Called once, before anything that shows text. */
fun initStrings(context: Context) {
    appContext = context.applicationContext
}

/**
 * A translated string, usable outside composables too: in notifications,
 * snackbars and view models. A language change recreates the activity, so the
 * screens read the new text.
 */
fun str(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) {
        appContext.getString(id)
    } else {
        appContext.getString(id, *Array(args.size) { args[it]?.toString().orEmpty() })
    }
