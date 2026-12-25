package io.github.seanlmccullough.localwearable.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Things that may explain a day, ticked in a check-in. Stored by name, so never rename one. */
enum class CheckInTag {
    ALCOHOL,
    LATE_NIGHT,
    LATE_CAFFEINE,
    HARD_EXERCISE,
    TRAVEL,
    FEELING_ILL,
}

/**
 * How the wearer said they felt one morning, kept exactly as answered. Each answer is 1 to 5, worst first,
 * so 5 is very refreshing sleep, plenty of energy, not tense, not sore, and handling a demanding day very well.
 * The scores shown that morning are kept with it, to look back on.
 */
@Entity(tableName = "check_in")
data class CheckIn(
    /** The local day, as days since 1970. A second check-in that day replaces the first. */
    @PrimaryKey val day: Long,
    /** When it was saved, in UTC epoch seconds. */
    val at: Long,
    val refreshing: Int,
    val energy: Int,
    val calm: Int,
    val comfort: Int,
    val capable: Int,
    /** [CheckInTag] names, separated by commas. */
    val tags: String,
    val readiness: Int?,
    val sleep: Int?,
    val activity: Int?,
) {
    val tagSet: Set<CheckInTag>
        get() = tags.split(',').mapNotNull { name -> CheckInTag.entries.firstOrNull { it.name == name } }.toSet()
}
