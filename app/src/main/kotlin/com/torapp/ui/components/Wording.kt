package com.torapp.ui.components

import android.text.format.DateUtils
import com.torapp.R
import com.torapp.core.search.SortDir
import com.torapp.core.search.SortField
import com.torapp.core.search.SortState
import com.torapp.i18n.str

/** "5 min ago" in the app's language; empty when the time is unknown. */
fun relativeTime(unixSeconds: Long?, nowSeconds: Long): String {
    if (unixSeconds == null || unixSeconds <= 0) return ""
    if (nowSeconds - unixSeconds < 60) return str(R.string.just_now)
    return DateUtils.getRelativeTimeSpanString(
        unixSeconds * 1000,
        nowSeconds * 1000,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}

/** Time left as a clock, such as 1:06:23, which reads the same everywhere. */
fun timeLeft(seconds: Long?): String =
    if (seconds == null || seconds < 0) "" else DateUtils.formatElapsedTime(seconds)

fun sortName(sort: SortState?): String {
    if (sort == null) return str(R.string.sort_default)
    val field = str(
        when (sort.field) {
            SortField.SIZE -> R.string.size
            SortField.SEEDERS -> R.string.sort_seeders
            SortField.SOURCE -> R.string.sort_source
            SortField.ADDED -> R.string.sort_added
        },
    )
    return field + if (sort.dir == SortDir.ASC) " ↑" else " ↓"
}
