package io.github.seanlmccullough.localwearable.overview

import kotlin.math.abs

/** A heart rate at a UTC epoch second. */
data class Beat(
    val at: Long,
    val bpm: Int,
)

/** How far two rings worn at the same time agree on heart rate. */
data class RingAgreement(
    /** Readings close enough in time to compare. */
    val pairs: Int,
    /** The middle difference. Above 0 when the second ring reads higher. */
    val difference: Int,
    /** Percent of pairs at most [CLOSE] apart. */
    val close: Int,
    /** The middle of both rings' averages. */
    val typicalTogether: Int,
) {
    companion object {
        const val CLOSE = 5
    }
}

/** Rings read every few minutes, each at its own moment. */
private const val SAME_MOMENT = 180L
private const val FEWEST_PAIRS = 10

/** Matches each reading with the nearest from the other ring. Both lists must be in order of time. */
fun ringAgreement(
    first: List<Beat>,
    second: List<Beat>,
): RingAgreement? {
    var j = 0
    val pairs =
        first.mapNotNull { a ->
            while (j + 1 < second.size && abs(second[j + 1].at - a.at) <= abs(second[j].at - a.at)) j++
            second.getOrNull(j)?.takeIf { abs(it.at - a.at) <= SAME_MOMENT }?.let { a.bpm to it.bpm }
        }
    if (pairs.size < FEWEST_PAIRS) return null
    return RingAgreement(
        pairs = pairs.size,
        difference = middle(pairs.map { (a, b) -> b - a }),
        close = pairs.count { (a, b) -> abs(b - a) <= RingAgreement.CLOSE } * 100 / pairs.size,
        typicalTogether = middle(pairs.map { (a, b) -> (a + b) / 2 }),
    )
}
