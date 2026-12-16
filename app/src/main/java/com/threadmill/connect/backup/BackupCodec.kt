package com.threadmill.connect.backup

import com.threadmill.connect.model.RunOutcome
import com.threadmill.connect.model.Stage
import com.threadmill.connect.model.isValidInterval
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
data class BackupFile(
    val version: Int = 1,
    val workouts: List<BackupWorkout> = emptyList(),
    val runs: List<BackupRun> = emptyList(),
)

@Serializable
data class BackupWorkout(
    val id: String,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val intervals: List<BackupInterval>,
)

@Serializable
data class BackupInterval(
    val id: String,
    val stage: String,
    val durationSec: Int,
    val speedKmh: Double,
)

@Serializable
data class BackupRun(
    val id: String,
    val workoutId: String? = null,
    val workoutName: String,
    val startedAt: Long,
    val endedAt: Long,
    val outcome: String,
    val durationSec: Int,
    val distanceMeters: Double,
    val averageSpeedKmh: Double,
    val maxSpeedKmh: Double,
    val energyKcal: Int? = null,
    val intervals: List<BackupRunInterval> = emptyList(),
    val samples: List<BackupSample> = emptyList(),
)

@Serializable
data class BackupRunInterval(
    val stage: String,
    val plannedDurationSec: Int,
    val plannedSpeedKmh: Double,
    val actualDurationSec: Int,
    val distanceMeters: Double,
)

@Serializable
data class BackupSample(
    val offsetSec: Int,
    val speedKmh: Double,
)

data class RestoreCounts(val workouts: Int, val runs: Int)

object BackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    fun decode(text: String): BackupFile {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("That file is empty.")
        val file = try {
            json.decodeFromString(BackupFile.serializer(), trimmed)
        } catch (_: SerializationException) {
            throw IllegalArgumentException("That file is not a treadmill backup.")
        }
        if (file.version != 1) {
            throw IllegalArgumentException("This backup is from a newer version of the app.")
        }
        val workoutIds = mutableSetOf<String>()
        val intervalIds = mutableSetOf<String>()
        val runIds = mutableSetOf<String>()
        file.workouts.forEach { workout ->
            require(workout.id.isNotBlank() && workoutIds.add(workout.id)) { "Invalid or duplicate workout ID." }
            require(workout.intervals.isNotEmpty()) { "A workout needs at least one interval." }
            require(workout.intervals.sumOf { it.durationSec.toLong() } <= Int.MAX_VALUE) { "Workout is too long." }
            workout.intervals.forEach { interval ->
                require(interval.id.isNotBlank() && intervalIds.add(interval.id)) { "Invalid or duplicate interval ID." }
                Stage.valueOf(interval.stage)
                require(isValidInterval(interval.durationSec, interval.speedKmh)) { "Invalid interval time or speed." }
            }
        }
        file.runs.forEach { run ->
            require(run.id.isNotBlank() && runIds.add(run.id)) { "Invalid or duplicate run ID." }
            RunOutcome.valueOf(run.outcome)
            require(
                run.durationSec >= 0 && run.distanceMeters >= 0 && run.averageSpeedKmh >= 0 &&
                    run.maxSpeedKmh >= 0 && (run.energyKcal ?: 0) >= 0
            ) { "Invalid run measurements." }
            run.intervals.forEach { interval ->
                Stage.valueOf(interval.stage)
                require(
                    interval.plannedDurationSec > 0 && interval.plannedSpeedKmh >= 0 &&
                        interval.actualDurationSec >= 0 && interval.distanceMeters >= 0
                ) { "Invalid run interval." }
            }
            require(run.samples.all { it.offsetSec >= 0 && it.speedKmh >= 0 }) { "Invalid speed sample." }
        }
        return file
    }
}

fun BackupFile.excluding(existingWorkoutIds: Set<String>, existingRunIds: Set<String>): BackupFile = copy(
    workouts = workouts.filter { it.id !in existingWorkoutIds },
    runs = runs.filter { it.id !in existingRunIds },
)
