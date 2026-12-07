package app.olauncher.helper

import kotlin.math.pow

const val FAST_SCROLL_FACTOR = 3f
const val MEDIUM_SCROLL_FACTOR = 0.4f
const val DEFAULT_MIN_SCROLL_GAIN = 0.1f
const val FAST_BAND_KNEE = 0.27f

private const val MIN_FAST_GAIN = 2f
private const val MAX_FAST_GAIN = 150f
private const val MIN_MEDIUM_GAIN = 0.8f
private const val MAX_MEDIUM_GAIN = 12f

fun scrollGainFor(
    x: Float,
    width: Float,
    height: Float,
    scrollRange: Int,
    railInset: Float = 0f,
): Float {
    if (width <= 0f || height <= 0f || scrollRange <= 0) return 1f
    val railX = width - railInset
    val railSpan = railX.coerceAtLeast(1f)
    val depth = ((railX - x) / railSpan).coerceIn(0f, 1f)
    val screensPerDrag = scrollRange / height
    val fastGain = (screensPerDrag * FAST_SCROLL_FACTOR).coerceIn(MIN_FAST_GAIN, MAX_FAST_GAIN)
    val mediumGain = (screensPerDrag * MEDIUM_SCROLL_FACTOR)
        .coerceIn(MIN_MEDIUM_GAIN, MAX_MEDIUM_GAIN)
        .coerceAtMost(fastGain)
    return if (depth <= FAST_BAND_KNEE)
        fastGain * (mediumGain / fastGain).pow(depth / FAST_BAND_KNEE)
    else
        mediumGain * (DEFAULT_MIN_SCROLL_GAIN / mediumGain)
            .pow((depth - FAST_BAND_KNEE) / (1f - FAST_BAND_KNEE))
}
