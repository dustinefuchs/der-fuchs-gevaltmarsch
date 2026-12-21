import SwiftUI
import UIKit
import CoreLocation
import RuckCore

struct RuckHomeView: View {
    @EnvironmentObject private var store: RuckAppStore
    let palette: RuckPalette

    @State private var isFullScreenMap: Bool = false
    @State private var isCameraLocked: Bool = true
    @State private var cameraSnapshot = MapCameraSnapshot(
        center: CLLocationCoordinate2D(latitude: 38.9182, longitude: -104.8442),
        distanceMeters: 650.0,
        headingDegrees: 28.0
    )

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                palette.background.ignoresSafeArea()

                ScrollView {
                    VStack(spacing: 14) {
                        headerBanner
                        liveMapCard
                        powerGaugeCard
                        if store.isTracking {
                            liveMetricsGrid
                        } else {
                            setupCard
                        }
                        simulatorControlsCard
                        // Generous clearance behind floating bottom controls
                        Spacer().frame(height: 112)
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 12)
                }

                floatingActionBar
                    .padding(.horizontal, 16)
                    .padding(.bottom, 12)

                if store.isPocketLocked {
                    PocketLockOverlay(palette: palette) {
                        store.isPocketLocked = false
                    }
                    .transition(.opacity)
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    HStack(spacing: 8) {
                        AppHeaderIconBadge(palette: palette, size: 26)
                        Text("Der Fuchs")
                            .font(.headline.weight(.bold))
                            .foregroundStyle(palette.primaryText)
                    }
                }
            }
            .fullScreenCover(isPresented: $isFullScreenMap) {
                LiveRuckMapView(
                    palette: palette,
                    isFullScreen: true,
                    isCameraLocked: $isCameraLocked,
                    cameraSnapshot: $cameraSnapshot,
                    onRequestExitFullScreen: {
                        isFullScreenMap = false
                    }
                )
                .environmentObject(store)
                .ignoresSafeArea()
            }
            .alert(
                "Heavy Pack Warning (> 1/3 Body Weight)",
                isPresented: Binding(
                    get: { store.pendingHeavyPackAssessment != nil },
                    set: { if !$0 { store.pendingHeavyPackAssessment = nil } }
                ),
                presenting: store.pendingHeavyPackAssessment
            ) { _ in
                Button("Lower Weight") {
                    store.lowerPackWeightToRecommendedLimit()
                }
                Button("Start Anyway", role: .destructive) {
                    store.startRuckConfirmed()
                }
                Button("Cancel", role: .cancel) {
                    store.pendingHeavyPackAssessment = nil
                }
            } message: { assessment in
                let packText = UnitFormatter.shared.formatWeight(
                    kg: assessment.packWeightKg,
                    unit: store.units.weightUnit,
                    decimals: 1
                )
                let limitText = UnitFormatter.shared.formatWeight(
                    kg: assessment.maxRecommendedPackWeightKg,
                    unit: store.units.weightUnit,
                    decimals: 1
                )
                Text(
                    "Your selected pack (\(packText) • \(Int(assessment.percentOfBodyWeight.rounded()))% of body weight) " +
                    "exceeds the recommended 1/3 body weight limit (\(limitText)) and is not recommended due to elevated injury risk."
                )
            }
        }
    }

    private var headerBanner: some View {
        HStack {
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Circle()
                        .fill(store.hasGpsLock ? Color(red: 0.0, green: 0.90, blue: 0.46) : palette.accent)
                        .frame(width: 7, height: 7)
                    Text(store.gpsStatusLabel.uppercased())
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(store.hasGpsLock ? Color(red: 0.0, green: 0.90, blue: 0.46) : palette.accent)
                    if store.isAutoPaused {
                        Text("• AUTO-PAUSED")
                            .font(.caption2.weight(.heavy))
                            .foregroundStyle(.orange)
                    }
                    if store.isWatchHeartRateActive {
                        Text("• ⌚ ♥ \(store.liveHeartRateBpm)")
                            .font(.caption2.weight(.heavy))
                            .foregroundStyle(palette.danger)
                    } else if store.watchBridge.isReachable {
                        Text("• ⌚ LINKED")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(palette.compassNorthGreen)
                    }
                }
                Text(store.activeProfile.name)
                    .font(.headline)
                    .foregroundStyle(palette.primaryText)
            }
            Spacer()
            Button {
                store.setNightMode(store.profileState.nightMode.next())
            } label: {
                Text(store.profileState.nightMode.shortLabel)
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.cardBackground)
                    .overlay(
                        RoundedRectangle(cornerRadius: 8)
                            .stroke(palette.cardBorder, lineWidth: 1)
                    )
                    .foregroundStyle(palette.primaryText)
                    .cornerRadius(8)
            }
        }
        .padding(12)
        .background(palette.cardBackground)
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(palette.cardBorder, lineWidth: 1)
        )
        .cornerRadius(14)
    }

    private var liveMapCard: some View {
        ZStack {
            if isFullScreenMap {
                // Single active MapView rule: hold exact height while Full-Screen map is active
                palette.cardBackground
                    .overlay(
                        Text("Full-Screen Map Active")
                            .font(.caption)
                            .foregroundStyle(palette.secondaryText)
                    )
            } else {
                LiveRuckMapView(
                    palette: palette,
                    isFullScreen: false,
                    isCameraLocked: $isCameraLocked,
                    cameraSnapshot: $cameraSnapshot,
                    onRequestFullScreen: {
                        isFullScreenMap = true
                    }
                )
                .environmentObject(store)
            }
        }
        .frame(height: 240)
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(palette.cardBorder, lineWidth: 1)
        )
    }

    private var powerGaugeCard: some View {
        let maxWatts = 1118.55 // 1.50 hp full-scale
        let fraction = min(1.0, max(0.0, store.currentSmoothedWatts / maxWatts))
        let isDemEnabled = store.profileState.isDemTerrainSlopeEnabled
        let isDemActive = isDemEnabled && store.slopeSource == .dem && !store.useSimulatedGps
        let slopeBadgeLabel: String = {
            if isDemEnabled && isDemActive {
                return "DEM • EXP ⇄"
            } else if isDemEnabled {
                return "DEM→\(store.slopeSource.shortBadge) ⇄"
            } else {
                return "\(store.slopeSource.shortBadge) ⇄"
            }
        }()
        let slopeBadgeFg: Color = {
            if isDemActive {
                return palette.isRedNightVision ? palette.accent : .green
            } else if isDemEnabled {
                return palette.isRedNightVision ? palette.accent : .orange
            } else {
                return palette.secondaryText
            }
        }()
        let slopeBadgeBorder: Color = {
            if isDemEnabled {
                return slopeBadgeFg.opacity(0.55)
            } else {
                return palette.cardBorder
            }
        }()

        return VStack(spacing: 10) {
            HStack {
                HStack(spacing: 6) {
                    Text("PANDOLF POWER")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(palette.secondaryText)
                    if !store.useSimulatedGps {
                        Button {
                            store.setDemTerrainSlopeEnabled(!isDemEnabled)
                        } label: {
                            Text(slopeBadgeLabel)
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(slopeBadgeFg)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 2.5)
                                .background(slopeBadgeFg.opacity(0.16))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 6)
                                        .stroke(slopeBadgeBorder, lineWidth: 1)
                                )
                                .cornerRadius(6)
                        }
                        .buttonStyle(.plain)
                    }
                }
                Spacer()
                Text(store.selectedTerrain.displayName)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(palette.accent)
            }

            ZStack {
                // Background 5-zone arc
                PowerArcShape(progress: 1.0)
                    .stroke(palette.cardBorder.opacity(0.45), style: StrokeStyle(lineWidth: 14, lineCap: .round))
                    .frame(height: 110)

                PowerArcShape(progress: fraction)
                    .stroke(
                        AngularGradient(
                            colors: palette.isRedNightVision
                                ? [palette.secondaryText, palette.accent, palette.danger]
                                : [.green, .yellow, .orange, .red],
                            center: .bottom,
                            startAngle: .degrees(180),
                            endAngle: .degrees(360)
                        ),
                        style: StrokeStyle(lineWidth: 14, lineCap: .round)
                    )
                    .frame(height: 110)
                    .animation(.easeOut(duration: 0.24), value: fraction)

                VStack(spacing: 4) {
                    Text(store.formatPower(store.currentSmoothedWatts))
                        .font(.system(size: 30, weight: .heavy, design: .rounded))
                        .foregroundStyle(palette.primaryText)
                    if store.isHeartRateSynced {
                        Text("♥ \(store.liveHeartRateBpm) BPM")
                            .font(.caption.weight(.bold))
                            .foregroundStyle(palette.danger)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 2)
                            .background(palette.danger.opacity(0.15))
                            .cornerRadius(6)
                    }
                }
                .offset(y: 16)
            }
            .padding(.top, 4)

            HStack {
                Text("0")
                Spacer()
                if !store.useSimulatedGps {
                    Text(
                        isDemEnabled
                            ? "DEM Experimental • Tap to switch"
                            : "Tap \(store.slopeSource.shortBadge) for DEM (Exp)"
                    )
                    .font(.system(size: 9, weight: .medium))
                    .foregroundStyle(isDemEnabled ? slopeBadgeFg : palette.secondaryText.opacity(0.85))
                    .lineLimit(1)
                    Spacer()
                }
                Text(store.isImperialPowerDisplay ? "1.50 hp max" : "1119 W max")
            }
            .font(.caption2)
            .foregroundStyle(palette.secondaryText)
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(palette.cardBorder, lineWidth: 1)
        )
        .cornerRadius(14)
    }

    private var liveMetricsGrid: some View {
        let distStr = UnitFormatter.shared.formatDistance(
            meters: store.distanceMeters,
            unit: store.units.distanceUnit
        )
        let elevStr = UnitFormatter.shared.formatElevation(
            meters: store.elevationGainMeters,
            unit: store.units.elevationUnit
        )
        let kcalStr = UnitFormatter.shared.formatEnergy(
            kcal: store.caloriesPandolfKcal,
            unit: store.units.energyUnit
        )
        let curPaceStr = store.currentPaceSecPerMile > 1.0
            ? UnitFormatter.shared.formatPace(secPerMile: store.currentPaceSecPerMile, unit: store.units.paceUnit)
            : "--:--"
        let avgPaceStr = store.averagePaceSecPerMile > 1.0
            ? UnitFormatter.shared.formatPace(secPerMile: store.averagePaceSecPerMile, unit: store.units.paceUnit)
            : "--:--"
        let metTitle = store.metCalibration.isCorrected ? "CORR. MET" : "CURR. MET"
        let metStr = String(format: "%.1f MET", store.currentMet)
        let stepsStr = UnitFormatter.shared.formatSteps(steps: store.totalSteps)
        let cadStr = UnitFormatter.shared.formatCadence(cadenceSpm: store.currentCadenceSpm)
        let strideStr = UnitFormatter.shared.formatStrideLength(
            strideMeters: store.avgStrideLengthMeters,
            elevationUnit: store.units.elevationUnit
        )

        return VStack(spacing: 10) {
            // Pace & Grade Banner (mirrors Android PhoneRecordRuckScreen)
            HStack(spacing: 0) {
                VStack(spacing: 3) {
                    Text("CURRENT PACE")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(palette.secondaryText)
                    Text(curPaceStr)
                        .font(.title3.weight(.heavy).monospacedDigit())
                        .foregroundStyle(palette.primaryText)
                }
                .frame(maxWidth: .infinity)

                Divider()
                    .frame(height: 36)
                    .overlay(palette.cardBorder)

                VStack(spacing: 3) {
                    Text("AVERAGE PACE")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(palette.secondaryText)
                    Text(avgPaceStr)
                        .font(.title3.weight(.heavy).monospacedDigit())
                        .foregroundStyle(palette.accent)
                }
                .frame(maxWidth: .infinity)

                Divider()
                    .frame(height: 36)
                    .overlay(palette.cardBorder)

                VStack(spacing: 3) {
                    Text("GRADE")
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(palette.secondaryText)
                    Text(String(format: "%+.1f%%", store.currentGradePercent))
                        .font(.headline.weight(.bold).monospacedDigit())
                        .foregroundStyle(palette.primaryText)
                }
                .frame(width: 72)
            }
            .padding(.vertical, 10)
            .padding(.horizontal, 8)
            .background(palette.cardBackground)
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))
            .cornerRadius(12)

            // Full 3-column Core Non-HR Telemetry Grid (matching Android)
            LazyVGrid(
                columns: [GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible())],
                spacing: 8
            ) {
                metricTile(title: "TIME", value: store.formatElapsed(store.elapsedSeconds))
                metricTile(title: "DIST", value: distStr)
                metricTile(title: "ELEV GAIN", value: elevStr)
                metricTile(title: "PANDOLF", value: kcalStr)
                metricTile(title: metTitle, value: metStr)
                metricTile(title: "STEPS", value: stepsStr)
                metricTile(title: "CADENCE", value: cadStr)
                metricTile(title: "AVG STRIDE", value: strideStr)
                metricTile(
                    title: "PACK LOAD",
                    value: UnitFormatter.shared.formatWeight(
                        kg: store.selectedPackWeightKg,
                        unit: store.units.weightUnit,
                        decimals: 0
                    )
                )
            }

            // Strictly HR-Gated Heart Rate Telemetry Card (matching Android PhoneRecordRuckScreen)
            if store.isHeartRateSynced {
                let hrKcalStr = UnitFormatter.shared.formatEnergy(
                    kcal: store.caloriesHeartRateKcal,
                    unit: store.units.energyUnit
                )
                let vo2Val = store.estimatedLiveVo2Max
                let vo2Str = vo2Val > 0 ? String(format: "%.1f", vo2Val) : "--"

                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        HStack(spacing: 5) {
                            Circle()
                                .fill(palette.danger)
                                .frame(width: 7, height: 7)
                            Text(store.isWatchHeartRateActive ? "♥ APPLE WATCH HR • SYNCED" : "♥ HEART RATE • SYNCED")
                                .font(.system(size: 10, weight: .black))
                                .foregroundStyle(palette.danger)
                        }
                        Spacer()
                        Text(store.currentHeartRateZoneLabel)
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(palette.secondaryText)
                            .lineLimit(1)
                    }

                    HStack(spacing: 8) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("HEART RATE")
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(palette.secondaryText)
                            Text(store.liveHeartRateBpm > 0 ? "\(store.liveHeartRateBpm) bpm" : "--")
                                .font(.headline.weight(.bold).monospacedDigit())
                                .foregroundStyle(palette.danger)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)

                        VStack(alignment: .leading, spacing: 2) {
                            Text("HR ENERGY")
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(palette.secondaryText)
                            Text(hrKcalStr)
                                .font(.headline.weight(.bold).monospacedDigit())
                                .foregroundStyle(palette.primaryText)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)

                        VStack(alignment: .leading, spacing: 2) {
                            Text("EST. VO2 MAX")
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(palette.secondaryText)
                            Text(vo2Str)
                                .font(.headline.weight(.bold).monospacedDigit())
                                .foregroundStyle(palette.primaryText)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .padding(12)
                .background(palette.cardBackground)
                .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.danger.opacity(0.45), lineWidth: 1))
                .cornerRadius(12)
            }
        }
    }

    private func metricTile(title: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(title)
                .font(.system(size: 9.5, weight: .bold))
                .foregroundStyle(palette.secondaryText)
                .lineLimit(1)
            Text(value)
                .font(.subheadline.weight(.bold).monospacedDigit())
                .foregroundStyle(palette.primaryText)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10)
        .padding(.vertical, 9)
        .background(palette.cardBackground)
        .overlay(
            RoundedRectangle(cornerRadius: 10)
                .stroke(palette.cardBorder, lineWidth: 1)
        )
        .cornerRadius(10)
    }

    private var setupCard: some View {
        let safety = store.currentSafetyAssessment
        let packText = UnitFormatter.shared.formatWeight(
            kg: store.selectedPackWeightKg,
            unit: store.units.weightUnit,
            decimals: 1
        )
        let limitText = UnitFormatter.shared.formatWeight(
            kg: safety.maxRecommendedPackWeightKg,
            unit: store.units.weightUnit,
            decimals: 1
        )

        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("PACK WEIGHT")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(palette.secondaryText)
                Spacer()
                Text(packText)
                    .font(.headline.weight(.bold))
                    .foregroundStyle(safety.exceedsOneThirdBodyWeight ? palette.warning : palette.primaryText)
            }

            Slider(
                value: Binding(
                    get: { store.selectedPackWeightKg },
                    set: { newVal in
                        store.selectedPackWeightKg = newVal
                        store.recomputePreviewPower()
                    }
                ),
                in: 0...45,
                step: 0.5
            )
            .tint(safety.exceedsOneThirdBodyWeight ? palette.warning : palette.accent)

            HStack(spacing: 8) {
                ForEach([9.07, 15.88, 20.41, 29.5], id: \.self) { kg in
                    Button {
                        store.selectedPackWeightKg = kg
                        store.recomputePreviewPower()
                    } label: {
                        Text(UnitFormatter.shared.formatWeight(kg: kg, unit: store.units.weightUnit, decimals: 0))
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 6)
                            .background(abs(store.selectedPackWeightKg - kg) < 0.4 ? palette.accent : palette.background)
                            .foregroundStyle(abs(store.selectedPackWeightKg - kg) < 0.4 ? .white : palette.primaryText)
                            .cornerRadius(8)
                    }
                }
            }

            if safety.exceedsOneThirdBodyWeight {
                HStack(spacing: 8) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .foregroundStyle(palette.warning)
                    Text("Exceeds 1/3 body weight limit (\(limitText))")
                        .font(.caption)
                        .foregroundStyle(palette.warning)
                }
            }

            Divider().overlay(palette.cardBorder)

            Text("TERRAIN")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.secondaryText)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(TerrainType.entries, id: \.name) { terrain in
                        let selected = terrain == store.selectedTerrain
                        Button {
                            store.selectedTerrain = terrain
                            store.recomputePreviewPower()
                        } label: {
                            Text(terrain.displayName)
                                .font(.caption.weight(.semibold))
                                .padding(.horizontal, 10)
                                .padding(.vertical, 7)
                                .background(selected ? palette.accent : palette.background)
                                .foregroundStyle(selected ? .white : palette.primaryText)
                                .cornerRadius(8)
                        }
                    }
                }
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(palette.cardBorder, lineWidth: 1)
        )
        .cornerRadius(14)
    }

    private var simulatorControlsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("HARDWARE SENSORS & SIMULATOR")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(palette.secondaryText)
                Spacer()
                Text(store.useSimulatedGps ? "DEMO GPS" : "LIVE CORELOCATION")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(store.useSimulatedGps ? .orange : palette.accent)
            }

            HStack(spacing: 8) {
                sensorChip(label: "GPS", active: store.hasGpsLock)
                sensorChip(label: "BARO", active: store.hasHardwareBarometer)
                sensorChip(label: "STEP", active: store.hasHardwarePedometer)
                sensorChip(label: "COMP", active: store.hasHardwareCompassHeading)
            }

            Toggle(isOn: $store.useSimulatedGps) {
                Text("Simulated Trail GPS (for Simulator testing)")
                    .font(.caption)
                    .foregroundStyle(palette.primaryText)
            }
            .tint(palette.accent)
            .disabled(store.isTracking)

            if store.useSimulatedGps {
                HStack {
                    Text("Speed")
                        .font(.caption)
                        .foregroundStyle(palette.secondaryText)
                    Slider(
                        value: Binding(
                            get: { store.simulatedSpeedMps },
                            set: { newVal in
                                store.simulatedSpeedMps = newVal
                                store.recomputePreviewPower()
                            }
                        ),
                        in: 0.4...2.4,
                        step: 0.05
                    )
                    .tint(palette.accent)
                    Text(String(format: "%.2f m/s", store.simulatedSpeedMps))
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(palette.primaryText)
                        .frame(width: 64, alignment: .trailing)
                }

                HStack {
                    Text("Grade")
                        .font(.caption)
                        .foregroundStyle(palette.secondaryText)
                    Slider(
                        value: Binding(
                            get: { store.simulatedGradePercent },
                            set: { newVal in
                                store.simulatedGradePercent = newVal
                                store.recomputePreviewPower()
                            }
                        ),
                        in: -10...20,
                        step: 0.5
                    )
                    .tint(palette.accent)
                    Text(String(format: "%+.1f%%", store.simulatedGradePercent))
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(palette.primaryText)
                        .frame(width: 64, alignment: .trailing)
                }
            }

            Toggle(isOn: $store.isHeartRateSynced) {
                Text("Simulate Synced HR Sensor (Strict HR Gating)")
                    .font(.caption)
                    .foregroundStyle(palette.primaryText)
            }
            .tint(palette.accent)
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(palette.cardBorder, lineWidth: 1)
        )
        .cornerRadius(14)
    }

    private func sensorChip(label: String, active: Bool) -> some View {
        HStack(spacing: 4) {
            Circle()
                .fill(active ? Color(red: 0.0, green: 0.90, blue: 0.46) : palette.secondaryText.opacity(0.4))
                .frame(width: 6, height: 6)
            Text(label)
                .font(.caption2.weight(.bold))
                .foregroundStyle(active ? palette.primaryText : palette.secondaryText)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
        .background(palette.background)
        .overlay(RoundedRectangle(cornerRadius: 6).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(6)
    }

    private var floatingActionBar: some View {
        HStack(spacing: 10) {
            if !store.isTracking {
                Button {
                    store.requestStartRuck()
                } label: {
                    Label("Record a Ruck", systemImage: "figure.hiking")
                        .font(.headline.weight(.bold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(palette.accent)
                        .foregroundStyle(.white)
                        .cornerRadius(16)
                        .shadow(radius: 6, y: 3)
                }
            } else {
                Button {
                    store.togglePause()
                } label: {
                    Label(store.isPaused ? "Resume" : "Pause", systemImage: store.isPaused ? "play.fill" : "pause.fill")
                        .font(.subheadline.weight(.bold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(palette.accent)
                        .foregroundStyle(.white)
                        .cornerRadius(14)
                }

                Button {
                    store.isPocketLocked = true
                } label: {
                    Image(systemName: "lock.fill")
                        .font(.subheadline.weight(.bold))
                        .padding(.horizontal, 16)
                        .padding(.vertical, 14)
                        .background(palette.cardBackground)
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
                        .foregroundStyle(palette.primaryText)
                        .cornerRadius(14)
                }

                Button {
                    store.stopAndSaveRuck()
                } label: {
                    Label("Stop", systemImage: "stop.fill")
                        .font(.subheadline.weight(.bold))
                        .padding(.horizontal, 16)
                        .padding(.vertical, 14)
                        .background(palette.danger)
                        .foregroundStyle(.white)
                        .cornerRadius(14)
                }
            }
        }
    }
}

private struct PowerArcShape: Shape {
    var progress: Double

    var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }

    func path(in rect: CGRect) -> Path {
        var path = Path()
        let radius = min(rect.width / 2 - 12, rect.height - 10)
        let center = CGPoint(x: rect.midX, y: rect.maxY - 6)
        path.addArc(
            center: center,
            radius: radius,
            startAngle: .degrees(180),
            endAngle: .degrees(180 + 180 * progress),
            clockwise: false
        )
        return path
    }
}

/// Deliberate 1.5-second press-and-hold Pocket Lock overlay to prevent accidental touches.
private struct PocketLockOverlay: View {
    let palette: RuckPalette
    let onUnlock: () -> Void

    @State private var isHolding = false
    @State private var holdProgress: Double = 0.0
    @State private var holdTimer: Timer?

    private let holdDurationSeconds: Double = 1.5

    var body: some View {
        ZStack {
            palette.background.opacity(0.96).ignoresSafeArea()

            VStack(spacing: 24) {
                Image(systemName: "lock.shield.fill")
                    .font(.system(size: 52))
                    .foregroundStyle(palette.accent)
                Text("POCKET LOCK ACTIVE")
                    .font(.headline.weight(.bold))
                    .foregroundStyle(palette.primaryText)
                Text("Press and hold for 1.5s to unlock")
                    .font(.caption)
                    .foregroundStyle(palette.secondaryText)

                ZStack(alignment: .leading) {
                    RoundedRectangle(cornerRadius: 16)
                        .fill(palette.cardBackground)
                        .overlay(
                            RoundedRectangle(cornerRadius: 16)
                                .stroke(palette.cardBorder, lineWidth: 1.5)
                        )
                        .frame(height: 58)

                    GeometryReader { geo in
                        RoundedRectangle(cornerRadius: 16)
                            .fill(palette.accent.opacity(0.45))
                            .frame(width: geo.size.width * holdProgress, height: 58)
                    }
                    .frame(height: 58)

                    Text(isHolding ? "HOLDING..." : "HOLD 1.5s TO UNLOCK")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(palette.primaryText)
                        .frame(maxWidth: .infinity)
                }
                .padding(.horizontal, 28)
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { _ in
                            if !isHolding { startHold() }
                        }
                        .onEnded { _ in
                            cancelHold()
                        }
                )
            }
        }
    }

    private func startHold() {
        isHolding = true
        holdProgress = 0.0
        let start = Date()
        holdTimer?.invalidate()
        holdTimer = Timer.scheduledTimer(withTimeInterval: 0.03, repeats: true) { timer in
            let elapsed = Date().timeIntervalSince(start)
            let p = min(1.0, elapsed / holdDurationSeconds)
            DispatchQueue.main.async {
                holdProgress = p
                if p >= 1.0 {
                    timer.invalidate()
                    holdTimer = nil
                    isHolding = false
                    let generator = UINotificationFeedbackGenerator()
                    generator.notificationOccurred(.success)
                    onUnlock()
                }
            }
        }
    }

    private func cancelHold() {
        holdTimer?.invalidate()
        holdTimer = nil
        isHolding = false
        holdProgress = 0.0
    }
}
