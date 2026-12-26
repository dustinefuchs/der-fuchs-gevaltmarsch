import SwiftUI
import Charts
import UIKit
import RuckCore

/// Supported single-workout export formats powered by shared KMP `RuckCore` exporters.
enum WorkoutExportFormat: String, CaseIterable, Identifiable {
    case gpx = "GPX"
    case kml = "KML"
    case csv = "CSV"
    case json = "JSON"

    var id: String { rawValue }

    var fileExtension: String {
        switch self {
        case .gpx: return "gpx"
        case .kml: return "kml"
        case .csv: return "csv"
        case .json: return "json"
        }
    }

    var systemIcon: String {
        switch self {
        case .gpx: return "point.topleft.down.to.point.bottomright.curvepath"
        case .kml: return "globe.americas"
        case .csv: return "tablecells"
        case .json: return "curlybraces"
        }
    }
}

struct WorkoutChartPoint: Identifiable {
    let id: Int
    let sampleIndex: Int
    let elapsedSeconds: Double
    let value: Double
    let smoothedSpeedMps: Double
}

/// Pure, unit-testable telemetry smoothing, continuous series interpolation, speed bounds,
/// and export file generation helper shared between Workout Details charts and Share Sheet.
enum WorkoutChartSeriesBuilder {

    /// Centered triangular moving average (`radius = 2` -> weights `[1, 2, 3, 2, 1]`),
    /// matching Android's post-workout speed & cadence smoothing without biasing cumulative totals.
    static func triangularSmooth(_ values: [Double], radius: Int = 2) -> [Double] {
        guard values.count > 2, radius > 0 else { return values }
        var output = [Double](repeating: 0.0, count: values.count)
        for i in 0..<values.count {
            var weightedSum = 0.0
            var weightTotal = 0.0
            let lo = max(0, i - radius)
            let hi = min(values.count - 1, i + radius)
            for j in lo...hi {
                let w = Double(radius + 1 - abs(i - j))
                weightedSum += values[j] * w
                weightTotal += w
            }
            output[i] = weightTotal > 0 ? (weightedSum / weightTotal) : values[i]
        }
        return output
    }

    /// Interpolates across 0 / non-finite dropouts so cadence and heart-rate curves stay continuous.
    static func continuousPositiveSeries(from raw: [Double]) -> [Double] {
        guard !raw.isEmpty else { return [] }
        var result = raw
        let validIndices = raw.indices.filter { raw[$0].isFinite && raw[$0] > 0.0 }
        guard let firstValid = validIndices.first, let lastValid = validIndices.last else {
            return [Double](repeating: 0.0, count: raw.count)
        }
        for i in 0..<firstValid {
            result[i] = raw[firstValid]
        }
        for i in (lastValid + 1)..<raw.count {
            result[i] = raw[lastValid]
        }
        for idxPos in 0..<(validIndices.count - 1) {
            let a = validIndices[idxPos]
            let b = validIndices[idxPos + 1]
            if b - a > 1 {
                let va = raw[a]
                let vb = raw[b]
                let span = Double(b - a)
                for k in (a + 1)..<b {
                    let frac = Double(k - a) / span
                    result[k] = va + (vb - va) * frac
                }
            }
        }
        return result
    }

    /// Computes full-workout speed heatmap bounds so cropping the timeframe never shifts heatmap colors.
    static func fullWorkoutSpeedBounds(for samples: [RuckSample]) -> (minMps: Double, maxMps: Double) {
        let validSpeeds = samples.map(\.speedMetersPerSec).filter { $0.isFinite && $0 > 0.05 }
        let minSpd = validSpeeds.min() ?? 0.8
        let maxSpd = max(minSpd + 0.35, validSpeeds.max() ?? 1.8)
        return (minSpd, maxSpd)
    }

    /// Builds a temporary shareable file using canonical `RuckCore` exporters and filenames.
    static func writeExportFile(workout: Workout, format: WorkoutExportFormat) -> URL? {
        let content: String
        switch format {
        case .gpx:
            content = GpxExporter.shared.exportToGpx(workout: workout)
        case .kml:
            content = KmlExporter.shared.exportToKml(workout: workout)
        case .csv:
            content = CsvExporterImporter.shared.exportToCsv(workout: workout, thinningIntervalSec: 5)
        case .json:
            content = WorkoutSyncProtocol.shared.encodeWorkoutJson(workout: workout)
        }

        guard let data = content.data(using: .utf8) else { return nil }
        let fileName = CsvExporterImporter.shared.defaultSingleWorkoutFileName(
            workout: workout,
            extension: format.fileExtension
        )
        let exportDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("DerFuchsExports", isDirectory: true)
        try? FileManager.default.createDirectory(at: exportDir, withIntermediateDirectories: true)
        let fileUrl = exportDir.appendingPathComponent(fileName)
        do {
            try data.write(to: fileUrl, options: .atomic)
            return fileUrl
        } catch {
            return nil
        }
    }
}

/// Compact Elevation (112 pt), Cadence (112 pt, between Elevation & HR), and strictly HR-gated
/// Heart Rate (112 pt) Swift Charts synced with the sliding Route Time Scrubber and colored
/// by the workout's full-session Speed Heatmap bounds.
struct WorkoutProfileChartsStack: View {
    let samples: [RuckSample]
    let activeRange: ClosedRange<Int>
    let cursorIndex: Int
    let elevationUnit: ElevationUnit
    let palette: RuckPalette

    private var hasCadenceData: Bool {
        samples.contains { $0.cadenceSpm.isFinite && $0.cadenceSpm > 0.0 }
    }

    /// Strict HR gating: never render Heart Rate Profile unless genuine HR samples (> 0) exist.
    private var hasRealHeartRateData: Bool {
        samples.contains { $0.heartRate > 0 }
    }

    var body: some View {
        if samples.count >= 2 {
            let speedBounds = WorkoutChartSeriesBuilder.fullWorkoutSpeedBounds(for: samples)
            let smoothedSpeeds = WorkoutChartSeriesBuilder.triangularSmooth(
                samples.map { $0.speedMetersPerSec.isFinite ? max(0.0, $0.speedMetersPerSec) : 0.0 },
                radius: 2
            )
            let startMs = samples.first?.timestampEpochMillis ?? 0
            let safeLo = min(max(0, activeRange.lowerBound), samples.count - 1)
            let safeHi = min(max(safeLo, activeRange.upperBound), samples.count - 1)
            let safeCursor = min(max(safeLo, cursorIndex), safeHi)

            let elevSeries = samples.map { UnitFormatter.shared.convertElevation(meters: $0.elevationMeters, unit: elevationUnit) }
            let rawCadence = samples.map { $0.cadenceSpm.isFinite && $0.cadenceSpm > 0 ? $0.cadenceSpm : 0.0 }
            let smoothCadence = hasCadenceData
                ? WorkoutChartSeriesBuilder.triangularSmooth(
                    WorkoutChartSeriesBuilder.continuousPositiveSeries(from: rawCadence),
                    radius: 2
                )
                : []
            let continuousHr = hasRealHeartRateData
                ? WorkoutChartSeriesBuilder.continuousPositiveSeries(
                    from: samples.map { $0.heartRate > 0 ? Double($0.heartRate) : 0.0 }
                )
                : []

            VStack(spacing: 6) {
                // 1. Elevation Profile (112 pt)
                CompactTelemetryProfileChart(
                    title: "ELEVATION (\(elevationUnit.shortLabel.uppercased()))",
                    unitSuffix: elevationUnit.shortLabel,
                    points: buildSlicePoints(
                        values: elevSeries,
                        smoothedSpeeds: smoothedSpeeds,
                        startMs: startMs,
                        lo: safeLo,
                        hi: safeHi
                    ),
                    cursorSampleIndex: safeCursor,
                    minSpeedMps: speedBounds.minMps,
                    maxSpeedMps: speedBounds.maxMps,
                    yPadding: elevationUnit == .feet ? 8.0 : 3.0,
                    minYFloor: nil,
                    palette: palette
                )

                // 2. Cadence Profile (112 pt, placed between Elevation and Heart Rate)
                if hasCadenceData {
                    CompactTelemetryProfileChart(
                        title: "CADENCE (SPM)",
                        unitSuffix: "spm",
                        points: buildSlicePoints(
                            values: smoothCadence,
                            smoothedSpeeds: smoothedSpeeds,
                            startMs: startMs,
                            lo: safeLo,
                            hi: safeHi
                        ),
                        cursorSampleIndex: safeCursor,
                        minSpeedMps: speedBounds.minMps,
                        maxSpeedMps: speedBounds.maxMps,
                        yPadding: 8.0,
                        minYFloor: 0.0,
                        palette: palette
                    )
                }

                // 3. Heart Rate Profile (112 pt, strictly HR-gated)
                if hasRealHeartRateData {
                    CompactTelemetryProfileChart(
                        title: "HEART RATE (BPM)",
                        unitSuffix: "bpm",
                        points: buildSlicePoints(
                            values: continuousHr,
                            smoothedSpeeds: smoothedSpeeds,
                            startMs: startMs,
                            lo: safeLo,
                            hi: safeHi
                        ),
                        cursorSampleIndex: safeCursor,
                        minSpeedMps: speedBounds.minMps,
                        maxSpeedMps: speedBounds.maxMps,
                        yPadding: 6.0,
                        minYFloor: 40.0,
                        palette: palette
                    )
                }
            }
        }
    }

    private func buildSlicePoints(
        values: [Double],
        smoothedSpeeds: [Double],
        startMs: Int64,
        lo: Int,
        hi: Int
    ) -> [WorkoutChartPoint] {
        guard lo <= hi, hi < samples.count, hi < values.count else { return [] }
        let count = hi - lo + 1
        // Downsample very long sessions cleanly for crisp 60 fps Swift Charts rendering
        let step = max(1, count / 140)
        var pts: [WorkoutChartPoint] = []
        var idx = lo
        while idx <= hi {
            let elapsed = Double(max(0, samples[idx].timestampEpochMillis - startMs)) / 1000.0
            pts.append(
                WorkoutChartPoint(
                    id: idx,
                    sampleIndex: idx,
                    elapsedSeconds: elapsed,
                    value: values[idx],
                    smoothedSpeedMps: smoothedSpeeds[idx]
                )
            )
            if idx == hi { break }
            idx = min(hi, idx + step)
        }
        return pts
    }
}

private struct CompactTelemetryProfileChart: View {
    let title: String
    let unitSuffix: String
    let points: [WorkoutChartPoint]
    let cursorSampleIndex: Int
    let minSpeedMps: Double
    let maxSpeedMps: Double
    let yPadding: Double
    let minYFloor: Double?
    let palette: RuckPalette

    private var activePoint: WorkoutChartPoint? {
        guard !points.isEmpty else { return nil }
        return points.min { abs($0.sampleIndex - cursorSampleIndex) < abs($1.sampleIndex - cursorSampleIndex) }
    }

    private var yDomain: ClosedRange<Double> {
        let vals = points.map(\.value)
        let rawMin = vals.min() ?? 0.0
        let rawMax = vals.max() ?? 10.0
        let lo = minYFloor.map { max($0, rawMin - yPadding) } ?? (rawMin - yPadding)
        let hi = max(lo + 4.0, rawMax + yPadding)
        return lo...hi
    }

    private var xDomain: ClosedRange<Double> {
        let lo = points.first?.elapsedSeconds ?? 0.0
        let hi = max(lo + 1.0, points.last?.elapsedSeconds ?? (lo + 1.0))
        return lo...hi
    }

    private var heatmapLineGradient: LinearGradient {
        guard points.count >= 2 else {
            return LinearGradient(colors: [palette.accent], startPoint: .leading, endPoint: .trailing)
        }
        let xMin = xDomain.lowerBound
        let xSpan = max(1.0, xDomain.upperBound - xMin)
        let stopStep = max(1, points.count / 24)
        var stops: [Gradient.Stop] = []
        var idx = 0
        while idx < points.count {
            let pt = points[idx]
            let loc = min(1.0, max(0.0, (pt.elapsedSeconds - xMin) / xSpan))
            let color = SpeedHeatmapPalette.color(
                forSpeedMps: pt.smoothedSpeedMps,
                minSpeed: minSpeedMps,
                maxSpeed: maxSpeedMps,
                isRedNightVision: palette.isRedNightVision
            )
            stops.append(Gradient.Stop(color: color, location: loc))
            if idx == points.count - 1 { break }
            idx = min(points.count - 1, idx + stopStep)
        }
        return LinearGradient(stops: stops, startPoint: .leading, endPoint: .trailing)
    }

    var body: some View {
        let selected = activePoint
        let activeColor = selected.map {
            SpeedHeatmapPalette.color(
                forSpeedMps: $0.smoothedSpeedMps,
                minSpeed: minSpeedMps,
                maxSpeed: maxSpeedMps,
                isRedNightVision: palette.isRedNightVision
            )
        } ?? palette.accent
        let crosshairColor = palette.isRedNightVision ? palette.danger : palette.accent

        VStack(spacing: 4) {
            // Integrated compact header inside the 112 pt card
            HStack(spacing: 6) {
                Text(title)
                    .font(.system(size: 10, weight: .bold))
                    .foregroundStyle(palette.secondaryText)
                    .lineLimit(1)

                Spacer()

                if let sel = selected {
                    HStack(spacing: 4) {
                        Circle()
                            .fill(activeColor)
                            .frame(width: 7, height: 7)
                        Text("\(Int(sel.value.rounded())) \(unitSuffix)")
                            .font(.system(size: 11, weight: .heavy, design: .monospaced))
                            .foregroundStyle(palette.primaryText)
                    }
                }
            }

            Chart {
                ForEach(points) { pt in
                    AreaMark(
                        x: .value("Time", pt.elapsedSeconds),
                        yStart: .value("Baseline", yDomain.lowerBound),
                        yEnd: .value("Value", pt.value)
                    )
                    .interpolationMethod(.catmullRom)
                    .foregroundStyle(
                        LinearGradient(
                            colors: [activeColor.opacity(0.24), activeColor.opacity(0.02)],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )

                    LineMark(
                        x: .value("Time", pt.elapsedSeconds),
                        y: .value("Value", pt.value)
                    )
                    .interpolationMethod(.catmullRom)
                    .lineStyle(StrokeStyle(lineWidth: 2.2, lineCap: .round, lineJoin: .round))
                    .foregroundStyle(heatmapLineGradient)
                }

                if let sel = selected {
                    RuleMark(x: .value("Cursor", sel.elapsedSeconds))
                        .lineStyle(StrokeStyle(lineWidth: 1.2, dash: [3, 3]))
                        .foregroundStyle(crosshairColor.opacity(0.85))

                    PointMark(
                        x: .value("Cursor", sel.elapsedSeconds),
                        y: .value("CursorValue", sel.value)
                    )
                    .symbolSize(46)
                    .foregroundStyle(activeColor)
                    .annotation(position: .overlay) {
                        Circle()
                            .stroke(palette.cardBackground, lineWidth: 1.5)
                            .frame(width: 8, height: 8)
                    }
                }
            }
            .chartXScale(domain: xDomain)
            .chartYScale(domain: yDomain)
            .chartXAxis(.hidden)
            .chartYAxis {
                AxisMarks(position: .leading, values: .automatic(desiredCount: 3)) { value in
                    AxisGridLine(stroke: StrokeStyle(lineWidth: 0.5, dash: [2, 2]))
                        .foregroundStyle(palette.cardBorder.opacity(0.7))
                    AxisValueLabel {
                        if let v = value.as(Double.self) {
                            Text("\(Int(v.rounded()))")
                                .font(.system(size: 9, weight: .medium, design: .monospaced))
                                .foregroundStyle(palette.secondaryText)
                        }
                    }
                }
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .frame(height: 112)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(10)
    }
}

/// Native iOS Share Sheet (`UIActivityViewController`) for sharing exported GPX, KML, CSV, or JSON files.
struct ActivityShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}

struct ShareableExportItem: Identifiable {
    let id = UUID()
    let format: WorkoutExportFormat
    let url: URL
}
