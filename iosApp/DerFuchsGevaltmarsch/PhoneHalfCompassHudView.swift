import SwiftUI
import RuckCore

/// Full-Screen Live Map bottom semicircular Half-Compass Dome HUD matching Android's exact
/// concentric circular semicircle geometry:
/// - True 180° circular semicircle dome, 32 pt perimeter compass band, inner divider arc,
///   outer glow/rim, rotating ticks & labels all share the EXACT same center `(w/2, h)` and `radius`
/// - Enlarged apex bearing pill tucked snugly directly above the semicircle apex
/// - Outer ring & compass band tinted slight green when Locked (compass-synced) / slight red when Unlocked (map-synced)
/// - Bright-green `#00E676` North arrow + `N` (largest cardinal) in all themes including Red Night Vision
/// - Interactive MAG | TRUE North switch at top of dome data
/// - Hero TIME & DIST with bold headers underneath
/// - Arched cockpit with lifted AVG pace centered directly above an animated 5-zone speedometer
///   Power Gauge (hp for Imperial, W for Metric/Standard; 1.50 hp / 1118.55 W full-scale)
/// - Strictly HR-gated ♥ BPM centered below Power with generous separation when synced
/// - Symmetric wings: CUR / ELEV tucked up & inward above ENERGY / CAD
struct PhoneHalfCompassHudView: View {
    @EnvironmentObject private var store: RuckAppStore
    let palette: RuckPalette
    let compassHeadingDegrees: Double
    let isCameraLocked: Bool

    private static let maxPowerWatts = 1118.55 // 1.50 hp full-scale
    private static let topHeadroom: CGFloat = 28.0
    private static let compassBandWidth: CGFloat = 32.0

    var body: some View {
        let outerRingColor = isCameraLocked
            ? palette.compassNorthGreen.opacity(0.72)
            : palette.danger.opacity(0.72)
        let outerRingGlowColor = isCameraLocked
            ? palette.compassNorthGreen.opacity(0.20)
            : palette.danger.opacity(0.20)
        let innerRingColor = palette.isRedNightVision
            ? palette.cardBorder.opacity(0.85)
            : palette.secondaryText.opacity(0.35)

        let distStr = UnitFormatter.shared.formatDistance(
            meters: store.distanceMeters,
            unit: store.units.distanceUnit
        )
        let avgPaceStr = UnitFormatter.shared.formatPaceValue(
            secPerMile: store.averagePaceSecPerMile,
            unit: store.units.paceUnit
        )
        let curPaceStr = UnitFormatter.shared.formatPaceValue(
            secPerMile: store.currentPaceSecPerMile,
            unit: store.units.paceUnit
        )
        let elevStr = UnitFormatter.shared.formatElevation(
            meters: store.elevationGainMeters,
            unit: store.units.elevationUnit
        )
        let energyStr = UnitFormatter.shared.formatEnergy(
            kcal: store.caloriesPandolfKcal,
            unit: store.units.energyUnit
        )
        let cadStr = "\(Int(store.currentCadenceSpm.rounded()))"
        let activeWatts = max(0.0, store.currentSmoothedWatts)
        let powerFraction = min(1.0, activeWatts / Self.maxPowerWatts)
        let isPowerActive = activeWatts > 1.0
        let totalHeight: CGFloat = store.isHeartRateSynced ? 256.0 : 242.0

        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            let radius = max(120.0, min(w * 0.495, h - Self.topHeadroom))
            let apexY = max(Self.topHeadroom, h - radius)
            let pillTopPadding = max(0.0, apexY - 26.0)
            let innerRadius = max(84.0, radius - Self.compassBandWidth)

            ZStack(alignment: .top) {
                // Concentric true 180° semicircular dome, compass band, rings, ticks & cardinals
                SemicircleCompassDomeCanvas(
                    radius: radius,
                    compassBandWidth: Self.compassBandWidth,
                    headingDegrees: compassHeadingDegrees,
                    backdropColor: palette.cardBackground.opacity(0.93),
                    outerRingColor: outerRingColor,
                    outerRingGlowColor: outerRingGlowColor,
                    innerRingColor: innerRingColor,
                    northGreen: palette.compassNorthGreen,
                    secondaryColor: palette.secondaryText,
                    isRedNightVision: palette.isRedNightVision
                )
                .frame(width: w, height: h)

                // Enlarged apex bearing pill tucked snugly directly above the semicircle apex
                HStack(spacing: 5) {
                    Circle()
                        .fill(isCameraLocked ? palette.compassNorthGreen : palette.danger)
                        .frame(width: 6, height: 6)
                    Text(bearingText(compassHeadingDegrees))
                        .font(.system(size: 15, weight: .black, design: .monospaced))
                        .foregroundStyle(palette.primaryText)
                }
                .padding(.horizontal, 13)
                .padding(.vertical, 4)
                .background(palette.cardBackground.opacity(0.96))
                .overlay(Capsule().stroke(outerRingColor, lineWidth: 1.7))
                .clipShape(Capsule())
                .shadow(color: Color.black.opacity(0.35), radius: 4, y: 1)
                .padding(.top, pillTopPadding)
                .zIndex(2)

                // Metric cockpit interior nested cleanly inside the concentric inner semicircle
                VStack(spacing: 3) {
                    // Interactive MAG | TRUE North switch at top of dome data
                    HStack(spacing: 2) {
                        northModeButton("MAG", isTrueNorth: false)
                        northModeButton("TRUE", isTrueNorth: true)
                    }
                    .padding(2)
                    .background(palette.background.opacity(0.90))
                    .overlay(Capsule().stroke(palette.cardBorder, lineWidth: 1))
                    .clipShape(Capsule())
                    .padding(.top, 5)

                    // Hero TIME & DIST with bold headers underneath
                    HStack(spacing: 22) {
                        VStack(spacing: 0) {
                            Text(store.formatElapsed(store.elapsedSeconds))
                                .font(.system(size: 18, weight: .heavy, design: .monospaced))
                                .foregroundStyle(palette.primaryText)
                                .lineLimit(1)
                            Text("TIME")
                                .font(.system(size: 8.5, weight: .black))
                                .tracking(0.6)
                                .foregroundStyle(palette.secondaryText)
                        }
                        VStack(spacing: 0) {
                            Text(distStr)
                                .font(.system(size: 18, weight: .heavy, design: .rounded))
                                .foregroundStyle(palette.primaryText)
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                            Text("DIST")
                                .font(.system(size: 8.5, weight: .black))
                                .tracking(0.6)
                                .foregroundStyle(palette.secondaryText)
                        }
                    }

                    Spacer(minLength: 0)

                    // Arched cockpit: symmetric wings flanking lifted AVG + 5-zone Power Gauge + strict HR
                    HStack(alignment: .bottom, spacing: 2) {
                        // Left Wing: CUR tucked up & inward above ENERGY
                        VStack(spacing: 5) {
                            wingStat(value: curPaceStr, label: "CUR")
                                .padding(.leading, 18)
                                .offset(y: -4)
                            wingStat(value: energyStr, label: "ENERGY")
                                .padding(.leading, 4)
                        }
                        .frame(maxWidth: .infinity)

                        // Center Cockpit: Lifted AVG directly above 5-Zone Speedometer Power Gauge + HR
                        VStack(spacing: 0) {
                            VStack(spacing: 0) {
                                Text(avgPaceStr)
                                    .font(.system(size: 13, weight: .heavy, design: .monospaced))
                                    .foregroundStyle(palette.primaryText)
                                    .lineLimit(1)
                                Text("AVG")
                                    .font(.system(size: 7.5, weight: .black))
                                    .tracking(0.5)
                                    .foregroundStyle(palette.secondaryText)
                            }
                            .offset(y: -3)

                            FiveZonePowerGaugeView(
                                fraction: powerFraction,
                                displayPower: store.formatPower(activeWatts),
                                isActive: isPowerActive,
                                palette: palette
                            )

                            // Strictly HR-gated: only show ♥ BPM when genuine HR is actively synced
                            if store.isHeartRateSynced {
                                Text("♥ \(store.liveHeartRateBpm) BPM")
                                    .font(.system(size: 10.5, weight: .heavy, design: .rounded))
                                    .foregroundStyle(palette.danger)
                                    .padding(.top, 5)
                            }
                        }
                        .frame(width: 106)

                        // Right Wing: ELEV tucked up & inward above CAD
                        VStack(spacing: 5) {
                            wingStat(value: elevStr, label: "ELEV")
                                .padding(.trailing, 18)
                                .offset(y: -4)
                            wingStat(value: cadStr, label: "CAD")
                                .padding(.trailing, 4)
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .padding(.horizontal, 10)
                    .padding(.bottom, 6)
                }
                .frame(width: innerRadius * 2.0, height: innerRadius)
                .position(x: w / 2.0, y: h - innerRadius / 2.0)
            }
        }
        .frame(height: totalHeight)
        .padding(.horizontal, 4)
    }

    private func northModeButton(_ label: String, isTrueNorth: Bool) -> some View {
        let active = (store.useTrueNorth == isTrueNorth)
        return Button {
            store.useTrueNorth = isTrueNorth
        } label: {
            Text(label)
                .font(.system(size: 8.5, weight: .black))
                .padding(.horizontal, 8)
                .padding(.vertical, 2.5)
                .background(active ? palette.accent : Color.clear)
                .foregroundStyle(active ? .white : palette.secondaryText)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private func wingStat(value: String, label: String) -> some View {
        VStack(spacing: 0) {
            Text(value)
                .font(.system(size: 12, weight: .bold, design: .rounded))
                .foregroundStyle(palette.primaryText)
                .lineLimit(1)
                .minimumScaleFactor(0.72)
            Text(label)
                .font(.system(size: 7.5, weight: .black))
                .tracking(0.4)
                .foregroundStyle(palette.secondaryText)
        }
    }

    private func bearingText(_ degrees: Double) -> String {
        let deg = ((Int(degrees.rounded()) % 360) + 360) % 360
        let dirs = ["N", "NE", "E", "SE", "S", "SW", "W", "NW"]
        let idx = Int(((Double(deg) + 22.5) / 45.0).rounded(.down)) % 8
        return String(format: "%03d° %@", deg, dirs[idx])
    }
}

/// True concentric 180° circular semicircle canvas: outer dome backdrop, compass band tint,
/// inner divider arc, outer glow/rim, rotating 5° ticks, bright-green North arrow & `N`,
/// and upright cardinal/intercardinal labels all share the exact same `center` and `radius`.
private struct SemicircleCompassDomeCanvas: View {
    let radius: CGFloat
    let compassBandWidth: CGFloat
    let headingDegrees: Double
    let backdropColor: Color
    let outerRingColor: Color
    let outerRingGlowColor: Color
    let innerRingColor: Color
    let northGreen: Color
    let secondaryColor: Color
    let isRedNightVision: Bool

    var body: some View {
        Canvas { ctx, size in
            let center = CGPoint(x: size.width / 2.0, y: size.height)

            // 1. True 180° circular semicircular dome backdrop
            var domePath = Path()
            domePath.addArc(
                center: center,
                radius: radius,
                startAngle: .degrees(180),
                endAngle: .degrees(360),
                clockwise: false
            )
            domePath.closeSubpath()
            ctx.fill(domePath, with: .color(backdropColor))

            // 2. Concentric perimeter compass band tint (slight green = locked, slight red = unlocked)
            let bandMidRadius = radius - compassBandWidth / 2.0
            var bandArc = Path()
            bandArc.addArc(
                center: center,
                radius: bandMidRadius,
                startAngle: .degrees(180),
                endAngle: .degrees(360),
                clockwise: false
            )
            ctx.stroke(
                bandArc,
                with: .color(outerRingGlowColor.opacity(0.65)),
                style: StrokeStyle(lineWidth: compassBandWidth, lineCap: .butt)
            )

            // 3. Concentric inner divider arc between compass band and metric cockpit interior
            let innerRadius = radius - compassBandWidth
            var innerArc = Path()
            innerArc.addArc(
                center: center,
                radius: innerRadius,
                startAngle: .degrees(180),
                endAngle: .degrees(360),
                clockwise: false
            )
            ctx.stroke(innerArc, with: .color(innerRingColor), lineWidth: 1.1)

            // 4. Outer glow halo + crisp concentric outer rim along the exact dome arc
            var outerArc = Path()
            outerArc.addArc(
                center: center,
                radius: radius,
                startAngle: .degrees(180),
                endAngle: .degrees(360),
                clockwise: false
            )
            ctx.stroke(outerArc, with: .color(outerRingGlowColor), lineWidth: 5.0)
            ctx.stroke(outerArc, with: .color(outerRingColor), lineWidth: 2.0)

            // 5. Rotating perimeter ticks, bright-green North arrow, and upright labels on the SAME circle
            let tickOuterR = radius - 2.0
            let majorTickColor = isRedNightVision
                ? Color(red: 1.0, green: 0.43, blue: 0.40)
                : Color(red: 0.88, green: 0.95, blue: 0.95)
            let minorTickColor = isRedNightVision
                ? Color(red: 0.80, green: 0.20, blue: 0.20, opacity: 0.45)
                : secondaryColor.opacity(0.45)

            for worldDeg in stride(from: 0, to: 360, by: 5) {
                let rawRel = Double(worldDeg) - headingDegrees
                let relDeg = ((rawRel + 540.0).truncatingRemainder(dividingBy: 360.0)) - 180.0
                if relDeg < -86.0 || relDeg > 86.0 { continue }

                let rad = (relDeg - 90.0) * .pi / 180.0
                let cosA = cos(rad)
                let sinA = sin(rad)

                let isNorth = (worldDeg == 0)
                let isCardinal = (worldDeg % 90 == 0)
                let isIntercardinal = (worldDeg % 45 == 0) && !isCardinal
                let isMajor15 = (worldDeg % 15 == 0)

                if isNorth {
                    // Bright-green tactical North arrow pointing to the outer rim in ALL themes
                    let tipR = radius - 1.5
                    let baseR = radius - 10.5
                    let perpX = -sinA
                    let perpY = cosA
                    let halfW: CGFloat = 4.2

                    var arrow = Path()
                    arrow.move(to: CGPoint(x: center.x + tipR * cosA, y: center.y + tipR * sinA))
                    arrow.addLine(to: CGPoint(x: center.x + baseR * cosA + perpX * halfW, y: center.y + baseR * sinA + perpY * halfW))
                    arrow.addLine(to: CGPoint(x: center.x + baseR * cosA - perpX * halfW, y: center.y + baseR * sinA - perpY * halfW))
                    arrow.closeSubpath()
                    ctx.fill(arrow, with: .color(northGreen))
                } else {
                    let tickLen: CGFloat = isCardinal ? 10.0 : (isIntercardinal ? 7.5 : (isMajor15 ? 6.0 : 3.5))
                    let pOuter = CGPoint(x: center.x + tickOuterR * cosA, y: center.y + tickOuterR * sinA)
                    let pInner = CGPoint(x: center.x + (tickOuterR - tickLen) * cosA, y: center.y + (tickOuterR - tickLen) * sinA)
                    var tick = Path()
                    tick.move(to: pOuter)
                    tick.addLine(to: pInner)
                    ctx.stroke(
                        tick,
                        with: .color(isCardinal || isIntercardinal ? majorTickColor : minorTickColor),
                        style: StrokeStyle(lineWidth: isCardinal ? 1.8 : (isMajor15 ? 1.2 : 0.9), lineCap: .round)
                    )
                }

                let labelR = radius - 20.5
                let labelPt = CGPoint(x: center.x + labelR * cosA, y: center.y + labelR * sinA)

                if isCardinal {
                    let letter = worldDeg == 0 ? "N" : (worldDeg == 90 ? "E" : (worldDeg == 180 ? "S" : "W"))
                    let text = Text(letter)
                        .font(.system(size: isNorth ? 14 : 11, weight: isNorth ? .black : .bold, design: .rounded))
                        .foregroundColor(isNorth ? northGreen : majorTickColor)
                    ctx.draw(text, at: labelPt)
                } else if isIntercardinal {
                    let letter = worldDeg == 45 ? "NE" : (worldDeg == 135 ? "SE" : (worldDeg == 225 ? "SW" : "NW"))
                    let text = Text(letter)
                        .font(.system(size: 9, weight: .bold, design: .rounded))
                        .foregroundColor(majorTickColor.opacity(0.85))
                    ctx.draw(text, at: labelPt)
                }
            }

            // 6. Apex lubber index pointer right at the top center of the semicircle
            let apexY = center.y - radius
            var lubber = Path()
            lubber.move(to: CGPoint(x: center.x, y: apexY + 9.0))
            lubber.addLine(to: CGPoint(x: center.x - 4.5, y: apexY + 1.5))
            lubber.addLine(to: CGPoint(x: center.x + 4.5, y: apexY + 1.5))
            lubber.closeSubpath()
            ctx.fill(lubber, with: .color(outerRingColor))
        }
        .allowsHitTesting(false)
    }
}

/// Animated 5-zone speedometer Power Gauge matching Android's exact segmented bands,
/// inner quartile ticks, tapered needle, and glowing pivot hub (`hp` Imperial / `W` Metric).
struct FiveZonePowerGaugeView: View {
    let fraction: Double
    let displayPower: String
    let isActive: Bool
    let palette: RuckPalette

    private var zoneColors: [Color] {
        if palette.isRedNightVision {
            return [
                Color(red: 0.36, green: 0.08, blue: 0.08),
                Color(red: 0.55, green: 0.11, blue: 0.11),
                Color(red: 0.78, green: 0.16, blue: 0.16),
                Color(red: 0.90, green: 0.22, blue: 0.21),
                Color(red: 1.00, green: 0.23, blue: 0.19)
            ]
        } else {
            return [
                Color(red: 0.16, green: 0.71, blue: 0.96), // 0..20% Cyan
                Color(red: 0.00, green: 0.90, blue: 0.46), // 20..40% Green
                Color(red: 1.00, green: 0.84, blue: 0.00), // 40..60% Yellow
                Color(red: 1.00, green: 0.57, blue: 0.00), // 60..80% Orange
                Color(red: 1.00, green: 0.24, blue: 0.00)  // 80..100% Red
            ]
        }
    }

    private var activeZoneIndex: Int {
        let clamped = min(0.999, max(0.0, fraction))
        return min(zoneColors.count - 1, Int(clamped * Double(zoneColors.count)))
    }

    private var activeZoneColor: Color {
        isActive ? zoneColors[activeZoneIndex] : palette.secondaryText
    }

    private var needleColor: Color {
        palette.isRedNightVision ? Color(red: 1.0, green: 0.43, blue: 0.40) : .white
    }

    var body: some View {
        VStack(spacing: 1) {
            SpeedometerArcCanvas(
                fraction: fraction,
                isActive: isActive,
                zoneColors: zoneColors,
                activeZoneColor: activeZoneColor,
                needleColor: needleColor,
                tickColor: palette.secondaryText.opacity(0.6)
            )
            .frame(width: 84, height: 39)
            .animation(.easeOut(duration: 0.45), value: fraction)

            Text(displayPower)
                .font(.system(size: 12.5, weight: .black, design: .rounded))
                .foregroundStyle(activeZoneColor)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
    }
}

private struct SpeedometerArcCanvas: View, Animatable {
    var fraction: Double
    let isActive: Bool
    let zoneColors: [Color]
    let activeZoneColor: Color
    let needleColor: Color
    let tickColor: Color

    var animatableData: Double {
        get { fraction }
        set { fraction = newValue }
    }

    var body: some View {
        Canvas { ctx, size in
            let strokeW: CGFloat = 5.6
            let radius = max(12.0, min(size.width / 2.0 - strokeW / 2.0 - 2.0, size.height - strokeW / 2.0 - 4.0))
            let center = CGPoint(x: size.width / 2.0, y: size.height - 3.5)

            let segmentCount = zoneColors.count
            let gapDeg = 3.5
            let totalGap = gapDeg * Double(segmentCount - 1)
            let segSweep = (180.0 - totalGap) / Double(segmentCount)
            let clampedFrac = min(1.0, max(0.0, fraction))
            let needleAngleDeg = 180.0 + clampedFrac * 180.0

            // 5 segmented intensity bands across the 180° semicircle
            for i in 0..<segmentCount {
                let segStart = 180.0 + Double(i) * (segSweep + gapDeg)
                let segEnd = segStart + segSweep
                let isLit = isActive && (segStart <= needleAngleDeg)
                var arc = Path()
                arc.addArc(
                    center: center,
                    radius: radius,
                    startAngle: .degrees(segStart),
                    endAngle: .degrees(segEnd),
                    clockwise: false
                )
                ctx.stroke(
                    arc,
                    with: .color(zoneColors[i].opacity(isLit ? 0.96 : 0.26)),
                    style: StrokeStyle(lineWidth: strokeW, lineCap: .butt)
                )
            }

            // Inner tick marks at 0%, 25%, 50%, 75%, 100%
            let tickOuterR = radius - strokeW * 0.65
            let tickInnerR = max(3.0, tickOuterR - 3.2)
            for t in 0...4 {
                let rad = (180.0 + Double(t) * 45.0) * .pi / 180.0
                let cosA = cos(rad)
                let sinA = sin(rad)
                var tick = Path()
                tick.move(to: CGPoint(x: center.x + tickOuterR * cosA, y: center.y + tickOuterR * sinA))
                tick.addLine(to: CGPoint(x: center.x + tickInnerR * cosA, y: center.y + tickInnerR * sinA))
                ctx.stroke(tick, with: .color(tickColor), style: StrokeStyle(lineWidth: 1.1, lineCap: .round))
            }

            // Tapered speedometer needle + glowing pivot hub
            let needleRad = needleAngleDeg * .pi / 180.0
            let cosN = cos(needleRad)
            let sinN = sin(needleRad)
            let perpX = -sinN
            let perpY = cosN
            let tipR = radius - 1.5
            let halfBase: CGFloat = 2.0

            var needle = Path()
            needle.move(to: CGPoint(x: center.x + tipR * cosN, y: center.y + tipR * sinN))
            needle.addLine(to: CGPoint(x: center.x + perpX * halfBase, y: center.y + perpY * halfBase))
            needle.addLine(to: CGPoint(x: center.x - perpX * halfBase, y: center.y - perpY * halfBase))
            needle.closeSubpath()
            ctx.fill(needle, with: .color(needleColor))

            let outerHubRect = CGRect(x: center.x - 3.5, y: center.y - 3.5, width: 7.0, height: 7.0)
            ctx.fill(Path(ellipseIn: outerHubRect), with: .color(activeZoneColor))
            let innerHubRect = CGRect(x: center.x - 1.4, y: center.y - 1.4, width: 2.8, height: 2.8)
            ctx.fill(Path(ellipseIn: innerHubRect), with: .color(needleColor))
        }
    }
}

/// Far-bottom unified multifunctional bar serving simultaneously as the continuous Speed Heatmap key
/// (Slow -> Fast pace) and an accurate, zoom-responsive Map Scale Bar whose exact horizontal width
/// represents the displayed ground distance at the current MapKit camera distance (matching Android's
/// `MultifunctionalHeatmapScaleBar`).
struct SpeedKeyAndScaleBar: View {
    let palette: RuckPalette
    let minSpeedMps: Double
    let maxSpeedMps: Double
    let cameraDistanceMeters: Double
    let isImperial: Bool

    var body: some View {
        let hudBg = palette.isRedNightVision
            ? Color(red: 0.078, green: 0.012, blue: 0.012).opacity(0.94)
            : Color(red: 0.051, green: 0.086, blue: 0.114).opacity(0.92)
        let hudBorder = palette.isRedNightVision
            ? Color(red: 0.80, green: 0.20, blue: 0.20).opacity(0.60)
            : Color.white.opacity(0.32)
        let labelColor = palette.isRedNightVision
            ? Color(red: 0.67, green: 0.27, blue: 0.27)
            : Color(red: 0.565, green: 0.643, blue: 0.682)
        let valueColor = palette.isRedNightVision
            ? Color(red: 1.0, green: 0.30, blue: 0.30)
            : Color.white
        let tickColor = palette.isRedNightVision
            ? Color(red: 1.0, green: 0.40, blue: 0.40)
            : Color.white

        let barColors: [Color] = palette.isRedNightVision
            ? [
                Color(red: 0.29, green: 0.055, blue: 0.055),
                Color(red: 0.55, green: 0.098, blue: 0.098),
                Color(red: 0.80, green: 0.16, blue: 0.16),
                Color(red: 1.00, green: 0.30, blue: 0.30)
            ]
            : [
                Color(red: 0.16, green: 0.475, blue: 1.00),
                Color(red: 0.00, green: 0.898, blue: 1.00),
                Color(red: 0.00, green: 0.902, blue: 0.463),
                Color(red: 1.00, green: 0.757, blue: 0.027),
                Color(red: 1.00, green: 0.341, blue: 0.133)
            ]

        let hasBounds = maxSpeedMps > 0.15 && minSpeedMps > 0.10
        let slowLabel = paceEndpointLabel(prefix: "Slow", mps: minSpeedMps, hasBounds: hasBounds)
        let fastLabel = paceEndpointLabel(prefix: "Fast", mps: maxSpeedMps, hasBounds: hasBounds)

        GeometryReader { geo in
            let availW = max(120.0, geo.size.width - 24.0)
            let spec = computeDynamicScaleBar(
                cameraDistanceMeters: cameraDistanceMeters,
                maxWidthPt: availW,
                isImperial: isImperial
            )

            VStack(spacing: 4) {
                HStack {
                    Text(slowLabel)
                        .font(.system(size: 9, weight: .semibold, design: .rounded))
                        .foregroundStyle(labelColor)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    Text("SCALE: \(spec.label)")
                        .font(.system(size: 10, weight: .heavy, design: .rounded))
                        .foregroundStyle(valueColor)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    Text(fastLabel)
                        .font(.system(size: 9, weight: .semibold, design: .rounded))
                        .foregroundStyle(labelColor)
                        .lineLimit(1)
                }

                // Single merged Speed Heatmap gradient bar sized to exact scale width with 5 quartile ticks
                Canvas { ctx, size in
                    let barTop: CGFloat = 3.0
                    let barH: CGFloat = 6.0
                    let rect = CGRect(x: 0, y: barTop, width: size.width, height: barH)
                    let rounded = Path(roundedRect: rect, cornerRadius: 3.0)
                    ctx.fill(
                        rounded,
                        with: .linearGradient(
                            Gradient(colors: barColors),
                            startPoint: CGPoint(x: 0, y: barTop),
                            endPoint: CGPoint(x: size.width, y: barTop)
                        )
                    )

                    let fractions: [CGFloat] = [0.0, 0.25, 0.5, 0.75, 1.0]
                    for (idx, frac) in fractions.enumerated() {
                        let x = min(max(1.0, size.width * frac), max(1.0, size.width - 1.0))
                        let isEndOrMid = (idx == 0 || idx == 2 || idx == 4)
                        let topY: CGFloat = isEndOrMid ? 0.0 : 2.5
                        let botY: CGFloat = isEndOrMid ? size.height : (size.height - 2.5)
                        var tick = Path()
                        tick.move(to: CGPoint(x: x, y: topY))
                        tick.addLine(to: CGPoint(x: x, y: botY))
                        ctx.stroke(
                            tick,
                            with: .color(tickColor),
                            style: StrokeStyle(lineWidth: isEndOrMid ? 1.8 : 1.0, lineCap: .round)
                        )
                    }
                }
                .frame(width: max(48.0, availW * spec.widthFraction), height: 12)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(hudBg)
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(hudBorder, lineWidth: 1))
            .cornerRadius(10)
        }
        .frame(height: 40)
    }

    private func paceEndpointLabel(prefix: String, mps: Double, hasBounds: Bool) -> String {
        guard hasBounds, mps > 0.12 else { return prefix }
        let secPerMile = SplitCalculator.shared.METERS_PER_MILE / mps
        let unit: PaceUnit = isImperial ? .minPerMile : .minPerKm
        let formatted = UnitFormatter.shared.formatPace(secPerMile: secPerMile, unit: unit)
        return "\(prefix) \(formatted)"
    }

    private func computeDynamicScaleBar(
        cameraDistanceMeters: Double,
        maxWidthPt: CGFloat,
        isImperial: Bool
    ) -> (label: String, widthFraction: CGFloat) {
        // MapKit's 2D flat camera spans approximately 0.52 * cameraDistanceMeters horizontally across ~390 pt
        let metersPerPt = max(0.05, (cameraDistanceMeters * 0.52) / 390.0)
        // Target a comfortable ~62% of available bar width and snap to a clean 1-2-5 ground step
        let targetWidthPt = Double(maxWidthPt) * 0.62
        let targetMeters = max(10.0, metersPerPt * targetWidthPt)

        if isImperial {
            let feet = targetMeters * 3.28084
            if feet >= 2640.0 {
                let miles = feet / 5280.0
                let nice = niceStep(miles)
                let frac = CGFloat(min(0.95, max(0.28, ((nice * 1609.344) / metersPerPt) / Double(maxWidthPt))))
                let label = nice >= 1.0 ? String(format: "%.0f mi", nice) : String(format: "%.2f mi", nice)
                return (label, frac)
            } else {
                let nice = niceStep(feet)
                let frac = CGFloat(min(0.95, max(0.28, ((nice / 3.28084) / metersPerPt) / Double(maxWidthPt))))
                return (String(format: "%.0f ft", nice), frac)
            }
        } else {
            if targetMeters >= 1000.0 {
                let km = targetMeters / 1000.0
                let nice = niceStep(km)
                let frac = CGFloat(min(0.95, max(0.28, ((nice * 1000.0) / metersPerPt) / Double(maxWidthPt))))
                let label = nice >= 1.0 ? String(format: "%.0f km", nice) : String(format: "%.1f km", nice)
                return (label, frac)
            } else {
                let nice = niceStep(targetMeters)
                let frac = CGFloat(min(0.95, max(0.28, (nice / metersPerPt) / Double(maxWidthPt))))
                return (String(format: "%.0f m", nice), frac)
            }
        }
    }

    private func niceStep(_ value: Double) -> Double {
        guard value > 0 else { return 10 }
        let exp = pow(10.0, floor(log10(value)))
        let norm = value / exp
        let snapped: Double
        if norm < 1.5 { snapped = 1 }
        else if norm < 3.5 { snapped = 2 }
        else if norm < 7.5 { snapped = 5 }
        else { snapped = 10 }
        return snapped * exp
    }
}
