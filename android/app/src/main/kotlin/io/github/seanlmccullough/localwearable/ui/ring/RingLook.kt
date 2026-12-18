package io.github.seanlmccullough.localwearable.ui.ring

import io.github.seanlmccullough.localwearable.data.Ring

/** Stored by name. The same colour is sold as rose gold in small and as gold in the other sizes. */
enum class RingFinish {
    SILVER,
    BLACK,
    ROSE_GOLD,
}

/** @param radius relative to the medium ring. The band is equally wide on all of them. */
enum class RingSize(
    internal val radius: Float,
) {
    SMALL(0.92f),
    MEDIUM(1f),
    LARGE(1.08f),
}

enum class RingPose {
    STANDING,
    LYING,
}

/** An Anko ring as sold, with the product codes it goes by at Kmart and at Target in Australia. */
internal enum class RingModel(
    val size: RingSize,
    val finish: RingFinish,
    private vararg val codes: String,
) {
    SMALL_BLACK(RingSize.SMALL, RingFinish.BLACK, "43721184", "72466667"),
    MEDIUM_BLACK(RingSize.MEDIUM, RingFinish.BLACK, "43721191", "72466537"),
    LARGE_BLACK(RingSize.LARGE, RingFinish.BLACK, "43721207", "72466629"),
    SMALL_SILVER(RingSize.SMALL, RingFinish.SILVER, "43796274"),
    MEDIUM_SILVER(RingSize.MEDIUM, RingFinish.SILVER, "43796281"),
    LARGE_SILVER(RingSize.LARGE, RingFinish.SILVER, "43796298"),
    SMALL_ROSE_GOLD(RingSize.SMALL, RingFinish.ROSE_GOLD, "43796304"),
    MEDIUM_GOLD(RingSize.MEDIUM, RingFinish.ROSE_GOLD, "43796311", "73190301"),
    LARGE_GOLD(RingSize.LARGE, RingFinish.ROSE_GOLD, "43796328", "73190318"),
    ;

    companion object {
        /** From a Bluetooth name such as `Anko43721191`. Null for rings that aren't Anko's. */
        fun fromName(name: String): RingModel? = entries.find { model -> model.codes.any { name.endsWith(it) } }
    }
}

internal val Ring.size: RingSize get() = RingModel.fromName(name)?.size ?: RingSize.MEDIUM

/** The colour the person chose, or else the one its name suggests. */
internal val Ring.shownFinish: RingFinish get() = finish ?: RingModel.fromName(name)?.finish ?: RingFinish.SILVER
