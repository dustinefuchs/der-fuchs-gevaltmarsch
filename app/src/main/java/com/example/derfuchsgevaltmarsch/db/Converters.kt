package com.example.derfuchsgevaltmarsch.db

import androidx.room.TypeConverter
import com.example.derfuchsgevaltmarsch.core.models.MileSplit
import com.example.derfuchsgevaltmarsch.core.models.RuckSample
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class Converters {
    private val gson = Gson()

    @TypeConverter
    fun fromSamplesList(samples: List<RuckSample>?): String {
        if (samples == null) return "[]"
        return gson.toJson(samples)
    }

    @TypeConverter
    fun toSamplesList(json: String?): List<RuckSample> {
        if (json.isNullOrEmpty()) return emptyList()
        val type = object : TypeToken<List<RuckSample>>() {}.type
        return gson.fromJson(json, type) ?: emptyList()
    }

    @TypeConverter
    fun fromSplitsList(splits: List<MileSplit>?): String {
        if (splits == null) return "[]"
        return gson.toJson(splits)
    }

    @TypeConverter
    fun toSplitsList(json: String?): List<MileSplit> {
        if (json.isNullOrEmpty()) return emptyList()
        val type = object : TypeToken<List<MileSplit>>() {}.type
        return gson.fromJson(json, type) ?: emptyList()
    }
}
