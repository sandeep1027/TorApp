package com.torapp.core.format

fun formatBytes(bytes: Long?): String {
    if (bytes == null || bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var n = bytes.toDouble()
    var i = 0
    while (n >= 1024 && i < units.lastIndex) {
        n /= 1024
        i++
    }
    return if (i == 0) "${n.toLong()} ${units[i]}" else String.format("%.2f %s", n, units[i])
}

fun formatBytesPerSec(bytes: Long?): String {
    if (bytes == null || bytes <= 0) return ""
    val units = arrayOf("B/s", "KB/s", "MB/s", "GB/s")
    var n = bytes.toDouble()
    var i = 0
    while (n >= 1024 && i < units.lastIndex) {
        n /= 1024
        i++
    }
    return if (i == 0) "${n.toLong()} ${units[i]}" else String.format("%.1f %s", n, units[i])
}

fun formatCount(n: Int): String {
    if (n <= 0) return "0"
    if (n < 10_000) return n.toString()
    val k = (n / 1000.0).toInt()
    if (k < 1000) return "${k}k"
    val m = n / 1_000_000.0
    return if (m < 10) "${String.format("%.1f", m).removeSuffix(".0")}m" else "${m.toInt()}m"
}

fun formatRelative(unixSeconds: Long?, nowSeconds: Long): String {
    if (unixSeconds == null || unixSeconds <= 0) return ""
    val diff = nowSeconds - unixSeconds
    if (diff < 60) return "now"
    val minutes = diff / 60
    if (minutes < 60) return "${minutes}m ago"
    val hours = minutes / 60
    if (hours < 24) {
        val rem = minutes % 60
        return if (rem > 0) "${hours}hr ${rem}m ago" else "${hours}hr ago"
    }
    val days = hours / 24
    if (days < 30) {
        val rem = hours % 24
        return if (rem > 0) "${days}d ${rem}hr ago" else "${days}d ago"
    }
    val months = days / 30
    if (months < 12) return "${months}mo ago"
    return "${months / 12}y ago"
}

fun formatEta(seconds: Long?): String {
    if (seconds == null || seconds < 0) return ""
    val total = seconds
    val d = total / 86_400
    val h = (total % 86_400) / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return when {
        d > 0 -> listOfNotNull("${d}d", if (h > 0) "${h}hr" else null, if (m > 0) "${m}m" else null).joinToString(" ")
        h > 0 -> if (m > 0) "${h}hr ${m}m" else "${h}hr"
        m > 0 -> if (s > 0) "${m}m ${s}s" else "${m}m"
        else -> "${s}s"
    }
}

private val SIZE_UNITS = mapOf(
    "B" to 1L,
    "KIB" to 1024L,
    "MIB" to 1024L * 1024,
    "GIB" to 1024L * 1024 * 1024,
    "TIB" to 1024L * 1024 * 1024 * 1024,
    "KB" to 1000L,
    "MB" to 1_000_000L,
    "GB" to 1_000_000_000L,
    "TB" to 1_000_000_000_000L,
)

fun parseSize(text: String): Long {
    val match = Regex("([\\d.]+)\\s*([KMGT]?I?B)", RegexOption.IGNORE_CASE).find(text) ?: return 0
    val value = match.groupValues[1].toDoubleOrNull() ?: return 0
    val unit = SIZE_UNITS[match.groupValues[2].uppercase()] ?: 1L
    return (value * unit).toLong()
}

fun parseUnixSeconds(value: String?): Long? {
    if (value.isNullOrBlank()) return null
    val trimmed = value.trim()
    trimmed.toLongOrNull()?.let { return it }
    parseRfc822Seconds(trimmed)?.let { return it }
    return parseIso8601Seconds(trimmed)
}

private val MONTHS = mapOf(
    "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
    "jul" to 7, "aug" to 8, "sep" to 9, "oct" to 10, "nov" to 11, "dec" to 12,
)

/** RSS/Atom feeds use RFC-822 dates: "Mon, 01 Jan 2024 00:00:00 +0000". */
fun parseRfc822Seconds(value: String): Long? {
    val match = Regex(
        "^(?:[A-Za-z]{3},\\s*)?(\\d{1,2})\\s+([A-Za-z]{3})\\s+(\\d{4})\\s+" +
            "(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*(?:(GMT|UTC)|([+-]\\d{4}))?$",
    ).find(value.trim()) ?: return null
    val day = match.groupValues[1].toIntOrNull() ?: return null
    val month = MONTHS[match.groupValues[2].lowercase()] ?: return null
    val year = match.groupValues[3].toIntOrNull() ?: return null
    val hour = match.groupValues[4].toIntOrNull() ?: 0
    val minute = match.groupValues[5].toIntOrNull() ?: 0
    val second = match.groupValues[6].toIntOrNull() ?: 0
    var epoch = daysFromCivil(year, month, day) * 86_400L + hour * 3600L + minute * 60L + second
    val numericZone = match.groupValues[8]
    if (numericZone.isNotEmpty()) {
        val sign = if (numericZone.startsWith("-")) -1 else 1
        val zh = numericZone.substring(1, 3).toIntOrNull() ?: 0
        val zm = numericZone.substring(3, 5).toIntOrNull() ?: 0
        epoch -= sign * (zh * 3600L + zm * 60L)
    }
    return epoch
}

/** Minimal ISO-8601 parser for RFC-822-ish feed timestamps, in UTC. */
fun parseIso8601Seconds(value: String): Long? {
    val m = Regex(
        "^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::(\\d{2}))?)?" +
            "(?:\\.\\d+)?(Z|[+-]\\d{2}:?\\d{2})?$",
    ).find(value.trim()) ?: return null
    val year = m.groupValues[1].toIntOrNull() ?: return null
    val month = m.groupValues[2].toIntOrNull() ?: return null
    val day = m.groupValues[3].toIntOrNull() ?: return null
    val hour = m.groupValues[4].toIntOrNull() ?: 0
    val minute = m.groupValues[5].toIntOrNull() ?: 0
    val second = m.groupValues[6].toIntOrNull() ?: 0
    val days = daysFromCivil(year, month, day)
    var epoch = days * 86_400L + hour * 3600L + minute * 60L + second
    val zone = m.groupValues[7]
    if (zone.isNotEmpty() && zone != "Z") {
        val sign = if (zone.startsWith("-")) -1 else 1
        val digits = zone.drop(1).replace(":", "")
        val zh = digits.take(2).toIntOrNull() ?: 0
        val zm = digits.drop(2).take(2).toIntOrNull() ?: 0
        epoch -= sign * (zh * 3600L + zm * 60L)
    }
    return epoch
}

// Howard Hinnant's days-from-civil algorithm, valid for the Gregorian calendar.
private fun daysFromCivil(year: Int, month: Int, day: Int): Long {
    val y = if (month <= 2) year - 1 else year
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val mp = (month + 9) % 12
    val doy = (153 * mp + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era.toLong() * 146_097 + doe - 719_468
}

fun truncate(value: String, max: Int): String {
    if (max <= 1) return value.take(max.coerceAtLeast(0))
    return if (value.length <= max) value else value.take(max - 1) + "…"
}

/** Strip control/escape-capable characters from hashes and URLs before display. */
fun stripControl(value: String): String = buildString(value.length) {
    for (ch in value) {
        val cp = ch.code
        if (cp > 0x1f && cp != 0x7f && cp !in 0x80..0x9f) append(ch)
    }
}

fun cleanText(value: String): String {
    val out = StringBuilder(value.length)
    for (ch in value) {
        val cp = ch.code
        if (cp < 0x20 || cp == 0x7f || cp in 0x200b..0x200f || cp in 0x2028..0x202e ||
            cp == 0xfeff || cp in 0x1f000..0x1ffff
        ) continue
        out.append(ch)
    }
    return out.toString().replace(Regex("\\s+"), " ").trim().ifEmpty { "Untitled" }
}
