import SwiftUI
import UniformTypeIdentifiers
import RuckCore

struct ProfileSettingsView: View {
    @EnvironmentObject private var store: RuckAppStore
    let palette: RuckPalette

    @State private var shareFileItem: SettingsExportItem? = nil
    @State private var isImportingBackup: Bool = false
    @State private var backupStatusMessage: String? = nil

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    nightModeCard
                    trackingPreferencesCard
                    unitsCard
                    biometricsCard
                    appleHealthCard
                    appleWatchSyncCard
                    backupAndExportCard
                    legalAndDisclaimersCard
                    diagnosticsCard
                }
                .padding(16)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    HStack(spacing: 8) {
                        FoxAndGearHeaderIcon(palette: palette, size: 28)
                        Text("Settings")
                            .font(.headline.weight(.bold))
                            .foregroundStyle(palette.primaryText)
                    }
                }
            }
            .sheet(item: $shareFileItem) { item in
                ActivityShareSheet(items: [item.url])
                    .presentationDetents([.medium, .large])
            }
            .fileImporter(
                isPresented: $isImportingBackup,
                allowedContentTypes: [.json],
                allowsMultipleSelection: false
            ) { result in
                switch result {
                case .success(let urls):
                    guard let url = urls.first else { return }
                    do {
                        backupStatusMessage = try store.importFullBackup(from: url)
                    } catch {
                        backupStatusMessage = "Import failed: \(error.localizedDescription)"
                    }
                case .failure(let error):
                    backupStatusMessage = "Import cancelled: \(error.localizedDescription)"
                }
            }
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

    private var trackingPreferencesCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("TRACKING")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.secondaryText)

            Toggle(isOn: Binding(
                get: { store.profileState.isAutoPauseEnabled },
                set: { store.setAutoPauseEnabled($0) }
            )) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Auto-Pause Ruck")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.primaryText)
                    Text(
                        store.profileState.isAutoPauseEnabled
                            ? "ON (Default) — Auto-pauses when stopped or GPS stalls; resumes automatically when moving."
                            : "OFF — Ruck continues recording until manually paused or stopped."
                    )
                    .font(.caption2)
                    .foregroundStyle(palette.secondaryText)
                }
            }
            .tint(palette.accent)

            Divider().overlay(palette.cardBorder)

            Toggle(isOn: Binding(
                get: { store.profileState.isDemTerrainSlopeEnabled },
                set: { store.setDemTerrainSlopeEnabled($0) }
            )) {
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text("Terrain DEM Slope (DTED)")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(palette.primaryText)
                        Text("EXPERIMENTAL")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundStyle(palette.isRedNightVision ? palette.accent : .orange)
                    }
                    Text(
                        store.profileState.isDemTerrainSlopeEnabled
                            ? "ON (Experimental) — Uses cached open-source DTED/DEM elevation tiles along your direction of travel for faster Power Meter slope response, falling back automatically to barometer/GPS slope when offline or on bridges. Note: DEM mode is phone-only and not implemented on watches at this time."
                            : "OFF (Default) — Uses barometer and GPS altitude slope estimation only (no terrain elevation tile fetches). Experimental phone-only feature — not implemented on watches at this time."
                    )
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
                        .padding(.vertical, 9)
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
                        .padding(.vertical, 9)
                        .background(!store.isImperialPowerDisplay ? palette.accent : palette.background)
                        .foregroundStyle(!store.isImperialPowerDisplay ? .white : palette.primaryText)
                        .cornerRadius(10)
                }
            }

            // Granular per-unit overrides matching Android SettingsScreen
            VStack(spacing: 6) {
                unitPickerRow(
                    label: "Distance",
                    options: [("Miles", store.units.distanceUnit == .miles), ("Kilometers", store.units.distanceUnit == .kilometers)]
                ) { idx in
                    let dist: DistanceUnit = idx == 0 ? .miles : .kilometers
                    let pace: PaceUnit = idx == 0 ? .minPerMile : .minPerKm
                    store.updateUnitPreferences { u in
                        u.doCopy(distanceUnit: dist, paceUnit: pace, weightUnit: u.weightUnit, elevationUnit: u.elevationUnit, energyUnit: u.energyUnit, fluidUnit: u.fluidUnit)
                    }
                }
                unitPickerRow(
                    label: "Weight",
                    options: [("lb", store.units.weightUnit == .pounds), ("kg", store.units.weightUnit == .kilograms)]
                ) { idx in
                    let wt: WeightUnit = idx == 0 ? .pounds : .kilograms
                    store.updateUnitPreferences { u in
                        u.doCopy(distanceUnit: u.distanceUnit, paceUnit: u.paceUnit, weightUnit: wt, elevationUnit: u.elevationUnit, energyUnit: u.energyUnit, fluidUnit: u.fluidUnit)
                    }
                }
                unitPickerRow(
                    label: "Elevation",
                    options: [("ft", store.units.elevationUnit == .feet), ("m", store.units.elevationUnit == .meters)]
                ) { idx in
                    let el: ElevationUnit = idx == 0 ? .feet : .meters
                    store.updateUnitPreferences { u in
                        u.doCopy(distanceUnit: u.distanceUnit, paceUnit: u.paceUnit, weightUnit: u.weightUnit, elevationUnit: el, energyUnit: u.energyUnit, fluidUnit: u.fluidUnit)
                    }
                }
                unitPickerRow(
                    label: "Energy",
                    options: [("kcal", store.units.energyUnit == .kilocalories), ("kJ", store.units.energyUnit == .kilojoules)]
                ) { idx in
                    let en: EnergyUnit = idx == 0 ? .kilocalories : .kilojoules
                    store.updateUnitPreferences { u in
                        u.doCopy(distanceUnit: u.distanceUnit, paceUnit: u.paceUnit, weightUnit: u.weightUnit, elevationUnit: u.elevationUnit, energyUnit: en, fluidUnit: u.fluidUnit)
                    }
                }
                unitPickerRow(
                    label: "Fluid",
                    options: [("fl oz", store.units.fluidUnit == .fluidOunces), ("mL", store.units.fluidUnit == .milliliters)]
                ) { idx in
                    let fl: FluidUnit = idx == 0 ? .fluidOunces : .milliliters
                    store.updateUnitPreferences { u in
                        u.doCopy(distanceUnit: u.distanceUnit, paceUnit: u.paceUnit, weightUnit: u.weightUnit, elevationUnit: u.elevationUnit, energyUnit: u.energyUnit, fluidUnit: fl)
                    }
                }
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private func unitPickerRow(
        label: String,
        options: [(String, Bool)],
        onSelect: @escaping (Int) -> Void
    ) -> some View {
        HStack {
            Text(label)
                .font(.caption.weight(.semibold))
                .foregroundStyle(palette.secondaryText)
            Spacer()
            HStack(spacing: 4) {
                ForEach(options.indices, id: \.self) { idx in
                    let (title, isSelected) = options[idx]
                    Button {
                        onSelect(idx)
                    } label: {
                        Text(title)
                            .font(.caption2.weight(.bold))
                            .padding(.horizontal, 9)
                            .padding(.vertical, 5)
                            .background(isSelected ? palette.accent : palette.background)
                            .foregroundStyle(isSelected ? .white : palette.primaryText)
                            .cornerRadius(7)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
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
        let heightStr: String = {
            if store.units.elevationUnit == .feet {
                let totalIn = Int((profile.userHeightCm / 2.54).rounded())
                return "\(totalIn / 12)' \(totalIn % 12)\" (\(Int(profile.userHeightCm.rounded())) cm)"
            }
            return "\(Int(profile.userHeightCm.rounded())) cm"
        }()
        let currentAge = profile.effectiveAgeYears(
            referenceEpochMillis: PlatformSupportKt.currentTimeMillis(),
            defaultAge: Vo2MaxCalculator.shared.DEFAULT_AGE_YEARS
        )

        return VStack(alignment: .leading, spacing: 12) {
            Text("PROFILE & BIOMETRICS")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.secondaryText)

            // Body Weight
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Body Weight")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.secondaryText)
                    Spacer()
                    Text(bodyWeightStr)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(palette.primaryText)
                }
                Slider(
                    value: Binding(
                        get: { profile.userBodyWeightKg },
                        set: { store.updateBodyWeightKg($0) }
                    ),
                    in: 45...140,
                    step: 0.5
                )
                .tint(palette.accent)
                Text("1/3 Body Weight Pack Guideline: \(maxPackStr)")
                    .font(.caption2)
                    .foregroundStyle(palette.secondaryText)
            }

            // Height
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("Height")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.secondaryText)
                    Spacer()
                    Text(heightStr)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(palette.primaryText)
                }
                Slider(
                    value: Binding(
                        get: { profile.userHeightCm },
                        set: { store.updateProfileBiometrics(heightCm: $0) }
                    ),
                    in: 140...215,
                    step: 1.0
                )
                .tint(palette.accent)
            }

            // Gender & Birth Year (for VO2 Max norms, Keytel HR & Corrected MET)
            HStack(spacing: 8) {
                ForEach(ProfileGender.entries, id: \.name) { gender in
                    let selected = profile.gender == gender
                    Button {
                        store.updateProfileBiometrics(gender: gender)
                    } label: {
                        Text(gender.displayName)
                            .font(.caption2.weight(.bold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 7)
                            .background(selected ? palette.accent : palette.background)
                            .foregroundStyle(selected ? .white : palette.primaryText)
                            .cornerRadius(8)
                    }
                    .buttonStyle(.plain)
                }
            }

            HStack {
                Text("Age (VO2 & HRmax)")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(palette.secondaryText)
                Spacer()
                Stepper("\(currentAge) yrs", value: Binding(
                    get: { Int(currentAge) },
                    set: { newAge in
                        let cal = Calendar.current
                        let yr = cal.component(.year, from: Date()) - max(14, min(90, newAge))
                        store.updateProfileBiometrics(updateBirthDate: true, birthDateIso: String(format: "%04d-06-15", yr))
                    }
                ), in: 14...90)
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.primaryText)
            }

            Divider().overlay(palette.cardBorder)

            // Resting Heart Rate (Karvonen %HRR HR Zones, VO2 Max & Recovery)
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Resting Heart Rate")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(palette.secondaryText)
                    Text("Feeds Karvonen %HRR zones, VO2 Max & recovery")
                        .font(.system(size: 10))
                        .foregroundStyle(palette.secondaryText.opacity(0.8))
                }
                Spacer()
                if let rhr = profile.restingHeartRateBpm?.int32Value {
                    Stepper("\(rhr) bpm", value: Binding(
                        get: { Int(rhr) },
                        set: { store.updateProfileBiometrics(updateRestingHeartRate: true, restingHeartRateBpm: Int32($0)) }
                    ), in: 35...110)
                    .font(.caption.weight(.bold))
                    .foregroundStyle(palette.primaryText)
                } else {
                    Button("Set RHR") {
                        store.updateProfileBiometrics(updateRestingHeartRate: true, restingHeartRateBpm: 58)
                    }
                    .font(.caption2.weight(.bold))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(palette.background)
                    .overlay(RoundedRectangle(cornerRadius: 7).stroke(palette.cardBorder, lineWidth: 1))
                    .foregroundStyle(palette.accent)
                    .cornerRadius(7)
                }
            }

            // Optional Body Fat % & Muscle/Lean % (Müller Corrected MET + Progression Row 4)
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    Text("BODY FAT %")
                        .font(.system(size: 9, weight: .bold))
                        .foregroundStyle(palette.secondaryText)
                    if let bf = profile.bodyFatPercent?.doubleValue {
                        HStack(spacing: 4) {
                            Button("-") {
                                store.updateProfileBiometrics(
                                    updateBodyComposition: true,
                                    bodyFatPercent: max(4.0, bf - 0.5),
                                    muscleMassPercent: profile.muscleMassPercent?.doubleValue
                                )
                            }
                            .buttonStyle(.plain)
                            .padding(.horizontal, 6)
                            .background(palette.background)
                            .cornerRadius(5)

                            Text(String(format: "%.1f%%", bf))
                                .font(.caption.weight(.bold).monospacedDigit())
                                .foregroundStyle(palette.primaryText)
                                .frame(maxWidth: .infinity)

                            Button("+") {
                                store.updateProfileBiometrics(
                                    updateBodyComposition: true,
                                    bodyFatPercent: min(55.0, bf + 0.5),
                                    muscleMassPercent: profile.muscleMassPercent?.doubleValue
                                )
                            }
                            .buttonStyle(.plain)
                            .padding(.horizontal, 6)
                            .background(palette.background)
                            .cornerRadius(5)
                        }
                    } else {
                        Button("Set BF %") {
                            store.updateProfileBiometrics(
                                updateBodyComposition: true,
                                bodyFatPercent: 18.0,
                                muscleMassPercent: profile.muscleMassPercent?.doubleValue
                            )
                        }
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(palette.accent)
                    }
                }
                .padding(8)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.background.opacity(0.65))
                .cornerRadius(8)

                VStack(alignment: .leading, spacing: 3) {
                    Text("MUSCLE / LEAN %")
                        .font(.system(size: 9, weight: .bold))
                        .foregroundStyle(palette.secondaryText)
                    if let mm = profile.muscleMassPercent?.doubleValue {
                        HStack(spacing: 4) {
                            Button("-") {
                                store.updateProfileBiometrics(
                                    updateBodyComposition: true,
                                    bodyFatPercent: profile.bodyFatPercent?.doubleValue,
                                    muscleMassPercent: max(25.0, mm - 0.5)
                                )
                            }
                            .buttonStyle(.plain)
                            .padding(.horizontal, 6)
                            .background(palette.background)
                            .cornerRadius(5)

                            Text(String(format: "%.1f%%", mm))
                                .font(.caption.weight(.bold).monospacedDigit())
                                .foregroundStyle(palette.primaryText)
                                .frame(maxWidth: .infinity)

                            Button("+") {
                                store.updateProfileBiometrics(
                                    updateBodyComposition: true,
                                    bodyFatPercent: profile.bodyFatPercent?.doubleValue,
                                    muscleMassPercent: min(90.0, mm + 0.5)
                                )
                            }
                            .buttonStyle(.plain)
                            .padding(.horizontal, 6)
                            .background(palette.background)
                            .cornerRadius(5)
                        }
                    } else {
                        Button("Set Lean %") {
                            store.updateProfileBiometrics(
                                updateBodyComposition: true,
                                bodyFatPercent: profile.bodyFatPercent?.doubleValue,
                                muscleMassPercent: 78.0
                            )
                        }
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(palette.accent)
                    }
                }
                .padding(8)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(palette.background.opacity(0.65))
                .cornerRadius(8)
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
                    Text(
                        String(
                            format: "%@ • 1 MET = %.2f mL/kg/min",
                            store.metCalibration.equationName,
                            store.metCalibration.rmrVo2MlKgMin
                        )
                    )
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

            Text("Reads Resting HR, Body Composition & existing step windows to prevent double-counting. Writes routes, Pandolf active/basal calories, METs, overlap-free steps & strictly HR-gated heart rate / VO2 Max.")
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

    private var backupAndExportCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Label("FULL BACKUP & DATA EXPORT", systemImage: "externaldrive.badge.icloud")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.secondaryText)

            Text("Cross-platform lossless JSON backups share the exact Android schema (`FullBackupExporterImporter`) so workouts, biometrics & settings transfer cleanly between Android and iOS.")
                .font(.caption2)
                .foregroundStyle(palette.secondaryText)

            HStack(spacing: 8) {
                Button {
                    if let url = store.exportFullBackupFile() {
                        shareFileItem = SettingsExportItem(url: url)
                        backupStatusMessage = "Prepared full JSON backup (\(store.workouts.count) rucks)."
                    } else {
                        backupStatusMessage = "Failed to generate JSON backup."
                    }
                } label: {
                    Label("Export JSON", systemImage: "square.and.arrow.up")
                        .font(.caption.weight(.bold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 9)
                        .background(palette.accent)
                        .foregroundStyle(.white)
                        .cornerRadius(10)
                }

                Button {
                    isImportingBackup = true
                } label: {
                    Label("Import JSON", systemImage: "square.and.arrow.down")
                        .font(.caption.weight(.bold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 9)
                        .background(palette.background)
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                        .foregroundStyle(palette.primaryText)
                        .cornerRadius(10)
                }
            }

            Button {
                if let url = store.exportAllWorkoutsCsvFile() {
                    shareFileItem = SettingsExportItem(url: url)
                    backupStatusMessage = "Prepared CSV summary for \(store.workouts.count) rucks."
                } else {
                    backupStatusMessage = "Failed to generate CSV summary."
                }
            } label: {
                Label("Export All Rucks Summary (CSV)", systemImage: "tablecells")
                    .font(.caption.weight(.semibold))
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 9)
                    .background(palette.background)
                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    .foregroundStyle(palette.primaryText)
                    .cornerRadius(10)
            }

            if let backupStatusMessage {
                Text(backupStatusMessage)
                    .font(.caption)
                    .foregroundStyle(palette.accent)
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private var legalAndDisclaimersCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("LEGAL, PRIVACY & SAFETY DISCLAIMERS")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.secondaryText)

            Text(
                store.profileState.hasAcceptedCurrentLegalAgreement
                    ? "Software License Agreement (\(LegalDocuments.shared.CURRENT_AGREEMENT_LABEL)) & Safety Disclaimer accepted. Review any document below at any time."
                    : "Review the Software License Agreement (EULA), Privacy Policy, Health & Navigation Safety Disclaimer, and Open-Source Licenses."
            )
            .font(.caption2)
            .foregroundStyle(palette.secondaryText)
            .fixedSize(horizontal: false, vertical: true)

            HStack(spacing: 8) {
                legalNavButton(title: "Safety Disclaimer", docId: .safetyDisclaimer)
                legalNavButton(title: "License (EULA)", docId: .termsOfUse)
            }

            HStack(spacing: 8) {
                legalNavButton(title: "Privacy Policy", docId: .privacyPolicy)
                legalNavButton(title: "Open Licenses", docId: .thirdPartyAttributions)
            }
        }
        .padding(14)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(14)
    }

    private func legalNavButton(title: String, docId: LegalDocumentId) -> some View {
        NavigationLink {
            LegalDocumentsView(
                palette: palette,
                initialDocument: docId,
                acceptedVersion: store.profileState.legalAgreementAcceptedVersion,
                acceptedAtEpochMillis: store.profileState.legalAgreementAcceptedAtEpochMillis
            )
        } label: {
            Text(title)
                .font(.caption.weight(.semibold))
                .frame(maxWidth: .infinity)
                .padding(.vertical, 9)
                .background(palette.background)
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                .foregroundStyle(palette.primaryText)
                .cornerRadius(10)
        }
    }

    private var diagnosticsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("SAMPLE & TEST DATA")
                .font(.caption.weight(.bold))
                .foregroundStyle(palette.secondaryText)

            #if DEBUG
            Toggle(isOn: $store.useSimulatedGps) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Simulated Trail GPS (Debug Only)")
                        .font(.subheadline)
                        .foregroundStyle(palette.primaryText)
                    Text("OFF uses real CoreLocation GPS, CLHeading, Barometer & Pedometer")
                        .font(.caption2)
                        .foregroundStyle(palette.secondaryText)
                }
            }
            .tint(palette.accent)
            .disabled(store.isTracking)
            #endif

            Button {
                store.reloadSampleWorkouts()
            } label: {
                Label("Reload Sample Rucks (\(TestRuckDataGenerator.shared.SAMPLE_COUNT))", systemImage: "arrow.clockwise")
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

private struct SettingsExportItem: Identifiable {
    let url: URL
    var id: String { url.absoluteString }
}
