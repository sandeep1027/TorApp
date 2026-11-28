package com.torapp.core.update

private val KNOWN_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

/**
 * Which release file to install: one built for the device's preferred processor
 * type, otherwise one that runs on any (a "universal" or untagged APK). Null if
 * every APK is for some other processor.
 */
fun chooseApk(names: List<String>, deviceAbis: List<String>): String? {
    val apks = names.filter { it.endsWith(".apk", ignoreCase = true) }
    // "x86" is a prefix of "x86_64", so match the longest known tag.
    fun abiOf(name: String): String? = KNOWN_ABIS
        .filter { name.contains(it, ignoreCase = true) }
        .maxByOrNull { it.length }
    for (abi in deviceAbis) {
        apks.firstOrNull { abiOf(it) == abi }?.let { return it }
    }
    return apks.firstOrNull { it.contains("universal", ignoreCase = true) }
        ?: apks.firstOrNull { abiOf(it) == null }
}
