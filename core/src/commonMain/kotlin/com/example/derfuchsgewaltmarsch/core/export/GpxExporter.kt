package com.example.derfuchsgewaltmarsch.core.export

import com.example.derfuchsgewaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgewaltmarsch.core.models.Workout
import com.example.derfuchsgewaltmarsch.core.platform.formatFixed
import com.example.derfuchsgewaltmarsch.core.platform.formatUtcIso8601

object GpxExporter {

    fun exportToGpx(workout: Workout): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"DerFuchsGewaltmarsch\" ")
        sb.append("xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        sb.append("xmlns:gpxtrx=\"http://www.garmin.com/xmlschemas/GpxExtensions/v3\" ")
        sb.append("xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v1\">\n")
        sb.append("  <metadata>\n")
        sb.append("    <name>Ruck Workout ${formatUtcIso8601(workout.startTimeEpochMillis)}</name>\n")
        sb.append("    <time>${formatUtcIso8601(workout.startTimeEpochMillis)}</time>\n")
        sb.append("  </metadata>\n")
        sb.append("  <trk>\n")
        sb.append("    <name>Ruck Session (${formatFixed(workout.packWeightKg, 2)} kg load)</name>\n")
        val segments = GpsLocationFilter.splitIntoTrackSegments(workout.samples)
        for (segment in segments) {
            sb.append("    <trkseg>\n")
            for (sample in segment) {
                val timeStr = formatUtcIso8601(sample.timestampEpochMillis)
                sb.append("      <trkpt lat=\"${sample.latitude}\" lon=\"${sample.longitude}\">\n")
                sb.append("        <ele>${sample.elevationMeters}</ele>\n")
                sb.append("        <time>$timeStr</time>\n")
                if (sample.heartRate > 0) {
                    sb.append("        <extensions>\n")
                    sb.append("          <gpxtpx:TrackPointExtension>\n")
                    sb.append("            <gpxtpx:hr>${sample.heartRate}</gpxtpx:hr>\n")
                    sb.append("          </gpxtpx:TrackPointExtension>\n")
                    sb.append("        </extensions>\n")
                }
                sb.append("      </trkpt>\n")
            }
            sb.append("    </trkseg>\n")
        }

        sb.append("  </trk>\n")
        sb.append("</gpx>\n")

        return sb.toString()
    }
}
