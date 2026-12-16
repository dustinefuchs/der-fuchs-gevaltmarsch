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

                        ForEach(store.historyDisplayItems, id: \.stableKey) { item in
                            if let single = item as? HistoryDisplayItemSingle {
                                workoutCard(single.workout, roleBadge: nil)
                                    .onTapGesture { selectedWorkout = single.workout }
                                    .contextMenu { workoutContextMenu(for: single.workout) }
                            } else if let stack = item as? HistoryDisplayItemMergedStack {
                                mergedStackView(stack)
                            }
                        }
                    }
                    .padding(16)
                }
            }
            .navigationTitle("History")
            .toolbar {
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
            .sheet(item: Binding(
                get: { selectedWorkout.map(WorkoutSelection.init) },
                set: { selectedWorkout = $0?.workout }
            )) { wrapper in
                WorkoutDetailSheet(workout: wrapper.workout, palette: palette)
                    .environmentObject(store)
            }
            .sheet(item: Binding(
                get: { store.pendingConflictCluster.map(ConflictClusterSelection.init) },
                set: { if $0 == nil { store.pendingConflictCluster = nil } }
            )) { wrapper in
                ConflictRectificationSheet(cluster: wrapper.cluster, palette: palette)
                    .environmentObject(store)
            }
            .sheet(item: Binding(
                get: { mergeSourceWorkout.map(WorkoutSelection.init) },
                set: { mergeSourceWorkout = $0?.workout }
            )) { wrapper in
                ManualMergePickerSheet(sourceWorkout: wrapper.workout, palette: palette)
                    .environmentObject(store)
            }
            .alert(
                "Short Ruck Held",
                isPresented: Binding(
                    get: { store.pendingShortCluster != nil },
                    set: { if !$0 { store.pendingShortCluster = nil } }
                ),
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
                let dist = UnitFormatter.shared.formatDistance(
                    meters: cluster.primaryGpsWorkout.distanceMeters,
                    unit: store.units.distanceUnit
                )
                let dur = store.formatElapsed(cluster.primaryGpsWorkout.durationSeconds)
                Text("This ruck (\(dist), \(dur)) is under 2 minutes or 100 m and was held back automatically. Send it to Apple Health anyway?")
            }
            .alert(
                "Delete Workout?",
                isPresented: Binding(
                    get: { workoutToDelete != nil },
                    set: { if !$0 { workoutToDelete = nil } }
                ),
                presenting: workoutToDelete
            ) { workout in
                Button("Cancel", role: .cancel) { workoutToDelete = nil }
                Button("Delete", role: .destructive) {
                    store.deleteWorkout(id: workout.id)
                    workoutToDelete = nil
                }
            } message: { workout in
                let dist = UnitFormatter.shared.formatDistance(meters: workout.distanceMeters, unit: store.units.distanceUnit)
                Text("Permanently remove this \(dist) ruck from local storage?")
            }
        }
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

    @State private var gpxByteCount: Int? = nil
    @State private var startFraction: Double = 0.0
    @State private var endFraction: Double = 1.0
    @State private var cursorFraction: Double = 0.0
    @State private var isFullScreenMap: Bool = false
    @State private var cameraSnapshot: MapCameraSnapshot? = nil

    private var validSamples: [RuckSample] {
        workout.samples.filter { abs($0.latitude) > 0.0001 || abs($0.longitude) > 0.0001 }
    }

    private var activeRange: ClosedRange<Int> {
        let count = max(1, validSamples.count)
        let maxIdx = count - 1
        let lo = min(max(0, Int(round(Double(maxIdx) * startFraction))), maxIdx)
        let hi = min(max(lo, Int(round(Double(maxIdx) * endFraction))), maxIdx)
        return lo...hi
    }

    private var cursorIndex: Int {
        let count = max(1, validSamples.count)
        let maxIdx = count - 1
        return min(max(activeRange.lowerBound, Int(round(Double(maxIdx) * cursorFraction))), activeRange.upperBound)
    }

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                palette.background.ignoresSafeArea()

                ScrollView {
                    VStack(alignment: .leading, spacing: 10) {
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
                        .clipShape(RoundedRectangle(cornerRadius: 14))
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.cardBorder, lineWidth: 1))

                        if validSamples.indices.contains(cursorIndex) {
                            scrubbedCursorSummary(validSamples[cursorIndex])
                        }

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

                        // Generous clearance behind the floating Route Time Scrubber
                        Spacer().frame(height: validSamples.count >= 2 ? 168 : 24)
                    }
                    .padding(14)
                }

                if validSamples.count >= 2 {
                    FloatingRouteTimeScrubber(
                        samples: validSamples,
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
