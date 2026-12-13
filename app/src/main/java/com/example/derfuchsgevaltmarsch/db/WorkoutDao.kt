package com.example.derfuchsgevaltmarsch.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertWorkout(workout: WorkoutEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertWorkouts(workouts: List<WorkoutEntity>)

    @Query("SELECT * FROM workouts ORDER BY startTimeEpochMillis DESC")
    fun getAllWorkouts(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts ORDER BY startTimeEpochMillis DESC")
    fun getAllWorkoutsSync(): List<WorkoutEntity>

    @Query("SELECT * FROM workouts WHERE id = :id")
    fun getWorkoutById(id: String): WorkoutEntity?

    @Query("UPDATE workouts SET extraMetricsJson = :extraMetricsJson WHERE id = :id")
    fun updateExtraMetricsJson(id: String, extraMetricsJson: String)

    @Query("DELETE FROM workouts WHERE id = :id")
    fun deleteWorkout(id: String)

    @Query("DELETE FROM workouts WHERE id LIKE :prefix || '%'")
    fun deleteWorkoutsByIdPrefix(prefix: String)
}
