import SwiftUI
import MapKit
import CoreLocation
import RuckCore

/// Interactive Workout Details Route Map showing dimmed ghosted full route + bright speed-heatmap
/// active slice, start/end pins, scrubbed cursor marker, Satellite|Topo toggle, and Full-Screen mode.
struct WorkoutDetailRouteMapView: View {
    @EnvironmentObject private var store: RuckAppStore
    let workout: Workout
    let palette: RuckPalette
    let activeRange: ClosedRange<Int>
    let cursorIndex: Int
    let isFullScreen: Bool
    @Binding var cameraSnapshot: MapCameraSnapshot?
    var onRequestFullScreen: (() -> Void)? = nil
    var onRequestExitFullScreen: (() -> Void)? = nil

    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var mapHeadingDegrees: Double = 0.0
    @State private var cameraDistanceMeters: Double = 1200.0
    @State private var didInitCamera = false

    private var validSamples: [RuckSample] {
        workout.samples.filter { abs($0.latitude) > 0.0001 || abs($0.longitude) > 0.0001 }
    }

    private var mapStyle: MapStyle {
        if store.mapType == .satellite {
            return .imagery(elevation: .realistic)
        } else {
            return .standard(elevation: .realistic, emphasis: .automatic, pointsOfInterest: .excludingAll)
        }
    }

    var body: some View {
        let samples = validSamples
        let built = RouteSegmentBuilder.buildSegments(
            samples: samples,
            activeRange: activeRange,
            isRedNightVision: palette.isRedNightVision
        )

        ZStack {
            if samples.count >= 2 {
                Map(position: $cameraPosition) {
                    // Render dimmed ghosted segments first, then bright active window on top
                    ForEach(built.segments.filter(\.isDimmed)) { seg in
                        MapPolyline(coordinates: seg.coordinates)
                            .stroke(seg.color, style: StrokeStyle(lineWidth: 4, lineCap: .round, lineJoin: .round))
                    }
                    ForEach(built.segments.filter { !$0.isDimmed }) { seg in
                        MapPolyline(coordinates: seg.coordinates)
                            .stroke(seg.color, style: StrokeStyle(lineWidth: 5.5, lineCap: .round, lineJoin: .round))
                    }

                    if let start = samples.first {
                        Annotation("Start", coordinate: CLLocationCoordinate2D(latitude: start.latitude, longitude: start.longitude)) {
                            Circle()
                                .fill(palette.compassNorthGreen)
                                .overlay(Circle().stroke(.white, lineWidth: 1.5))
                                .frame(width: 12, height: 12)
                        }
                    }
                    if let end = samples.last {
                        Annotation("Finish", coordinate: CLLocationCoordinate2D(latitude: end.latitude, longitude: end.longitude)) {
                            Circle()
                                .fill(palette.danger)
                                .overlay(Circle().stroke(.white, lineWidth: 1.5))
                                .frame(width: 12, height: 12)
                        }
                    }

                    // Active scrubbed cursor marker
                    let clampedIdx = min(max(0, cursorIndex), samples.count - 1)
                    let cursorSample = samples[clampedIdx]
                    Annotation("", coordinate: CLLocationCoordinate2D(latitude: cursorSample.latitude, longitude: cursorSample.longitude)) {
                        FoxMarkerBadge(isCameraLocked: true, size: isFullScreen ? 32 : 26)
                    }
                }
                .mapStyle(mapStyle)
                .mapControls {}
                .onMapCameraChange(frequency: .continuous) { ctx in
                    mapHeadingDegrees = ctx.camera.heading
                    cameraDistanceMeters = ctx.camera.distance
                    cameraSnapshot = MapCameraSnapshot(
                        center: ctx.camera.centerCoordinate,
                        distanceMeters: ctx.camera.distance,
                        headingDegrees: ctx.camera.heading
                    )
                }
                .overlay(
                    palette.isRedNightVision
                        ? Color(red: 0.35, green: 0.0, blue: 0.0).opacity(0.30).allowsHitTesting(false)
                        : Color.clear.allowsHitTesting(false)
                )
            } else {
                palette.cardBackground
                    .overlay(
                        VStack(spacing: 6) {
                            Image(systemName: "map")
                                .font(.title2)
                                .foregroundStyle(palette.secondaryText)
                            Text("No GPS Track Recorded")
                                .font(.caption)
                                .foregroundStyle(palette.secondaryText)
                        }
                    )
            }

            // Map chrome overlays
            VStack {
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 8) {
                        if isFullScreen {
                            Button {
                                onRequestExitFullScreen?()
                            } label: {
                                Text("✕ Exit")
                                    .font(.caption.weight(.bold))
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 7)
                                    .background(palette.cardBackground.opacity(0.92))
                                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                                    .foregroundStyle(palette.primaryText)
                                    .cornerRadius(10)
                            }
                        } else {
                            Button {
                                onRequestFullScreen?()
                            } label: {
                                Text("⛶ Full")
                                    .font(.caption.weight(.bold))
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(palette.cardBackground.opacity(0.92))
                                    .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                                    .foregroundStyle(palette.primaryText)
                                    .cornerRadius(10)
                            }
                            CompactNorthBadge(mapHeadingDegrees: mapHeadingDegrees, palette: palette)
                        }
                    }

                    Spacer()

                    MapTypeTogglePill(selected: store.mapType, palette: palette) { newType in
                        store.setMapType(newType)
                    }
                }
                .padding(.horizontal, 10)
                .padding(.top, isFullScreen ? 56 : 10)

                Spacer()

                if isFullScreen && samples.count >= 2 {
                    SpeedKeyAndScaleBar(
                        palette: palette,
                        minSpeedMps: built.minSpeedMps,
                        maxSpeedMps: built.maxSpeedMps,
                        cameraDistanceMeters: cameraDistanceMeters,
                        isImperial: store.isImperialPowerDisplay
                    )
                    .padding(.horizontal, 14)
                    .padding(.bottom, 16)
                }
            }
        }
        .onAppear {
            guard !didInitCamera else { return }
            didInitCamera = true
            if let snap = cameraSnapshot ?? RouteSegmentBuilder.boundingSnapshot(for: samples) {
                cameraSnapshot = snap
                cameraDistanceMeters = snap.distanceMeters
                mapHeadingDegrees = snap.headingDegrees
                cameraPosition = .camera(
                    MapCamera(
                        centerCoordinate: snap.center,
                        distance: snap.distanceMeters,
                        heading: snap.headingDegrees,
                        pitch: 0
                    )
                )
            }
        }
    }
}

/// Compact floating Route Time Scrubber with Sliding Timeframe Box, external color-matched scales
/// (cumulative Distance Progress Bar on top in selected units mi/km + Elapsed Time Scale on bottom),
/// active timeframe + map distance inside the bar, and permanent static ↺ reset button on the right.
struct FloatingRouteTimeScrubber: View {
    let samples: [RuckSample]
    let totalDurationSeconds: Int64
    let totalDistanceMeters: Double
    let distanceUnit: DistanceUnit
    let palette: RuckPalette

    @Binding var startFraction: Double
    @Binding var endFraction: Double
    @Binding var cursorFraction: Double

    private let minWindowFraction: Double = 0.08
    @State private var dragStartStartFrac: Double? = nil
    @State private var dragStartEndFrac: Double? = nil

    private var isCropped: Bool {
        startFraction > 0.005 || endFraction < 0.995
    }

    private var distanceAccent: Color {
        palette.isRedNightVision
            ? Color(red: 1.0, green: 0.45, blue: 0.35)
            : Color(red: 0.16, green: 0.76, blue: 0.96)
    }

    private var timeAccent: Color {
        palette.isRedNightVision
            ? palette.accent
            : Color(red: 0.98, green: 0.62, blue: 0.18)
    }

    var body: some View {
        let windowSec = Int64(Double(max(1, totalDurationSeconds)) * max(0.0, endFraction - startFraction))
        let windowDistMeters = sliceDistanceMeters()
        let windowDistText = UnitFormatter.shared.formatDistance(meters: windowDistMeters, unit: distanceUnit)
        let cursorSec = Int64(Double(max(1, totalDurationSeconds)) * cursorFraction)

        VStack(spacing: 6) {
            // Discrete route cursor slider
            HStack(spacing: 8) {
                Text(formatShortTime(cursorSec))
                    .font(.system(size: 11, weight: .bold, design: .monospaced))
                    .foregroundStyle(palette.primaryText)
                    .frame(width: 44, alignment: .leading)

                Slider(
                    value: Binding(
                        get: { min(max(cursorFraction, startFraction), endFraction) },
                        set: { cursorFraction = min(max($0, startFraction), endFraction) }
                    ),
                    in: startFraction...max(startFraction + 0.01, endFraction)
                )
                .tint(palette.accent)
            }

            // Sliding Timeframe Box + External Scales + Static Reset Button
            HStack(alignment: .center, spacing: 8) {
                VStack(spacing: 3) {
                    // TOP EXTERNAL SCALE: Cumulative Distance Progress Bar in user's selected units
                    externalScaleRow(
                        labels: distanceMilestones(),
                        color: distanceAccent
                    )

                    // 32 pt Sliding Timeframe Box (no preset chips; timeframe + distance inside bar)
                    GeometryReader { geo in
                        let w = max(1.0, geo.size.width)
                        let leftX = w * startFraction
                        let rightX = w * endFraction
                        let barW = max(24.0, rightX - leftX)

                        ZStack(alignment: .leading) {
                            // Track + alignment tick hairlines
                            RoundedRectangle(cornerRadius: 8)
                                .fill(palette.background.opacity(0.9))
                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(palette.cardBorder, lineWidth: 1))

                            ForEach([0.25, 0.5, 0.75], id: \.self) { frac in
                                Rectangle()
                                    .fill(palette.cardBorder.opacity(0.45))
                                    .frame(width: 1, height: 32)
                                    .offset(x: w * frac)
                            }

                            // Active sliding window box
                            RoundedRectangle(cornerRadius: 7)
                                .fill(palette.accent.opacity(0.28))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 7)
                                        .stroke(palette.accent, lineWidth: 1.5)
                                )
                                .overlay(
                                    Text("\(formatShortTime(windowSec)) • \(windowDistText)")
                                        .font(.system(size: 10, weight: .bold, design: .rounded))
                                        .foregroundStyle(palette.primaryText)
                                        .lineLimit(1)
                                        .minimumScaleFactor(0.65)
                                        .padding(.horizontal, 14)
                                )
                                .frame(width: barW, height: 32)
                                .offset(x: leftX)
                                .gesture(
                                    DragGesture()
                                        .onChanged { value in
                                            if dragStartStartFrac == nil {
                                                dragStartStartFrac = startFraction
                                                dragStartEndFrac = endFraction
                                            }
                                            let baseStart = dragStartStartFrac ?? startFraction
                                            let baseEnd = dragStartEndFrac ?? endFraction
                                            let span = baseEnd - baseStart
                                            let delta = value.translation.width / w
                                            let newStart = min(max(0.0, baseStart + delta), 1.0 - span)
                                            startFraction = newStart
                                            endFraction = newStart + span
                                            cursorFraction = min(max(cursorFraction, startFraction), endFraction)
                                        }
                                        .onEnded { _ in
                                            dragStartStartFrac = nil
                                            dragStartEndFrac = nil
                                        }
                                )
                                .onTapGesture(count: 2) {
                                    resetWindow()
                                }

                            // Left trim handle
                            trimHandle(color: distanceAccent)
                                .offset(x: max(0, leftX - 6))
                                .gesture(
                                    DragGesture()
                                        .onChanged { value in
                                            let proposed = (value.location.x) / w
                                            startFraction = min(max(0.0, proposed), endFraction - minWindowFraction)
                                            cursorFraction = min(max(cursorFraction, startFraction), endFraction)
                                        }
                                )

                            // Right trim handle
                            trimHandle(color: timeAccent)
                                .offset(x: min(w - 12, rightX - 6))
                                .gesture(
                                    DragGesture()
                                        .onChanged { value in
                                            let proposed = (value.location.x) / w
                                            endFraction = max(min(1.0, proposed), startFraction + minWindowFraction)
                                            cursorFraction = min(max(cursorFraction, startFraction), endFraction)
                                        }
                                )
                        }
                    }
                    .frame(height: 32)

                    // BOTTOM EXTERNAL SCALE: Elapsed Time Scale
                    externalScaleRow(
                        labels: timeMilestones(),
                        color: timeAccent
                    )
                }

                // Permanent static ↺ reset button on the right (muted when full, illuminated when cropped)
                Button {
                    resetWindow()
                } label: {
                    Text("↺")
                        .font(.system(size: 16, weight: .bold))
                        .frame(width: 34, height: 34)
                        .background(isCropped ? palette.accent : palette.background)
                        .foregroundStyle(isCropped ? .white : palette.secondaryText.opacity(0.55))
                        .overlay(
                            RoundedRectangle(cornerRadius: 10)
                                .stroke(isCropped ? palette.accent : palette.cardBorder, lineWidth: 1)
                        )
                        .cornerRadius(10)
                }
                .disabled(!isCropped)
            }
        }
        .padding(12)
        .background(palette.cardBackground.opacity(0.96))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(16)
        .shadow(radius: 6, y: 2)
    }

    private func trimHandle(color: Color) -> some View {
        RoundedRectangle(cornerRadius: 4)
            .fill(color)
            .frame(width: 12, height: 28)
            .overlay(
                RoundedRectangle(cornerRadius: 2)
                    .fill(.white.opacity(0.85))
                    .frame(width: 2, height: 12)
            )
    }

    private func externalScaleRow(labels: [String], color: Color) -> some View {
        HStack {
            ForEach(Array(labels.enumerated()), id: \.offset) { idx, text in
                if idx > 0 { Spacer() }
                Text(text)
                    .font(.system(size: 9, weight: .bold, design: .monospaced))
                    .foregroundStyle(color)
            }
        }
    }

    private func distanceMilestones() -> [String] {
        let total = max(0.0, totalDistanceMeters)
        return [0.0, 0.25, 0.5, 0.75, 1.0].map { frac in
            UnitFormatter.shared.formatDistance(meters: total * frac, unit: distanceUnit)
        }
    }

    private func timeMilestones() -> [String] {
        let total = max(1, totalDurationSeconds)
        return [0.0, 0.25, 0.5, 0.75, 1.0].map { frac in
            formatShortTime(Int64(Double(total) * frac))
        }
    }

    private func sliceDistanceMeters() -> Double {
        guard samples.count >= 2 else {
            return totalDistanceMeters * max(0.0, endFraction - startFraction)
        }
        let maxIdx = samples.count - 1
        let lo = min(max(0, Int(round(Double(maxIdx) * startFraction))), maxIdx)
        let hi = min(max(lo, Int(round(Double(maxIdx) * endFraction))), maxIdx)
        let delta = samples[hi].distanceSoFarMeters - samples[lo].distanceSoFarMeters
        return delta > 0 ? delta : totalDistanceMeters * max(0.0, endFraction - startFraction)
    }

    private func resetWindow() {
        withAnimation(.easeOut(duration: 0.2)) {
            startFraction = 0.0
            endFraction = 1.0
            cursorFraction = 0.0
        }
    }

    private func formatShortTime(_ seconds: Int64) -> String {
        let hrs = seconds / 3600
        let mins = (seconds % 3600) / 60
        let secs = seconds % 60
        if hrs > 0 {
            return String(format: "%d:%02d", hrs, mins)
        }
        return String(format: "%d:%02d", mins, secs)
    }
}
