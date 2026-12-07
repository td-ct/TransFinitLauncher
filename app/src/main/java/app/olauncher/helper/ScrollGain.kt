package app.olauncher.helper

import kotlin.math.pow

const val DEFAULT_MAX_SCROLL_GAIN = 40f
const val DEFAULT_MIN_SCROLL_GAIN = 0.1f

fun scrollGainFor(
    x: Float,
    width: Float,
    height: Float,
    scrollRange: Int,
    maxGain: Float = DEFAULT_MAX_SCROLL_GAIN,
    minGain: Float = DEFAULT_MIN_SCROLL_GAIN,
): Float {
    if (width <= 0f || height <= 0f || scrollRange <= 0) return 1f
    val railGain = (scrollRange / height).coerceIn(1f, maxGain)
    val depth = ((width - x) / width).coerceIn(0f, 1f)
    return railGain * (minGain / railGain).pow(depth)
}
