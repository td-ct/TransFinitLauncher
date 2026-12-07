package app.olauncher.helper

data class ScrollSection(val label: String, val position: Int)

fun scrollSections(labels: List<String>): List<ScrollSection> {
    val sections = mutableListOf<ScrollSection>()
    val seen = mutableSetOf<String>()
    var lastKey = ""
    labels.forEachIndexed { position, label ->
        val key = scrollSectionKey(label)
        if (key.isEmpty() || key == lastKey) return@forEachIndexed
        lastKey = key
        if (!seen.add(key)) return@forEachIndexed
        sections.add(ScrollSection(key, position))
    }
    return sections
}

fun scrollSectionKey(label: String): String {
    val first = label.trim().firstOrNull() ?: return ""
    return when {
        first.isLetter() -> first.uppercase()
        first.isDigit() -> first.toString()
        else -> "#"
    }
}
