package com.example.derfuchsgevaltmarsch.core.platform

import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Shared JSON serializer configured for forward- and backward-compatibility with legacy
 * Gson payloads and future app versions.
 */
object CoreJson {
    val compact: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
        allowSpecialFloatingPointValues = true
        isLenient = true
    }

    @OptIn(ExperimentalSerializationApi::class)
    val pretty: Json = Json(compact) {
        prettyPrint = true
        prettyPrintIndent = "  "
    }
}

/**
 * Minimal cross-platform key-value store abstraction backed by SharedPreferences on Android
 * and NSUserDefaults on Apple platforms (iOS / watchOS).
 */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
}

fun currentTimeMillis(): Long = Clock.System.now().toEpochMilliseconds()

fun randomUuidString(): String = Uuid.random().toString()

fun degreesToRadians(degrees: Double): Double = degrees * (PI / 180.0)

fun padZero(value: Int, width: Int): String = value.toString().padStart(width, '0')

/**
 * Locale-independent fixed-point decimal formatter (equivalent to `String.format(Locale.US, "%.Nf", value)`).
 */
fun formatFixed(value: Double, decimals: Int): String {
    val safeDecimals = decimals.coerceAtLeast(0)
    val safeVal = if (value.isFinite()) value else 0.0
    if (safeDecimals == 0) {
        val rounded = safeVal.roundToLong()
        return rounded.toString()
    }
    var factorLong = 1L
    repeat(safeDecimals) { factorLong *= 10L }
    val scaled = (abs(safeVal) * 10.0.pow(safeDecimals)).roundToLong()
    val negative = safeVal < 0.0 && scaled > 0L
    val intPart = scaled / factorLong
    val fracPart = scaled % factorLong
    val prefix = if (negative) "-" else ""
    return "$prefix$intPart.${fracPart.toString().padStart(safeDecimals, '0')}"
}

/**
 * Formats an integer with US thousands separators (e.g., `12345` -> `"12,345"`).
 */
fun formatIntWithCommas(value: Long): String {
    val negative = value < 0L
    val digits = abs(value).toString()
    if (digits.length <= 3) return if (negative) "-$digits" else digits
    val sb = StringBuilder(digits.length + digits.length / 3 + 1)
    if (negative) sb.append('-')
    val firstGroup = digits.length % 3
    var idx = 0
    if (firstGroup > 0) {
        sb.append(digits, 0, firstGroup)
        idx = firstGroup
        if (idx < digits.length) sb.append(',')
    }
    while (idx < digits.length) {
        sb.append(digits, idx, idx + 3)
        idx += 3
        if (idx < digits.length) sb.append(',')
    }
    return sb.toString()
}

/**
 * Formats [epochMillis] as UTC ISO-8601 (`yyyy-MM-dd'T'HH:mm:ss'Z'`).
 */
fun formatUtcIso8601(epochMillis: Long): String {
    val dt = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.UTC)
    return "${padZero(dt.year, 4)}-${padZero(dt.month.number, 2)}-${padZero(dt.day, 2)}" +
        "T${padZero(dt.hour, 2)}:${padZero(dt.minute, 2)}:${padZero(dt.second, 2)}Z"
}

/**
 * Formats [epochMillis] in the device's local timezone as `yyyyMMdd_HHmmss` (or `yyyyMMdd_HHmm`).
 */
fun formatLocalFileStamp(epochMillis: Long, includeSeconds: Boolean = true): String {
    val dt = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.currentSystemDefault())
    val base = "${padZero(dt.year, 4)}${padZero(dt.month.number, 2)}${padZero(dt.day, 2)}_" +
        "${padZero(dt.hour, 2)}${padZero(dt.minute, 2)}"
    return if (includeSeconds) "$base${padZero(dt.second, 2)}" else base
}

/**
 * Returns local calendar `(year, month 1..12, day 1..31)` for [epochMillis].
 */
fun localDateComponents(epochMillis: Long): Triple<Int, Int, Int> {
    val dt = Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.currentSystemDefault())
    return Triple(dt.year, dt.month.number, dt.day)
}

expect class PlatformLock() {
    fun lock()
    fun unlock()
}

inline fun <T> PlatformLock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}

expect fun gzipCompress(data: ByteArray): ByteArray

expect fun gzipDecompress(data: ByteArray): ByteArray
