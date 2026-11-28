package com.torapp.core.report

private val MAGNET = Regex("magnet:\\?\\S+", RegexOption.IGNORE_CASE)

// Keep the host, which helps to find a fault; drop the path and query, which
// can name what was searched for or carry a key.
private val URL = Regex(
    "\\b((?:https?|udp|wss?)://)(?:[^/\\s\"']*@)?([^/\\s\"'?#]+)[^\\s\"']*",
    RegexOption.IGNORE_CASE,
)

private val CONTENT_URI = Regex("\\b(?:content|file)://[^\\n]*?(?=: |$)", RegexOption.MULTILINE)

// File names say what was downloaded, and may contain spaces, so a path runs to
// the end of the line or to the ": reason" that follows it.
private val DEVICE_PATH = Regex(
    "/(?:storage|sdcard|data|mnt)/[^\\n]*?(?=: |$)",
    RegexOption.MULTILINE,
)

private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

// Keys, tokens and info hashes: long runs of letters and digits. A digit is
// required so that long class and method names survive.
private val TOKEN = Regex("(?<![A-Za-z0-9_-])(?=[A-Za-z_-]*[0-9])[A-Za-z0-9_-]{24,}")

private val IPV4 = Regex("(?<![\\d.])(?:\\d{1,3}\\.){3}\\d{1,3}(?![\\d.])")

/** Remove what could identify the user or their downloads from a crash report. */
fun redactReport(text: String): String = text
    .replace(MAGNET, "magnet:<removed>")
    .replace(CONTENT_URI, "<uri removed>")
    .replace(URL) { "${it.groupValues[1]}${it.groupValues[2]}/<removed>" }
    .replace(DEVICE_PATH, "<path removed>")
    .replace(EMAIL, "<email removed>")
    .replace(TOKEN, "<removed>")
    .replace(IPV4, "<address removed>")
