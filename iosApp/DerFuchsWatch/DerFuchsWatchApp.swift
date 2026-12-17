import SwiftUI
import WatchKit
import RuckCore

@main
struct DerFuchsWatchApp: App {
    @StateObject private var store = WatchRuckStore()
    @Environment(\.scenePhase) private var scenePhase
    @State private var selectedTab: Int = 0

    var body: some Scene {
        WindowGroup {
            TabView(selection: $selectedTab) {
                WatchStatsHudView(watchBridge: store.watchBridge, isActiveTab: selectedTab == 0)
                    .environmentObject(store)
                    .tag(0)
                WatchMapView(isActiveTab: selectedTab == 1)
                    .environmentObject(store)
                    .tag(1)
                WatchRuckSetupView(watchBridge: store.watchBridge, sensorManager: store.sensorManager)
                    .environmentObject(store)
                    .tag(2)
            }
            .tabViewStyle(.page)
            .onAppear {
                store.onSceneActive()
            }
            .onChange(of: scenePhase) { _, newPhase in
                if newPhase == .active {
                    store.onSceneActive()
                }
            }
        }
    }
}

/// Full-data-field Apple Watch Stats HUD matching Android Wear OS (`WearApp.kt`):
/// - Removes the circular full compass ring; replaces it with a compact bright-green North dart + `N`
///   (`WatchPerimeterNorthArrowView`) smoothly orbiting the rounded-rectangle watch perimeter
/// - Displays all Android Wear OS fields (Heading + Status, Time + Distance, Split Cur/Avg Pace,
///   HR | Elev | MET | Energy, Steps | Cadence | VO2 Max) plus live Pandolf Power (`PWR`)
/// - Larger, field-ergonomic Start Ruck / Pause / Resume / STOP buttons
struct WatchStatsHudView: View {
    @EnvironmentObject private var store: WatchRuckStore
    @ObservedObject var watchBridge: AppleWatchConnectivityBridge
    var isActiveTab: Bool = true

    private let northGreen = WatchCompassMath.northGreen

    var body: some View {
        let isRedNv = store.isRedNightVision
        let bg = isRedNv ? Color(red: 0.03, green: 0.0, blue: 0.0) : Color.black
        let surface = isRedNv ? Color(red: 0.11, green: 0.02, blue: 0.02) : Color(red: 0.08, green: 0.10, blue: 0.12)
        let border = isRedNv ? Color(red: 0.34, green: 0.07, blue: 0.07) : Color(red: 0.19, green: 0.22, blue: 0.26)
        let textPrimary = isRedNv ? Color(red: 1.0, green: 0.30, blue: 0.27) : Color.white
        let textMuted = isRedNv ? Color(red: 0.72, green: 0.22, blue: 0.20) : Color(white: 0.62)
        let distColor = isRedNv ? Color(red: 1.0, green: 0.40, blue: 0.36) : northGreen
        let avgPaceColor = isRedNv ? Color(red: 1.0, green: 0.38, blue: 0.34) : Color.cyan
        let hrColor = isRedNv ? Color(red: 1.0, green: 0.24, blue: 0.20) : Color(red: 1.0, green: 0.34, blue: 0.34)
        let elevColor = isRedNv ? Color(red: 1.0, green: 0.44, blue: 0.40) : Color(red: 0.41, green: 0.94, blue: 0.68)
        let metColor = isRedNv ? Color(red: 1.0, green: 0.48, blue: 0.44) : Color(red: 1.0, green: 0.84, blue: 0.25)
        let energyColor = isRedNv ? Color(red: 1.0, green: 0.32, blue: 0.28) : Color.orange
        let cadColor = isRedNv ? Color(red: 1.0, green: 0.42, blue: 0.38) : Color(red: 0.50, green: 0.85, blue: 1.0)
        let vo2Color = isRedNv ? Color(red: 1.0, green: 0.48, blue: 0.44) : Color(red: 0.92, green: 0.50, blue: 0.99)
        let pwrColor = isRedNv ? Color(red: 1.0, green: 0.34, blue: 0.30) : Color(red: 1.0, green: 0.67, blue: 0.25)
        let accent = isRedNv ? Color(red: 0.85, green: 0.14, blue: 0.12) : Color.orange
        let alertColor = isRedNv ? Color(red: 1.0, green: 0.22, blue: 0.20) : Color(red: 1.0, green: 0.32, blue: 0.32)

        let headingStr = "\(WatchCompassMath.formatHeading(store.displayedCompassHeadingDegrees)) \(store.useTrueNorth ? "T" : "M")"
        let statusText: String = {
            if store.isPaceOffTarget { return "⚠ PACE" }
            if store.isPaused { return "PAUSED" }
            return store.terrain.displayName.uppercased()
        }()
        let statusColor: Color = {
            if store.isPaceOffTarget { return alertColor }
            if store.isPaused { return Color.yellow }
            return accent
        }()

        let distStr = UnitFormatter.shared.formatDistance(
            meters: store.distanceMeters,
            unit: store.units.distanceUnit
        )
        let curPaceStr = store.currentPaceSecPerMile > 1.0
            ? UnitFormatter.shared.formatPace(secPerMile: store.currentPaceSecPerMile, unit: store.units.paceUnit)
            : "--:--"
        let avgPaceStr = store.averagePaceSecPerMile > 1.0
            ? UnitFormatter.shared.formatPace(secPerMile: store.averagePaceSecPerMile, unit: store.units.paceUnit)
            : "--:--"

        // Strict HR gating: never fabricate HR or VO2 values without real Watch HR
        let hrStr = (store.isHeartRateSynced && store.liveHeartRateBpm > 0) ? "\(store.liveHeartRateBpm)" : "--"
        let elevInt = Int(UnitFormatter.shared.convertElevation(meters: store.elevationGainMeters, unit: store.units.elevationUnit).rounded())
        let elevStr = "+\(elevInt)\(store.units.elevationUnit.shortLabel)"
        let metLabel = store.metCalibration.isCorrected ? "cMET" : "MET"
        let metStr = String(format: "%.1f", store.currentMet)
        let energyLabel = store.units.energyUnit.shortLabel.uppercased()
        let energyInt = Int(UnitFormatter.shared.convertEnergy(kcal: store.caloriesPandolfKcal, unit: store.units.energyUnit).rounded())
        let energyStr = "\(energyInt)"
        let stepsStr = UnitFormatter.shared.formatCompactSteps(steps: store.totalSteps)
        let cadStr = store.currentCadenceSpm > 0.0 ? "\(Int(store.currentCadenceSpm.rounded()))" : "--"
        let vo2Str = store.estimatedLiveVo2Max > 0.0 ? String(format: "%.1f", store.estimatedLiveVo2Max) : "--"
        let pwrStr = store.formatCompactPower(store.liveWatts)

        ZStack {
            bg.ignoresSafeArea()

            VStack(spacing: 4) {
                // 1. Header: Heading (tap to toggle TRUE/MAG) • Status/Terrain • GPS/iPhone
                HStack(spacing: 3) {
                    Button {
                        store.useTrueNorth.toggle()
                        WKInterfaceDevice.current().play(.click)
                    } label: {
                        Text(headingStr)
                            .font(.system(size: 9.5, weight: .heavy, design: .monospaced))
                            .foregroundStyle(northGreen)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                    .buttonStyle(.plain)

                    Text("•")
                        .font(.system(size: 7.5))
                        .foregroundStyle(textMuted)

                    Text(statusText)
                        .font(.system(size: 8.5, weight: .bold, design: .rounded))
                        .foregroundStyle(statusColor)
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)

                    if store.hasGpsLock || watchBridge.isReachable {
                        Text("•")
                            .font(.system(size: 7.5))
                            .foregroundStyle(textMuted)
                        if store.hasGpsLock {
                            Text("GPS")
                                .font(.system(size: 7.5, weight: .heavy, design: .monospaced))
                                .foregroundStyle(northGreen)
                        }
                        if watchBridge.isReachable {
                            Image(systemName: "iphone")
                                .font(.system(size: 8, weight: .bold))
                                .foregroundStyle(northGreen)
                        }
                    }
                }
                .padding(.top, 2)

                // 2. Hero Time + Distance Row (Matches Android WearApp.kt)
                HStack(alignment: .lastTextBaseline, spacing: 6) {
                    Text(store.formatElapsed(store.elapsedSeconds))
                        .font(.system(size: 25, weight: .heavy, design: .rounded).monospacedDigit())
                        .foregroundStyle(textPrimary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)

                    Text(distStr)
                        .font(.system(size: 13.5, weight: .bold, design: .rounded).monospacedDigit())
                        .foregroundStyle(distColor)
                        .lineLimit(1)
                        .minimumScaleFactor(0.8)
                }

                // 3. Split Pace Banner: CUR PACE | AVG PACE (Matches Android WearApp.kt)
                HStack(spacing: 4) {
                    VStack(spacing: 0) {
                        Text("CUR PACE")
                            .font(.system(size: 7.5, weight: .bold, design: .rounded))
                            .foregroundStyle(textMuted)
                        Text(curPaceStr)
                            .font(.system(size: 12, weight: .bold, design: .rounded).monospacedDigit())
                            .foregroundStyle(store.isPaceOffTarget ? alertColor : textPrimary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                    }
                    .frame(maxWidth: .infinity)

                    Rectangle()
                        .fill(border)
                        .frame(width: 1, height: 20)

                    VStack(spacing: 0) {
                        Text("AVG PACE")
                            .font(.system(size: 7.5, weight: .bold, design: .rounded))
                            .foregroundStyle(textMuted)
                        Text(avgPaceStr)
                            .font(.system(size: 12, weight: .bold, design: .rounded).monospacedDigit())
                            .foregroundStyle(avgPaceColor)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                    }
                    .frame(maxWidth: .infinity)
                }
                .padding(.horizontal, 6)
                .padding(.vertical, 4)
                .background(surface)
                .overlay(RoundedRectangle(cornerRadius: 9).stroke(border, lineWidth: 0.8))
                .cornerRadius(9)

                // 4. Row 1 — Vitals, Climbing & Energy: HR | ELEV | MET | KCAL
                HStack(spacing: 2) {
                    watchStatCell(label: "HR", value: hrStr, valueColor: hrColor, labelColor: textMuted)
                    watchStatCell(label: "ELEV", value: elevStr, valueColor: elevColor, labelColor: textMuted)
                    watchStatCell(label: metLabel, value: metStr, valueColor: metColor, labelColor: textMuted)
                    watchStatCell(label: energyLabel, value: energyStr, valueColor: energyColor, labelColor: textMuted)
                }

                // 5. Row 2 — Steps, Cadence, VO2 Max & Power (All Android Wear fields + Power)
                HStack(spacing: 2) {
                    watchStatCell(label: "STEPS", value: stepsStr, valueColor: textPrimary, labelColor: textMuted)
                    watchStatCell(label: "CAD", value: cadStr, valueColor: cadColor, labelColor: textMuted)
                    watchStatCell(label: "VO2", value: vo2Str, valueColor: vo2Color, labelColor: textMuted)
                    watchStatCell(label: "PWR", value: pwrStr, valueColor: pwrColor, labelColor: textMuted)
                }

                Spacer(minLength: 2)

                // 6. Larger Field-Ergonomic Start / Pause-Resume / STOP Controls
                if !store.isTracking {
                    Button {
                        WKInterfaceDevice.current().play(.start)
                        store.requestStart()
                    } label: {
                        Text("START RUCK")
                            .font(.system(size: 13.5, weight: .heavy, design: .rounded))
                            .foregroundStyle(Color.white)
                            .frame(maxWidth: .infinity, minHeight: 36)
                            .background(accent)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .padding(.horizontal, 8)
                } else {
                    HStack(spacing: 8) {
                        Button {
                            WKInterfaceDevice.current().play(.click)
                            store.togglePause()
                        } label: {
                            Text(store.isPaused ? "Resume" : "Pause")
                                .font(.system(size: 13, weight: .bold, design: .rounded))
                                .foregroundStyle(textPrimary)
                                .frame(maxWidth: .infinity, minHeight: 36)
                                .background(surface)
                                .overlay(Capsule().stroke(border, lineWidth: 1.2))
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)

                        Button {
                            WKInterfaceDevice.current().play(.stop)
                            store.stop()
                        } label: {
                            Text("STOP")
                                .font(.system(size: 13, weight: .heavy, design: .rounded))
                                .foregroundStyle(Color.white)
                                .frame(maxWidth: .infinity, minHeight: 36)
                                .background(isRedNv ? Color(red: 0.50, green: 0.08, blue: 0.08) : Color(red: 0.83, green: 0.18, blue: 0.18))
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 4)
                }
            }
            .padding(.horizontal, 10)
            .padding(.top, 10)
            .padding(.bottom, 8)

            // Compact bright-green North dart + 'N' orbiting the rounded-rectangle perimeter
            WatchPerimeterNorthArrowView(
                headingDegrees: store.displayedCompassHeadingDegrees,
                isRedNightVision: isRedNv,
                edgeCoordinationTint: nil
            )
        }
        .focusable(isActiveTab)
        .digitalCrownRotation(
            $store.headingDegrees,
            from: 0,
            through: 359,
            by: 5,
            sensitivity: .medium,
            isContinuous: true,
            isHapticFeedbackEnabled: false
        )
        .alert(
            "Heavy Pack Warning",
            isPresented: Binding(
                get: { store.pendingHeavyPackAssessment != nil },
                set: { if !$0 { store.pendingHeavyPackAssessment = nil } }
            ),
            presenting: store.pendingHeavyPackAssessment
        ) { _ in
            Button("Lower Weight") {
                store.lowerToSafeWeight()
            }
            Button("Start Anyway", role: .destructive) {
                store.startConfirmed()
            }
        } message: { assessment in
            let limit = UnitFormatter.shared.formatWeight(
                kg: assessment.maxRecommendedPackWeightKg,
                unit: store.units.weightUnit,
                decimals: 1
            )
            Text("Pack exceeds 1/3 body weight (\(limit)). Not recommended.")
        }
        .sheet(
            isPresented: Binding(
                get: { store.lastCompletedWorkout != nil },
                set: { if !$0 { store.dismissSummary() } }
            )
        ) {
            if let workout = store.lastCompletedWorkout {
                WatchWorkoutSummaryView(workout: workout)
                    .environmentObject(store)
            }
        }
    }

    @ViewBuilder
    private func watchStatCell(
        label: String,
        value: String,
        valueColor: Color,
        labelColor: Color
    ) -> some View {
        VStack(spacing: 0) {
            Text(label)
                .font(.system(size: 7, weight: .bold, design: .rounded))
                .foregroundStyle(labelColor)
                .lineLimit(1)
            Text(value)
                .font(.system(size: 11, weight: .bold, design: .rounded).monospacedDigit())
                .foregroundStyle(valueColor)
                .lineLimit(1)
                .minimumScaleFactor(0.72)
        }
        .frame(maxWidth: .infinity)
    }
}

/// Post-Ruck Summary screen on Apple Watch mirroring Android Wear OS `WorkoutSummaryScreen`.
struct WatchWorkoutSummaryView: View {
    @EnvironmentObject private var store: WatchRuckStore
    let workout: Workout

    var body: some View {
        let isRedNv = store.isRedNightVision
        let primary = isRedNv ? Color(red: 1.0, green: 0.30, blue: 0.27) : Color.white
        let accent = isRedNv ? Color(red: 0.85, green: 0.14, blue: 0.12) : Color.orange
        let green = isRedNv ? Color(red: 1.0, green: 0.42, blue: 0.38) : WatchCompassMath.northGreen
        let units = store.units
        let metCal = store.activeProfile.correctedMetCalibration(
            referenceEpochMillis: workout.startTimeEpochMillis,
            bodyWeightKgOverride: KotlinDouble(value: workout.bodyWeightKg),
            bodyFatPercentOverride: nil,
            muscleMassPercentOverride: nil
        )
        let avgMet = PandolfCalculator.shared.calculateAverageMet(
            totalCaloriesKcal: workout.caloriesPandolf,
            bodyWeightKg: workout.bodyWeightKg,
            durationSeconds: workout.durationSeconds,
            metCalibration: metCal
        )
        let ageAtWorkout = store.activeProfile.ageYearsOrNull(referenceEpochMillis: workout.startTimeEpochMillis)
        let hasRealHr = workout.avgHeartRate > 0 || workout.samples.contains { $0.heartRate > 0 }
        let vo2 = hasRealHr ? workout.estimatedVo2Max : 0.0
        let totalSteps = workout.effectiveTotalSteps()
        let avgCadence = workout.effectiveAvgCadenceSpm()

        ScrollView {
            VStack(spacing: 5) {
                Text("RUCK SUMMARY")
                    .font(.system(size: 12, weight: .heavy, design: .rounded))
                    .foregroundStyle(green)

                Text("\(UnitFormatter.shared.formatDistance(meters: workout.distanceMeters, unit: units.distanceUnit)) in \(max(1, workout.durationSeconds / 60)) min")
                    .font(.system(size: 12, weight: .bold, design: .rounded))
                    .foregroundStyle(primary)

                Text("Avg Pace: \(UnitFormatter.shared.formatPace(secPerMile: workout.avgPaceSecPerMile, unit: units.paceUnit))")
                    .font(.system(size: 11, weight: .semibold, design: .rounded))
                    .foregroundStyle(isRedNv ? primary : .cyan)

                Text("Terrain: \(workout.terrain.displayName)")
                    .font(.system(size: 10.5))
                    .foregroundStyle(accent)

                Text("Pandolf: \(UnitFormatter.shared.formatEnergy(kcal: workout.caloriesPandolf, unit: units.energyUnit)) • \(String(format: "%.1f", avgMet)) \(metCal.isCorrected ? "cMET" : "MET")")
                    .font(.system(size: 10.5))
                    .foregroundStyle(isRedNv ? primary : .orange)
                    .multilineTextAlignment(.center)

                if totalSteps > 0 || avgCadence > 0 {
                    Text("Steps: \(UnitFormatter.shared.formatSteps(steps: totalSteps)) • \(UnitFormatter.shared.formatCadence(cadenceSpm: avgCadence))")
                        .font(.system(size: 10.5))
                        .foregroundStyle(primary)
                        .multilineTextAlignment(.center)
                }

                if vo2 > 0 {
                    let tier = Vo2MaxCalculator.shared.fitnessCategory(
                        vo2Max: vo2,
                        ageYears: ageAtWorkout,
                        gender: store.activeProfile.gender
                    )
                    Text("VO2 Max: \(String(format: "%.1f", vo2)) (\(tier))")
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(isRedNv ? primary : Color(red: 0.92, green: 0.50, blue: 0.99))
                }

                Text("Elev Gain: \(UnitFormatter.shared.formatElevation(meters: workout.totalElevationGainMeters, unit: units.elevationUnit))")
                    .font(.system(size: 10.5))
                    .foregroundStyle(isRedNv ? primary : Color(red: 0.41, green: 0.94, blue: 0.68))

                Text("Sweat Loss: \(UnitFormatter.shared.formatFluid(ml: workout.sweatLossMl, unit: units.fluidUnit))")
                    .font(.system(size: 10.5))
                    .foregroundStyle(green)

                Text("Recovery: \(Int(workout.recoveryTimeHours.rounded())) hrs")
                    .font(.system(size: 10.5))
                    .foregroundStyle(isRedNv ? primary : .pink)

                Text(store.pendingSyncWorkoutCount > 0 ? "⏳ Queued for iPhone Sync" : "✓ Synced to iPhone")
                    .font(.system(size: 9.5, weight: .semibold))
                    .foregroundStyle(store.pendingSyncWorkoutCount > 0 ? accent : green)
                    .padding(.top, 2)

                Button {
                    store.dismissSummary()
                } label: {
                    Text("DONE")
                        .font(.system(size: 12, weight: .heavy, design: .rounded))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity, minHeight: 34)
                        .background(accent)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)
                .padding(.top, 4)
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
        }
    }
}

struct WatchRuckSetupView: View {
    @EnvironmentObject private var store: WatchRuckStore
    @ObservedObject var watchBridge: AppleWatchConnectivityBridge
    @ObservedObject var sensorManager: WatchSensorManager

    var body: some View {
        let packText = UnitFormatter.shared.formatWeight(
            kg: store.packWeightKg,
            unit: store.units.weightUnit,
            decimals: 1
        )
        let targetPaceText = UnitFormatter.shared.formatPace(
            secPerMile: store.targetPaceSecPerMile,
            unit: store.units.paceUnit
        )
        let safety = store.safetyAssessment

        ScrollView {
            VStack(spacing: 10) {
                Text("Ruck Setup")
                    .font(.headline)

                VStack(spacing: 4) {
                    Text("Pack Weight")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                    HStack {
                        Button("-") {
                            store.packWeightKg = max(0.0, store.packWeightKg - 2.0)
                            store.recomputePower()
                            store.persistDefaultsAndSync()
                        }
                        .buttonStyle(.bordered)

                        Text(packText)
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(safety.exceedsOneThirdBodyWeight ? .orange : .primary)
                            .frame(maxWidth: .infinity)

                        Button("+") {
                            store.packWeightKg = min(45.0, store.packWeightKg + 2.0)
                            store.recomputePower()
                            store.persistDefaultsAndSync()
                        }
                        .buttonStyle(.bordered)
                    }
                }

                if safety.exceedsOneThirdBodyWeight {
                    Text("⚠ > 1/3 Body Weight")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.orange)
                }

                // Target Pace selector matching Android Wear OS SetupScreen
                VStack(spacing: 4) {
                    Text("Target Pace")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                    HStack {
                        Button("-") {
                            let stepSec = (store.units.paceUnit == .minPerKm) ? 96.56 : 60.0
                            store.targetPaceSecPerMile = max(480.0, store.targetPaceSecPerMile - stepSec)
                            store.persistDefaultsAndSync()
                        }
                        .buttonStyle(.bordered)

                        Text(targetPaceText)
                            .font(.caption.weight(.bold).monospacedDigit())
                            .frame(maxWidth: .infinity)

                        Button("+") {
                            let stepSec = (store.units.paceUnit == .minPerKm) ? 96.56 : 60.0
                            store.targetPaceSecPerMile = min(1800.0, store.targetPaceSecPerMile + stepSec)
                            store.persistDefaultsAndSync()
                        }
                        .buttonStyle(.bordered)
                    }
                }

                Picker("Terrain", selection: Binding(
                    get: { store.terrain.name },
                    set: { newName in
                        if let match = TerrainType.entries.first(where: { $0.name == newName }) {
                            store.terrain = match
                            store.recomputePower()
                            store.persistDefaultsAndSync()
                        }
                    }
                )) {
                    ForEach(TerrainType.entries, id: \.name) { t in
                        Text(t.displayName).tag(t.name)
                    }
                }
                .pickerStyle(.navigationLink)

                Button(store.isRedNightVision ? "Night Vision: RED" : "Night Vision: OFF") {
                    store.toggleRedNightVision()
                }
                .buttonStyle(.bordered)
                .tint(store.isRedNightVision ? .red : .gray)

                Toggle("Demo GPS", isOn: $store.useSimulatedGps)
                    .font(.caption)
                    .disabled(store.isTracking)

                Toggle("Demo HR", isOn: Binding(
                    get: { store.isHeartRateSynced },
                    set: { enabled in
                        store.isHeartRateSynced = enabled
                        if enabled && store.liveHeartRateBpm <= 40 {
                            store.liveHeartRateBpm = 142
                        }
                    }
                ))
                .font(.caption)

                HStack(spacing: 10) {
                    Text(sensorManager.hasLocationPermission ? "GPS ✓" : "GPS ?")
                        .foregroundStyle(sensorManager.hasLocationPermission ? .green : .orange)
                    Text(sensorManager.hasMotionPermission ? "Motion ✓" : "Motion ?")
                        .foregroundStyle(sensorManager.hasMotionPermission ? .green : .secondary)
                }
                .font(.caption2.weight(.semibold))

                HStack(spacing: 5) {
                    Image(systemName: watchBridge.isReachable ? "iphone" : "iphone.slash")
                    Text(
                        watchBridge.isReachable
                            ? "iPhone Connected"
                            : (watchBridge.isCounterpartAppInstalled ? "iPhone Standby" : "iPhone Waiting")
                    )
                }
                .font(.caption2.weight(.bold))
                .foregroundStyle(
                    watchBridge.isReachable
                        ? .green
                        : (watchBridge.isCounterpartAppInstalled ? .orange : .secondary)
                )

                if let syncSummary = watchBridge.lastSyncEventSummary {
                    Text(syncSummary)
                        .font(.system(size: 10))
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }

                Button("Sync with iPhone") {
                    store.syncWithPhoneNow()
                }
                .buttonStyle(.bordered)
                .font(.caption2)

                if store.pendingSyncWorkoutCount > 0 {
                    Text("Pending iPhone Sync: \(store.pendingSyncWorkoutCount)")
                        .font(.caption2)
                        .foregroundStyle(.orange)
                } else if store.savedWatchWorkoutCount > 0 {
                    Text("Saved on Watch: \(store.savedWatchWorkoutCount)")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }
            .padding(.horizontal, 6)
        }
    }
}
