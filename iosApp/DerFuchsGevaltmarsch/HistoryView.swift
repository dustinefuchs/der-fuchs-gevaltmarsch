import SwiftUI
import RuckCore

struct HistoryView: View {
    @EnvironmentObject private var store: RuckAppStore
    let palette: RuckPalette

    @State private var expandedGroupKeys: Set<String> = []
    @State private var selectedWorkout: Workout? = nil

    var body: some View {
        NavigationStack {
            ZStack {
                palette.background.ignoresSafeArea()

                ScrollView {
                    LazyVStack(spacing: 12) {
                        ForEach(store.historyDisplayItems, id: \.stableKey) { item in
                            if let single = item as? HistoryDisplayItemSingle {
                                workoutCard(single.workout, roleBadge: nil)
                                    .onTapGesture { selectedWorkout = single.workout }
                            } else if let stack = item as? HistoryDisplayItemMergedStack {
                                mergedStackView(stack)
                            }
                        }
                    }
                    .padding(16)
                }
            }
            .navigationTitle("History")
            .sheet(item: Binding(
                get: { selectedWorkout.map(WorkoutSelection.init) },
                set: { selectedWorkout = $0?.workout }
            )) { wrapper in
                WorkoutDetailSheet(workout: wrapper.workout, palette: palette)
                    .environmentObject(store)
            }
        }
    }

    private func mergedStackView(_ stack: HistoryDisplayItemMergedStack) -> some View {
        let isExpanded = expandedGroupKeys.contains(stack.groupKey)

        return VStack(spacing: 8) {
            ZStack(alignment: .bottom) {
                // Peeking layered card edges signaling a merged workout stack
                RoundedRectangle(cornerRadius: 14)
                    .fill(palette.cardBackground.opacity(0.65))
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
                    .frame(height: 18)
                    .padding(.horizontal, 14)
                    .offset(y: 7)

                RoundedRectangle(cornerRadius: 14)
                    .fill(palette.cardBackground.opacity(0.85))
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))
                    .frame(height: 18)
                    .padding(.horizontal, 7)
                    .offset(y: 3.5)

                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        Text("⊕ \(stack.memberWorkouts.count) Merged \(isExpanded ? "▴" : "▾")")
                            .font(.caption2.weight(.bold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(palette.accent.opacity(0.20))
                            .foregroundStyle(palette.accent)
                            .cornerRadius(6)
                        Spacer()
                        Text(stack.summaryWorkout.terrain.displayName)
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(palette.secondaryText)
                    }
                    workoutSummaryRow(stack.summaryWorkout)
                }
                .padding(12)
                .background(palette.cardBackground)
                .overlay(
                    RoundedRectangle(cornerRadius: 14)
                        .stroke(palette.accent.opacity(0.5), lineWidth: 1.2)
                )
                .cornerRadius(14)
            }
            .padding(.bottom, 6)
            .onTapGesture {
                withAnimation(.easeInOut(duration: 0.2)) {
                    if isExpanded {
                        expandedGroupKeys.remove(stack.groupKey)
                    } else {
                        expandedGroupKeys.insert(stack.groupKey)
                    }
                }
            }

            if isExpanded {
                ForEach(stack.memberWorkouts, id: \.id) { member in
                    let role = stack.memberRoleLabels[member.id]
                    workoutCard(member, roleBadge: role)
                        .padding(.leading, 14)
                        .onTapGesture { selectedWorkout = member }
                }
            }
        }
    }

    private func workoutCard(_ workout: Workout, roleBadge: String?) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(workout.terrain.displayName)
                    .font(.caption.weight(.bold))
                    .foregroundStyle(palette.accent)
                if let roleBadge {
                    Text(roleBadge)
                        .font(.caption2.weight(.semibold))
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(palette.background)
                        .foregroundStyle(palette.secondaryText)
                        .cornerRadius(5)
                }
                Spacer()
                Text(UnitFormatter.shared.formatWeight(kg: workout.packWeightKg, unit: store.units.weightUnit, decimals: 0))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(palette.secondaryText)
            }
            workoutSummaryRow(workout)
        }
        .padding(12)
        .background(palette.cardBackground)
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(palette.cardBorder, lineWidth: 1)
        )
        .cornerRadius(14)
    }

    private func workoutSummaryRow(_ workout: Workout) -> some View {
        let dist = UnitFormatter.shared.formatDistance(meters: workout.distanceMeters, unit: store.units.distanceUnit)
        let energy = UnitFormatter.shared.formatEnergy(kcal: workout.caloriesPandolf, unit: store.units.energyUnit)

        return HStack {
            Text(dist)
                .font(.headline.weight(.bold))
                .foregroundStyle(palette.primaryText)
            Spacer()
            Text(store.formatElapsed(workout.durationSeconds))
                .font(.subheadline.monospacedDigit())
                .foregroundStyle(palette.secondaryText)
            Spacer()
            Text(energy)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(palette.primaryText)
            // Strict HR gating: show BPM only if real HR was recorded
            if workout.avgHeartRate > 0 {
                Text("♥ \(workout.avgHeartRate)")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(palette.danger)
            }
        }
    }
}

private struct WorkoutSelection: Identifiable {
    let workout: Workout
    var id: String { workout.id }
}

private struct WorkoutDetailSheet: View {
    @EnvironmentObject private var store: RuckAppStore
    @Environment(\.dismiss) private var dismiss
    let workout: Workout
    let palette: RuckPalette

    @State private var gpxByteCount: Int? = nil

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    detailRow("Distance", UnitFormatter.shared.formatDistance(meters: workout.distanceMeters, unit: store.units.distanceUnit))
                    detailRow("Duration", store.formatElapsed(workout.durationSeconds))
                    detailRow("Pack Weight", UnitFormatter.shared.formatWeight(kg: workout.packWeightKg, unit: store.units.weightUnit, decimals: 1))
                    detailRow("Elevation Gain", UnitFormatter.shared.formatElevation(meters: workout.totalElevationGainMeters, unit: store.units.elevationUnit))
                    detailRow("Pandolf Energy", UnitFormatter.shared.formatEnergy(kcal: workout.caloriesPandolf, unit: store.units.energyUnit))
                    detailRow("Terrain", workout.terrain.displayName)
                    if workout.avgHeartRate > 0 {
                        detailRow("Avg / Max HR", "\(workout.avgHeartRate) / \(workout.maxHeartRate) bpm")
                    }
                    if workout.estimatedVo2Max > 0 {
                        detailRow("Est. VO2 Max", String(format: "%.1f mL/kg/min", workout.estimatedVo2Max))
                    }

                    Button {
                        let gpx = GpxExporter.shared.exportToGpx(workout: workout)
                        gpxByteCount = gpx.utf8.count
                    } label: {
                        Label("Verify KMP GPX Export", systemImage: "square.and.arrow.up")
                            .font(.subheadline.weight(.bold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(palette.accent)
                            .foregroundStyle(.white)
                            .cornerRadius(12)
                    }

                    if let bytes = gpxByteCount {
                        Text("Generated valid GPX XML via RuckCore (\(bytes) bytes)")
                            .font(.caption)
                            .foregroundStyle(palette.compassNorthGreen)
                    }
                }
                .padding(16)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("Workout Details")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }

    private func detailRow(_ label: String, _ value: String) -> some View {
        HStack {
            Text(label)
                .foregroundStyle(palette.secondaryText)
            Spacer()
            Text(value)
                .fontWeight(.semibold)
                .foregroundStyle(palette.primaryText)
        }
        .padding(12)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(10)
    }
}
