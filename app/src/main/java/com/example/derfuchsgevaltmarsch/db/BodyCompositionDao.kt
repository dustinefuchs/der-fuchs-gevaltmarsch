package com.example.derfuchsgevaltmarsch.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BodyCompositionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertSample(sample: BodyCompositionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertSamples(samples: List<BodyCompositionEntity>)

    @Query("SELECT * FROM body_composition_samples ORDER BY timestampEpochMillis DESC")
    fun getAllSamples(): Flow<List<BodyCompositionEntity>>

    @Query("DELETE FROM body_composition_samples WHERE id = :id")
    fun deleteSample(id: String)

    @Query("DELETE FROM body_composition_samples WHERE id LIKE :prefix || '%'")
    fun deleteSamplesByIdPrefix(prefix: String)
}
