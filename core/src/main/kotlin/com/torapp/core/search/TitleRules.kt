package com.torapp.core.search

/**
 * Release-title filtering for watch rules. Each argument is a list of words
 * separated by commas or spaces, matched whole and without regard to case, so
 * excluding "cam" does not reject "Camelot".
 *
 * A title must contain every [include] word, no [exclude] word, and at least
 * one [quality] word when any are given.
 */
fun matchesTitle(
    title: String,
    include: String = "",
    exclude: String = "",
    quality: String = "",
): Boolean {
    fun words(text: String) = text.lowercase().split(SEPARATORS).filter { it.isNotEmpty() }
    // Dots, dashes, underscores and brackets all separate words in a release name.
    val haystack = title.lowercase().split(NON_WORD).toSet()
    fun present(word: String): Boolean {
        val parts = word.split(NON_WORD).filter { it.isNotEmpty() }
        return parts.isNotEmpty() && parts.all { it in haystack }
    }
    val wanted = words(quality)
    return words(include).all(::present) &&
        words(exclude).none(::present) &&
        (wanted.isEmpty() || wanted.any(::present))
}

private val SEPARATORS = Regex("[\\s,]+")
private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
