package io.github.seanlmccullough.localwearable.energy

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlin.math.roundToInt

/** Only used to choose a formula. [UNSPECIFIED] averages the other two. */
enum class Sex {
    FEMALE,
    MALE,
    UNSPECIFIED,
}

enum class EnergyUnit(
    private val perKcal: Double,
) {
    KILOJOULES(4.184),
    CALORIES(1.0),
    ;

    fun fromKcal(kcal: Double): Int = (kcal * perKcal).roundToInt()
}

/** The person wearing the ring. Stored by name, so renaming an enum value needs a migration. */
@Entity(tableName = "profile")
data class Profile(
    /** Not an age, which would go out of date. */
    val birthYear: Int,
    val heightCm: Int,
    val weightKg: Int,
    val sex: Sex,
    val unit: EnergyUnit,
    /** There is only one profile. */
    @PrimaryKey val id: Int = 1,
)
