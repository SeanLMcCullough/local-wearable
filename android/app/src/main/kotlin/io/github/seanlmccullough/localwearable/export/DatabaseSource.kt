package io.github.seanlmccullough.localwearable.export

import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.WearableDao
import io.github.seanlmccullough.localwearable.energy.estimator

class DatabaseSource(
    private val dao: WearableDao,
) : ExportSource {
    override suspend fun rings() = dao.rings()

    override suspend fun page(
        metric: Metric,
        from: Long,
        until: Long,
        after: Reading?,
        limit: Int,
    ) = dao.page(metric, from, until, after?.at ?: -1, after?.ring ?: -1, limit)

    override suspend fun activeEnergy(
        from: Long,
        until: Long,
    ): Map<Long, Double>? {
        val profile = dao.profile() ?: return null
        val heartRate = dao.readings(Metric.HEART_RATE, from, until)
        val steps = dao.readings(Metric.STEPS, from, until)
        return dao.estimator(profile, until).activeByMinute(heartRate, steps)
    }
}
