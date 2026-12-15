package com.example.derfuchsgevaltmarsch.core.models

import kotlinx.serialization.Serializable

/**
 * Surface terrain types with Pandolf / Soule-Goldman terrain coefficients (eta)
 * used in metabolic rate (Watts), calorie, and MET calculations.
 */
@Serializable
enum class TerrainType(
    val displayName: String,
    val pandolfFactor: Double,
) {
    PAVED_ROAD("Paved Road", 1.0),
    DIRT_ROAD("Dirt Road", 1.1),
    LIGHT_BRUSH("Light Brush", 1.2),
    HEAVY_BRUSH("Heavy Brush", 1.5),
    SAND("Sand", 2.1),
    MUD("Mud", 1.8),
    SNOW("Snow", 2.3);

    companion object {
        val DEFAULT: TerrainType = PAVED_ROAD

        fun fromNameOrDefault(name: String?): TerrainType {
            if (name.isNullOrBlank()) return DEFAULT
            return entries.firstOrNull {
                it.name.equals(name, ignoreCase = true) ||
                    it.displayName.equals(name, ignoreCase = true)
            } ?: DEFAULT
        }
    }
}
