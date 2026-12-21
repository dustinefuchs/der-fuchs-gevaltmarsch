package com.example.derfuchsgevaltmarsch.core.export

import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.models.Workout
import com.example.derfuchsgevaltmarsch.core.platform.formatFixed
import com.example.derfuchsgevaltmarsch.core.platform.formatUtcIso8601

object KmlExporter {

    fun exportToKml(workout: Workout): String {
        val validSamples = GpsLocationFilter.filterValidSamples(workout.samples)
        val segments = GpsLocationFilter.splitIntoTrackSegments(workout.samples)

        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<kml xmlns=\"http://www.opengis.net/kml/2.2\">\n")
        sb.append("  <Document>\n")
        sb.append("    <name>Ruck Workout ${formatUtcIso8601(workout.startTimeEpochMillis)}</name>\n")
        sb.append("    <description>Pack weight: ${workout.packWeightKg} kg, Distance: ${formatFixed(workout.distanceMeters / 1000.0, 2)} km</description>\n")
        sb.append("    <Style id=\"ruckLine\">\n")
        sb.append("      <LineStyle>\n")
        sb.append("        <color>ff0000ff</color>\n") // Red line
        sb.append("        <width>4</width>\n")
        sb.append("      </LineStyle>\n")
        sb.append("    </Style>\n")
        sb.append("    <Placemark>\n")
        sb.append("      <name>Ruck Track</name>\n")
        sb.append("      <styleUrl>#ruckLine</styleUrl>\n")
        if (segments.size > 1) {
            sb.append("      <MultiGeometry>\n")
            for (seg in segments) {
                sb.append("        <LineString>\n")
                sb.append("          <extrude>1</extrude>\n")
                sb.append("          <tessellate>1</tessellate>\n")
                sb.append("          <altitudeMode>absolute</altitudeMode>\n")
                sb.append("          <coordinates>\n")
                for (sample in seg) {
                    sb.append("            ${sample.longitude},${sample.latitude},${sample.elevationMeters}\n")
                }
                sb.append("          </coordinates>\n")
                sb.append("        </LineString>\n")
            }
            sb.append("      </MultiGeometry>\n")
        } else {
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
        }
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
