package com.example.derfuchsgevaltmarsch.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.derfuchsgevaltmarsch.core.models.BodyCompositionSample

@Entity(tableName = "body_composition_samples")
data class BodyCompositionEntity(
    @PrimaryKey val id: String,
    val timestampEpochMillis: Long,
    val heightCm: Double?,
    val weightKg: Double?,
    val bodyFatPercent: Double?,
    val leanBodyMassKg: Double?,
    val muscleMassPercent: Double?,
    val source: String,
)

fun BodyCompositionEntity.toDomainModel(): BodyCompositionSample {
    return BodyCompositionSample(
        id = id,
        timestampEpochMillis = timestampEpochMillis,
        heightCm = heightCm,
        weightKg = weightKg,
        bodyFatPercent = bodyFatPercent,
        leanBodyMassKg = leanBodyMassKg,
        muscleMassPercent = muscleMassPercent,
        source = source,
    )
}

fun BodyCompositionSample.toEntity(): BodyCompositionEntity {
    return BodyCompositionEntity(
        id = id,
        timestampEpochMillis = timestampEpochMillis,
        heightCm = heightCm,
        weightKg = weightKg,
        bodyFatPercent = bodyFatPercent,
        leanBodyMassKg = leanBodyMassKg,
        muscleMassPercent = effectiveMuscleMassPercent(),
        source = source,
    )
}
