import SwiftUI
import MapKit
import CoreLocation
import WatchKit
import RuckCore

/// Tactical compass angle helpers mirroring Wear OS's `WearCompassMath`.
enum WatchCompassMath {
    static let northGreen = Color(red: 0.0, green: 0.902, blue: 0.463) // #00E676
    static let unlockedRed = Color(red: 1.0, green: 0.231, blue: 0.188) // #FF3B30

    static func normalizeDegrees(_ degrees: Double) -> Double {
        guard degrees.isFinite else { return 0.0 }
        let mod = degrees.truncatingRemainder(dividingBy: 360.0)
        return mod < 0 ? mod + 360.0 : mod
    }

    static func convertTrueToReference(
        trueBearingDeg: Double,
        declinationDeg: Double,
        useTrueNorth: Bool
    ) -> Double {
        let safeDecl = declinationDeg.isFinite ? declinationDeg : 0.0
        return useTrueNorth
            ? normalizeDegrees(trueBearingDeg)
            : normalizeDegrees(trueBearingDeg - safeDecl)
    }

    static func cardinalDirection(_ azimuthDeg: Double) -> String {
        let norm = normalizeDegrees(azimuthDeg)
        let idx = Int((norm + 22.5).truncatingRemainder(dividingBy: 360.0) / 45.0)
        let labels = ["N", "NE", "E", "SE", "S", "SW", "W", "NW"]
        return labels[min(max(0, idx), 7)]
    }

    static func formatHeading(_ azimuthDeg: Double) -> String {
        let rounded = Int(normalizeDegrees(azimuthDeg).rounded()) % 360
        return String(format: "%03d° %@", rounded, cardinalDirection(Double(rounded)))
    }

    static func shortestAngularDistance(_ a: Double, _ b: Double) -> Double {
        let diff = abs(normalizeDegrees(a) - normalizeDegrees(b))
        return min(diff, 360.0 - diff)
    }
    /// Computes the exact point along a rounded-rectangle perimeter centered at `(cx, cy)`
    /// along the ray at clockwise angle `bezelDeg` (0° = 12 o'clock, 90° = 3 o'clock).
    static func roundedRectPerimeterPoint(
        cx: CGFloat,
        cy: CGFloat,
        halfW: CGFloat,
        halfH: CGFloat,
        cornerR: CGFloat,
        bezelDeg: Double
    ) -> (point: CGPoint, outwardAngleRadians: Double) {
        let rad = bezelDeg * .pi / 180.0
        let dx = CGFloat(sin(rad))
        let dy = CGFloat(-cos(rad))

        let tx = abs(dx) > 1e-5 ? halfW / abs(dx) : CGFloat.greatestFiniteMagnitude
        let ty = abs(dy) > 1e-5 ? halfH / abs(dy) : CGFloat.greatestFiniteMagnitude
        var t = min(tx, ty)
        var px = dx * t
        var py = dy * t

        let innerX = max(0, halfW - cornerR)
        let innerY = max(0, halfH - cornerR)

        if abs(px) > innerX && abs(py) > innerY && cornerR > 1.0 {
            let ccx: CGFloat = (px >= 0 ? 1.0 : -1.0) * innerX
            let ccy: CGFloat = (py >= 0 ? 1.0 : -1.0) * innerY
            let b = -(dx * ccx + dy * ccy)
            let c = ccx * ccx + ccy * ccy - cornerR * cornerR
            let disc = max(0, b * b - c)
            t = -b + sqrt(disc)
            px = dx * t
            py = dy * t
        }

        // Outward angle in radians where 0 = up (12 o'clock), clockwise positive
        let outRad = atan2(Double(px), Double(-py))
        return (CGPoint(x: cx + px, y: cy + py), outRad)
    }
}

/// Compact bright-green North dart + upright `N` that smoothly orbits around the Apple Watch's
/// rounded-rectangle perimeter (replacing the circular full compass ring so every Android Wear
/// data field and the live map have maximum breathing room):
/// - Always bright green (`#00E676`) in ALL themes, including Red Night Vision
/// - Optional `edgeCoordinationTint` draws a crisp thin rounded-rectangle edge hairline on the
///   Map page (`true` = green locked/compass-synced, `false` = red unlocked/map-synced, `nil` = none)
struct WatchPerimeterNorthArrowView: View {
    let headingDegrees: Double
    let isRedNightVision: Bool
    let edgeCoordinationTint: Bool?

    var body: some View {
        let northGreen = WatchCompassMath.northGreen
        let edgeColor: Color? = {
            switch edgeCoordinationTint {
            case true: return WatchCompassMath.northGreen.opacity(0.62)
            case false: return WatchCompassMath.unlockedRed.opacity(0.68)
            case nil: return nil
            }
        }()
        let backdropColor: Color = (isRedNightVision ? Color(red: 0.06, green: 0.0, blue: 0.0) : Color.black)
            .opacity(edgeCoordinationTint != nil ? 0.78 : 0.65)

        Canvas { ctx, size in
            let w = size.width
            let h = size.height
            let cx = w / 2.0
            let cy = h / 2.0
            guard w > 40.0 && h > 40.0 else { return }

            // Matches Apple Watch screen corner radius proportionally across 40/41/44/45/46/49mm cases
            let cornerR = min(w, h) * 0.22

            // 1. Optional ultra-thin rounded-rectangle lock-state edge hairline on the Map page
            if let edge = edgeColor {
                let inset: CGFloat = 1.6
                let edgeRect = CGRect(x: inset, y: inset, width: w - inset * 2.0, height: h - inset * 2.0)
                let rounded = Path(roundedRect: edgeRect, cornerRadius: max(10.0, cornerR - inset))
                ctx.stroke(rounded, with: .color(edge), style: StrokeStyle(lineWidth: 1.8))
            }

            // 2. Compute North position along the rounded-rectangle perimeter
            let northBezelDeg = WatchCompassMath.normalizeDegrees(0.0 - headingDegrees)
            let arrowInset: CGFloat = 6.5
            let result = WatchCompassMath.roundedRectPerimeterPoint(
                cx: cx,
                cy: cy,
                halfW: (w / 2.0) - arrowInset,
                halfH: (h / 2.0) - arrowInset,
                cornerR: max(8.0, cornerR - arrowInset),
                bezelDeg: northBezelDeg
            )
            let pt = result.point
            let outRad = result.outwardAngleRadians
            let ux = CGFloat(sin(outRad))
            let uy = CGFloat(-cos(outRad))

            // Position the upright 'N' neatly just inward beside the dart so it never clips off-screen
            let nPoint = CGPoint(x: pt.x - ux * 11.5, y: pt.y - uy * 11.5)

            // 3. Soft dark backing circles so the green dart + 'N' pop over bright map tiles or dark edges
            let dartHalo = CGRect(x: pt.x - 7.0, y: pt.y - 7.0, width: 14.0, height: 14.0)
            ctx.fill(Path(ellipseIn: dartHalo), with: .color(backdropColor))

            let nHalo = CGRect(x: nPoint.x - 5.5, y: nPoint.y - 5.5, width: 11.0, height: 11.0)
            ctx.fill(Path(ellipseIn: nHalo), with: .color(backdropColor.opacity(0.85)))

            // 4. Sleek outward-pointing bright-green North dart (#00E676 in ALL themes)
            let tipLen: CGFloat = 6.0
            let tailLen: CGFloat = 4.2
            let wingHalfW: CGFloat = 4.4
            let notchY: CGFloat = 1.4

            // Local dart vertices rotated by outRad around pt (0 rad = pointing up)
            let cosR = CGFloat(cos(outRad))
            let sinR = CGFloat(sin(outRad))
            func rot(_ lx: CGFloat, _ ly: CGFloat) -> CGPoint {
                CGPoint(
                    x: pt.x + lx * cosR - ly * sinR,
                    y: pt.y + lx * sinR + ly * cosR
                )
            }
            var dart = Path()
            dart.move(to: rot(0, -tipLen))
            dart.addLine(to: rot(wingHalfW, tailLen))
            dart.addLine(to: rot(0, notchY))
            dart.addLine(to: rot(-wingHalfW, tailLen))
            dart.closeSubpath()
            ctx.fill(dart, with: .color(northGreen))

            // 5. Crisp bold upright bright-green 'N' directly beside the dart
            let nText = Text("N")
                .font(.system(size: 9.5, weight: .black, design: .rounded))
                .foregroundColor(northGreen)
            ctx.draw(nText, at: nPoint)
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
    }
}

/// Apple Watch Tactical Map page matching Android Wear OS `LiveMapPane.kt`:
/// - Compact bright-green Perimeter North Arrow (`WatchPerimeterNorthArrowView`) synced with map bearing
///   plus thin rounded-rect edge hairline (Green = Locked/Compass; Red = Unlocked/Map)
/// - Top segmented `SAT | TOPO` switch + one-tap `TRUE | MAG` North toggle + live heading badge
/// - Double-tap anywhere toggles Camera Follow Lock (Green Fox halo) vs. Free Exploration (Red halo)
/// - Digital Crown zoom works smoothly even while Locked centered on the Fox
/// - Speed heatmap route segments + Red Night Vision monochrome crimson tint
/// - Bottom telemetry HUD scrim displaying `CUR` pace, `AVG` pace, and `DIST`
struct WatchMapView: View {
    @EnvironmentObject private var store: WatchRuckStore
    var isActiveTab: Bool = true

    @State private var hasVisitedMap: Bool = false
    @State private var isCameraLocked: Bool = true
    @State private var cameraPosition: MapCameraPosition = .automatic
    /// Digital Crown zoom target when locked. NEVER mutated from `onMapCameraChange` so a
    /// MapKit camera callback can never feed back into `cameraPosition`.
    @State private var crownZoomMeters: Double = 420.0
    /// Passive readout of MapKit's last settled camera distance (no `.onChange` observer).
    @State private var observedMapDistanceMeters: Double = 420.0
    @State private var mapTrueBearingDegrees: Double = 0.0
    @State private var lastSnappedHeadingDeg: Double = -999.0
    @State private var lastSnappedZoomMeters: Double = -999.0
    @State private var lastSnappedCoordinate: CLLocationCoordinate2D? = nil
    @State private var lastHeadingSnapTime: Date = .distantPast

    private var mapStyle: MapStyle {
        store.mapType == .satellite
            ? .imagery(elevation: .flat)
            : .standard(elevation: .flat, emphasis: .automatic, pointsOfInterest: .excludingAll)
    }

    /// Synchronized compass azimuth:
    /// - Locked: live compass heading (True or Magnetic)
    /// - Unlocked: map's current True bearing converted to True or Magnetic via local declination
    private var displayedCompassHeadingDegrees: Double {
        if isCameraLocked {
            return store.displayedCompassHeadingDegrees
        } else {
            return WatchCompassMath.convertTrueToReference(
                trueBearingDeg: mapTrueBearingDegrees,
                declinationDeg: store.activeMagneticDeclinationDeg,
                useTrueNorth: store.useTrueNorth
            )
        }
    }

    private var routeSegments: [(coords: [CLLocationCoordinate2D], color: Color)] {
        let coords = store.routeCoordinates
        guard coords.count >= 2 else { return [] }
        let speeds = store.routeSpeedsMps
        let breaks = store.routeSegmentBreaks
        let validSpeeds = speeds.filter { $0.isFinite && $0 > 0.05 }
        let minSpd = validSpeeds.min() ?? 0.8
        let maxSpd = max(minSpd + 0.35, validSpeeds.max() ?? 1.8)

        // Partition into disjoint active legs split at every pause break so NO straight line bridges a pause
        var runs: [Range<Int>] = []
        var runStart = 0
        for idx in 1..<coords.count {
            let isBreak = idx < breaks.count && breaks[idx]
            if isBreak {
                if idx - runStart >= 2 {
                    runs.append(runStart..<idx)
                }
                runStart = idx
            }
        }
        if coords.count - runStart >= 2 {
            runs.append(runStart..<coords.count)
        }

        // Collapse consecutive points inside each active run into clean speed-colored chunks
        var result: [(coords: [CLLocationCoordinate2D], color: Color)] = []
        let step = max(1, coords.count / 40)
        for run in runs {
            var i = run.lowerBound
            let lastInRun = run.upperBound - 1
            while i < lastInRun {
                let nextIdx = min(lastInRun, i + step)
                let spd = (i < speeds.count) ? speeds[i] : 1.4
                let t = min(1.0, max(0.0, (spd - minSpd) / max(0.05, maxSpd - minSpd)))
                let color = heatmapColor(t: t, isRedNv: store.isRedNightVision)
                result.append((Array(coords[i...nextIdx]), color))
                i = nextIdx
            }
        }
        return result
    }

    var body: some View {
        let syncAccentColor = isCameraLocked ? WatchCompassMath.northGreen : WatchCompassMath.unlockedRed
        let scrimBase: Color = store.isRedNightVision ? Color(red: 0.06, green: 0.0, blue: 0.0) : Color.black
        let primaryText: Color = store.isRedNightVision ? Color(red: 1.0, green: 0.32, blue: 0.28) : Color.white
        let mutedText: Color = store.isRedNightVision ? Color(red: 0.78, green: 0.22, blue: 0.20) : Color(white: 0.72)
        let accentColor: Color = store.isRedNightVision ? Color(red: 0.95, green: 0.18, blue: 0.16) : Color.orange
        let avgPaceColor: Color = store.isRedNightVision ? Color(red: 1.0, green: 0.42, blue: 0.36) : Color.cyan
        let distColor: Color = store.isRedNightVision ? Color(red: 1.0, green: 0.36, blue: 0.32) : WatchCompassMath.northGreen

        let curPaceStr = UnitFormatter.shared.formatPaceValue(
            secPerMile: store.currentPaceSecPerMile,
            unit: store.units.paceUnit
        )
        let avgPaceStr = UnitFormatter.shared.formatPaceValue(
            secPerMile: store.averagePaceSecPerMile,
            unit: store.units.paceUnit
        )
        let distStr = UnitFormatter.shared.formatDistanceValue(
            meters: store.distanceMeters,
            unit: store.units.distanceUnit
        )
        let headingBadgeText = "\(WatchCompassMath.formatHeading(displayedCompassHeadingDegrees)) • \(store.useTrueNorth ? "T" : "M")"
        let statusSuffix: String? = store.isPaused ? "PAUSED" : nil

        ZStack {
            // 1. Live MapKit Map (lazily mounted once Map tab is visited;
            //    Locked: interactionModes [] + Crown zoom centered on Fox; Unlocked: full pan/zoom/rotate)
            if hasVisitedMap || isActiveTab {
                Map(
                    position: $cameraPosition,
                    interactionModes: isCameraLocked ? [] : [.all]
                ) {
                    ForEach(Array(routeSegments.enumerated()), id: \.offset) { _, seg in
                        MapPolyline(coordinates: seg.coords)
                            .stroke(seg.color, style: StrokeStyle(lineWidth: 4, lineCap: .round, lineJoin: .round))
                    }

                    Annotation("", coordinate: store.currentCoordinate, anchor: .center) {
                        ZStack {
                            Circle()
                                .fill(syncAccentColor.opacity(0.30))
                                .frame(width: 32, height: 32)
                            Circle()
                                .stroke(syncAccentColor, lineWidth: 2.2)
                                .frame(width: 25, height: 25)
                            Image("FoxMarker")
                                .resizable()
                                .scaledToFill()
                                .frame(width: 21, height: 21)
                                .clipShape(Circle())
                        }
                    }
                }
                .mapStyle(mapStyle)
                .mapControls {}
                .onMapCameraChange(frequency: .onEnd) { ctx in
                    let dist = min(5000.0, max(100.0, ctx.camera.distance))
                    if dist.isFinite {
                        observedMapDistanceMeters = dist
                    }
                    if !isCameraLocked {
                        let newBearing = WatchCompassMath.normalizeDegrees(ctx.camera.heading)
                        if WatchCompassMath.shortestAngularDistance(newBearing, mapTrueBearingDegrees) >= 1.0 {
                            mapTrueBearingDegrees = newBearing
                        }
                    }
                }
                .simultaneousGesture(
                    TapGesture(count: 2)
                        .onEnded {
                            isCameraLocked.toggle()
                            WKInterfaceDevice.current().play(isCameraLocked ? .click : .directionUp)
                            if isCameraLocked {
                                let clamped = min(5000.0, max(100.0, observedMapDistanceMeters))
                                crownZoomMeters = clamped
                                snapToFox(animated: true, force: true)
                            } else {
                                mapTrueBearingDegrees = WatchCompassMath.normalizeDegrees(store.headingDegrees)
                            }
                        }
                )
                .overlay(
                    store.isRedNightVision
                        ? Color(red: 0.35, green: 0.0, blue: 0.0).opacity(0.42).allowsHitTesting(false)
                        : Color.clear.allowsHitTesting(false)
                )
                .ignoresSafeArea()
            } else {
                scrimBase.ignoresSafeArea()
            }

            // 2. Top Controls (SAT | TOPO segmented switch + TRUE | MAG toggle + live heading badge)
            VStack(spacing: 0) {
                VStack(spacing: 2) {
                    HStack(spacing: 3) {
                        // Segmented SAT | TOPO toggle matching Wear OS LiveMapPane
                        HStack(spacing: 2) {
                            ForEach(MapTypePreference.entries, id: \.name) { option in
                                let selected = store.mapType == option
                                let label = (option == .satellite) ? "SAT" : "TOPO"
                                Button {
                                    store.setMapType(option)
                                    WKInterfaceDevice.current().play(.click)
                                } label: {
                                    Text(label)
                                        .font(.system(size: 8.5, weight: selected ? .black : .semibold, design: .rounded))
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 2)
                                        .background(selected ? accentColor : Color.clear)
                                        .foregroundStyle(selected ? Color.white : primaryText)
                                        .cornerRadius(6)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(2)
                        .background(scrimBase.opacity(0.82))
                        .overlay(RoundedRectangle(cornerRadius: 8).stroke(Color.white.opacity(0.24), lineWidth: 0.8))
                        .cornerRadius(8)

                        // One-tap TRUE | MAG North toggle matching Wear OS
                        Button {
                            store.useTrueNorth.toggle()
                            WKInterfaceDevice.current().play(.click)
                        } label: {
                            Text(store.useTrueNorth ? "TRUE" : "MAG")
                                .font(.system(size: 8.5, weight: .black, design: .rounded))
                                .padding(.horizontal, 6)
                                .padding(.vertical, 4)
                                .background(scrimBase.opacity(0.84))
                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(syncAccentColor.opacity(0.65), lineWidth: 0.9))
                                .foregroundStyle(syncAccentColor)
                                .cornerRadius(8)
                        }
                        .buttonStyle(.plain)
                    }

                    Text(statusSuffix != nil ? "\(headingBadgeText) • \(statusSuffix!)" : headingBadgeText)
                        .font(.system(size: 8.5, weight: .bold, design: .monospaced))
                        .foregroundStyle(statusSuffix != nil ? accentColor : syncAccentColor)
                        .shadow(color: .black, radius: 2)
                }
                .padding(.top, 14)
                .frame(maxWidth: .infinity)
                .background(
                    LinearGradient(
                        colors: [scrimBase.opacity(0.86), scrimBase.opacity(0.45), .clear],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .allowsHitTesting(false)
                )

                Spacer()

                // 3. Bottom Telemetry HUD Scrim (CUR pace | AVG pace | DIST — mirrors Wear OS LiveMapPane)
                VStack(spacing: 2) {
                    Text(isCameraLocked ? "2× tap unlock • Crown zoom" : "2× tap lock • Pan/rotate")
                        .font(.system(size: 7.5, weight: .bold, design: .rounded))
                        .foregroundStyle(syncAccentColor.opacity(0.92))
                        .shadow(color: .black, radius: 1.5)

                    HStack(spacing: 4) {
                        VStack(spacing: 0) {
                            Text("CUR")
                                .font(.system(size: 7, weight: .bold))
                                .foregroundStyle(mutedText)
                            Text(curPaceStr)
                                .font(.system(size: 11.5, weight: .bold, design: .rounded).monospacedDigit())
                                .foregroundStyle(primaryText)
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)
                        }
                        .frame(maxWidth: .infinity)

                        Rectangle()
                            .fill(Color.white.opacity(0.24))
                            .frame(width: 1, height: 18)

                        VStack(spacing: 0) {
                            Text("AVG")
                                .font(.system(size: 7, weight: .bold))
                                .foregroundStyle(mutedText)
                            Text(avgPaceStr)
                                .font(.system(size: 11.5, weight: .bold, design: .rounded).monospacedDigit())
                                .foregroundStyle(avgPaceColor)
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)
                        }
                        .frame(maxWidth: .infinity)

                        Rectangle()
                            .fill(Color.white.opacity(0.24))
                            .frame(width: 1, height: 18)

                        VStack(spacing: 0) {
                            Text("DIST")
                                .font(.system(size: 7, weight: .bold))
                                .foregroundStyle(mutedText)
                            Text(distStr)
                                .font(.system(size: 11.5, weight: .bold, design: .rounded).monospacedDigit())
                                .foregroundStyle(distColor)
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .padding(.horizontal, 14)
                }
                .padding(.top, 6)
                .padding(.bottom, 16)
                .frame(maxWidth: .infinity)
                .background(
                    LinearGradient(
                        colors: [.clear, scrimBase.opacity(0.84), scrimBase.opacity(0.96)],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .allowsHitTesting(false)
                )
            }
            .ignoresSafeArea()

            // 4. Compact bright-green North dart + 'N' orbiting the rounded-rectangle perimeter
            WatchPerimeterNorthArrowView(
                headingDegrees: displayedCompassHeadingDegrees,
                isRedNightVision: store.isRedNightVision,
                edgeCoordinationTint: isCameraLocked
            )
        }
        .focusable(isActiveTab && isCameraLocked)
        .digitalCrownRotation(
            $crownZoomMeters,
            from: 100.0,
            through: 5000.0,
            by: 55.0,
            sensitivity: .medium,
            isContinuous: false,
            isHapticFeedbackEnabled: true
        )
        .onAppear {
            if isActiveTab {
                activateMapIfNeeded()
            }
        }
        .onChange(of: isActiveTab) { _, nowActive in
            if nowActive {
                activateMapIfNeeded()
            }
        }
        .onChange(of: store.locationUpdateSequence) { _, _ in
            guard isActiveTab && isCameraLocked else { return }
            snapToFox(animated: true, force: false)
        }
        .onChange(of: store.headingDegrees) { _, newHeading in
            guard isActiveTab && isCameraLocked else { return }
            let now = Date()
            guard now.timeIntervalSince(lastHeadingSnapTime) >= 0.18 else { return }
            guard WatchCompassMath.shortestAngularDistance(newHeading, lastSnappedHeadingDeg) >= 2.0 else { return }
            lastHeadingSnapTime = now
            snapToFox(animated: false, force: false)
        }
        .onChange(of: crownZoomMeters) { _, newZoom in
            guard isActiveTab && isCameraLocked else { return }
            guard abs(newZoom - lastSnappedZoomMeters) >= 8.0 else { return }
            snapToFox(animated: false, force: true)
        }
    }

    private func activateMapIfNeeded() {
        let firstVisit = !hasVisitedMap
        hasVisitedMap = true
        if isCameraLocked {
            snapToFox(animated: !firstVisit, force: true)
        }
    }

    private func snapToFox(animated: Bool, force: Bool) {
        let targetCoord = store.currentCoordinate
        let targetZoom = min(5000.0, max(100.0, crownZoomMeters))
        let targetHeading = WatchCompassMath.normalizeDegrees(store.headingDegrees)

        let movedMeters: Double = {
            guard let prev = lastSnappedCoordinate else { return .greatestFiniteMagnitude }
            let a = CLLocation(latitude: prev.latitude, longitude: prev.longitude)
            let b = CLLocation(latitude: targetCoord.latitude, longitude: targetCoord.longitude)
            return a.distance(from: b)
        }()

        if !force
            && movedMeters < 1.5
            && abs(targetZoom - lastSnappedZoomMeters) < 5.0
            && WatchCompassMath.shortestAngularDistance(targetHeading, lastSnappedHeadingDeg) < 1.5
        {
            return
        }

        lastSnappedCoordinate = targetCoord
        lastSnappedZoomMeters = targetZoom
        lastSnappedHeadingDeg = targetHeading

        let cam = MapCamera(
            centerCoordinate: targetCoord,
            distance: targetZoom,
            heading: targetHeading,
            pitch: 0
        )
        if animated {
            withAnimation(.easeInOut(duration: 0.25)) {
                cameraPosition = .camera(cam)
            }
        } else {
            cameraPosition = .camera(cam)
        }
    }

    private func heatmapColor(t: Double, isRedNv: Bool) -> Color {
        if isRedNv {
            return Color(red: 0.45 + 0.55 * t, green: 0.06 + 0.14 * t, blue: 0.06 + 0.10 * t)
        }
        if t < 0.25 {
            let f = t / 0.25
            return Color(red: 0.16 * (1 - f), green: 0.48 + 0.42 * f, blue: 1.0)
        } else if t < 0.50 {
            let f = (t - 0.25) / 0.25
            return Color(red: 0.0, green: 0.90, blue: 1.0 - 0.54 * f)
        } else if t < 0.75 {
            let f = (t - 0.50) / 0.25
            return Color(red: f, green: 0.90 - 0.14 * f, blue: 0.46 * (1 - f))
        } else {
            let f = (t - 0.75) / 0.25
            return Color(red: 1.0, green: 0.76 - 0.42 * f, blue: 0.03 + 0.10 * f)
        }
    }
}
