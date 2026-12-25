package io.github.seanlmccullough.localwearable.insights

/**
 * Every value the scores can be tuned by, in one place. Each says where it came from: an id in
 * `docs/sources.json`, or "assumption" when it is a starting guess to check against real data.
 */
object Tuning {
    /** Score bands, as drawn on the dials: Pay attention, Fair, Good, Optimal. Oura uses the same edges. */
    val BAND_EDGES = listOf(60, 70, 85)

    /** Days that make up someone's usual range. Other wearables use 7 to 60 (doherty2025). */
    const val USUAL_DAYS = 28

    /** Fewest of the person's own days before their own data counts at all. */
    const val FEWEST_OWN_DAYS = 3

    /**
     * Published values count as this many days of the person's own while learning, so own data weighs
     * days ÷ (days + this). Steps differ so much by device that the person's own take over sooner.
     */
    const val BLEND_DAYS = 14
    const val BLEND_DAYS_STEPS = 3

    /** Learning lasts at least this long, and ends once overnight heart rate settles, or at [LEARNING_MOST]. */
    const val LEARNING_LEAST = 7
    const val LEARNING_MOST = 21

    /** Settled means the usual overnight heart rate moved less than this over the last [SETTLE_DAYS]. */
    const val SETTLED_BPM = 1.0
    const val SETTLE_DAYS = 3

    /** How many points a score loses for each spread (about one standard deviation) worse than usual. */
    const val POINTS_PER_SPREAD = 25.0

    /** Readiness. */
    object Readiness {
        const val OVERNIGHT_HEART_RATE = 40
        const val SLEEP = 35
        const val ACTIVITY_BALANCE = 15
        const val REGULARITY = 10

        /** Yesterday's steps within this many spreads of usual count as balanced. */
        const val BALANCED_SPREADS = 1.0
    }

    /** Sleep. */
    object Sleep {
        const val TIME_ASLEEP = 35
        const val TIMING = 20
        const val REGULARITY = 20
        const val UNBROKEN = 15
        const val DEEP = 10

        /** Adults should sleep at least 7 hours (aasm2015). Shorter nights lose points whatever is usual. */
        const val ENOUGH_MINUTES = 7 * 60

        /** Points lost for each minute under [ENOUGH_MINUTES]: 6 hours scores at most 80. Assumption. */
        const val POINTS_PER_SHORT_MINUTE = 1.0 / 3

        /** Points lost for each minute awake during the night: an hour scores 70. Assumption. */
        const val POINTS_PER_AWAKE_MINUTE = 0.5

        /**
         * Smallest spreads used, in minutes of mid-sleep and in share of deep sleep, so a run of identical
         * nights doesn't make a small change look large. The ring records sleep in 15-minute blocks. Assumption.
         */
        const val LEAST_TIMING_SPREAD = 30.0
        const val LEAST_DEEP_SPREAD = 0.1

        /** Nights compared for regularity, which needs a week to mean anything. */
        const val REGULARITY_NIGHTS = 7
    }

    /** Activity, for a whole day. */
    object Activity {
        const val STEPS = 50
        const val ACTIVE_MINUTES = 35
        const val STILL_HOURS = 15

        /** A minute with at least this many steps counts as active, about a brisk walk. Assumption. */
        const val ACTIVE_STEPS_PER_MINUTE = 100

        /** An hour while worn, between [DAY_STARTS] and [DAY_ENDS], with fewer steps than this is still. Assumption. */
        const val STILL_STEPS_PER_HOUR = 100
        const val DAY_STARTS = 9
        const val DAY_ENDS = 21
    }

    /** Resilience: the average readiness over [DAYS], once there are [FEWEST_DAYS]. Oura uses 14 days. */
    object Resilience {
        const val DAYS = 14
        const val FEWEST_DAYS = 10

        /** Lower edges of Adequate, Solid, Strong and Exceptional. Assumption. */
        val LEVEL_EDGES = listOf(55, 65, 75, 85)
    }

    /** Notes for Unusual for you. */
    object Unusual {
        /** Overnight heart rate this far above usual on two nights in a row (alavi2022, NightSignal). */
        const val RAISED_BPM = 4

        /**
         * A reading while asleep this far above the person's usual highest of the night, and at least
         * [SPIKE_LEAST]. Most nights have a few high readings from moving or waking. Assumption.
         */
        const val SPIKE_ABOVE_USUAL_HIGHEST = 20
        const val SPIKE_LEAST = 100

        /** Two or more readings under this in a night. Single low readings are ordinary (gries1996). */
        const val LOW_OXYGEN = 90
        const val LOW_OXYGEN_READINGS = 2

        /** A night this much shorter than usual. Assumption. */
        const val SHORT_NIGHT_MINUTES = 90

        /** Nights of the person's own needed before comparing with their usual. */
        const val FEWEST_NIGHTS = 7
    }

    /**
     * Overnight heart rate is this percentile of readings while asleep. Published tables use the average
     * during sleep (grosicki2026), which runs a few beats higher. Checked against two wearers. Assumption.
     */
    const val OVERNIGHT_QUANTILE = 25

    /** How check-ins shape Readiness. Each answer is 1 to 5, read as 0 to 100. */
    object CheckIns {
        /** Check-ins before Readiness is adjusted at all, and before the adjustment is at full strength. */
        const val ADJUST_AFTER = 7
        const val FULL_AFTER = 14

        /** Readiness moves this share of the way to how the wearer says they feel, and never more than [MOST_POINTS]. */
        const val SHARE = 0.5
        const val MOST_POINTS = 15

        /** The score seems off when it and the answer differ by this much on [OFF_OF] of the last [RECENT] check-ins. */
        const val OFF_BY = 25
        const val OFF_OF = 3
        const val RECENT = 5

        /** The morning reminder waits until this hour. */
        const val REMIND_FROM_HOUR = 7
    }

    /** Fewest heart rate readings, one each 6 minutes, for an overnight value: an hour. */
    const val FEWEST_NIGHT_READINGS = 10

    /** Every source id the values above and [Population] use, checked against `docs/sources.json`. */
    val SOURCES =
        setOf(
            "aasm2015",
            "alavi2022",
            "doherty2025",
            "grosicki2026",
            "gries1996",
            "paluch2022",
            "price2023",
            "quer2020",
        )
}
