package app.jections.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.NutritionRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.jections.data.DayRepository
import app.jections.data.ImportedDay
import app.jections.data.SettingsRepository
import app.jections.data.ShotRepository
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.ZoneId

enum class HealthAvailability { AVAILABLE, NOT_INSTALLED, UPDATE_REQUIRED, UNSUPPORTED }

sealed interface HealthImportResult {
    data class Success(val daysChanged: Int, val from: LocalDate, val to: LocalDate) : HealthImportResult
    data object NoPermission : HealthImportResult
    data class Unavailable(val reason: HealthAvailability) : HealthImportResult
    data class Failed(val message: String) : HealthImportResult
}

/**
 * Optional, read-only import from Health Connect. Health Connect is an on-device store; reading it
 * involves no network or account. Imported values only fill empty fields (manual entries win).
 */
class HealthImporter(
    private val context: Context,
    private val days: DayRepository,
    private val shots: ShotRepository,
    private val settings: SettingsRepository,
) {
    val permissions: Set<String> = setOf(
        HealthPermission.getReadPermission(NutritionRecord::class),
        HealthPermission.getReadPermission(HydrationRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class),
    )

    fun availability(): HealthAvailability = when (HealthConnectClient.getSdkStatus(context, PROVIDER)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthAvailability.AVAILABLE
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthAvailability.UPDATE_REQUIRED
        else -> if (android.os.Build.VERSION.SDK_INT >= 34) HealthAvailability.UNSUPPORTED else HealthAvailability.NOT_INSTALLED
    }

    private fun client() = HealthConnectClient.getOrCreate(context)

    fun isHistoryFeatureAvailable(): Boolean =
        availability() == HealthAvailability.AVAILABLE && runCatching {
            client().features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) ==
                HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        }.getOrDefault(false)

    fun requestablePermissions(): Set<String> =
        if (isHistoryFeatureAvailable()) permissions + HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY else permissions

    suspend fun grantedPermissions(): Set<String> =
        if (availability() == HealthAvailability.AVAILABLE) client().permissionController.getGrantedPermissions() else emptySet()

    /**
     * Default window: since the first recorded shot, or the last 6 months when there are none.
     * Health Connect itself only lets apps read data from 30 days before permission was first
     * granted unless the user grants history access; older days simply come back empty.
     */
    suspend fun defaultStart(today: LocalDate, zone: ZoneId): LocalDate {
        val first = shots.all().filter { it.wasTaken }.minOfOrNull { it.occurredAtEpochMs }
        val candidate = first?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today.minusMonths(6)
        return minOf(candidate, today)
    }

    suspend fun import(
        from: LocalDate? = null,
        to: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        nowMs: Long = System.currentTimeMillis(),
    ): HealthImportResult {
        val availability = availability()
        if (availability != HealthAvailability.AVAILABLE) return HealthImportResult.Unavailable(availability)
        val granted = grantedPermissions()
        if (granted.intersect(permissions).isEmpty()) return HealthImportResult.NoPermission
        val rawStart = minOf(from ?: defaultStart(to, zone), to)
        val start = effectiveStart(rawStart, to, HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY in granted)
        return try {
            val c = client()
            val values = mutableMapOf<LocalDate, ImportedDay>()
            val range = TimeRangeFilter.between(LocalDateTime.of(start, java.time.LocalTime.MIN), LocalDateTime.of(to.plusDays(1), java.time.LocalTime.MIN))

            val nutritionOk = HealthPermission.getReadPermission(NutritionRecord::class) in granted
            val hydrationOk = HealthPermission.getReadPermission(HydrationRecord::class) in granted
            if (nutritionOk || hydrationOk) {
                val metrics = buildSet {
                    if (nutritionOk) {
                        add(NutritionRecord.ENERGY_TOTAL)
                        add(NutritionRecord.PROTEIN_TOTAL)
                        add(NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL)
                        add(NutritionRecord.TOTAL_FAT_TOTAL)
                        add(NutritionRecord.DIETARY_FIBER_TOTAL)
                    }
                    if (hydrationOk) add(HydrationRecord.VOLUME_TOTAL)
                }
                c.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(metrics, range, Period.ofDays(1))).forEach { bucket ->
                    val date = bucket.startTime.toLocalDate()
                    val kcal = if (nutritionOk) bucket.result[NutritionRecord.ENERGY_TOTAL]?.inKilocalories else null
                    val protein = if (nutritionOk) bucket.result[NutritionRecord.PROTEIN_TOTAL]?.inGrams else null
                    val carbs = if (nutritionOk) bucket.result[NutritionRecord.TOTAL_CARBOHYDRATE_TOTAL]?.inGrams else null
                    val fat = if (nutritionOk) bucket.result[NutritionRecord.TOTAL_FAT_TOTAL]?.inGrams else null
                    val fiber = if (nutritionOk) bucket.result[NutritionRecord.DIETARY_FIBER_TOTAL]?.inGrams else null
                    val water = if (hydrationOk) bucket.result[HydrationRecord.VOLUME_TOTAL]?.inMilliliters else null
                    val prev = values[date] ?: ImportedDay()
                    values[date] = prev.copy(
                        caloriesKcal = kcal?.takeIf { it > 0 } ?: prev.caloriesKcal,
                        proteinG = protein?.takeIf { it > 0 } ?: prev.proteinG,
                        carbsG = carbs?.takeIf { it > 0 } ?: prev.carbsG,
                        fatG = fat?.takeIf { it > 0 } ?: prev.fatG,
                        fiberG = fiber?.takeIf { it > 0 } ?: prev.fiberG,
                        waterMl = water?.takeIf { it > 0 } ?: prev.waterMl,
                    )
                }
            }

            if (HealthPermission.getReadPermission(WeightRecord::class) in granted) {
                var token: String? = null
                val latestPerDay = mutableMapOf<LocalDate, Pair<Instant, Double>>()
                do {
                    val resp = c.readRecords(ReadRecordsRequest(WeightRecord::class, range, pageToken = token))
                    resp.records.forEach { w ->
                        val date = w.time.atZone(zone).toLocalDate()
                        val prev = latestPerDay[date]
                        if (prev == null || w.time.isAfter(prev.first)) latestPerDay[date] = w.time to w.weight.inKilograms
                    }
                    token = resp.pageToken
                } while (!token.isNullOrEmpty())
                latestPerDay.forEach { (date, v) ->
                    values[date] = (values[date] ?: ImportedDay()).copy(weightKg = v.second)
                }
            }

            val priorWeightDates = days.records().mapNotNull { r ->
                if (r.weightKg != null) runCatching { LocalDate.parse(r.date) }.getOrNull() else null
            }
            val earliestImportedWeightDate = values.entries
                .mapNotNull { (date, v) -> if (v.weightKg != null) date else null }
                .minOrNull()
            val changed = days.mergeImported(values, nowMs)
            settings.clearStaleStartWeightIfNeeded(earliestImportedWeightDate, priorWeightDates)
            settings.update { it.copy(healthLastImportMs = nowMs) }
            HealthImportResult.Success(changed, start, to)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            HealthImportResult.NoPermission
        } catch (e: Exception) {
            HealthImportResult.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    companion object {
        const val PROVIDER = "com.google.android.apps.healthdata"

        internal fun effectiveStart(requested: LocalDate, to: LocalDate, hasHistory: Boolean): LocalDate {
            val clamped = minOf(requested, to)
            return if (hasHistory) clamped else maxOf(clamped, to.minusDays(29))
        }
    }
}
