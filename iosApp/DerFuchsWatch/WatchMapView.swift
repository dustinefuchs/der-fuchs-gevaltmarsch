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
}

/// Full-bleed enlarged Perimeter Compass overlay for Apple Watch (mirrors Android Wear OS's
/// `WearPerimeterCompassOverlay`):
/// - Fills edge-to-edge (`outerRadius = min(w, h)/2 - 1.5`) for maximum readability on wrist
/// - 72 degree ticks every 5°, bold upright N/E/S/W + subtle intercardinals, fixed 12 o'clock lubber
/// - Always keeps 'N' (largest cardinal) and the North arrow bright green (#00E676) in ALL themes
/// - Optional `ringCoordinationTint`: `true` = slight green (locked/compass-synced),
///   `false` = slight red (unlocked/map-synced), `nil` = neutral bezel on data page.
struct WatchPerimeterCompassView: View {
    let headingDegrees: Double
    let isRedNightVision: Bool
    let ringCoordinationTint: Bool?

    var body: some View {
        let isMapOverlay = (ringCoordinationTint != nil)
        let northColor = WatchCompassMath.northGreen
        let cardinalColor: Color = isRedNightVision
            ? Color(red: 1.0, green: 0.34, blue: 0.30).opacity(0.95)
            : Color.white.opacity(0.95)
        let majorTickColor: Color = isRedNightVision
            ? Color(red: 0.90, green: 0.25, blue: 0.22).opacity(0.84)
            : Color.white.opacity(isMapOverlay ? 0.85 : 0.78)
        let minorTickColor: Color = isRedNightVision
            ? Color(red: 0.70, green: 0.18, blue: 0.16).opacity(0.58)
            : Color.white.opacity(isMapOverlay ? 0.50 : 0.42)

        let ringStrokeColor: Color = {
            switch ringCoordinationTint {
            case true: return WatchCompassMath.northGreen.opacity(0.70)
            case false: return WatchCompassMath.unlockedRed.opacity(0.75)
            case nil: return (isRedNightVision ? Color(red: 0.85, green: 0.20, blue: 0.18) : WatchCompassMath.northGreen).opacity(0.55)
            }
        }()
        let ringGlowColor: Color = {
            switch ringCoordinationTint {
            case true: return WatchCompassMath.northGreen.opacity(0.24)
            case false: return WatchCompassMath.unlockedRed.opacity(0.26)
            case nil: return .clear
            }
        }()
        let lubberColor: Color = {
            switch ringCoordinationTint {
            case true: return WatchCompassMath.northGreen
            case false: return WatchCompassMath.unlockedRed
            case nil: return isRedNightVision ? Color(red: 1.0, green: 0.25, blue: 0.20) : .orange
            }
        }()
        let scrimBandColor: Color = isMapOverlay
            ? (isRedNightVision ? Color(red: 0.08, green: 0.0, blue: 0.0) : Color.black).opacity(0.46)
            : .clear

        Canvas { ctx, size in
            let cx = size.width / 2.0
            let cy = size.height / 2.0
            let outerRadius = min(cx, cy) - 1.5
            guard outerRadius > 20.0 else { return }
            let center = CGPoint(x: cx, y: cy)

            // 1. Soft dark readability bezel band & green/red coordination glow when over map tiles
            if isMapOverlay {
                let bandWidth: CGFloat = 21.0
                let bandR = outerRadius - bandWidth / 2.0 + 1.5
                let bandRect = CGRect(x: cx - bandR, y: cy - bandR, width: bandR * 2, height: bandR * 2)
                ctx.stroke(Path(ellipseIn: bandRect), with: .color(scrimBandColor), style: StrokeStyle(lineWidth: bandWidth))

                let glowR = outerRadius - 0.5
                let glowRect = CGRect(x: cx - glowR, y: cy - glowR, width: glowR * 2, height: glowR * 2)
                ctx.stroke(Path(ellipseIn: glowRect), with: .color(ringGlowColor), style: StrokeStyle(lineWidth: 5.0))
            }

            // 2. Outer bezel ring
            let ringRect = CGRect(x: cx - outerRadius, y: cy - outerRadius, width: outerRadius * 2, height: outerRadius * 2)
            ctx.stroke(
                Path(ellipseIn: ringRect),
                with: .color(ringStrokeColor),
                style: StrokeStyle(lineWidth: isMapOverlay ? 2.0 : 1.5)
            )

            // 3. 72 perimeter degree ticks every 5° rotating relative to current heading
            for worldDeg in stride(from: 0, to: 360, by: 5) {
                let bezelDeg = WatchCompassMath.normalizeDegrees(Double(worldDeg) - headingDegrees)
                let rad = (bezelDeg - 90.0) * .pi / 180.0
                let cosA = cos(rad)
                let sinA = sin(rad)

                let isNorth = (worldDeg == 0)
                let isCardinal = (worldDeg % 90 == 0)
                let isIntercardinal = (worldDeg % 45 == 0) && !isCardinal
                let isMedium = (worldDeg % 15 == 0) && !isCardinal && !isIntercardinal

                if isNorth {
                    // Always-green triangular North arrow pointing outward on the rotating ring
                    let tipR = outerRadius + 0.5
                    let baseR = outerRadius - 7.5
                    let halfBaseRad = 3.5 * .pi / 180.0
                    var arrow = Path()
                    arrow.move(to: CGPoint(x: cx + tipR * cosA, y: cy + tipR * sinA))
                    arrow.addLine(to: CGPoint(x: cx + baseR * cos(rad - halfBaseRad), y: cy + baseR * sin(rad - halfBaseRad)))
                    arrow.addLine(to: CGPoint(x: cx + baseR * cos(rad + halfBaseRad), y: cy + baseR * sin(rad + halfBaseRad)))
                    arrow.closeSubpath()
                    ctx.fill(arrow, with: .color(northColor))
                } else {
                    let tickLen: CGFloat = isCardinal ? 7.0 : (isIntercardinal ? 5.5 : (isMedium ? 4.0 : 2.5))
                    let strokeW: CGFloat = isCardinal ? 1.8 : (isIntercardinal ? 1.4 : (isMedium ? 1.0 : 0.75))
                    let color = isCardinal ? cardinalColor : (isIntercardinal ? majorTickColor : minorTickColor)

                    var tick = Path()
                    tick.move(to: CGPoint(x: cx + outerRadius * cosA, y: cy + outerRadius * sinA))
                    tick.addLine(to: CGPoint(x: cx + (outerRadius - tickLen) * cosA, y: cy + (outerRadius - tickLen) * sinA))
                    ctx.stroke(tick, with: .color(color), style: StrokeStyle(lineWidth: strokeW, lineCap: .round))
                }
            }

            // 4. Enlarged upright cardinal (N largest & always bright green) + subtle intercardinal labels
            let northLabelR = outerRadius - 15.5
            let cardinalLabelR = outerRadius - 14.0
            let intercardinalLabelR = outerRadius - 13.0

            let directions: [(Double, String, Bool, Bool)] = [
                (0, "N", true, true),
                (45, "NE", false, false),
                (90, "E", true, false),
                (135, "SE", false, false),
                (180, "S", true, false),
                (225, "SW", false, false),
                (270, "W", true, false),
                (315, "NW", false, false)
            ]

            for (worldDeg, label, isCard, isNorth) in directions {
                let bezelDeg = WatchCompassMath.normalizeDegrees(worldDeg - headingDegrees)
                let rad = (bezelDeg - 90.0) * .pi / 180.0
                let r = isNorth ? northLabelR : (isCard ? cardinalLabelR : intercardinalLabelR)
                let pt = CGPoint(x: cx + r * cos(rad), y: cy + r * sin(rad))
                if isCard {
                    let text = Text(label)
                        .font(.system(size: isNorth ? 17 : 12.5, weight: isNorth ? .black : .bold, design: .rounded))
                        .foregroundColor(isNorth ? northColor : cardinalColor)
                    ctx.draw(text, at: pt)
                } else {
                    let text = Text(label)
                        .font(.system(size: 8.5, weight: .bold, design: .rounded))
                        .foregroundColor(majorTickColor.opacity(0.72))
                    ctx.draw(text, at: pt)
                }
            }

            // 5. Fixed 12 o'clock lubber pointer (top-center current heading reference)
            let lubberTipY = cy - outerRadius + 6.0
            let lubberBaseY = cy - outerRadius - 0.5
            let lubberHalfW: CGFloat = 4.2
            var lubber = Path()
            lubber.move(to: CGPoint(x: cx, y: lubberTipY))
            lubber.addLine(to: CGPoint(x: cx - lubberHalfW, y: lubberBaseY))
            lubber.addLine(to: CGPoint(x: cx + lubberHalfW, y: lubberBaseY))
            lubber.closeSubpath()
            ctx.fill(lubber, with: .color(lubberColor))
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
    }
}

/// Apple Watch Tactical Map page matching Android Wear OS `LiveMapPane.kt`:
/// - Full-bleed enlarged `WatchPerimeterCompassView` synchronized with map bearing
///   (Green ring = Locked/Compass-coordinated; Red ring = Unlocked/Map-coordinated)
/// - Top segmented `SAT | TOPO` switch + one-tap `TRUE | MAG` North toggle + live heading badge
/// - Double-tap anywhere toggles Camera Follow Lock (Green Fox halo) vs. Free Exploration (Red halo)
/// - Digital Crown zoom works smoothly even while Locked centered on the Fox
/// - Speed heatmap route segments + Red Night Vision monochrome crimson tint
/// - Bottom telemetry HUD scrim displaying `CUR` pace, `AVG` pace, and `DIST`
struct WatchMapView: View {
    @EnvironmentObject private var store: WatchRuckStore

    @State private var isCameraLocked: Bool = true
    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var cameraDistanceMeters: Double = 420.0
    @State private var mapTrueBearingDegrees: Double = 0.0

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
        let validSpeeds = speeds.filter { $0.isFinite && $0 > 0.05 }
        let minSpd = validSpeeds.min() ?? 0.8
        let maxSpd = max(minSpd + 0.35, validSpeeds.max() ?? 1.8)

        // Collapse consecutive points into clean speed-colored chunks for smooth watchOS MapKit rendering
        var result: [(coords: [CLLocationCoordinate2D], color: Color)] = []
        let step = max(1, coords.count / 40)
        var i = 0
        while i < coords.count - 1 {
            let nextIdx = min(coords.count - 1, i + step)
            let spd = (i < speeds.count) ? speeds[i] : 1.4
            let t = min(1.0, max(0.0, (spd - minSpd) / max(0.05, maxSpd - minSpd)))
            let color = heatmapColor(t: t, isRedNv: store.isRedNightVision)
            result.append((Array(coords[i...nextIdx]), color))
            i = nextIdx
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
            // 1. Live MapKit Map (Locked: zoom only; Unlocked: full pan/zoom/rotate)
            Map(
                position: $cameraPosition,
                interactionModes: isCameraLocked ? [.zoom] : [.all]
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
            .onMapCameraChange(frequency: .continuous) { ctx in
                mapTrueBearingDegrees = WatchCompassMath.normalizeDegrees(ctx.camera.heading)
                cameraDistanceMeters = min(6000.0, max(100.0, ctx.camera.distance))
            }
            .simultaneousGesture(
                TapGesture(count: 2)
                    .onEnded {
                        isCameraLocked.toggle()
                        WKInterfaceDevice.current().play(isCameraLocked ? .click : .directionUp)
                        if isCameraLocked {
                            snapToFox()
                        }
                    }
            )
            .overlay(
                store.isRedNightVision
                    ? Color(red: 0.35, green: 0.0, blue: 0.0).opacity(0.42).allowsHitTesting(false)
                    : Color.clear.allowsHitTesting(false)
            )
            .ignoresSafeArea()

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
                .padding(.top, 22)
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
                    .padding(.horizontal, 26)
                }
                .padding(.top, 8)
                .padding(.bottom, 22)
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

            // 4. Full-bleed enlarged Perimeter Compass synchronized with map bearing
            WatchPerimeterCompassView(
                headingDegrees: displayedCompassHeadingDegrees,
                isRedNightVision: store.isRedNightVision,
                ringCoordinationTint: isCameraLocked
            )
        }
        .focusable()
        .digitalCrownRotation(
            $cameraDistanceMeters,
            from: 100.0,
            through: 5000.0,
            by: 55.0,
            sensitivity: .medium,
            isContinuous: false,
            isHapticFeedbackEnabled: true
        )
        .onAppear {
            snapToFox()
        }
        .onChange(of: store.locationUpdateSequence) { _, _ in
            if isCameraLocked { snapToFox() }
        }
        .onChange(of: store.headingDegrees) { _, _ in
            if isCameraLocked { snapToFox() }
        }
        .onChange(of: cameraDistanceMeters) { _, _ in
            if isCameraLocked { snapToFox(animated: false) }
        }
    }

    private func snapToFox(animated: Bool = true) {
        let cam = MapCamera(
            centerCoordinate: store.currentCoordinate,
            distance: min(5000.0, max(100.0, cameraDistanceMeters)),
            heading: WatchCompassMath.normalizeDegrees(store.headingDegrees),
            pitch: 0
        )
        if animated {
            withAnimation(.easeInOut(duration: 0.28)) {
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
