import SwiftUI
import RuckCore

@main
struct DerFuchsWatchApp: App {
    @StateObject private var store = WatchRuckStore()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            TabView {
                WatchCompassHudView()
                    .environmentObject(store)
                WatchMapView()
                    .environmentObject(store)
                WatchRuckSetupView()
                    .environmentObject(store)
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

/// Perimeter Compass HUD — keeps 'N' (largest cardinal letter) bright green (#00E676)
/// in ALL themes, including Red Night Vision, for instant tactical orientation.
struct WatchCompassHudView: View {
    @EnvironmentObject private var store: WatchRuckStore

    private let compassNorthGreen = Color(red: 0.0, green: 0.902, blue: 0.463)

    var body: some View {
        let bg = store.isRedNightVision ? Color(red: 0.03, green: 0.0, blue: 0.0) : Color.black
        let primary = store.isRedNightVision ? Color(red: 1.0, green: 0.28, blue: 0.24) : Color.white
        let secondary = store.isRedNightVision ? Color(red: 0.78, green: 0.22, blue: 0.20) : Color.gray
        let accent = store.isRedNightVision ? Color(red: 0.95, green: 0.18, blue: 0.16) : Color.orange
        let ringColor = compassNorthGreen.opacity(0.45)

        let distStr = UnitFormatter.shared.formatDistance(
            meters: store.distanceMeters,
            unit: store.units.distanceUnit
        )

        ZStack {
            bg.ignoresSafeArea()

            // Outer perimeter compass ring rotating opposite live heading
            GeometryReader { geo in
                let size = min(geo.size.width, geo.size.height)
                let radius = (size / 2) - 10
                ZStack {
                    Circle()
                        .stroke(ringColor, lineWidth: 2)
                        .frame(width: size - 4, height: size - 4)

                    cardinalLabel("N", angleDeg: 0, radius: radius, color: compassNorthGreen, fontSize: 15, weight: .black)
                    cardinalLabel("E", angleDeg: 90, radius: radius, color: secondary, fontSize: 11, weight: .bold)
                    cardinalLabel("S", angleDeg: 180, radius: radius, color: secondary, fontSize: 11, weight: .bold)
                    cardinalLabel("W", angleDeg: 270, radius: radius, color: secondary, fontSize: 11, weight: .bold)
                }
                .frame(width: geo.size.width, height: geo.size.height)
                .rotationEffect(.degrees(-store.headingDegrees))
            }

            // Center tactical telemetry
            VStack(spacing: 2) {
                HStack(spacing: 4) {
                    Text("\(Int(store.headingDegrees.rounded()) % 360)°")
                        .font(.system(size: 11, weight: .bold, design: .monospaced))
                        .foregroundStyle(compassNorthGreen)
                    Text("•")
                        .font(.system(size: 9))
                        .foregroundStyle(secondary)
                    Text(store.gpsStatusLabel)
                        .font(.system(size: 9, weight: .bold, design: .monospaced))
                        .foregroundStyle(store.hasGpsLock ? compassNorthGreen : accent)
                }

                Text(store.formatElapsed(store.elapsedSeconds))
                    .font(.system(size: 21, weight: .heavy, design: .rounded))
                    .foregroundStyle(primary)

                Text(distStr)
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(secondary)

                Text(store.formatPower(store.liveWatts))
                    .font(.system(size: 12, weight: .bold, design: .rounded))
                    .foregroundStyle(accent)

                if store.isHeartRateSynced {
                    Text("♥ \(store.liveHeartRateBpm)")
                        .font(.system(size: 11, weight: .bold))
                        .foregroundStyle(Color.red)
                }

                HStack(spacing: 8) {
                    if !store.isTracking {
                        Button("Start") {
                            store.requestStart()
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(accent)
                        .font(.caption2.weight(.bold))
                    } else {
                        Button(store.isPaused ? "▶" : "❚❚") {
                            store.togglePause()
                        }
                        .buttonStyle(.bordered)
                        .font(.caption2)

                        Button("■") {
                            store.stop()
                        }
                        .buttonStyle(.borderedProminent)
                        .tint(.red)
                        .font(.caption2)
                    }
                }
                .padding(.top, 2)
            }
        }
        .focusable()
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
    }

    private func cardinalLabel(
        _ letter: String,
        angleDeg: Double,
        radius: CGFloat,
        color: Color,
        fontSize: CGFloat,
        weight: Font.Weight
    ) -> some View {
        let rad = (angleDeg - 90.0) * .pi / 180.0
        let x = cos(rad) * radius
        let y = sin(rad) * radius
        return Text(letter)
            .font(.system(size: fontSize, weight: weight, design: .rounded))
            .foregroundStyle(color)
            .rotationEffect(.degrees(store.headingDegrees))
            .offset(x: x, y: y)
    }
}

struct WatchRuckSetupView: View {
    @EnvironmentObject private var store: WatchRuckStore

    var body: some View {
        let packText = UnitFormatter.shared.formatWeight(
            kg: store.packWeightKg,
            unit: store.units.weightUnit,
            decimals: 1
        )
        let safety = store.safetyAssessment

        ScrollView {
            VStack(spacing: 10) {
                Text("Ruck Setup")
                    .font(.headline)

                HStack {
                    Button("-") {
                        store.packWeightKg = max(0.0, store.packWeightKg - 2.0)
                        store.recomputePower()
                    }
                    .buttonStyle(.bordered)

                    Text(packText)
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(safety.exceedsOneThirdBodyWeight ? .orange : .primary)
                        .frame(maxWidth: .infinity)

                    Button("+") {
                        store.packWeightKg = min(45.0, store.packWeightKg + 2.0)
                        store.recomputePower()
                    }
                    .buttonStyle(.bordered)
                }

                if safety.exceedsOneThirdBodyWeight {
                    Text("⚠ > 1/3 Body Weight")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(.orange)
                }

                Picker("Terrain", selection: Binding(
                    get: { store.terrain.name },
                    set: { newName in
                        if let match = TerrainType.entries.first(where: { $0.name == newName }) {
                            store.terrain = match
                            store.recomputePower()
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

                HStack(spacing: 6) {
                    Text(store.sensorManager.hasLocationPermission ? "GPS ✓" : "GPS ?")
                        .foregroundStyle(store.sensorManager.hasLocationPermission ? .green : .orange)
                    Text(store.sensorManager.hasMotionPermission ? "Motion ✓" : "Motion ?")
                        .foregroundStyle(store.sensorManager.hasMotionPermission ? .green : .secondary)
                    if store.sensorManager.isWorkoutSessionRunning {
                        Text("HK ✓")
                            .foregroundStyle(.green)
                    }
                }
                .font(.caption2.weight(.semibold))

                if store.savedWatchWorkoutCount > 0 {
                    Text("Saved on Watch: \(store.savedWatchWorkoutCount)")
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
            }
            .padding(.horizontal, 6)
        }
    }
}
