package io.github.seanlmccullough.localwearable

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import kotlin.reflect.KClass

/** For tests: writes a summary of what this app has in Health Connect to files/health.txt. */
class HealthCheck : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val rates = all(HeartRateRecord::class).flatMap { it.samples }.map { it.beatsPerMinute }
            val steps = all(StepsRecord::class).map { it.count }
            File(filesDir, "health.txt").writeText("heart rate ${rates.size} sum ${rates.sum()}, steps ${steps.size} sum ${steps.sum()}")
            finish()
        }
    }

    private suspend fun <T : Record> all(type: KClass<T>): List<T> {
        val client = HealthConnectClient.getOrCreate(this)
        val ours = setOf(DataOrigin(packageName))
        val records = mutableListOf<T>()
        var page: String? = null
        do {
            val response = client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.before(Instant.now()), ours, pageToken = page))
            records += response.records
            page = response.pageToken
        } while (page != null)
        return records
    }
}
