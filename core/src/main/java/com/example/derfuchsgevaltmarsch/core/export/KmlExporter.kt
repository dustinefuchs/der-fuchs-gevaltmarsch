package com.example.derfuchsgevaltmarsch.core.export

import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.models.Workout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object KmlExporter {

    fun exportToKml(workout: Workout): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val validSamples = GpsLocationFilter.filterValidSamples(workout.samples)

        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n")
        sb.append("  <Document>\n")
        sb.append("    <name>Ruck Workout ${dateFormat.format(Date(workout.startTimeEpochMillis))}</name>\n")
        sb.append("    <description>Pack weight: ${workout.packWeightKg} kg, Distance: ${String.format(Locale.US, "%.2f km", workout.distanceMeters / 1000.0)}</description>\n")
        sb.append("    <Style id=\"ruckLine\">\n")
        sb.append("      <LineStyle>\n")
        sb.append("        <color>ff0000ff</color>\n") // Red line
        sb.append("        <width>4</width>\n")
        sb.append("      </LineStyle>\n")
        sb.append("    </Style>\n")
        sb.append("    <Placemark>\n")
        sb.append("      <name>Ruck Track</name>\n")
        sb.append("      <styleUrl>#ruckLine</styleUrl>\n")
        sb.append("      <LineString>\n")
        sb.append("        <extrude>1</extrude>\n")
        sb.append("        <tessellate>1</tessellate>\n")
        sb.append("        <altitudeMode>absolute</altitudeMode>\n")
        sb.append("        <coordinates>\n")

        for (sample in validSamples) {
            sb.append("          ${sample.longitude},${sample.latitude},${sample.elevationMeters}\n")
        }

        sb.append("        </coordinates>\n")
        sb.append("      </LineString>\n")
        sb.append("    </Placemark>\n")

        // Split Waypoints
        for (split in workout.splits) {
            val sampleForSplit = validSamples.getOrNull((split.index * 1609.34).toInt()) ?: validSamples.lastOrNull()
            if (sampleForSplit != null) {
                sb.append("    <Placemark>\n")
                sb.append("      <name>Mile ${split.index}</name>\n")
                sb.append("      <description>Pace: ${split.avgPaceSecPerUnit.toInt()} sec/mi, HR: ${split.avgHeartRate}</description>\n")
                sb.append("      <Point>\n")
                sb.append("        <coordinates>${sampleForSplit.longitude},${sampleForSplit.latitude},${sampleForSplit.elevationMeters}</coordinates>\n")
                sb.append("      </Point>\n")
                sb.append("    </Placemark>\n")
            }
        }

        sb.append("  </Document>\n")
        sb.append("</kml>\n")

        return sb.toString()
    }
}
