package app.olauncher.helper

import java.text.Normalizer

const val NO_SEARCH_MATCH = -1
const val SEARCH_RANK_EXACT = 0
const val SEARCH_RANK_PREFIX = 1
const val SEARCH_RANK_WORD_START = 2
const val SEARCH_RANK_CONTAINS = 3
const val SEARCH_RANK_TYPO = 4

private const val MIN_TYPO_QUERY_LENGTH = 3
private const val SHORT_QUERY_MAX_DISTANCE = 1
private const val LONG_QUERY_LENGTH = 7
private const val LONG_QUERY_MAX_DISTANCE = 2

private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
private val separatorsRegex = Regex("[-_+,.`'\\s\\p{Z}]")
private val wordSeparatorsRegex = Regex("[-_+,.`'\\s\\p{Z}]+")

/**
 * Position of [appLabel] in a ranked search result for [query], or [NO_SEARCH_MATCH].
 * Lower ranks come first: an exact label, then a label starting with the query, then a
 * word starting with it, then any label containing it, and last a tolerant match that
 * still finds the app after a typo (one or two wrong, missing or swapped characters).
 */
fun appLabelMatchRank(appLabel: String, query: CharSequence): Int {
    val trimmed = query.trim().toString()
    if (trimmed.isEmpty()) return SEARCH_RANK_EXACT
    val label = appLabel.trim()
    if (label.equals(trimmed, ignoreCase = true)) return SEARCH_RANK_EXACT
    if (label.startsWith(trimmed, ignoreCase = true)) return SEARCH_RANK_PREFIX
    if (label.split(wordSeparatorsRegex).any { it.isNotEmpty() && it.startsWith(trimmed, true) })
        return SEARCH_RANK_WORD_START
    if (label.contains(trimmed, ignoreCase = true)) return SEARCH_RANK_CONTAINS

    val normalizedQuery = trimmed.normalizeForSearch()
    if (normalizedQuery.isEmpty()) return NO_SEARCH_MATCH
    val normalizedLabel = label.normalizeForSearch()
    if (normalizedLabel.equals(normalizedQuery, ignoreCase = true)) return SEARCH_RANK_EXACT
    if (normalizedLabel.startsWith(normalizedQuery, ignoreCase = true)) return SEARCH_RANK_PREFIX
    if (normalizedLabel.contains(normalizedQuery, ignoreCase = true)) return SEARCH_RANK_CONTAINS
    if (isTypoMatch(normalizedQuery.lowercase(), normalizedLabel.lowercase())) return SEARCH_RANK_TYPO
    return NO_SEARCH_MATCH
}

/**
 * True if [appLabel] matches [query] for the app-drawer search: a plain
 * case-insensitive substring match, a match once both sides are normalised
 * (diacritics stripped, separator characters removed) - e.g. "cafe" matches
 * "Café", and "googlemaps" matches "Google Maps" - or a tolerant match that
 * survives a small typo.
 */
fun appLabelMatches(appLabel: String, query: CharSequence): Boolean =
    appLabelMatchRank(appLabel, query) != NO_SEARCH_MATCH

/**
 * [items] that match [query], best match first: exact labels, then labels starting with the
 * query, then words starting with it, then labels containing it, and last tolerant matches
 * that survive a typo. Items of the same rank are sorted by label.
 */
fun <T> rankedSearchResults(
    items: List<T>,
    query: CharSequence,
    label: (T) -> String,
): List<T> {
    if (query.isBlank()) return items
    val ranked = mutableListOf<Pair<Int, T>>()
    items.forEach { item ->
        val rank = appLabelMatchRank(label(item), query)
        if (rank != NO_SEARCH_MATCH) ranked.add(rank to item)
    }
    return ranked
        .sortedWith(compareBy({ it.first }, { label(it.second).lowercase() }))
        .map { it.second }
}

private fun isTypoMatch(query: String, label: String): Boolean {
    if (query.length < MIN_TYPO_QUERY_LENGTH || label.isEmpty()) return false
    if (isSubsequence(query, label)) return true
    val maxDistance =
        if (query.length >= LONG_QUERY_LENGTH) LONG_QUERY_MAX_DISTANCE else SHORT_QUERY_MAX_DISTANCE
    val smallestWindow = maxOf(1, query.length - maxDistance)
    val largestWindow = minOf(label.length, query.length + maxDistance)
    if (smallestWindow > largestWindow) return false
    for (size in smallestWindow..largestWindow) {
        for (start in 0..label.length - size) {
            if (isCloseEnough(query, label.substring(start, start + size), maxDistance)) return true
        }
    }
    return false
}

private fun isSubsequence(query: String, label: String): Boolean {
    var index = 0
    for (char in label) {
        if (index < query.length && char == query[index]) index++
    }
    return index == query.length
}

/**
 * Damerau-Levenshtein distance up to [maxDistance]: one wrong, missing or additionally
 * typed character costs one step, and so does a swapped pair of neighbouring characters.
 */
private fun isCloseEnough(query: String, candidate: String, maxDistance: Int): Boolean {
    if (query == candidate) return true
    if (kotlin.math.abs(query.length - candidate.length) > maxDistance) return false
    val distance = Array(query.length + 1) { IntArray(candidate.length + 1) }
    for (i in 0..query.length) distance[i][0] = i
    for (j in 0..candidate.length) distance[0][j] = j
    for (i in 1..query.length) {
        for (j in 1..candidate.length) {
            val cost = if (query[i - 1] == candidate[j - 1]) 0 else 1
            distance[i][j] = minOf(
                distance[i - 1][j] + 1,
                distance[i][j - 1] + 1,
                distance[i - 1][j - 1] + cost,
            )
            if (i > 1 && j > 1 && query[i - 1] == candidate[j - 2] && query[i - 2] == candidate[j - 1])
                distance[i][j] = minOf(distance[i][j], distance[i - 2][j - 2] + 1)
        }
    }
    return distance[query.length][candidate.length] <= maxDistance
}

private fun CharSequence.normalizeForSearch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(diacriticsRegex, "")
        .replace(separatorsRegex, "")
