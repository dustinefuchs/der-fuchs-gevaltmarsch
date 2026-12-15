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
