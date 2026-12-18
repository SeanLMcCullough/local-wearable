package io.github.seanlmccullough.localwearable.ui.ring

/** The ring doesn't report its colour, so people choose it. Stored by name. */
enum class RingFinish {
    SILVER,
    BLACK,
    ROSE_GOLD,
}

/** @param radius relative to the medium ring. The band is equally wide on all of them. */
enum class RingSize(
    internal val radius: Float,
    private val modelNumbers: Set<String>,
) {
    SMALL(0.92f, setOf("43721184", "72446667")),
    MEDIUM(1f, setOf("43721191", "72446537")),
    LARGE(1.08f, setOf("43721207", "72446629")),
    ;

    companion object {
        /** From a Bluetooth name such as `Anko43721191`. Null for rings that aren't Anko's. */
        fun fromName(name: String): RingSize? = entries.find { size -> size.modelNumbers.any { name.endsWith(it) } }
    }
}

enum class RingPose {
    STANDING,
    LYING,
}
