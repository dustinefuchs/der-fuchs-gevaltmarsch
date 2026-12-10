package com.example.derfuchsgevaltmarsch.core.export

import com.example.derfuchsgevaltmarsch.core.calculations.GpsLocationFilter
import com.example.derfuchsgevaltmarsch.core.models.Workout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object GpxExporter {

    fun exportToGpx(workout: Workout): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"DerFuchsGevaltmarsch\" ")
        sb.append("xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        sb.append("xmlns:gpxtrx=\"http://www.garmin.com/xmlschemas/GpxExtensions/v3\" ")
        sb.append("xmlns:gpxtpx=\"http://www.garmin.com/xmlschemas/TrackPointExtension/v1\">\n")
        sb.append("  <metadata>\n")
        sb.append("    <name>Ruck Workout ${dateFormat.format(Date(workout.startTimeEpochMillis))}</name>\n")
        sb.append("    <time>${dateFormat.format(Date(workout.startTimeEpochMillis))}</time>\n")
        sb.append("  </metadata>\n")
        sb.append("  <trk>\n")
        sb.append("    <name>Ruck Session (${String.format(Locale.US, "%.2f kg load", workout.packWeightKg)})</name>\n")
        sb.append("    <trkseg>\n")

        for (sample in GpsLocationFilter.filterValidSamples(workout.samples)) {
            val timeStr = dateFormat.format(Date(sample.timestampEpochMillis))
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
        sb.append("  </trk>\n")
        sb.append("</gpx>\n")

        return sb.toString()
    }
}
