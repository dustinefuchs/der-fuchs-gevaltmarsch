import SwiftUI
import RuckCore

struct ProfileSettingsView: View {
    @EnvironmentObject private var store: RuckAppStore
    let palette: RuckPalette

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    nightModeCard
                    unitsCard
                    biometricsCard
                    appleHealthCard
                    appleWatchSyncCard
                    diagnosticsCard
                }
                .padding(16)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("Profile & Settings")
        }
    }

    private var nightModeCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("DISPLAY & NIGHT VISION")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.secondaryText)

            HStack(spacing: 8) {
                ForEach(NightModePreference.entries, id: \.name) { mode in
                    let selected = mode == store.profileState.nightMode
                    Button {
                        store.setNightMode(mode)
                    } label: {
                        Text(mode.shortLabel)
                            .font(.caption.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 8)
                            .background(selected ? palette.accent : palette.background)
                            .foregroundStyle(selected ? .white : palette.primaryText)
                            .cornerRadius(8)
                    }
                }
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private var unitsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("UNITS (\(store.units.summary()))")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.secondaryText)

            HStack(spacing: 10) {
                Button {
                    store.setImperialPreset()
                } label: {
                    Text("Imperial (mi / lb / hp)")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(store.isImperialPowerDisplay ? palette.accent : palette.background)
                        .foregroundStyle(store.isImperialPowerDisplay ? .white : palette.primaryText)
                        .cornerRadius(10)
                }

                Button {
                    store.setMetricPreset()
                } label: {
                    Text("Metric (km / kg / W)")
                        .font(.caption.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(!store.isImperialPowerDisplay ? palette.accent : palette.background)
                        .foregroundStyle(!store.isImperialPowerDisplay ? .white : palette.primaryText)
                        .cornerRadius(10)
                }
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private var biometricsCard: some View {
        let profile = store.activeProfile
        let bodyWeightStr = UnitFormatter.shared.formatWeight(
            kg: profile.userBodyWeightKg,
            unit: store.units.weightUnit,
            decimals: 1
        )
        let maxPackStr = UnitFormatter.shared.formatWeight(
            kg: store.currentSafetyAssessment.maxRecommendedPackWeightKg,
            unit: store.units.weightUnit,
            decimals: 1
        )

        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("BODY WEIGHT")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(palette.secondaryText)
                Spacer()
                Text(bodyWeightStr)
                    .font(.headline.weight(.bold))
                    .foregroundStyle(palette.primaryText)
            }

            Slider(
                value: Binding(
                    get: { profile.userBodyWeightKg },
                    set: { store.updateBodyWeightKg($0) }
                ),
                in: 45...140,
                step: 1.0
            )
            .tint(palette.accent)

            Text("1/3 Body Weight Pack Guideline: \(maxPackStr)")
                .font(.caption)
                .foregroundStyle(palette.secondaryText)

            if profile.restingHeartRateBpm != nil || profile.bodyFatPercent != nil || profile.muscleMassPercent != nil {
                HStack(spacing: 12) {
                    if let rhr = profile.restingHeartRateBpm?.int32Value {
                        biometricPill(label: "RHR", value: "\(rhr) bpm")
                    }
                    if let bf = profile.bodyFatPercent?.doubleValue {
                        biometricPill(label: "Body Fat", value: String(format: "%.1f%%", bf))
                    }
                    if let mm = profile.muscleMassPercent?.doubleValue {
                        biometricPill(label: "Lean", value: String(format: "%.1f%%", mm))
                    }
                }
            }

            Toggle(
                isOn: Binding(
                    get: { profile.useCorrectedMet },
                    set: { store.toggleCorrectedMet($0) }
                )
            ) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Corrected MET (Müller / Mifflin-St Jeor)")
                        .font(.subheadline)
                        .foregroundStyle(palette.primaryText)
                    Text(store.metCalibration.equationName)
                        .font(.caption2)
                        .foregroundStyle(palette.secondaryText)
                }
            }
            .tint(palette.accent)
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private func biometricPill(label: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label.uppercased())
                .font(.system(size: 9, weight: .bold))
                .foregroundStyle(palette.secondaryText)
            Text(value)
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.primaryText)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 5)
        .background(palette.background)
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(8)
    }

    private var appleHealthCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Label("APPLE HEALTH (HEALTHKIT)", systemImage: "heart.fill")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(palette.secondaryText)
                Spacer()
                if store.isSyncingHealthKit {
                    ProgressView()
                        .tint(palette.accent)
                } else {
                    Text(store.healthKitManager.isAvailable ? "Ready" : "Unavailable")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(
                            store.healthKitManager.isAvailable ? palette.compassNorthGreen : palette.secondaryText
                        )
                }
            }

            Text("Reads Resting HR, Body Composition & existing step windows to prevent double-counting. Writes routes, Pandolf active/basal calories, overlap-free steps & strictly HR-gated heart rate / VO2 Max.")
                .font(.caption2)
                .foregroundStyle(palette.secondaryText)

            Toggle(isOn: $store.autoSyncToHealthKit) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Auto-Sync Completed Rucks")
                        .font(.subheadline)
                        .foregroundStyle(palette.primaryText)
                    Text("Automatically merges overlapping Phone+Watch rucks; holds short (<2m/<100m) & conflicting rucks for review")
                        .font(.caption2)
                        .foregroundStyle(palette.secondaryText)
                }
            }
            .tint(palette.accent)

            HStack(spacing: 10) {
                Button {
                    Task { await store.syncBiometricsFromAppleHealth() }
                } label: {
                    Label("Sync Biometrics", systemImage: "person.badge.heart")
                        .font(.caption.weight(.bold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(palette.accent)
                        .foregroundStyle(.white)
                        .cornerRadius(10)
                }
                .disabled(store.isSyncingHealthKit || !store.healthKitManager.isAvailable)

                Button {
                    Task { await store.syncAllUnsentWorkoutsToAppleHealth() }
                } label: {
                    Label("Sync Rucks", systemImage: "arrow.up.heart")
                        .font(.caption.weight(.bold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(palette.background)
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                        .foregroundStyle(palette.primaryText)
                        .cornerRadius(10)
                }
                .disabled(store.isSyncingHealthKit || !store.healthKitManager.isAvailable)
            }

            if let status = store.healthKitStatusMessage {
                Text(status)
                    .font(.caption)
                    .foregroundStyle(palette.accent)
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private var appleWatchSyncCard: some View {
        let statusLabel: String = {
            if store.watchBridge.isReachable {
                return "Connected"
            } else if store.watchBridge.isCompanionPairedAndInstalled {
                return "Paired (Standby)"
            } else if store.watchBridge.isPaired {
                return "Watch App Not Installed"
            } else if store.watchBridge.isSupported {
                return "Waiting for Watch"
            } else {
                return "Unavailable"
            }
        }()
        let statusTint: Color = {
            if store.watchBridge.isReachable {
                return palette.compassNorthGreen
            } else if store.watchBridge.isCompanionPairedAndInstalled {
                return palette.accent
            } else {
                return palette.secondaryText
            }
        }()

        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Label("APPLE WATCH LIVE SYNC", systemImage: "applewatch")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(palette.secondaryText)
                Spacer()
                Text(statusLabel)
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(statusTint)
            }

            Text("Streams live optical Watch Heart Rate to iPhone, keeps profiles, units, pack weight & night mode in sync, and transfers completed Watch rucks automatically for overlap-free Apple Health merging.")
                .font(.caption2)
                .foregroundStyle(palette.secondaryText)

            if store.isWatchHeartRateActive {
                HStack(spacing: 6) {
                    Image(systemName: "heart.fill")
                        .foregroundStyle(palette.danger)
                    Text("Live Watch HR: \(store.liveHeartRateBpm) bpm")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(palette.primaryText)
                }
            }

            Button {
                store.requestWatchSync()
            } label: {
                Label("Sync with Apple Watch", systemImage: "arrow.triangle.2.circlepath")
                    .font(.caption.weight(.bold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(palette.background)
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    .foregroundStyle(palette.primaryText)
                    .cornerRadius(10)
            }
            .disabled(!store.watchBridge.isSupported)

            if let msg = store.watchSyncStatusMessage ?? store.watchBridge.lastSyncEventSummary {
                Text(msg)
                    .font(.caption)
                    .foregroundStyle(palette.accent)
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private var diagnosticsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("SENSORS & TEST DATA")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.secondaryText)

            Toggle(isOn: $store.useSimulatedGps) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Simulated Trail GPS (Demo Mode)")
                        .font(.subheadline)
                        .foregroundStyle(palette.primaryText)
                    Text("OFF uses real CoreLocation GPS, CLHeading, Barometer & Pedometer")
                        .font(.caption2)
                        .foregroundStyle(palette.secondaryText)
                }
            }
            .tint(palette.accent)
            .disabled(store.isTracking)

            Button {
                store.reloadSampleWorkouts()
            } label: {
                Label("Reload KMP Sample Rucks (\(TestRuckDataGenerator.shared.SAMPLE_COUNT))", systemImage: "arrow.clockwise")
                    .font(.subheadline.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(palette.background)
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    .foregroundStyle(palette.primaryText)
                    .cornerRadius(10)
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }
}
