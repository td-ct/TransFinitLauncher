package app.olauncher.helper

enum class ScrollZone { DEAD, SECTION, FINE }

fun scrollZoneFor(x: Float, width: Float, deadWidth: Float, sectionWidth: Float): ScrollZone {
    val deadStart = width - deadWidth
    if (x >= deadStart) return ScrollZone.DEAD
    if (x >= deadStart - sectionWidth) return ScrollZone.SECTION
    return ScrollZone.FINE
}
