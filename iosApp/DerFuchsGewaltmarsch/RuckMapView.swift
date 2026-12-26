import SwiftUI
import UIKit
import MapKit
import CoreLocation
import RuckCore

/// Preserves exact map center, zoom distance, and bearing across Embedded <-> Full-Screen transitions.
struct MapCameraSnapshot: Equatable {
    var center: CLLocationCoordinate2D
    var distanceMeters: Double
    var headingDegrees: Double

    static func == (lhs: MapCameraSnapshot, rhs: MapCameraSnapshot) -> Bool {
        abs(lhs.center.latitude - rhs.center.latitude) < 1e-6 &&
        abs(lhs.center.longitude - rhs.center.longitude) < 1e-6 &&
        abs(lhs.distanceMeters - rhs.distanceMeters) < 0.5 &&
        abs(lhs.headingDegrees - rhs.headingDegrees) < 0.5
    }
}

/// Shared speed-heatmap color ramp matching Android's blue -> cyan -> green -> yellow -> orange -> red gradient.
enum SpeedHeatmapPalette {
    static let rampColors: [Color] = [
        Color(red: 0.16, green: 0.45, blue: 0.98), // Slow (Blue)
        Color(red: 0.00, green: 0.78, blue: 0.92), // Easy (Cyan)
        Color(red: 0.10, green: 0.85, blue: 0.42), // Cruise (Green)
        Color(red: 0.98, green: 0.82, blue: 0.12), // Brisk (Yellow)
        Color(red: 0.98, green: 0.48, blue: 0.12), // Fast (Orange)
        Color(red: 0.95, green: 0.18, blue: 0.18), // Sprint (Red)
    ]

    static func color(forSpeedMps speed: Double, minSpeed: Double, maxSpeed: Double, isRedNightVision: Bool) -> Color {
        let span = max(0.25, maxSpeed - minSpeed)
        let t = min(1.0, max(0.0, (speed - minSpeed) / span))
        if isRedNightVision {
            // Monochromatic night-vision luminance ramp from deep crimson to bright tactical red
            return Color(red: 0.48 + 0.52 * t, green: 0.06 + 0.14 * t, blue: 0.06 + 0.10 * t)
        }
        let scaled = t * Double(rampColors.count - 1)
        let lo = Int(floor(scaled))
        let hi = min(rampColors.count - 1, lo + 1)
        let frac = scaled - Double(lo)
        return blend(rampColors[lo], rampColors[hi], fraction: frac)
    }

    private static func blend(_ a: Color, _ b: Color, fraction: Double) -> Color {
        let ca = UIColor(a)
        let cb = UIColor(b)
        var r1: CGFloat = 0, g1: CGFloat = 0, b1: CGFloat = 0, a1: CGFloat = 0
        var r2: CGFloat = 0, g2: CGFloat = 0, b2: CGFloat = 0, a2: CGFloat = 0
        ca.getRed(&r1, green: &g1, blue: &b1, alpha: &a1)
        cb.getRed(&r2, green: &g2, blue: &b2, alpha: &a2)
        let f = CGFloat(fraction)
        return Color(
            red: Double(r1 + (r2 - r1) * f),
            green: Double(g1 + (g2 - g1) * f),
            blue: Double(b1 + (b2 - b1) * f)
        )
    }
}

struct HeatmapRouteSegment: Identifiable {
    let id: Int
    let coordinates: [CLLocationCoordinate2D]
    let color: Color
    let isDimmed: Bool
}

enum RouteSegmentBuilder {
    /// Converts recorded samples into speed-colored polyline chunks, optionally dimming samples
    /// outside `[activeRange]` while preserving the full-workout speed min/max bounds and
    /// strictly splitting across pause segment breaks so no straight line ever bridges a pause.
    static func buildSegments(
        samples: [RuckSample],
        activeRange: ClosedRange<Int>? = nil,
        isRedNightVision: Bool
    ) -> (segments: [HeatmapRouteSegment], minSpeedMps: Double, maxSpeedMps: Double) {
        let valid = samples.filter {
            GpsLocationFilter.companion.isValidCoordinate(latitude: $0.latitude, longitude: $0.longitude)
        }
        guard valid.count >= 2 else { return ([], 0.8, 1.8) }

        let speeds = valid.map(\.speedMetersPerSec).filter { $0.isFinite && $0 > 0.05 }
        let minSpeed = speeds.min() ?? 0.8
        let maxSpeed = max(minSpeed + 0.35, speeds.max() ?? 1.8)

        // Partition indices into contiguous active runs split on every pause/segment break
        var activeRuns: [Range<Int>] = []
        var runStart = 0
        for i in 1..<valid.count {
            if GpsLocationFilter.companion.isSegmentBreakBetween(prev: valid[i - 1], current: valid[i]) {
                if i - runStart >= 2 {
                    activeRuns.append(runStart..<i)
                }
                runStart = i
            }
        }
        if valid.count - runStart >= 2 {
            activeRuns.append(runStart..<valid.count)
        }

        // Group consecutive points inside each active run so MapKit renders smoothly with zero pause bridges
        let strideStep = max(1, valid.count / 90)
        var segments: [HeatmapRouteSegment] = []
        var segId = 0

        for run in activeRuns {
            var idx = run.lowerBound
            let lastInRun = run.upperBound - 1
            while idx < lastInRun {
                let nextIdx = min(lastInRun, idx + strideStep)
                let p1 = valid[idx]
                let p2 = valid[nextIdx]
                let inWindow: Bool
                if let range = activeRange {
                    inWindow = range.contains(idx) || range.contains(nextIdx)
                } else {
                    inWindow = true
                }

                let avgSpeed = (p1.speedMetersPerSec + p2.speedMetersPerSec) * 0.5
                let baseColor = SpeedHeatmapPalette.color(
                    forSpeedMps: avgSpeed,
                    minSpeed: minSpeed,
                    maxSpeed: maxSpeed,
                    isRedNightVision: isRedNightVision
                )
                let coords = (idx...nextIdx).map {
                    CLLocationCoordinate2D(latitude: valid[$0].latitude, longitude: valid[$0].longitude)
                }
                segments.append(
                    HeatmapRouteSegment(
                        id: segId,
                        coordinates: coords,
                        color: inWindow ? baseColor : Color.gray.opacity(0.45),
                        isDimmed: !inWindow
                    )
                )
                segId += 1
                idx = nextIdx
            }
        }

        return (segments, minSpeed, maxSpeed)
    }

    static func boundingSnapshot(for samples: [RuckSample]) -> MapCameraSnapshot? {
        let valid = samples.filter { abs($0.latitude) > 0.0001 || abs($0.longitude) > 0.0001 }
        guard let first = valid.first else { return nil }
        var minLat = first.latitude, maxLat = first.latitude
        var minLon = first.longitude, maxLon = first.longitude
        for s in valid {
            minLat = min(minLat, s.latitude)
            maxLat = max(maxLat, s.latitude)
            minLon = min(minLon, s.longitude)
            maxLon = max(maxLon, s.longitude)
        }
        let center = CLLocationCoordinate2D(
            latitude: (minLat + maxLat) * 0.5,
            longitude: (minLon + maxLon) * 0.5
        )
        let latMeters = (maxLat - minLat) * 111_320.0
        let lonMeters = (maxLon - minLon) * 111_320.0 * max(0.2, cos(center.latitude * .pi / 180.0))
        let spanMeters = max(280.0, max(latMeters, lonMeters) * 2.6)
        return MapCameraSnapshot(center: center, distanceMeters: spanMeters, headingDegrees: 0.0)
    }
}

/// Fox icon with bright Green (#00E676) locked halo or Red (#FF3B30) unlocked halo.
struct FoxMarkerBadge: View {
    let isCameraLocked: Bool
    var size: CGFloat = 34

    private static let lockedGreen = Color(red: 0.0, green: 0.902, blue: 0.463)
    private static let unlockedRed = Color(red: 1.0, green: 0.231, blue: 0.188)

    var body: some View {
        let haloColor = isCameraLocked ? Self.lockedGreen : Self.unlockedRed
        ZStack {
            Circle()
                .fill(haloColor.opacity(0.28))
                .frame(width: size + 12, height: size + 12)
            Circle()
                .stroke(haloColor, lineWidth: 2.5)
                .frame(width: size + 4, height: size + 4)
            Image("FoxMarker")
                .resizable()
                .scaledToFill()
                .frame(width: size, height: size)
                .clipShape(Circle())
        }
        .shadow(color: haloColor.opacity(0.55), radius: 5)
    }
}

/// Compact rotating bright-green North arrow badge (#00E676 in all themes including Red Night Vision).
struct CompactNorthBadge: View {
    let mapHeadingDegrees: Double
    let palette: RuckPalette

    var body: some View {
        ZStack {
            Circle()
                .fill(palette.cardBackground.opacity(0.90))
                .overlay(Circle().stroke(palette.compassNorthGreen.opacity(0.75), lineWidth: 1.4))
                .frame(width: 34, height: 34)
            VStack(spacing: -2) {
                Image(systemName: "arrowtriangle.up.fill")
                    .font(.system(size: 8, weight: .bold))
                    .foregroundStyle(palette.compassNorthGreen)
                Text("N")
                    .font(.system(size: 11, weight: .black, design: .rounded))
                    .foregroundStyle(palette.compassNorthGreen)
            }
            .rotationEffect(.degrees(-mapHeadingDegrees))
        }
    }
}

/// Interactive Satellite | Topo pill persisted via RuckCore MapTypePreference.
struct MapTypeTogglePill: View {
    let selected: MapTypePreference
    let palette: RuckPalette
    let onSelect: (MapTypePreference) -> Void

    var body: some View {
        HStack(spacing: 2) {
            pillButton(label: "Satellite", type: .satellite)
            pillButton(label: "Topo", type: .topographic)
        }
        .padding(3)
        .background(palette.cardBackground.opacity(0.90))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(10)
    }

    private func pillButton(label: String, type: MapTypePreference) -> some View {
        let isSelected = (selected == type)
        return Button {
            onSelect(type)
        } label: {
            Text(label)
                .font(.caption2.weight(.bold))
                .padding(.horizontal, 8)
                .padding(.vertical, 5)
                .background(isSelected ? palette.accent : Color.clear)
                .foregroundStyle(isSelected ? Color.white : palette.primaryText)
                .cornerRadius(7)
        }
    }
}

/// Live Apple MapKit tactical view honoring strict double-tap camera lock, heading-up rotation,
/// Green/Red Fox halo, Satellite/Topo switching, and exact viewport camera snapshot continuity.
struct LiveRuckMapView: View {
    @EnvironmentObject private var store: RuckAppStore
    let palette: RuckPalette
    let isFullScreen: Bool
    @Binding var isCameraLocked: Bool
    @Binding var cameraSnapshot: MapCameraSnapshot
    var onRequestFullScreen: (() -> Void)? = nil
    var onRequestExitFullScreen: (() -> Void)? = nil

    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var currentMapHeadingDegrees: Double = 0.0
    @State private var currentCameraDistanceMeters: Double = 650.0
    @State private var hasInitializedCamera: Bool = false

    private var mapStyle: MapStyle {
        if store.mapType == .satellite {
            return .imagery(elevation: .realistic)
        } else {
            return .standard(elevation: .realistic, emphasis: .automatic, pointsOfInterest: .excludingAll)
        }
    }

    /// Bearing displayed in the Half-Compass Dome:
    /// - Locked: live compass heading (True or Magnetic)
    /// - Unlocked: map's current direction converted to True or Magnetic North
    private var syncedCompassHeadingDegrees: Double {
        if isCameraLocked {
            return store.displayedCompassHeadingDegrees
        } else {
            let raw = store.useTrueNorth
                ? currentMapHeadingDegrees
                : (currentMapHeadingDegrees - store.activeMagneticDeclinationDeg)
            let mod = raw.truncatingRemainder(dividingBy: 360.0)
            return mod < 0 ? mod + 360.0 : mod
        }
    }

    var body: some View {
        let built = RouteSegmentBuilder.buildSegments(
            samples: store.liveSamples,
            activeRange: nil,
            isRedNightVision: palette.isRedNightVision
        )

        ZStack {
            Map(
                position: $cameraPosition,
                interactionModes: isCameraLocked ? [.zoom] : [.all]
            ) {
                // Dimmed underlay + speed-colored live route polyline
                ForEach(built.segments) { seg in
                    MapPolyline(coordinates: seg.coordinates)
                        .stroke(seg.color, style: StrokeStyle(lineWidth: 5, lineCap: .round, lineJoin: .round))
                }

                // Live Fox position marker with Green (locked) / Red (unlocked) halo
                Annotation("", coordinate: store.currentCoordinate, anchor: .center) {
                    FoxMarkerBadge(isCameraLocked: isCameraLocked, size: isFullScreen ? 36 : 30)
                }
            }
            .mapStyle(mapStyle)
            .mapControls {
                // Hide default MapKit compass so our tactical compass & bright-green North badge lead cleanly
            }
            .onMapCameraChange(frequency: .continuous) { context in
                currentMapHeadingDegrees = context.camera.heading
                currentCameraDistanceMeters = context.camera.distance
                cameraSnapshot = MapCameraSnapshot(
                    center: context.camera.centerCoordinate,
                    distanceMeters: context.camera.distance,
                    headingDegrees: context.camera.heading
                )
            }
            .simultaneousGesture(
                TapGesture(count: 2)
                    .onEnded {
                        toggleCameraLock()
                    }
            )
            .overlay(
                // Subtle red night-vision tint wash over map tiles when Red Night Vision is active
                palette.isRedNightVision
                    ? Color(red: 0.35, green: 0.0, blue: 0.0).opacity(0.32).allowsHitTesting(false)
                    : Color.clear.allowsHitTesting(false)
            )

            // Top overlay controls (Full/Exit + North badge on left; Satellite|Topo + Hint on right)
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

                            CompactNorthBadge(mapHeadingDegrees: currentMapHeadingDegrees, palette: palette)
                        }
                    }

                    Spacer()

                    VStack(alignment: .trailing, spacing: 6) {
                        MapTypeTogglePill(selected: store.mapType, palette: palette) { newType in
                            store.setMapType(newType)
                        }

                        // Dynamic gesture hint card directly below Satellite | Topo
                        Text(isCameraLocked ? "2× tap unlock • Pinch zoom" : "2× tap lock • Pan, rotate & pinch")
                            .font(.system(size: 10, weight: .semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(palette.cardBackground.opacity(0.88))
                            .overlay(
                                RoundedRectangle(cornerRadius: 8)
                                    .stroke(
                                        isCameraLocked
                                            ? palette.compassNorthGreen.opacity(0.65)
                                            : palette.danger.opacity(0.65),
                                        lineWidth: 1
                                    )
                            )
                            .foregroundStyle(palette.primaryText)
                            .cornerRadius(8)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.top, isFullScreen ? 56 : 10)

                Spacer()

                if isFullScreen {
                    VStack(spacing: 6) {
                        PhoneHalfCompassHudView(
                            palette: palette,
                            compassHeadingDegrees: syncedCompassHeadingDegrees,
                            isCameraLocked: isCameraLocked
                        )
                        .environmentObject(store)

                        SpeedKeyAndScaleBar(
                            palette: palette,
                            minSpeedMps: built.minSpeedMps,
                            maxSpeedMps: built.maxSpeedMps,
                            cameraDistanceMeters: currentCameraDistanceMeters,
                            isImperial: store.isImperialPowerDisplay
                        )
                        .padding(.horizontal, 14)
                        .padding(.bottom, 12)
                    }
                }
            }
        }
        .onAppear {
            applyInitialCamera()
        }
        .onChange(of: store.currentCoordinate.latitude) { _, _ in
            if isCameraLocked {
                snapCameraToFox(animated: true)
            }
        }
        .onChange(of: store.currentCoordinate.longitude) { _, _ in
            if isCameraLocked {
                snapCameraToFox(animated: true)
            }
        }
        .onChange(of: store.liveTrueHeadingDegrees) { _, _ in
            if isCameraLocked {
                snapCameraToFox(animated: true)
            }
        }
        .onChange(of: store.useTrueNorth) { _, _ in
            if isCameraLocked {
                snapCameraToFox(animated: true)
            }
        }
    }

    private func applyInitialCamera() {
        guard !hasInitializedCamera else { return }
        hasInitializedCamera = true
        currentMapHeadingDegrees = cameraSnapshot.headingDegrees
        currentCameraDistanceMeters = cameraSnapshot.distanceMeters
        let cam = MapCamera(
            centerCoordinate: isCameraLocked ? store.currentCoordinate : cameraSnapshot.center,
            distance: max(120.0, cameraSnapshot.distanceMeters),
            heading: isCameraLocked ? store.displayedCompassHeadingDegrees : cameraSnapshot.headingDegrees,
            pitch: 0
        )
        cameraPosition = .camera(cam)
    }

    private func toggleCameraLock() {
        let generator = UIImpactFeedbackGenerator(style: .medium)
        generator.impactOccurred()
        isCameraLocked.toggle()
        if isCameraLocked {
            snapCameraToFox(animated: true)
        }
    }

    private func snapCameraToFox(animated: Bool) {
        let heading = store.displayedCompassHeadingDegrees
        let targetCam = MapCamera(
            centerCoordinate: store.currentCoordinate,
            distance: max(120.0, currentCameraDistanceMeters),
            heading: heading,
            pitch: 0
        )
        currentMapHeadingDegrees = heading
        cameraSnapshot = MapCameraSnapshot(
            center: store.currentCoordinate,
            distanceMeters: currentCameraDistanceMeters,
            headingDegrees: heading
        )
        if animated {
            withAnimation(.easeInOut(duration: 0.35)) {
                cameraPosition = .camera(targetCam)
            }
        } else {
            cameraPosition = .camera(targetCam)
        }
    }
}
