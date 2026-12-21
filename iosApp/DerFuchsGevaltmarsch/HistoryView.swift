import SwiftUI
import RuckCore

struct HistoryView: View {
    @EnvironmentObject private var store: RuckAppStore
    let palette: RuckPalette

    @State private var expandedGroupKeys: Set<String> = []
    @State private var selectedWorkout: Workout? = nil
    @State private var workoutToDelete: Workout? = nil
    @State private var mergeSourceWorkout: Workout? = nil

    var body: some View {
        NavigationStack {
            historyContent
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { historyToolbar }
                .sheet(item: selectedWorkoutBinding) { wrapper in
                    WorkoutDetailSheet(workout: wrapper.workout, palette: palette)
                        .environmentObject(store)
                }
                .sheet(item: pendingConflictBinding) { wrapper in
                    ConflictRectificationSheet(cluster: wrapper.cluster, palette: palette)
                        .environmentObject(store)
                }
                .sheet(item: mergeSourceBinding) { wrapper in
                    ManualMergePickerSheet(sourceWorkout: wrapper.workout, palette: palette)
                        .environmentObject(store)
                }
                .alert(
                    "Short Ruck Held",
                    isPresented: pendingShortPresentedBinding,
                    presenting: store.pendingShortCluster
                ) { cluster in
                    Button("Keep Local", role: .cancel) {
                        store.pendingShortCluster = nil
                    }
                    Button("Send Anyway") {
                        let targetId = cluster.primaryId
                        store.pendingShortCluster = nil
                        Task {
                            await store.syncWorkoutToAppleHealth(workoutId: targetId, allowShortOverride: true)
                        }
                    }
                } message: { cluster in
                    Text(shortRuckHeldMessage(for: cluster))
                }
                .alert(
                    "Delete Workout?",
                    isPresented: deletePresentedBinding,
                    presenting: workoutToDelete
                ) { workout in
                    Button("Cancel", role: .cancel) { workoutToDelete = nil }
                    Button("Delete", role: .destructive) {
                        store.deleteWorkout(id: workout.id)
                        workoutToDelete = nil
                    }
                } message: { workout in
                    Text(deleteWorkoutMessage(for: workout))
                }
        }
    }

    private var selectedWorkoutBinding: Binding<WorkoutSelection?> {
        Binding(
            get: { selectedWorkout.map(WorkoutSelection.init) },
            set: { selectedWorkout = $0?.workout }
        )
    }

    private var pendingConflictBinding: Binding<ConflictClusterSelection?> {
        Binding(
            get: { store.pendingConflictCluster.map(ConflictClusterSelection.init) },
            set: { if $0 == nil { store.pendingConflictCluster = nil } }
        )
    }

    private var mergeSourceBinding: Binding<WorkoutSelection?> {
        Binding(
            get: { mergeSourceWorkout.map(WorkoutSelection.init) },
            set: { mergeSourceWorkout = $0?.workout }
        )
    }

    private var pendingShortPresentedBinding: Binding<Bool> {
        Binding(
            get: { store.pendingShortCluster != nil },
            set: { if !$0 { store.pendingShortCluster = nil } }
        )
    }

    private var deletePresentedBinding: Binding<Bool> {
        Binding(
            get: { workoutToDelete != nil },
            set: { if !$0 { workoutToDelete = nil } }
        )
    }

    private var historyContent: some View {
        ZStack {
            palette.background.ignoresSafeArea()

            ScrollView {
                LazyVStack(spacing: 12) {
                    if let watchStatus = store.watchSyncStatusMessage {
                        watchSyncStatusBanner(watchStatus)
                    }

                    if let status = store.healthKitStatusMessage {
                        healthKitStatusBanner(status)
                    }

                    ProgressionCardView(
                        workouts: store.workouts,
                        activeProfile: store.activeProfile,
                        units: store.units,
                        palette: palette
                    )

                    ForEach(store.historyDisplayItems, id: \.stableKey) { item in
                        historyDisplayItemView(item)
                    }
                }
                .padding(16)
            }
        }
    }

    @ViewBuilder
    private func historyDisplayItemView(_ item: HistoryDisplayItem) -> some View {
        if let single = item as? HistoryDisplayItemSingle {
            workoutCard(single.workout, roleBadge: nil)
                .onTapGesture { selectedWorkout = single.workout }
                .contextMenu { workoutContextMenu(for: single.workout) }
        } else if let stack = item as? HistoryDisplayItemMergedStack {
            mergedStackView(stack)
        }
    }

    @ToolbarContentBuilder
    private var historyToolbar: some ToolbarContent {
        ToolbarItem(placement: .principal) {
            HStack(spacing: 8) {
                AppHeaderIconBadge(palette: palette, size: 26)
                Text("History")
                    .font(.headline.weight(.bold))
                    .foregroundStyle(palette.primaryText)
            }
        }

        ToolbarItemGroup(placement: .topBarTrailing) {
            if store.watchBridge.isCompanionPairedAndInstalled {
                Button {
                    store.requestWatchSync()
                } label: {
                    Image(systemName: "applewatch.radiowaves.left.and.right")
                        .foregroundStyle(store.watchBridge.isReachable ? palette.compassNorthGreen : palette.secondaryText)
                }
                .accessibilityLabel("Sync with Apple Watch")
            }

            Button {
                Task { await store.syncAllUnsentWorkoutsToAppleHealth() }
            } label: {
                if store.isSyncingHealthKit {
                    ProgressView()
                        .tint(palette.accent)
                } else {
                    Label("Sync Apple Health", systemImage: "heart.text.square")
                        .foregroundStyle(palette.accent)
                }
            }
            .disabled(store.isSyncingHealthKit)
        }
    }

    private func shortRuckHeldMessage(for cluster: OverlapCluster) -> String {
        let dist = UnitFormatter.shared.formatDistance(
            meters: cluster.primaryGpsWorkout.distanceMeters,
            unit: store.units.distanceUnit
        )
        let dur = store.formatElapsed(cluster.primaryGpsWorkout.durationSeconds)
        return "This ruck (\(dist), \(dur)) is under 2 minutes or 100 m and was held back automatically. Send it to Apple Health anyway?"
    }

    private func deleteWorkoutMessage(for workout: Workout) -> String {
        let dist = UnitFormatter.shared.formatDistance(meters: workout.distanceMeters, unit: store.units.distanceUnit)
        return "Permanently remove this \(dist) ruck from local storage?"
    }

    private func watchSyncStatusBanner(_ message: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "applewatch.radiowaves.left.and.right")
                .foregroundStyle(palette.compassNorthGreen)
            Text(message)
                .font(.caption)
                .foregroundStyle(palette.primaryText)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 4)
            Button {
                store.watchSyncStatusMessage = nil
            } label: {
                Image(systemName: "xmark.circle.fill")
                    .foregroundStyle(palette.secondaryText)
            }
        }
        .padding(10)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.compassNorthGreen.opacity(0.45), lineWidth: 1))
        .cornerRadius(12)
    }

    private func healthKitStatusBanner(_ message: String) -> some View {
        HStack(spacing: 10) {
            Image(systemName: "heart.fill")
                .foregroundStyle(palette.accent)
            Text(message)
                .font(.caption)
                .foregroundStyle(palette.primaryText)
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 4)
            Button {
                store.healthKitStatusMessage = nil
            } label: {
                Image(systemName: "xmark.circle.fill")
                    .foregroundStyle(palette.secondaryText)
            }
        }
        .padding(10)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.accent.opacity(0.45), lineWidth: 1))
        .cornerRadius(12)
    }

    @ViewBuilder
    private func workoutContextMenu(for workout: Workout) -> some View {
        Button(role: .destructive) {
            workoutToDelete = workout
        } label: {
            Label("Delete Workout", systemImage: "trash")
        }

        if store.workouts.count >= 2 {
            Button {
                mergeSourceWorkout = workout
            } label: {
                Label("⊕ Merge with Another", systemImage: "plus.circle")
            }
        }

        if !store.isTestWorkout(workout) {
            Button {
                Task { await store.syncWorkoutToAppleHealth(workoutId: workout.id) }
            } label: {
                Label("Sync to Apple Health", systemImage: "heart.fill")
            }
        }
    }

    private func mergedStackView(_ stack: HistoryDisplayItemMergedStack) -> some View {
        let isExpanded = expandedGroupKeys.contains(stack.groupKey)
        let hasNonTestMember = stack.memberWorkouts.contains { !store.isTestWorkout($0) }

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
                    HStack(spacing: 6) {
                        Text("⊕ \(stack.memberWorkouts.count) Merged \(isExpanded ? "▴" : "▾")")
                            .font(.caption2.weight(.bold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(palette.accent.opacity(0.20))
                            .foregroundStyle(palette.accent)
                            .cornerRadius(6)
                        Spacer()
                        if hasNonTestMember {
                            healthSyncBadgeButton(
                                state: stack.syncBadgeState,
                                targetWorkoutId: stack.summaryWorkout.id
                            )
                        }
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
                        .contextMenu { workoutContextMenu(for: member) }
                }
            }
        }
    }

    private func workoutCard(_ workout: Workout, roleBadge: String?) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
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
                        .lineLimit(1)
                }
                Spacer()
                if !store.isTestWorkout(workout) {
                    healthSyncBadgeButton(
                        state: store.syncBadgeState(for: workout),
                        targetWorkoutId: workout.id
                    )
                }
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

    private func healthSyncBadgeButton(
        state: HealthConnectSyncBadgeState,
        targetWorkoutId: String
    ) -> some View {
        let style = badgeStyle(for: state)
        return Button {
            Task { await store.syncWorkoutToAppleHealth(workoutId: targetWorkoutId) }
        } label: {
            HStack(spacing: 3) {
                Image(systemName: style.icon)
                    .font(.system(size: 10, weight: .bold))
                Text(style.label)
                    .font(.system(size: 10, weight: .bold))
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 3)
            .background(style.tint.opacity(0.18))
            .foregroundStyle(style.tint)
            .cornerRadius(6)
        }
        .buttonStyle(.plain)
        .disabled(store.isSyncingHealthKit)
    }

    private func badgeStyle(for state: HealthConnectSyncBadgeState) -> (icon: String, label: String, tint: Color) {
        switch state {
        case .sent:
            return ("checkmark.circle.fill", "Health", palette.compassNorthGreen)
        case .sentMerged:
            return ("checkmark.circle.badge.plus", "Merged", palette.compassNorthGreen)
        case .heldConflict:
            return ("exclamationmark.triangle.fill", "Conflict", palette.danger)
        case .heldShort:
            return ("clock.badge.exclamationmark", "Short", palette.accent)
        default:
            return ("arrow.up.heart", "Sync", palette.secondaryText)
        }
    }

    private func workoutSummaryRow(_ workout: Workout) -> some View {
        let dist = UnitFormatter.shared.formatDistance(meters: workout.distanceMeters, unit: store.units.distanceUnit)
        let elev = UnitFormatter.shared.formatElevation(meters: workout.totalElevationGainMeters, unit: store.units.elevationUnit)
        let energy = UnitFormatter.shared.formatEnergy(kcal: workout.caloriesPandolf, unit: store.units.energyUnit)
        let pace = workout.avgPaceSecPerMile > 1.0
            ? UnitFormatter.shared.formatPace(secPerMile: workout.avgPaceSecPerMile, unit: store.units.paceUnit)
            : "--"
        let avgMet = PandolfCalculator.shared.calculateAverageMet(
            totalCaloriesKcal: workout.caloriesPandolf,
            bodyWeightKg: workout.bodyWeightKg,
            durationSeconds: workout.durationSeconds,
            metCalibration: store.metCalibration
        )
        let dateStr = Self.historyDateFormatter.string(
            from: Date(timeIntervalSince1970: Double(workout.startTimeEpochMillis) / 1000.0)
        )

        return VStack(alignment: .leading, spacing: 5) {
            HStack(spacing: 6) {
                Text(dist)
                    .font(.headline.weight(.bold))
                    .foregroundStyle(palette.primaryText)
                Text("•")
                    .font(.caption)
                    .foregroundStyle(palette.secondaryText)
                Text(store.formatElapsed(workout.durationSeconds))
                    .font(.subheadline.monospacedDigit())
                    .foregroundStyle(palette.secondaryText)
                Spacer()
                Text(dateStr)
                    .font(.caption2)
                    .foregroundStyle(palette.secondaryText)
            }

            HStack(spacing: 8) {
                Text(pace)
                    .font(.caption.weight(.semibold).monospacedDigit())
                    .foregroundStyle(palette.accent)
                Text("↗ \(elev)")
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(palette.secondaryText)
                Text(energy)
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(palette.primaryText)
                if avgMet > 0.5 {
                    Text(String(format: "%.1f MET", avgMet))
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(palette.secondaryText)
                }
                Spacer()
                // Strict HR gating: show BPM & VO2 only if real HR was recorded
                if workout.avgHeartRate > 0 {
                    Text("♥ \(workout.avgHeartRate)")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(palette.danger)
                }
            }
        }
    }

    private static let historyDateFormatter: DateFormatter = {
        let df = DateFormatter()
        df.dateFormat = "MMM d, h:mm a"
        return df
    }()
}

private struct WorkoutSelection: Identifiable {
    let workout: Workout
    var id: String { workout.id }
}

private struct ConflictClusterSelection: Identifiable {
    let cluster: OverlapCluster
    var id: String { cluster.primaryId }
}

private struct ConflictRectificationSheet: View {
    @EnvironmentObject private var store: RuckAppStore
    @Environment(\.dismiss) private var dismiss
    let cluster: OverlapCluster
    let palette: RuckPalette

    @State private var chosenPackWeightKg: Double
    @State private var chosenTerrain: TerrainType

    init(cluster: OverlapCluster, palette: RuckPalette) {
        self.cluster = cluster
        self.palette = palette
        _chosenPackWeightKg = State(initialValue: cluster.primaryGpsWorkout.packWeightKg)
        _chosenTerrain = State(initialValue: cluster.primaryGpsWorkout.terrain)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Overlapping recordings disagree on pack weight or terrain. Choose the correct values to merge and send a single duplicate-free workout to Apple Health.")
                        .font(.subheadline)
                        .foregroundStyle(palette.secondaryText)

                    if cluster.conflict.packWeightMismatch {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("PACK WEIGHT")
                                .font(.caption.weight(.bold))
                                .foregroundStyle(palette.secondaryText)
                            ForEach(cluster.conflict.distinctPackWeightsKg.map(\.doubleValue), id: \.self) { kg in
                                let selected = abs(chosenPackWeightKg - kg) < 0.05
                                Button {
                                    chosenPackWeightKg = kg
                                } label: {
                                    HStack {
                                        Text(UnitFormatter.shared.formatWeight(kg: kg, unit: store.units.weightUnit, decimals: 1))
                                            .font(.subheadline.weight(.semibold))
                                        Spacer()
                                        if selected {
                                            Image(systemName: "checkmark.circle.fill")
                                        }
                                    }
                                    .padding(12)
                                    .background(selected ? palette.accent.opacity(0.20) : palette.cardBackground)
                                    .foregroundStyle(selected ? palette.accent : palette.primaryText)
                                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(selected ? palette.accent : palette.cardBorder, lineWidth: 1))
                                    .cornerRadius(10)
                                }
                            }
                        }
                    }

                    if cluster.conflict.terrainMismatch {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("TERRAIN")
                                .font(.caption.weight(.bold))
                                .foregroundStyle(palette.secondaryText)
                            ForEach(cluster.conflict.distinctTerrains, id: \.name) { terrain in
                                let selected = chosenTerrain == terrain
                                Button {
                                    chosenTerrain = terrain
                                } label: {
                                    HStack {
                                        Text(terrain.displayName)
                                            .font(.subheadline.weight(.semibold))
                                        Spacer()
                                        if selected {
                                            Image(systemName: "checkmark.circle.fill")
                                        }
                                    }
                                    .padding(12)
                                    .background(selected ? palette.accent.opacity(0.20) : palette.cardBackground)
                                    .foregroundStyle(selected ? palette.accent : palette.primaryText)
                                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(selected ? palette.accent : palette.cardBorder, lineWidth: 1))
                                    .cornerRadius(10)
                                }
                            }
                        }
                    }

                    Button {
                        let override = WorkoutMergeOverride(
                            packWeightKg: KotlinDouble(value: chosenPackWeightKg),
                            terrain: chosenTerrain
                        )
                        let targetId = cluster.primaryId
                        dismiss()
                        Task {
                            await store.syncWorkoutToAppleHealth(
                                workoutId: targetId,
                                allowShortOverride: true,
                                override: override
                            )
                        }
                    } label: {
                        Text("Merge & Send to Apple Health")
                            .font(.headline.weight(.bold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 13)
                            .background(palette.accent)
                            .foregroundStyle(.white)
                            .cornerRadius(12)
                    }
                    .padding(.top, 6)
                }
                .padding(16)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("Resolve Overlap Conflict")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
    }
}

private struct ManualMergePickerSheet: View {
    @EnvironmentObject private var store: RuckAppStore
    @Environment(\.dismiss) private var dismiss
    let sourceWorkout: Workout
    let palette: RuckPalette

    private var candidates: [Workout] {
        store.workouts.filter { $0.id != sourceWorkout.id }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    Text("Pick another workout to combine into a stacked merged group. Both original recordings remain preserved inside the stack.")
                        .font(.caption)
                        .foregroundStyle(palette.secondaryText)
                        .padding(.bottom, 4)

                    ForEach(candidates, id: \.id) { candidate in
                        Button {
                            store.mergeWorkoutsManually(firstId: sourceWorkout.id, secondId: candidate.id)
                            dismiss()
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(candidate.terrain.displayName)
                                        .font(.caption.weight(.bold))
                                        .foregroundStyle(palette.accent)
                                    Text(UnitFormatter.shared.formatDistance(meters: candidate.distanceMeters, unit: store.units.distanceUnit))
                                        .font(.headline.weight(.bold))
                                        .foregroundStyle(palette.primaryText)
                                }
                                Spacer()
                                Text(store.formatElapsed(candidate.durationSeconds))
                                    .font(.subheadline.monospacedDigit())
                                    .foregroundStyle(palette.secondaryText)
                                Image(systemName: "plus.circle.fill")
                                    .foregroundStyle(palette.accent)
                            }
                            .padding(12)
                            .background(palette.cardBackground)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))
                            .cornerRadius(12)
                        }
                    }
                }
                .padding(16)
            }
            .background(palette.background.ignoresSafeArea())
            .navigationTitle("Merge with Another")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
    }
}

private struct WorkoutDetailSheet: View {
    @EnvironmentObject private var store: RuckAppStore
    @Environment(\.dismiss) private var dismiss
    let workout: Workout
    let palette: RuckPalette

    @State private var shareItem: ShareableExportItem? = nil
    @State private var exportErrorMessage: String? = nil
    @State private var startFraction: Double = 0.0
    @State private var endFraction: Double = 1.0
    @State private var cursorFraction: Double = 0.0
    @State private var isFullScreenMap: Bool = false
    @State private var cameraSnapshot: MapCameraSnapshot? = nil

    private var validSamples: [RuckSample] {
        workout.samples.filter { abs($0.latitude) > 0.0001 || abs($0.longitude) > 0.0001 }
    }

    private var chartSamples: [RuckSample] {
        validSamples.count >= 2 ? validSamples : workout.samples
    }

    private var activeRange: ClosedRange<Int> {
        let count = max(1, chartSamples.count)
        let maxIdx = count - 1
        let lo = min(max(0, Int(round(Double(maxIdx) * startFraction))), maxIdx)
        let hi = min(max(lo, Int(round(Double(maxIdx) * endFraction))), maxIdx)
        return lo...hi
    }

    private var cursorIndex: Int {
        let count = max(1, chartSamples.count)
        let maxIdx = count - 1
        return min(max(activeRange.lowerBound, Int(round(Double(maxIdx) * cursorFraction))), activeRange.upperBound)
    }

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                palette.background.ignoresSafeArea()

                ScrollView {
                    VStack(alignment: .leading, spacing: 6) {
                        // 240 pt Route Map Card (single active Map instance rule)
                        ZStack {
                            if isFullScreenMap {
                                palette.cardBackground
                                    .overlay(
                                        Text("Full-Screen Route Map Active")
                                            .font(.caption)
                                            .foregroundStyle(palette.secondaryText)
                                    )
                            } else {
                                WorkoutDetailRouteMapView(
                                    workout: workout,
                                    palette: palette,
                                    activeRange: activeRange,
                                    cursorIndex: cursorIndex,
                                    isFullScreen: false,
                                    cameraSnapshot: $cameraSnapshot,
                                    onRequestFullScreen: { isFullScreenMap = true }
                                )
                                .environmentObject(store)
                            }
                        }
                        .frame(height: 240)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))

                        // Compact 112 pt Swift Charts: Elevation -> Cadence -> strictly HR-gated Heart Rate
                        if chartSamples.count >= 2 {
                            WorkoutProfileChartsStack(
                                samples: chartSamples,
                                activeRange: activeRange,
                                cursorIndex: cursorIndex,
                                elevationUnit: store.units.elevationUnit,
                                palette: palette
                            )
                        }

                        if chartSamples.indices.contains(cursorIndex) {
                            scrubbedCursorSummary(chartSamples[cursorIndex])
                                .padding(.top, 2)
                        }

                        // Summary & Biomechanics 3-Column Stats Grid (mirrors Android WorkoutDetailScreen)
                        summaryStatsCard
                            .padding(.top, 4)

                        // Post-Workout Insights Card (Sweat, VO2 Feedback, Karvonen HR Zone, Corrected MET, Recovery)
                        postWorkoutInsightsCard
                            .padding(.top, 4)

                        // Mile / km Splits Card
                        if !workout.splits.isEmpty {
                            splitsCard
                                .padding(.top, 4)
                        }

                        // Native iOS Share Sheet Export Card (GPX, KML, CSV, JSON via RuckCore)
                        exportShareCard
                            .padding(.top, 4)

                        // Generous clearance behind the floating Route Time Scrubber
                        Spacer().frame(height: chartSamples.count >= 2 ? 176 : 28)
                    }
                    .padding(.horizontal, 12)
                    .padding(.top, 8)
                }

                if chartSamples.count >= 2 {
                    FloatingRouteTimeScrubber(
                        samples: chartSamples,
                        totalDurationSeconds: workout.durationSeconds,
                        totalDistanceMeters: workout.distanceMeters,
                        distanceUnit: store.units.distanceUnit,
                        palette: palette,
                        startFraction: $startFraction,
                        endFraction: $endFraction,
                        cursorFraction: $cursorFraction
                    )
                    .padding(.horizontal, 12)
                    .padding(.bottom, 10)
                }
            }
            .navigationTitle("Workout Details")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
            .fullScreenCover(isPresented: $isFullScreenMap) {
                WorkoutDetailRouteMapView(
                    workout: workout,
                    palette: palette,
                    activeRange: activeRange,
                    cursorIndex: cursorIndex,
                    isFullScreen: true,
                    cameraSnapshot: $cameraSnapshot,
                    onRequestExitFullScreen: { isFullScreenMap = false }
                )
                .environmentObject(store)
                .ignoresSafeArea()
            }
            .sheet(item: $shareItem) { item in
                ActivityShareSheet(items: [item.url])
                    .presentationDetents([.medium, .large])
            }
        }
    }

    private var effectiveWorkoutCalibration: CorrectedMetCalibration {
        store.activeProfile.correctedMetCalibration(
            referenceEpochMillis: workout.startTimeEpochMillis,
            bodyWeightKgOverride: KotlinDouble(value: workout.bodyWeightKg),
            bodyFatPercentOverride: nil,
            muscleMassPercentOverride: nil
        )
    }

    private var effectiveWorkoutRestingHr: Int32? {
        if let stored = workout.extraMetric(key: MetricKeys.shared.RESTING_HR_BPM)?.doubleValue {
            let rounded = Int32(stored.rounded())
            if rounded >= 35 && rounded <= 110 { return rounded }
        }
        return store.activeProfile.restingHeartRateBpm?.int32Value
    }

    private var hasRealHeartRate: Bool {
        workout.avgHeartRate > 0 || workout.samples.contains { $0.heartRate > 0 }
    }

    private var effectiveAgeAtWorkout: Int32? {
        store.activeProfile.ageYearsOrNull(referenceEpochMillis: workout.startTimeEpochMillis)?.int32Value
    }

    private var effectiveVo2Max: Double {
        guard hasRealHeartRate else { return 0.0 }
        let age = effectiveAgeAtWorkout ?? Vo2MaxCalculator.shared.DEFAULT_AGE_YEARS
        let rhr = effectiveWorkoutRestingHr ?? Vo2MaxCalculator.shared.DEFAULT_RESTING_HR
        let computed = Vo2MaxCalculator.shared.estimateFromWorkout(
            workout: workout,
            ageYears: age,
            restingHeartRate: rhr,
            metCalibration: effectiveWorkoutCalibration
        )
        return computed > 0 ? computed : workout.estimatedVo2Max
    }

    private var summaryStatsCard: some View {
        let cal = effectiveWorkoutCalibration
        let avgMet = PandolfCalculator.shared.calculateAverageMet(
            totalCaloriesKcal: workout.caloriesPandolf,
            bodyWeightKg: workout.bodyWeightKg,
            durationSeconds: workout.durationSeconds,
            metCalibration: cal
        )
        let metLabel = cal.isCorrected ? "Corr. MET" : "Avg MET"
        let paceStr = workout.avgPaceSecPerMile > 1.0
            ? UnitFormatter.shared.formatPace(secPerMile: workout.avgPaceSecPerMile, unit: store.units.paceUnit)
            : "--:--"
        let totalSteps = workout.effectiveTotalSteps()
        let avgCadence = workout.effectiveAvgCadenceSpm()
        let avgStride = workout.effectiveAvgStrideLengthMeters()
        let avgWatts = workout.extraMetric(key: MetricKeys.shared.AVG_POWER_WATTS)?.doubleValue
        let maxWatts = workout.extraMetric(key: MetricKeys.shared.MAX_POWER_WATTS)?.doubleValue
        let gpsFom = workout.extraMetric(key: MetricKeys.shared.GPS_AVG_FOM_METERS)?.doubleValue
        let vo2Feedback = Vo2MaxCalculator.shared.buildFeedback(
            vo2Max: effectiveVo2Max,
            ageYears: effectiveAgeAtWorkout.map { KotlinInt(int: $0) },
            gender: store.activeProfile.gender,
            restingHeartRate: effectiveWorkoutRestingHr.map { KotlinInt(int: $0) }
        )

        return VStack(spacing: 10) {
            HStack {
                statCell("Distance", UnitFormatter.shared.formatDistance(meters: workout.distanceMeters, unit: store.units.distanceUnit))
                statCell("Duration", store.formatElapsed(workout.durationSeconds))
                statCell("Avg Pace", paceStr)
            }

            HStack {
                statCell("Pack Load", UnitFormatter.shared.formatWeight(kg: workout.packWeightKg, unit: store.units.weightUnit, decimals: 1))
                statCell("Elev Gain", UnitFormatter.shared.formatElevation(meters: workout.totalElevationGainMeters, unit: store.units.elevationUnit))
                statCell("Pandolf", UnitFormatter.shared.formatEnergy(kcal: workout.caloriesPandolf, unit: store.units.energyUnit))
            }

            if hasRealHeartRate {
                HStack {
                    statCell("HR Energy", workout.caloriesHeartRate > 0 ? UnitFormatter.shared.formatEnergy(kcal: workout.caloriesHeartRate, unit: store.units.energyUnit) : "--")
                    statCell(metLabel, String(format: "%.1f MET", avgMet))
                    statCell("Terrain", String(format: "%@ (%.1fx)", workout.terrain.displayName, workout.terrain.pandolfFactor))
                }
                HStack {
                    statCell("Avg HR", workout.avgHeartRate > 0 ? "\(workout.avgHeartRate) bpm" : "--", tint: palette.danger)
                    statCell("Max HR", workout.maxHeartRate > 0 ? "\(workout.maxHeartRate) bpm" : "--", tint: palette.danger)
                    statCell("Est. VO2 Max", effectiveVo2Max > 0 ? String(format: "%.1f (%@)", effectiveVo2Max, vo2Feedback.tier) : "--")
                }
            } else {
                HStack {
                    statCell(metLabel, String(format: "%.1f MET", avgMet))
                    statCell("Terrain", String(format: "%@ (%.1fx)", workout.terrain.displayName, workout.terrain.pandolfFactor))
                    statCell(
                        "Body Wt",
                        UnitFormatter.shared.formatWeight(kg: workout.bodyWeightKg, unit: store.units.weightUnit, decimals: 1)
                    )
                }
            }

            HStack {
                statCell("Steps", UnitFormatter.shared.formatSteps(steps: totalSteps))
                statCell("Avg Cadence", UnitFormatter.shared.formatCadence(cadenceSpm: avgCadence))
                statCell("Avg Stride", UnitFormatter.shared.formatStrideLength(strideMeters: avgStride, elevationUnit: store.units.elevationUnit))
            }

            if avgWatts != nil || maxWatts != nil || gpsFom != nil {
                HStack {
                    statCell("Avg Power", (avgWatts ?? 0) > 1.0 ? store.formatPower(avgWatts!) : "--")
                    statCell("Max Power", (maxWatts ?? 0) > 1.0 ? store.formatPower(maxWatts!) : "--")
                    statCell("GPS FOM", (gpsFom ?? 0) > 0.1 ? String(format: "±%.1f m", gpsFom!) : "--")
                }
            }
        }
        .padding(12)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(12)
    }

    private func statCell(_ title: String, _ value: String, tint: Color? = nil) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title.uppercased())
                .font(.system(size: 8.5, weight: .bold))
                .foregroundStyle(palette.secondaryText)
                .lineLimit(1)
            Text(value)
                .font(.caption.weight(.bold).monospacedDigit())
                .foregroundStyle(tint ?? palette.primaryText)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var postWorkoutInsightsCard: some View {
        let cal = effectiveWorkoutCalibration
        let sweatText = UnitFormatter.shared.formatFluid(ml: workout.sweatLossMl, unit: store.units.fluidUnit)
        let rehydrationNote = UnitFormatter.shared.formatRehydrationRecommendation(
            sweatLossMl: workout.sweatLossMl,
            unit: store.units.fluidUnit
        )
        let ageYears = effectiveAgeAtWorkout ?? Vo2MaxCalculator.shared.DEFAULT_AGE_YEARS
        let effectiveRecoveryHours = PostWorkoutInsightsCalculator.shared.estimateRecoveryTimeHours(
            durationSeconds: workout.durationSeconds,
            bodyWeightKg: workout.bodyWeightKg,
            packWeightKg: workout.packWeightKg,
            avgHeartRate: hasRealHeartRate ? workout.avgHeartRate : 0,
            userAge: ageYears,
            restingHeartRate: effectiveWorkoutRestingHr.map { KotlinInt(int: $0) }
        )
        let vo2Feedback = Vo2MaxCalculator.shared.buildFeedback(
            vo2Max: effectiveVo2Max,
            ageYears: effectiveAgeAtWorkout.map { KotlinInt(int: $0) },
            gender: store.activeProfile.gender,
            restingHeartRate: effectiveWorkoutRestingHr.map { KotlinInt(int: $0) }
        )
        let hrZone = hasRealHeartRate && workout.avgHeartRate > 0
            ? Vo2MaxCalculator.shared.heartRateZoneLabel(
                avgHeartRate: workout.avgHeartRate,
                ageYears: ageYears,
                restingHeartRate: effectiveWorkoutRestingHr.map { KotlinInt(int: $0) }
            )
            : nil

        return VStack(alignment: .leading, spacing: 8) {
            Text("POST-WORKOUT INSIGHTS")
                .font(.caption2.weight(.black))
                .foregroundStyle(palette.secondaryText)

            VStack(alignment: .leading, spacing: 2) {
                Text("💧 Est. Sweat Loss: \(sweatText)")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(palette.primaryText)
                Text(rehydrationNote)
                    .font(.caption)
                    .foregroundStyle(palette.secondaryText)
                    .fixedSize(horizontal: false, vertical: true)
            }

            if hasRealHeartRate && effectiveVo2Max > 0.0 {
                VStack(alignment: .leading, spacing: 2) {
                    Text(String(format: "🫁 Est. VO2 Max: %.1f mL/kg/min (%@)", effectiveVo2Max, vo2Feedback.tier))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(palette.primaryText)
                    Text(vo2Feedback.summary)
                        .font(.caption)
                        .foregroundStyle(palette.secondaryText)
                        .fixedSize(horizontal: false, vertical: true)
                    if let hint = vo2Feedback.nextTierHint {
                        Text(hint)
                            .font(.caption2.weight(.medium))
                            .foregroundStyle(palette.accent)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    if let hrZone {
                        Text("❤️ Avg Effort: \(hrZone)")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(palette.danger)
                    }
                }
            }

            if cal.isCorrected {
                Text(
                    String(
                        format: "⚡ Corrected MET (%@): 1 MET = %.2f mL/kg/min (%.2f× std)",
                        cal.equationName,
                        cal.rmrVo2MlKgMin,
                        cal.metMultiplierVsStandard
                    )
                )
                .font(.caption.weight(.medium))
                .foregroundStyle(palette.accent)
                .fixedSize(horizontal: false, vertical: true)
            }

            Text(String(format: "🔋 Est. Recovery Time: %.0f Hours", max(1.0, effectiveRecoveryHours)))
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(palette.primaryText)
        }
        .padding(12)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(12)
    }

    private var splitsCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("SPLITS")
                .font(.caption2.weight(.black))
                .foregroundStyle(palette.secondaryText)

            ForEach(workout.splits, id: \.index) { split in
                let paceText = UnitFormatter.shared.formatPaceValue(
                    secPerMile: split.unit == "km"
                        ? split.avgPaceSecPerUnit * (UnitFormatter.shared.METERS_PER_MILE / UnitFormatter.shared.METERS_PER_KM)
                        : split.avgPaceSecPerUnit,
                    unit: store.units.paceUnit
                )
                let elevText = UnitFormatter.shared.formatElevation(
                    meters: split.elevationGainMeters,
                    unit: store.units.elevationUnit
                )
                HStack(spacing: 8) {
                    Text("#\(split.index)")
                        .font(.caption.weight(.black).monospacedDigit())
                        .foregroundStyle(palette.accent)
                        .frame(width: 28, alignment: .leading)
                    Text(paceText)
                        .font(.caption.weight(.bold).monospacedDigit())
                        .foregroundStyle(palette.primaryText)
                    Spacer()
                    Text("↗ \(elevText)")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(palette.secondaryText)
                    Text(String(format: "%+.1f%%", split.avgGradePercent))
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(palette.secondaryText)
                        .frame(width: 44, alignment: .trailing)
                    if split.avgHeartRate > 0 {
                        Text("♥ \(split.avgHeartRate)")
                            .font(.caption2.weight(.bold).monospacedDigit())
                            .foregroundStyle(palette.danger)
                            .frame(width: 42, alignment: .trailing)
                    }
                }
                .padding(.vertical, 3)
            }
        }
        .padding(12)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(12)
    }

    private var exportShareCard: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("EXPORT & SHARE")
                    .font(.caption2.weight(.black))
                    .foregroundStyle(palette.secondaryText)
                Spacer()
                Text("Native iOS Share Sheet")
                    .font(.caption2)
                    .foregroundStyle(palette.secondaryText)
            }

            HStack(spacing: 8) {
                ForEach(WorkoutExportFormat.allCases) { format in
                    Button {
                        exportAndShare(format: format)
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: format.systemIcon)
                                .font(.system(size: 14, weight: .bold))
                            Text(format.rawValue)
                                .font(.caption2.weight(.black))
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(palette.background)
                        .foregroundStyle(palette.accent)
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(palette.accent.opacity(0.45), lineWidth: 1)
                        )
                        .cornerRadius(10)
                    }
                    .buttonStyle(.plain)
                }
            }

            if let exportErrorMessage {
                Text(exportErrorMessage)
                    .font(.caption2)
                    .foregroundStyle(palette.danger)
            }
        }
        .padding(12)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(12)
    }

    private func exportAndShare(format: WorkoutExportFormat) {
        exportErrorMessage = nil
        if let fileUrl = WorkoutChartSeriesBuilder.writeExportFile(workout: workout, format: format) {
            shareItem = ShareableExportItem(format: format, url: fileUrl)
        } else {
            exportErrorMessage = "Could not create \(format.rawValue) export file."
        }
    }

    private func scrubbedCursorSummary(_ sample: RuckSample) -> some View {
        let elev = UnitFormatter.shared.formatElevation(meters: sample.elevationMeters, unit: store.units.elevationUnit)
        let pace = sample.paceSecPerMile > 10
            ? UnitFormatter.shared.formatPace(secPerMile: sample.paceSecPerMile, unit: store.units.paceUnit)
            : "--"
        return HStack(spacing: 12) {
            Text("POINT")
                .font(.caption2.weight(.black))
                .foregroundStyle(palette.accent)
            Text(pace)
                .font(.caption.weight(.bold).monospacedDigit())
                .foregroundStyle(palette.primaryText)
            Text(elev)
                .font(.caption.weight(.semibold))
                .foregroundStyle(palette.secondaryText)
            if sample.cadenceSpm > 0 {
                Text("\(Int(sample.cadenceSpm.rounded())) spm")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(palette.secondaryText)
            }
            Spacer()
            if sample.heartRate > 0 {
                Text("♥ \(sample.heartRate)")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(palette.danger)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(10)
    }

    private func detailRow(_ label: String, _ value: String) -> some View {
        HStack {
            Text(label)
                .font(.subheadline)
                .foregroundStyle(palette.secondaryText)
            Spacer()
            Text(value)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(palette.primaryText)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(palette.cardBackground)
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(10)
    }
}
