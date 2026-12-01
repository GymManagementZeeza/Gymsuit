package ca.zeezaglobal.gymsuitapp.data

import android.content.Context
import android.util.Log
import ca.zeezaglobal.gymsuitapp.data.local.AuthManager
import ca.zeezaglobal.gymsuitapp.data.model.DailyHealthSyncDto
import ca.zeezaglobal.gymsuitapp.data.model.HealthSyncRequest
import ca.zeezaglobal.gymsuitapp.data.model.LoggedWorkout
import ca.zeezaglobal.gymsuitapp.data.model.WorkoutSet
import ca.zeezaglobal.gymsuitapp.data.model.WorkoutSyncDto
import ca.zeezaglobal.gymsuitapp.data.remote.FoodIntakeApi
import ca.zeezaglobal.gymsuitapp.data.remote.HealthSyncApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

sealed class SyncStatus {
    object Idle : SyncStatus()
    object Syncing : SyncStatus()
    data class Success(val message: String = "All data synced") : SyncStatus()
    data class Error(val message: String) : SyncStatus()
}

class HealthSyncManager(private val context: Context) {

    private val authManager = AuthManager(context.applicationContext)
    private val healthConnectManager = HealthConnectManager(context.applicationContext)
    private val workoutStore = WorkoutStore(context.applicationContext)
    private val api = HealthSyncApi(context.applicationContext)
    private val foodStore = FoodStore(context.applicationContext)
    private val foodApi = FoodIntakeApi(context.applicationContext)

    /**
     * Sends queued deletes, then uploads the food entries and meal photos the
     * backend hasn't confirmed yet (idempotent by entry id). Best-effort: a
     * failure is logged only and never fails health sync or the food UI, and
     * whatever didn't go through is retried by the next call. Runs
     * automatically at the end of [sync] and right after a food entry is added.
     */
    suspend fun syncFoodIntake(): Boolean = withContext(Dispatchers.IO) {
        if (!authManager.isLoggedIn()) {
            return@withContext false
        }
        try {
            foodSyncMutex.withLock {
                val deletesSent = sendFoodDeletes()
                val uploaded = uploadPendingFood()
                // Pull meals logged elsewhere (other device, diet website, MCP
                // client) and merge them in. Done after deletes+uploads so the
                // server reflects our local changes first and nothing just
                // deleted is pulled back.
                pullServerFood()
                // Write food to Health Connect as NutritionRecords. Runs after
                // the pull, so meals logged elsewhere reach Health Connect
                // too. Best-effort: never fails the food sync.
                syncFoodToHealthConnect()
                uploaded && deletesSent
            }
        } catch (e: Exception) {
            Log.w(TAG, "Food intake sync caught: ${e.message}")
            false
        }
    }

    /** Best-effort pull of the last 30 days of server food entries into the local log. */
    private suspend fun pullServerFood() {
        try {
            val result = foodApi.fetch(LocalDate.now().minusDays(30))
            result.getOrNull()?.let { serverEntries ->
                val merged = foodStore.mergeFromServer(serverEntries)
                Log.i(TAG, "Food pull merged ${serverEntries.size} server entries; local now ${merged.size}")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Food pull caught: ${e.message}")
        }
    }

    /**
     * Writes local food entries not yet in Health Connect as NutritionRecords.
     * Best-effort: failures are logged only and retried by the next call.
     */
    private suspend fun syncFoodToHealthConnect() {
        try {
            val pending = foodStore.getAll().filter { it.id !in foodStore.healthConnectWrittenIds() }
            if (pending.isEmpty()) return
            val written = healthConnectManager.insertNutritionEntries(pending)
            if (written.isNotEmpty()) {
                foodStore.markHealthConnectWritten(written)
                Log.i(TAG, "Food written to Health Connect: ${written.size} entries")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Food to Health Connect caught: ${e.message}")
        }
    }

    /** Queues the backend delete for a local entry, so it's retried if this attempt fails. */
    suspend fun deleteFoodEntry(entryId: String): Boolean = withContext(Dispatchers.IO) {
        FoodPhotoStore.delete(context.applicationContext, entryId)
        foodStore.queueRemoteDelete(entryId)
        // Remove the matching Health Connect record too (best-effort).
        try {
            healthConnectManager.deleteNutrition(entryId)
        } catch (e: Exception) {
            Log.w(TAG, "Food Health Connect delete caught: ${e.message}")
        }
        foodStore.clearHealthConnectWritten(entryId)
        if (!authManager.isLoggedIn()) {
            return@withContext false
        }
        try {
            foodSyncMutex.withLock { sendFoodDeletes() }
        } catch (e: Exception) {
            Log.w(TAG, "Food intake delete caught: ${e.message}")
            false
        }
    }

    private suspend fun sendFoodDeletes(): Boolean {
        for (id in foodStore.pendingRemoteDeletes()) {
            if (!foodApi.delete(id)) {
                return false
            }
            foodStore.clearRemoteDelete(id)
        }
        return true
    }

    /** Uploads in small batches, recording each one as it succeeds so a backlog makes progress. */
    private suspend fun uploadPendingFood(): Boolean {
        val appContext = context.applicationContext
        val uploaded = foodStore.uploadedIds()
        val photoSizes = FoodPhotoStore.pendingPhotoSizes(appContext)
        val pending = foodStore.getAll().filter { it.id !in uploaded || it.id in photoSizes }
        for (batch in batchFoodUploads(pending, photoSizes)) {
            val photos = batch.filter { it.id in photoSizes }
                .mapNotNull { entry -> FoodPhotoStore.read(appContext, entry.id)?.let { entry.id to it } }
                .toMap()
            val result = foodApi.sync(batch, photos)
            if (result.isFailure) {
                return false
            }
            Log.i(TAG, "Food intake synced: ${batch.size} entries, ${photos.size} photos")
            foodStore.markUploaded(batch.map { it.id })
            // Only photos this batch actually sent, so none is marked done without being uploaded.
            FoodPhotoStore.markUploaded(appContext, photos.keys)
        }
        return true
    }

    private val prefs = context.getSharedPreferences("health_sync_prefs", Context.MODE_PRIVATE)

    private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private var autoResetJob: Job? = null

    companion object {
        private const val TAG = "HealthSyncManager"
        private const val KEY_LAST_SYNC_ISO = "last_sync_iso"
        private val DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        private val ISO_FORMATTER = DateTimeFormatter.ISO_INSTANT
        // Shared across instances: each screen creates its own manager, and two
        // overlapping uploads would otherwise insert the same entry twice.
        private val foodSyncMutex = Mutex()
    }

    suspend fun sync(): Boolean = withContext(Dispatchers.IO) {
        if (!authManager.isLoggedIn()) {
            return@withContext false
        }
        if (_syncStatus.value is SyncStatus.Syncing) {
            return@withContext true
        }

        _syncStatus.value = SyncStatus.Syncing
        autoResetJob?.cancel()

        try {
            val lastSyncIso = prefs.getString(KEY_LAST_SYNC_ISO, null)
            val today = LocalDate.now()

            // 1. Gather local Health Connect daily metrics for past 7 days
            // Weight: the latest Health Connect sample on or before each day.
            // readWeightHistory was only used by the weight screens until now,
            // so weight never reached the server — the report averaged whatever
            // stale rows the backend still held, which is how a phantom
            // 5.7 kg drop appeared in one week.
            val weightHistory = try {
                healthConnectManager.readWeightHistory()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to read weight history for sync", e)
                emptyList()
            }
            val dailyDtos = mutableListOf<DailyHealthSyncDto>()
            for (offset in 0 until 7) {
                val targetDate = today.minusDays(offset.toLong())
                val dateStr = targetDate.format(DATE_FORMATTER)

                val progress = healthConnectManager.readProgressTotals(targetDate, targetDate)
                val cal = healthConnectManager.readCaloriesBreakdownForDate(targetDate)
                val hr = healthConnectManager.tryReadHeartRateDataForDate(targetDate)
                val sleep = healthConnectManager.readDetailedSleepForDate(targetDate)
                val dayEnd = targetDate.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant()
                val weightForDay = weightHistory.filter { it.time <= dayEnd }.maxByOrNull { it.time }?.kg

                val hasData = progress.steps > 0 || cal.hasData || hr?.hasData == true || sleep?.hasData == true || weightForDay != null
                if (hasData) {
                    var sStartIso: String? = null
                    var sEndIso: String? = null
                    if (sleep?.hasData == true && sleep.startTime != null && sleep.endTime != null) {
                        sStartIso = ISO_FORMATTER.format(sleep.startTime)
                        sEndIso = ISO_FORMATTER.format(sleep.endTime)
                    }

                    dailyDtos.add(
                        DailyHealthSyncDto(
                            recordDate = dateStr,
                            steps = if (progress.steps > 0) progress.steps else null,
                            activeCalories = if (cal.hasData && cal.workoutKcal + cal.moveKcal > 0) cal.workoutKcal + cal.moveKcal else null,
                            totalCalories = if (cal.hasData && cal.totalKcal > 0) cal.totalKcal else null,
                            distanceMeters = if (progress.distanceKm > 0) progress.distanceKm * 1000.0 else null,
                            latestHeartRateBpm = if (hr?.hasData == true && hr.latestBpm > 0) hr.latestBpm else null,
                            // Health Connect has no separate resting-HR record, so the
                            // day's minimum HR is the resting value (same definition
                            // the Heart Rate detail screen already shows as "Resting").
                            restingHeartRateBpm = if (hr?.hasData == true && hr.minBpm > 0) hr.minBpm else null,
                            minHeartRateBpm = if (hr?.hasData == true && hr.minBpm > 0) hr.minBpm else null,
                            maxHeartRateBpm = if (hr?.hasData == true && hr.maxBpm > 0) hr.maxBpm else null,
                            sleepDurationMinutes = if (sleep?.hasData == true && sleep.totalSleepMinutes > 0) sleep.totalSleepMinutes else null,
                            sleepStartTime = sStartIso,
                            sleepEndTime = sEndIso,
                            weightKg = weightForDay,
                            sourceDevice = "ANDROID_HEALTH_CONNECT"
                        )
                    )
                }
            }

            // 2. Gather logged workouts. Skip server-origin ones (pulled from
            // the backend / an MCP client): re-uploading them here would null
            // out the server's stored calorie estimate.
            val serverOrigin = workoutStore.serverOriginIds()
            val loggedWorkouts = workoutStore.getLoggedWorkouts().filter { it.id !in serverOrigin }
            val workoutDtos = loggedWorkouts.map { w ->
                val startInstant = Instant.ofEpochMilli(w.timestampMillis)
                val endInstant = startInstant.plusSeconds((w.durationMinutes.coerceAtLeast(1) * 60).toLong())
                val totalReps = w.sets.sumOf { it.reps }
                val totalVolume = w.sets.sumOf { it.reps * it.weightKg }

                WorkoutSyncDto(
                    externalId = w.id,
                    title = w.exerciseName,
                    startTime = ISO_FORMATTER.format(startInstant),
                    endTime = ISO_FORMATTER.format(endInstant),
                    durationMinutes = w.durationMinutes,
                    caloriesBurned = null,
                    setCount = w.sets.size,
                    totalReps = totalReps,
                    totalVolumeKg = totalVolume,
                    sourceDevice = "ANDROID_HEALTH_CONNECT"
                )
            }

            // 3. Gather local points history
            val localPoints = PointsStore.history.value.map { p ->
                val iso = ISO_FORMATTER.format(Instant.ofEpochMilli(p.timestampMillis))
                ca.zeezaglobal.gymsuitapp.data.model.PointsTransactionDto(
                    id = p.id,
                    points = p.points,
                    reason = p.reason,
                    rupeeValue = p.rupeeValue,
                    createdAt = iso,
                    deviceId = "ANDROID_APP"
                )
            }

            // 4. Post to backend
            val request = HealthSyncRequest(
                lastSyncTime = lastSyncIso,
                clientDevice = "ANDROID_HEALTH_CONNECT",
                dailyRecords = dailyDtos,
                workouts = workoutDtos,
                pointsTransactions = localPoints
            )

            val result = api.sync(request)
            result.onSuccess { response ->
                // 4. Ingest remote daily records from backend into Health Connect (larger data wins)
                for (remote in response.remoteDailyRecords) {
                    if (remote.sourceDevice != "ANDROID_HEALTH_CONNECT") {
                        try {
                            val recordDate = LocalDate.parse(remote.recordDate, DATE_FORMATTER)
                            val startOfDay = recordDate.atStartOfDay(ZoneId.systemDefault()).toInstant()
                            val endOfDay = recordDate.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant()

                            val progress = healthConnectManager.readProgressTotals(recordDate, recordDate)
                            val hr = healthConnectManager.tryReadHeartRateDataForDate(recordDate)
                            val sleep = healthConnectManager.readDetailedSleepForDate(recordDate)

                            // Prioritize device with larger data. Inserts are the GAP only:
                            // Health Connect readers sum all records, so writing the full
                            // remote count alongside local records would double-count the day.
                            remote.steps?.let { steps ->
                                if (steps > progress.steps) {
                                    healthConnectManager.insertSteps(steps - progress.steps, startOfDay, endOfDay)
                                }
                            }

                            val localActiveCal = healthConnectManager.readActiveCaloriesSumForDate(recordDate)
                            remote.activeCalories?.let { rCal ->
                                if (rCal > localActiveCal) {
                                    healthConnectManager.insertActiveCalories(rCal - localActiveCal, startOfDay, endOfDay)
                                }
                            }

                            val localDistanceMeters = progress.distanceKm * 1000.0
                            remote.distanceMeters?.let { dist ->
                                if (dist > localDistanceMeters) {
                                    healthConnectManager.insertDistance(dist - localDistanceMeters, startOfDay, endOfDay)
                                }
                            }

                            remote.latestHeartRateBpm?.let { bpm ->
                                if (bpm > 0 && (hr == null || !hr.hasData || hr.latestBpm == 0)) {
                                    healthConnectManager.insertHeartRate(bpm, endOfDay.minusSeconds(60))
                                }
                            }

                            val localSleepMinutes = if (sleep?.hasData == true) sleep.totalSleepMinutes else 0
                            val remoteSleepMinutes = remote.sleepDurationMinutes ?: 0
                            if (remoteSleepMinutes > localSleepMinutes &&
                                !remote.sleepStartTime.isNullOrBlank() &&
                                !remote.sleepEndTime.isNullOrBlank()) {
                                val sStart = Instant.parse(remote.sleepStartTime)
                                val sEnd = Instant.parse(remote.sleepEndTime)
                                healthConnectManager.insertSleepSession(sStart, sEnd)
                            }

                            remote.weightKg?.let { wt ->
                                // Only fill the gap: if Health Connect already has
                                // a sample that day, writing the server value
                                // again would plant a duplicate sample.
                                val hasLocalWeightThatDay = weightHistory.any {
                                    it.time >= startOfDay && it.time < endOfDay
                                }
                                if (wt > 0 && !hasLocalWeightThatDay) healthConnectManager.insertWeight(wt, endOfDay)
                            }
                        } catch (e: Exception) {
                            Log.w(TAG, "Error writing remote daily record to Health Connect", e)
                        }
                    }
                }

                // 5. Ingest remote workouts into Health Connect & WorkoutStore (larger data wins)
                for (rw in response.remoteWorkouts) {
                    if (rw.sourceDevice != "ANDROID_HEALTH_CONNECT") {
                        try {
                            val startInstant = Instant.parse(rw.startTime)
                            val endInstant = Instant.parse(rw.endTime)
                            val duration = rw.durationMinutes ?: 30
                            val sets = rw.setCount ?: 3
                            val reps = rw.totalReps ?: 30
                            val volume = rw.totalVolumeKg ?: 0.0

                            // Calculate data volume score for remote workout
                            val remoteScore = volume + (reps * 10.0) + (duration * 5.0)

                            // Check for overlapping local workout (same id or start time within 45 mins)
                            val overlappingLocal = loggedWorkouts.firstOrNull { local ->
                                local.id == rw.externalId ||
                                Math.abs(local.timestampMillis - startInstant.toEpochMilli()) < 45 * 60 * 1000L
                            }

                            if (overlappingLocal != null) {
                                val localReps = overlappingLocal.sets.sumOf { it.reps }
                                val localVolume = overlappingLocal.sets.sumOf { it.reps * it.weightKg }
                                val localScore = localVolume + (localReps * 10.0) + (overlappingLocal.durationMinutes * 5.0)

                                // If local already has larger or equal data, keep local —
                                // but the session still has to reach Health Connect: the
                                // challenge reads it from there, and a workout merged
                                // locally (AI log / another device) was never written.
                                // Write the server's copy now; mark the local row
                                // synced only when it is the same workout (matched by
                                // id). A different workout that merely started nearby
                                // is left for the backfill below.
                                if (localScore >= remoteScore) {
                                    val sameWorkout = overlappingLocal.id == rw.externalId
                                    if (!sameWorkout || !overlappingLocal.syncedToHealth) {
                                        val written = healthConnectManager.insertExerciseSession(
                                            exerciseName = rw.title,
                                            start = startInstant,
                                            end = endInstant,
                                            setCount = sets,
                                            totalReps = reps,
                                            totalVolumeKg = volume
                                        )
                                        if (written && sameWorkout) workoutStore.markSynced(overlappingLocal.id)
                                    }
                                    continue
                                }

                                // Remote has larger data: update existing workout in WorkoutStore
                                val updatedLogged = LoggedWorkout(
                                    id = overlappingLocal.id,
                                    exerciseId = rw.title.lowercase().replace(" ", "_"),
                                    exerciseName = rw.title,
                                    timestampMillis = startInstant.toEpochMilli(),
                                    sets = List(sets) {
                                        WorkoutSet(reps = reps / sets.coerceAtLeast(1), weightKg = volume / reps.coerceAtLeast(1))
                                    },
                                    durationMinutes = duration,
                                    notes = "Updated from ${rw.sourceDevice ?: "iOS"} (richer data)",
                                    syncedToHealth = false
                                )
                                workoutStore.upsertWorkout(updatedLogged)
                            } else {
                                // New workout from remote
                                val newLogged = LoggedWorkout(
                                    id = rw.externalId,
                                    exerciseId = rw.title.lowercase().replace(" ", "_"),
                                    exerciseName = rw.title,
                                    timestampMillis = startInstant.toEpochMilli(),
                                    sets = List(sets) {
                                        WorkoutSet(reps = reps / sets.coerceAtLeast(1), weightKg = volume / reps.coerceAtLeast(1))
                                    },
                                    durationMinutes = duration,
                                    notes = "Synced from ${rw.sourceDevice ?: "iOS"}",
                                    syncedToHealth = false
                                )
                                workoutStore.upsertWorkout(newLogged)
                            }

                            // Write to Health Connect, then mark the local row
                            // synced only when the session actually landed — the
                            // flag must never claim a write that did not happen.
                            val localId = overlappingLocal?.id ?: rw.externalId
                            val written = healthConnectManager.insertExerciseSession(
                                exerciseName = rw.title,
                                start = startInstant,
                                end = endInstant,
                                setCount = sets,
                                totalReps = reps,
                                totalVolumeKg = volume
                            )
                            if (written) workoutStore.markSynced(localId)
                        } catch (e: Exception) {
                            Log.w(TAG, "Error writing remote workout", e)
                        }
                    }
                }

                // 5b. Backfill: any locally-logged workout never written to
                // Health Connect (logged before this fix, or merged while the
                // ingestion above skipped it) gets its session now, so the
                // challenge counts it. The flag is the guard — a written
                // session is marked synced, so this runs once per workout.
                for (local in workoutStore.getLoggedWorkouts()) {
                    if (local.syncedToHealth) continue
                    try {
                        val start = Instant.ofEpochMilli(local.timestampMillis)
                        val end = start.plusSeconds((local.durationMinutes.coerceAtLeast(1) * 60).toLong())
                        val written = healthConnectManager.insertExerciseSession(
                            exerciseName = local.exerciseName,
                            start = start,
                            end = end,
                            setCount = local.sets.size,
                            totalReps = local.totalReps,
                            totalVolumeKg = local.totalVolumeKg
                        )
                        if (written) workoutStore.markSynced(local.id)
                    } catch (e: Exception) {
                        Log.w(TAG, "Error backfilling workout to Health Connect", e)
                    }
                }

                // 6. Ingest remote points balance & transactions
                PointsStore.mergeRemote(response.pointsBalance, response.pointsTransactions)

                // Update sync checkpoint
                prefs.edit().putString(KEY_LAST_SYNC_ISO, ISO_FORMATTER.format(Instant.now())).apply()
                Log.i(TAG, "Sync complete: uploaded ${response.uploadedDailyCount} daily, ${response.uploadedWorkoutCount} workouts")


                _syncStatus.value = SyncStatus.Success("All data synced")
                autoResetJob = CoroutineScope(Dispatchers.Default).launch {
                    delay(3500)
                    if (_syncStatus.value is SyncStatus.Success) {
                        _syncStatus.value = SyncStatus.Idle
                    }
                }
            }.onFailure { err ->
                Log.e(TAG, "Sync failed: ${err.message}", err)
                _syncStatus.value = SyncStatus.Error(err.message ?: "Sync failed")
                autoResetJob = CoroutineScope(Dispatchers.Default).launch {
                    delay(3500)
                    if (_syncStatus.value is SyncStatus.Error) {
                        _syncStatus.value = SyncStatus.Idle
                    }
                }
                return@withContext false
            }

            // 7. Upload the food log too, so trainers can see calorie
            // intake. Best-effort: never fails the health sync above.
            // (Placed here, not inside onSuccess, because that lambda is
            // not a suspend scope.)
            if (result.isSuccess) {
                syncFoodIntake()
            }

            true
        } catch (e: Exception) {
            Log.e(TAG, "HealthSyncManager exception: ${e.message}", e)
            _syncStatus.value = SyncStatus.Error(e.message ?: "Sync failed")
            autoResetJob = CoroutineScope(Dispatchers.Default).launch {
                delay(3500)
                if (_syncStatus.value is SyncStatus.Error) {
                    _syncStatus.value = SyncStatus.Idle
                }
            }
            false
        }
    }
}
