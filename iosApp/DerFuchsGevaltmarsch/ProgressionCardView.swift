import SwiftUI
import RuckCore

enum ProgressionTimeframe: String, CaseIterable, Identifiable {
    case weekly = "Weekly"
    case monthly = "Monthly"
    case yearly = "Yearly"
    case all = "All"

    var id: String { rawValue }

    var headerTitle: String {
        switch self {
        case .weekly: return "WEEKLY PROGRESSION"
        case .monthly: return "MONTHLY PROGRESSION"
        case .yearly: return "YEARLY PROGRESSION"
        case .all: return "ALL-TIME PROGRESSION"
        }
    }

    var lookbackDays: Int64? {
        switch self {
        case .weekly: return 7
        case .monthly: return 30
        case .yearly: return 365
        case .all: return nil
        }
    }
}

enum ProgressionMetricKey: String, CaseIterable, Identifiable {
    case distance = "Distance"
    case elevation = "Elev Gain"
    case energy = "Energy"
    case avgMet = "Avg MET"
    case packLoad = "Pack Load"
    case avgHr = "Avg HR"
    case steps = "Steps"
    case cadence = "Cadence"
    case vo2Max = "VO2 Max"
    case bodyWeight = "Weight"
    case bodyFat = "Body Fat %"
    case muscleMass = "Muscle %"

    var id: String { rawValue }
    var label: String { rawValue }
}

struct NormalizedMetricPoint: Identifiable {
    let id: Int
    let xFraction: Double
    let normalizedY: Double
    let rawValue: Double
    let timestampEpochMillis: Int64
}

struct ProgressionMetricSeries: Identifiable {
    let key: ProgressionMetricKey
    let peakRawValue: Double
    let points: [NormalizedMetricPoint]
    var id: String { key.rawValue }
}

struct RuckDatapointAnchor: Identifiable {
    let workout: Workout
    let xFraction: Double
    let avgMet: Double
    let steps: Int64
    let avgCadenceSpm: Double
    let vo2Max: Double?
    let matchedWeightKg: Double?
    let matchedBodyFatPercent: Double?
    let matchedMuscleMassPercent: Double?

    var id: String { workout.id }

    func hasValue(for key: ProgressionMetricKey) -> Bool {
        switch key {
        case .distance, .elevation, .energy, .avgMet, .packLoad:
            return true
        case .avgHr:
            return workout.avgHeartRate > 0
        case .steps:
            return steps > 0
        case .cadence:
            return avgCadenceSpm > 0
        case .vo2Max:
            return vo2Max != nil
        case .bodyWeight:
            return matchedWeightKg != nil
        case .bodyFat:
            return matchedBodyFatPercent != nil
        case .muscleMass:
            return matchedMuscleMassPercent != nil
        }
    }
}

struct ProgressionChartData {
    let timeframe: ProgressionTimeframe
    let filteredWorkouts: [Workout]
    let ruckAnchors: [RuckDatapointAnchor]
    let totalDistanceMeters: Double
    let totalElevationGainMeters: Double
    let totalCaloriesPandolf: Double
    let averageMet: Double?
    let averagePackWeightKg: Double?
    let averageHeartRate: Int?
    let totalSteps: Int64
    let averageCadenceSpm: Double?
    let averageVo2Max: Double?
    let latestWeightKg: Double?
    let weightDeltaKg: Double?
    let latestBodyFatPercent: Double?
    let latestMuscleMassPercent: Double?
    let series: [ProgressionMetricSeries]
    let startTimestampMillis: Int64?
    let endTimestampMillis: Int64?
}

/// Pure, unit-testable builder mirroring Android's `ProgressionSeriesBuilder`:
/// filters workouts by timeframe, normalizes multi-metric curves to 0..100% of peak,
/// enforces strict HR gating on Avg HR & VO2 Max, and supports tap/drag anchor lookup.
enum ProgressionSeriesBuilder {

    private static let millisPerDay: Int64 = 86_400_000

    static func filterWorkouts(
        _ workouts: [Workout],
        timeframe: ProgressionTimeframe,
        nowEpochMillis: Int64
    ) -> [Workout] {
        let cutoff = timeframe.lookbackDays.map { nowEpochMillis - ($0 * millisPerDay) }
        return workouts
            .filter { cutoff == nil || $0.startTimeEpochMillis >= cutoff! }
            .sorted { $0.startTimeEpochMillis < $1.startTimeEpochMillis }
    }

    static func findNearestRuckIndex(
        anchors: [RuckDatapointAnchor],
        touchXFraction: Double
    ) -> Int? {
        guard !anchors.isEmpty else { return nil }
        let clamped = min(1.0, max(0.0, touchXFraction))
        return anchors.indices.min {
            abs(anchors[$0].xFraction - clamped) < abs(anchors[$1].xFraction - clamped)
        }
    }

    static func buildChartData(
        workouts: [Workout],
        timeframe: ProgressionTimeframe,
        nowEpochMillis: Int64 = PlatformSupportKt.currentTimeMillis(),
        activeProfile: SettingsProfile? = nil
    ) -> ProgressionChartData {
        let filtered = filterWorkouts(workouts, timeframe: timeframe, nowEpochMillis: nowEpochMillis)

        let totalDist = filtered.reduce(0.0) { $0 + $1.distanceMeters }
        let totalElev = filtered.reduce(0.0) { $0 + $1.totalElevationGainMeters }
        let totalCal = filtered.reduce(0.0) { $0 + $1.caloriesPandolf }

        let startTs = filtered.first?.startTimeEpochMillis
        let endTs = filtered.last?.startTimeEpochMillis
        let timeSpan = max(1, (endTs ?? 0) - (startTs ?? 0))

        func xFraction(for ts: Int64, index: Int) -> Double {
            if filtered.count <= 1 { return 0.5 }
            if let s = startTs, (endTs ?? s) > s {
                return min(1.0, max(0.0, Double(ts - s) / Double(timeSpan)))
            }
            return Double(index) / Double(max(1, filtered.count - 1))
        }

        let profileBodyFat = activeProfile?.bodyFatPercent?.doubleValue
        let profileMuscle = activeProfile?.muscleMassPercent?.doubleValue
        let restingHr = activeProfile?.restingHeartRateBpm?.int32Value ?? Vo2MaxCalculator.shared.DEFAULT_RESTING_HR

        var anchors: [RuckDatapointAnchor] = []
        var metSum = 0.0
        var metCount = 0
        var packSum = 0.0
        var hrSum = 0
        var hrCount = 0
        var totalSteps: Int64 = 0
        var cadenceSum = 0.0
        var cadenceCount = 0
        var vo2Sum = 0.0
        var vo2Count = 0
        var weightValues: [Double] = []

        for (idx, w) in filtered.enumerated() {
            let calibration: CorrectedMetCalibration
            if let profile = activeProfile, profile.useCorrectedMet {
                calibration = profile.correctedMetCalibration(
                    referenceEpochMillis: w.startTimeEpochMillis,
                    bodyWeightKgOverride: KotlinDouble(value: w.bodyWeightKg),
                    bodyFatPercentOverride: profile.bodyFatPercent,
                    muscleMassPercentOverride: profile.muscleMassPercent
                )
            } else {
                calibration = CorrectedMetCalibration.companion.STANDARD
            }

            let avgMet = PandolfCalculator.shared.calculateAverageMet(
                totalCaloriesKcal: w.caloriesPandolf,
                bodyWeightKg: w.bodyWeightKg,
                durationSeconds: w.durationSeconds,
                metCalibration: calibration
            )
            if avgMet > 0 {
                metSum += avgMet
                metCount += 1
            }
            packSum += w.packWeightKg

            if w.avgHeartRate > 0 {
                hrSum += Int(w.avgHeartRate)
                hrCount += 1
            }

            let resolvedSteps = w.totalSteps > 0 ? w.totalSteps : (w.samples.last?.stepsSoFar ?? 0)
            totalSteps += resolvedSteps

            let resolvedCadence: Double
            if w.avgCadenceSpm > 0 {
                resolvedCadence = w.avgCadenceSpm
            } else {
                let validCads = w.samples.map(\.cadenceSpm).filter { $0.isFinite && $0 > 0 }
                resolvedCadence = validCads.isEmpty ? 0.0 : (validCads.reduce(0, +) / Double(validCads.count))
            }
            if resolvedCadence > 0 {
                cadenceSum += resolvedCadence
                cadenceCount += 1
            }

            // Strictly HR-gated VO2 Max
            var resolvedVo2: Double? = nil
            if w.avgHeartRate > 0 {
                if w.estimatedVo2Max > 0 {
                    resolvedVo2 = w.estimatedVo2Max
                } else {
                    let ageYears = activeProfile?.effectiveAgeYears(
                        referenceEpochMillis: w.startTimeEpochMillis,
                        defaultAge: 32
                    ) ?? 32
                    let est = Vo2MaxCalculator.shared.estimateFromWorkout(
                        workout: w,
                        ageYears: ageYears,
                        restingHeartRate: restingHr,
                        metCalibration: calibration
                    )
                    if est > 0 { resolvedVo2 = est }
                }
            }
            if let vo2 = resolvedVo2 {
                vo2Sum += vo2
                vo2Count += 1
            }

            let validWeight: Double? = (w.bodyWeightKg >= 30.0 && w.bodyWeightKg <= 250.0) ? w.bodyWeightKg : nil
            if let wt = validWeight {
                weightValues.append(wt)
            }

            anchors.append(
                RuckDatapointAnchor(
                    workout: w,
                    xFraction: xFraction(for: w.startTimeEpochMillis, index: idx),
                    avgMet: avgMet,
                    steps: resolvedSteps,
                    avgCadenceSpm: resolvedCadence,
                    vo2Max: resolvedVo2,
                    matchedWeightKg: validWeight,
                    matchedBodyFatPercent: profileBodyFat,
                    matchedMuscleMassPercent: profileMuscle
                )
            )
        }

        // Build normalized (0..1) relative series per available metric
        func makeSeries(
            key: ProgressionMetricKey,
            extractor: (RuckDatapointAnchor) -> Double?
        ) -> ProgressionMetricSeries? {
            let pairs: [(RuckDatapointAnchor, Double)] = anchors.compactMap { anchor in
                guard let v = extractor(anchor), v.isFinite, v > 0 else { return nil }
                return (anchor, v)
            }
            guard !pairs.isEmpty else { return nil }
            let peak = pairs.map(\.1).max() ?? 1.0
            let safePeak = max(0.0001, peak)
            let pts = pairs.enumerated().map { idx, pair in
                NormalizedMetricPoint(
                    id: idx,
                    xFraction: pair.0.xFraction,
                    normalizedY: min(1.0, max(0.0, pair.1 / safePeak)),
                    rawValue: pair.1,
                    timestampEpochMillis: pair.0.workout.startTimeEpochMillis
                )
            }
            return ProgressionMetricSeries(key: key, peakRawValue: safePeak, points: pts)
        }

        var seriesList: [ProgressionMetricSeries] = []
        if let s = makeSeries(key: .distance, extractor: { $0.workout.distanceMeters }) { seriesList.append(s) }
        if let s = makeSeries(key: .elevation, extractor: { $0.workout.totalElevationGainMeters }) { seriesList.append(s) }
        if let s = makeSeries(key: .energy, extractor: { $0.workout.caloriesPandolf }) { seriesList.append(s) }
        if let s = makeSeries(key: .avgMet, extractor: { $0.avgMet }) { seriesList.append(s) }
        if let s = makeSeries(key: .packLoad, extractor: { $0.workout.packWeightKg }) { seriesList.append(s) }
        if let s = makeSeries(key: .avgHr, extractor: { $0.workout.avgHeartRate > 0 ? Double($0.workout.avgHeartRate) : nil }) {
            seriesList.append(s)
        }
        if let s = makeSeries(key: .steps, extractor: { $0.steps > 0 ? Double($0.steps) : nil }) { seriesList.append(s) }
        if let s = makeSeries(key: .cadence, extractor: { $0.avgCadenceSpm > 0 ? $0.avgCadenceSpm : nil }) { seriesList.append(s) }
        if let s = makeSeries(key: .vo2Max, extractor: { $0.vo2Max }) { seriesList.append(s) }
        if let s = makeSeries(key: .bodyWeight, extractor: { $0.matchedWeightKg }) { seriesList.append(s) }
        if let s = makeSeries(key: .bodyFat, extractor: { $0.matchedBodyFatPercent }) { seriesList.append(s) }
        if let s = makeSeries(key: .muscleMass, extractor: { $0.matchedMuscleMassPercent }) { seriesList.append(s) }

        let latestWeight = weightValues.last ?? activeProfile?.userBodyWeightKg
        let weightDelta: Double? = weightValues.count >= 2 ? (weightValues.last! - weightValues.first!) : nil

        return ProgressionChartData(
            timeframe: timeframe,
            filteredWorkouts: filtered,
            ruckAnchors: anchors,
            totalDistanceMeters: totalDist,
            totalElevationGainMeters: totalElev,
            totalCaloriesPandolf: totalCal,
            averageMet: metCount > 0 ? (metSum / Double(metCount)) : nil,
            averagePackWeightKg: !filtered.isEmpty ? (packSum / Double(filtered.count)) : nil,
            averageHeartRate: hrCount > 0 ? Int(round(Double(hrSum) / Double(hrCount))) : nil,
            totalSteps: totalSteps,
            averageCadenceSpm: cadenceCount > 0 ? (cadenceSum / Double(cadenceCount)) : nil,
            averageVo2Max: vo2Count > 0 ? (vo2Sum / Double(vo2Count)) : nil,
            latestWeightKg: latestWeight,
            weightDeltaKg: weightDelta,
            latestBodyFatPercent: profileBodyFat,
            latestMuscleMassPercent: profileMuscle,
            series: seriesList,
            startTimestampMillis: startTs,
            endTimestampMillis: endTs
        )
    }

    static func metricColor(for key: ProgressionMetricKey, isRedNightVision: Bool) -> Color {
        if isRedNightVision {
            switch key {
            case .distance: return Color(red: 1.00, green: 0.23, blue: 0.19)
            case .elevation: return Color(red: 1.00, green: 0.43, blue: 0.25)
            case .energy: return Color(red: 0.83, green: 0.18, blue: 0.18)
            case .avgMet: return Color(red: 1.00, green: 0.54, blue: 0.50)
            case .packLoad: return Color(red: 0.72, green: 0.11, blue: 0.11)
            case .avgHr: return Color(red: 1.00, green: 0.09, blue: 0.27)
            case .steps: return Color(red: 1.00, green: 0.34, blue: 0.13)
            case .cadence: return Color(red: 1.00, green: 0.67, blue: 0.57)
            case .vo2Max: return Color(red: 1.00, green: 0.09, blue: 0.27)
            case .bodyWeight: return Color(red: 1.00, green: 0.32, blue: 0.32)
            case .bodyFat: return Color(red: 1.00, green: 0.62, blue: 0.50)
            case .muscleMass: return Color(red: 0.90, green: 0.22, blue: 0.21)
            }
        } else {
            switch key {
            case .distance: return Color(red: 0.01, green: 0.53, blue: 0.82)   // Ocean Blue
            case .elevation: return Color(red: 0.18, green: 0.49, blue: 0.20)  // Forest Green
            case .energy: return Color(red: 0.96, green: 0.49, blue: 0.00)     // Warm Amber
            case .avgMet: return Color(red: 0.56, green: 0.14, blue: 0.67)     // Vivid Purple
            case .packLoad: return Color(red: 0.00, green: 0.54, blue: 0.48)   // Tactical Teal
            case .avgHr: return Color(red: 0.83, green: 0.18, blue: 0.18)      // Crimson Red
            case .steps: return Color(red: 0.00, green: 0.67, blue: 0.76)      // Crisp Cyan
            case .cadence: return Color(red: 1.00, green: 0.70, blue: 0.00)    // Gold Amber
            case .vo2Max: return Color(red: 0.91, green: 0.12, blue: 0.39)     // Vibrant Rose
            case .bodyWeight: return Color(red: 0.22, green: 0.29, blue: 0.67) // Deep Indigo
            case .bodyFat: return Color(red: 0.93, green: 0.25, blue: 0.48)    // Coral Magenta
            case .muscleMass: return Color(red: 0.49, green: 0.70, blue: 0.26) // Olive Emerald
            }
        }
    }
}

/// Interactive History Progression Card matching Android's `ProgressionCard`:
/// - `Weekly | Monthly | Yearly | All` timeframe selector
/// - Period totals strip (Distance, Elev Gain, Energy + ruck count)
/// - Interactive multi-metric normalized line graph (tap/drag to inspect a single ruck)
/// - Compact 3×4 Metric Toggle Matrix (~203 pt total: 47 pt min cell height, 5 pt vertical gap)
///   with Steps, Cadence, VO2 Max in Row 3 and Weight, Body Fat %, Muscle % in Row 4.
struct ProgressionCardView: View {
    let workouts: [Workout]
    let activeProfile: SettingsProfile
    let units: UnitPreferences
    let palette: RuckPalette

    @State private var selectedTimeframe: ProgressionTimeframe = .monthly
    @State private var selectedRuckIndex: Int? = nil
    @State private var hiddenMetrics: Set<ProgressionMetricKey> = [
        .avgMet, .packLoad, .steps, .cadence, .vo2Max, .bodyWeight, .bodyFat, .muscleMass
    ]

    private static let matrixRows: [[ProgressionMetricKey]] = [
        [.distance, .elevation, .energy],
        [.avgMet, .packLoad, .avgHr],
        [.steps, .cadence, .vo2Max],
        [.bodyWeight, .bodyFat, .muscleMass]
    ]

    var body: some View {
        let chartData = ProgressionSeriesBuilder.buildChartData(
            workouts: workouts,
            timeframe: selectedTimeframe,
            activeProfile: activeProfile
        )
        let availableKeys = Set(chartData.series.map(\.key))
        let visibleSeries = chartData.series.filter { !hiddenMetrics.contains($0.key) }
        let selectedAnchor: RuckDatapointAnchor? = {
            guard let idx = selectedRuckIndex, chartData.ruckAnchors.indices.contains(idx) else { return nil }
            return chartData.ruckAnchors[idx]
        }()

        VStack(alignment: .leading, spacing: 10) {
            // Header + Weekly / Monthly / Yearly / All selector
            HStack(spacing: 6) {
                Text(selectedTimeframe.headerTitle)
                    .font(.system(size: 11, weight: .black))
                    .tracking(0.5)
                    .foregroundStyle(palette.accent)
                    .lineLimit(1)
                Spacer()
            }

            HStack(spacing: 5) {
                ForEach(ProgressionTimeframe.allCases) { tf in
                    let active = tf == selectedTimeframe
                    Button {
                        selectedTimeframe = tf
                        selectedRuckIndex = nil
                    } label: {
                        Text(tf.rawValue)
                            .font(.system(size: 11, weight: active ? .bold : .medium))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                            .background(active ? palette.accent : palette.background)
                            .foregroundStyle(active ? .white : palette.secondaryText)
                            .overlay(
                                RoundedRectangle(cornerRadius: 8)
                                    .stroke(active ? palette.accent : palette.cardBorder, lineWidth: 1)
                            )
                            .cornerRadius(8)
                    }
                    .buttonStyle(.plain)
                }
            }

            // Period Summary Totals Row
            HStack {
                VStack(alignment: .leading, spacing: 1) {
                    Text(UnitFormatter.shared.formatDistance(meters: chartData.totalDistanceMeters, unit: units.distanceUnit))
                        .font(.system(size: 18, weight: .bold))
                        .foregroundStyle(palette.primaryText)
                    Text("Distance")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.secondaryText)
                }
                Spacer()
                VStack(alignment: .leading, spacing: 1) {
                    Text(UnitFormatter.shared.formatElevation(meters: chartData.totalElevationGainMeters, unit: units.elevationUnit))
                        .font(.system(size: 18, weight: .bold))
                        .foregroundStyle(palette.primaryText)
                    Text("Elev Gain")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.secondaryText)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 1) {
                    Text(UnitFormatter.shared.formatEnergy(kcal: chartData.totalCaloriesPandolf, unit: units.energyUnit))
                        .font(.system(size: 18, weight: .bold))
                        .foregroundStyle(palette.primaryText)
                    Text("\(chartData.filteredWorkouts.count) ruck\(chartData.filteredWorkouts.count == 1 ? "" : "s")")
                        .font(.system(size: 11))
                        .foregroundStyle(palette.secondaryText)
                }
            }

            // Interactive Multi-Metric Relative Line Chart (148 pt)
            ProgressionMultiMetricCanvas(
                chartData: chartData,
                visibleSeries: visibleSeries,
                selectedAnchor: selectedAnchor,
                palette: palette,
                onSelectRuckIndex: { idx in selectedRuckIndex = idx },
                onClearSelection: { selectedRuckIndex = nil }
            )
            .frame(height: 148)

            // Mode indicator bar above the 3x4 Metric Matrix
            HStack(spacing: 6) {
                Text(
                    selectedAnchor.map {
                        "RUCK: \(formatSelectedRuckDate($0.workout.startTimeEpochMillis)) • \($0.workout.terrain.displayName)"
                    } ?? "\(selectedTimeframe.rawValue.uppercased()) SUMMARY (TAP GRAPH FOR SINGLE RUCK)"
                )
                .font(.system(size: 9.5, weight: .bold))
                .foregroundStyle(selectedAnchor != nil ? palette.accent : palette.secondaryText)
                .lineLimit(1)

                Spacer(minLength: 4)

                if selectedAnchor != nil {
                    Button {
                        selectedRuckIndex = nil
                    } label: {
                        Text("Period Sum ✕")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(palette.accent)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(palette.accent.opacity(0.16))
                            .cornerRadius(6)
                    }
                    .buttonStyle(.plain)
                }
            }

            // Compact 3x4 Interactive Metric Matrix (~203 pt total: 4 rows * 47 pt + 3 * 5 pt gaps)
            VStack(spacing: 5) {
                ForEach(0..<Self.matrixRows.count, id: \.self) { rowIdx in
                    HStack(spacing: 6) {
                        ForEach(Self.matrixRows[rowIdx]) { key in
                            metricMatrixCell(
                                key: key,
                                chartData: chartData,
                                selectedAnchor: selectedAnchor,
                                hasSeries: availableKeys.contains(key),
                                isVisible: availableKeys.contains(key) && !hiddenMetrics.contains(key)
                            )
                        }
                    }
                }
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private func metricMatrixCell(
        key: ProgressionMetricKey,
        chartData: ProgressionChartData,
        selectedAnchor: RuckDatapointAnchor?,
        hasSeries: Bool,
        isVisible: Bool
    ) -> some View {
        let color = ProgressionSeriesBuilder.metricColor(for: key, isRedNightVision: palette.isRedNightVision)
        let valueText = formatMatrixValue(key: key, chartData: chartData, selectedAnchor: selectedAnchor)
        let isHighlightedPoint = selectedAnchor != nil && isVisible && valueText != "--" && valueText != "No HR"

        return Button {
            guard hasSeries else { return }
            if hiddenMetrics.contains(key) {
                hiddenMetrics.remove(key)
            } else {
                hiddenMetrics.insert(key)
            }
        } label: {
            VStack(spacing: 2) {
                HStack(spacing: 3) {
                    Circle()
                        .fill(isVisible ? color : color.opacity(0.28))
                        .frame(width: 6, height: 6)
                    Text(key.label)
                        .font(.system(size: 9.5, weight: .medium))
                        .foregroundStyle(isVisible ? palette.secondaryText : palette.secondaryText.opacity(0.45))
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                }

                Text(valueText)
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(isVisible ? palette.primaryText : palette.primaryText.opacity(0.42))
                    .lineLimit(1)
                    .minimumScaleFactor(0.75)
            }
            .frame(maxWidth: .infinity, minHeight: 47)
            .padding(.horizontal, 4)
            .padding(.vertical, 3)
            .background(
                isHighlightedPoint
                    ? color.opacity(0.16)
                    : (isVisible ? palette.background.opacity(0.85) : palette.background.opacity(0.32))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 8)
                    .stroke(
                        isHighlightedPoint
                            ? color.opacity(0.85)
                            : (isVisible ? color.opacity(0.48) : palette.cardBorder.opacity(0.4)),
                        lineWidth: isHighlightedPoint ? 1.5 : 1.0
                    )
            )
            .cornerRadius(8)
        }
        .buttonStyle(.plain)
        .disabled(!hasSeries)
    }

    private func formatMatrixValue(
        key: ProgressionMetricKey,
        chartData: ProgressionChartData,
        selectedAnchor: RuckDatapointAnchor?
    ) -> String {
        if let anchor = selectedAnchor {
            let w = anchor.workout
            switch key {
            case .distance:
                return UnitFormatter.shared.formatDistance(meters: w.distanceMeters, unit: units.distanceUnit)
            case .elevation:
                return UnitFormatter.shared.formatElevation(meters: w.totalElevationGainMeters, unit: units.elevationUnit)
            case .energy:
                return UnitFormatter.shared.formatEnergy(kcal: w.caloriesPandolf, unit: units.energyUnit)
            case .avgMet:
                return String(format: "%.1f MET", anchor.avgMet)
            case .packLoad:
                return UnitFormatter.shared.formatWeight(kg: w.packWeightKg, unit: units.weightUnit, decimals: 0)
            case .avgHr:
                return w.avgHeartRate > 0 ? "\(w.avgHeartRate) bpm" : "No HR"
            case .steps:
                return anchor.steps > 0 ? UnitFormatter.shared.formatCompactSteps(steps: anchor.steps) : "--"
            case .cadence:
                return UnitFormatter.shared.formatCadence(cadenceSpm: anchor.avgCadenceSpm)
            case .vo2Max:
                if let v = anchor.vo2Max { return String(format: "%.1f", v) }
                return w.avgHeartRate <= 0 ? "No HR" : "--"
            case .bodyWeight:
                return anchor.matchedWeightKg.map { UnitFormatter.shared.formatWeight(kg: $0, unit: units.weightUnit, decimals: 1) } ?? "--"
            case .bodyFat:
                return anchor.matchedBodyFatPercent.map { String(format: "%.1f%%", $0) } ?? "--"
            case .muscleMass:
                return anchor.matchedMuscleMassPercent.map { String(format: "%.1f%%", $0) } ?? "--"
            }
        }

        // Period summary mode
        switch key {
        case .distance:
            return chartData.filteredWorkouts.isEmpty ? "--" : UnitFormatter.shared.formatDistance(meters: chartData.totalDistanceMeters, unit: units.distanceUnit)
        case .elevation:
            return chartData.filteredWorkouts.isEmpty ? "--" : UnitFormatter.shared.formatElevation(meters: chartData.totalElevationGainMeters, unit: units.elevationUnit)
        case .energy:
            return chartData.filteredWorkouts.isEmpty ? "--" : UnitFormatter.shared.formatEnergy(kcal: chartData.totalCaloriesPandolf, unit: units.energyUnit)
        case .avgMet:
            return chartData.averageMet.map { String(format: "%.1f MET", $0) } ?? "--"
        case .packLoad:
            return chartData.averagePackWeightKg.map { UnitFormatter.shared.formatWeight(kg: $0, unit: units.weightUnit, decimals: 0) } ?? "--"
        case .avgHr:
            return chartData.averageHeartRate.map { "\($0) bpm" } ?? "--"
        case .steps:
            return chartData.totalSteps > 0 ? UnitFormatter.shared.formatCompactSteps(steps: chartData.totalSteps) : "--"
        case .cadence:
            return chartData.averageCadenceSpm.map { UnitFormatter.shared.formatCadence(cadenceSpm: $0) } ?? "--"
        case .vo2Max:
            return chartData.averageVo2Max.map { String(format: "%.1f", $0) } ?? "--"
        case .bodyWeight:
            return chartData.latestWeightKg.map { UnitFormatter.shared.formatWeight(kg: $0, unit: units.weightUnit, decimals: 1) } ?? "--"
        case .bodyFat:
            return chartData.latestBodyFatPercent.map { String(format: "%.1f%%", $0) } ?? "--"
        case .muscleMass:
            return chartData.latestMuscleMassPercent.map { String(format: "%.1f%%", $0) } ?? "--"
        }
    }

    private func formatSelectedRuckDate(_ epochMillis: Int64) -> String {
        let df = DateFormatter()
        df.dateFormat = "MMM d, yy"
        return df.string(from: Date(timeIntervalSince1970: Double(epochMillis) / 1000.0))
    }
}

private struct ProgressionMultiMetricCanvas: View {
    let chartData: ProgressionChartData
    let visibleSeries: [ProgressionMetricSeries]
    let selectedAnchor: RuckDatapointAnchor?
    let palette: RuckPalette
    let onSelectRuckIndex: (Int) -> Void
    let onClearSelection: () -> Void

    var body: some View {
        VStack(spacing: 4) {
            GeometryReader { geo in
                let size = geo.size
                let padLeft: CGFloat = 8
                let padRight: CGFloat = 8
                let padTop: CGFloat = 10
                let padBottom: CGFloat = 8
                let plotW = max(1, size.width - padLeft - padRight)
                let plotH = max(1, size.height - padTop - padBottom)

                ZStack {
                    if chartData.filteredWorkouts.isEmpty {
                        Text("No rucks recorded in this timeframe")
                            .font(.caption)
                            .foregroundStyle(palette.secondaryText)
                    } else if visibleSeries.isEmpty {
                        Text("Tap a metric below to plot its progression curve")
                            .font(.caption)
                            .foregroundStyle(palette.secondaryText)
                    } else {
                        Canvas { ctx, _ in
                            // Subtle horizontal reference lines at 25%, 50%, 75%, 100%
                            for frac in [0.0, 0.25, 0.5, 0.75, 1.0] {
                                let y = padTop + plotH * CGFloat(1.0 - frac)
                                var grid = Path()
                                grid.move(to: CGPoint(x: padLeft, y: y))
                                grid.addLine(to: CGPoint(x: padLeft + plotW, y: y))
                                ctx.stroke(
                                    grid,
                                    with: .color(palette.cardBorder.opacity(0.45)),
                                    style: StrokeStyle(lineWidth: 0.7, dash: [3, 3])
                                )
                            }

                            // Selected ruck vertical guide line
                            if let anchor = selectedAnchor {
                                let sx = padLeft + plotW * CGFloat(anchor.xFraction)
                                var guide = Path()
                                guide.move(to: CGPoint(x: sx, y: padTop))
                                guide.addLine(to: CGPoint(x: sx, y: padTop + plotH))
                                ctx.stroke(
                                    guide,
                                    with: .color(palette.accent.opacity(0.65)),
                                    style: StrokeStyle(lineWidth: 1.2, dash: [4, 3])
                                )
                            }

                            // Smooth cubic S-curves & point markers matching Android ProgressionCard
                            for series in visibleSeries {
                                let lineColor = ProgressionSeriesBuilder.metricColor(
                                    for: series.key,
                                    isRedNightVision: palette.isRedNightVision
                                )
                                let offsets = series.points.map { pt in
                                    CGPoint(
                                        x: padLeft + plotW * CGFloat(pt.xFraction),
                                        y: padTop + plotH * CGFloat(1.0 - pt.normalizedY)
                                    )
                                }

                                if offsets.count >= 2 {
                                    var curve = Path()
                                    curve.move(to: offsets[0])
                                    for i in 0..<(offsets.count - 1) {
                                        let p0 = offsets[i]
                                        let p1 = offsets[i + 1]
                                        let midX = (p0.x + p1.x) * 0.5
                                        curve.addCurve(
                                            to: p1,
                                            control1: CGPoint(x: midX, y: p0.y),
                                            control2: CGPoint(x: midX, y: p1.y)
                                        )
                                    }
                                    ctx.stroke(
                                        curve,
                                        with: .color(selectedAnchor != nil ? lineColor.opacity(0.72) : lineColor),
                                        style: StrokeStyle(
                                            lineWidth: offsets.count > 20 ? 1.9 : 2.3,
                                            lineCap: .round,
                                            lineJoin: .round
                                        )
                                    )
                                }

                                let dotR: CGFloat = offsets.count > 18 ? 2.0 : 3.0
                                let selectedTs = selectedAnchor?.workout.startTimeEpochMillis

                                for (idx, pt) in series.points.enumerated() {
                                    let c = offsets[idx]
                                    let isSelected = (selectedTs != nil && pt.timestampEpochMillis == selectedTs)
                                    if !isSelected {
                                        ctx.fill(
                                            Path(ellipseIn: CGRect(x: c.x - dotR - 1, y: c.y - dotR - 1, width: (dotR + 1) * 2, height: (dotR + 1) * 2)),
                                            with: .color(palette.background)
                                        )
                                        ctx.fill(
                                            Path(ellipseIn: CGRect(x: c.x - dotR, y: c.y - dotR, width: dotR * 2, height: dotR * 2)),
                                            with: .color(selectedAnchor != nil ? lineColor.opacity(0.55) : lineColor)
                                        )
                                    }
                                }

                                if let ts = selectedTs,
                                   let selIdx = series.points.firstIndex(where: { $0.timestampEpochMillis == ts }) {
                                    let c = offsets[selIdx]
                                    ctx.fill(
                                        Path(ellipseIn: CGRect(x: c.x - 8, y: c.y - 8, width: 16, height: 16)),
                                        with: .color(lineColor.opacity(0.28))
                                    )
                                    ctx.fill(
                                        Path(ellipseIn: CGRect(x: c.x - 5, y: c.y - 5, width: 10, height: 10)),
                                        with: .color(palette.background)
                                    )
                                    ctx.fill(
                                        Path(ellipseIn: CGRect(x: c.x - 3.6, y: c.y - 3.6, width: 7.2, height: 7.2)),
                                        with: .color(lineColor)
                                    )
                                }
                            }
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(palette.background.opacity(0.72))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder.opacity(0.65), lineWidth: 1))
                .cornerRadius(10)
                .contentShape(Rectangle())
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { value in
                            let frac = Double((value.location.x - padLeft) / plotW)
                            if let idx = ProgressionSeriesBuilder.findNearestRuckIndex(
                                anchors: chartData.ruckAnchors,
                                touchXFraction: frac
                            ) {
                                onSelectRuckIndex(idx)
                            }
                        }
                )
                .onTapGesture(count: 2) {
                    onClearSelection()
                }
            }

            // X-axis date range labels
            if let startTs = chartData.startTimestampMillis {
                HStack {
                    Text(formatAxisDate(startTs, timeframe: chartData.timeframe))
                    Spacer()
                    if let endTs = chartData.endTimestampMillis, endTs != startTs {
                        Text(formatAxisDate(endTs, timeframe: chartData.timeframe))
                    }
                }
                .font(.system(size: 9, weight: .medium))
                .foregroundStyle(palette.secondaryText)
            }
        }
    }

    private func formatAxisDate(_ epochMillis: Int64, timeframe: ProgressionTimeframe) -> String {
        let df = DateFormatter()
        df.dateFormat = (timeframe == .weekly || timeframe == .monthly) ? "MMM d" : "MMM d, yy"
        return df.string(from: Date(timeIntervalSince1970: Double(epochMillis) / 1000.0))
    }
}
