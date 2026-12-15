import SwiftUI
import RuckCore

/// Full-Screen Live Map bottom semicircular Half-Compass Dome HUD matching Android's tactical layout:
/// - Enlarged apex bearing pill tucked snugly above the semicircular compass dome
/// - Outer ring tinted slight green when Locked (compass-synced) / slight red when Unlocked (map-synced)
/// - Interactive MAG | TRUE North switch at top of dome data
/// - Hero TIME & DIST with bold headers underneath
/// - Arched cockpit with lifted AVG pace centered directly above 5-zone Pandolf Power Gauge (hp / W)
/// - Strictly HR-gated ♥ BPM centered below Power when synced
/// - Symmetric wings: CUR / ELEV tucked above ENERGY / CAD
struct PhoneHalfCompassHudView: View {
    @EnvironmentObject private var store: RuckAppStore
    let palette: RuckPalette
    let compassHeadingDegrees: Double
    let isCameraLocked: Bool

    private static let maxPowerWatts = 1118.55 // 1.50 hp full-scale

    var body: some View {
        let ringTint = isCameraLocked
            ? palette.compassNorthGreen.opacity(0.60)
            : palette.danger.opacity(0.60)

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
        let powerFraction = min(1.0, max(0.0, store.currentSmoothedWatts / Self.maxPowerWatts))

        VStack(spacing: -8) {
            // Enlarged apex bearing pill tucked snugly right above the compass dome apex
            Text(bearingText(compassHeadingDegrees))
                .font(.system(size: 16, weight: .black, design: .monospaced))
                .padding(.horizontal, 14)
                .padding(.vertical, 5)
                .background(palette.cardBackground.opacity(0.95))
                .overlay(Capsule().stroke(ringTint, lineWidth: 1.6))
                .foregroundStyle(palette.primaryText)
                .clipShape(Capsule())
                .zIndex(2)

            // Semicircular Half-Compass Dome
            ZStack(alignment: .bottom) {
                DomeBackgroundShape()
                    .fill(palette.cardBackground.opacity(0.93))
                    .overlay(DomeBackgroundShape().stroke(ringTint, lineWidth: 2.2))

                // Rotating degree ticks & cardinal letters along the dome rim
                CompassDomeTicksCanvas(
                    headingDegrees: compassHeadingDegrees,
                    northGreen: palette.compassNorthGreen,
                    secondaryColor: palette.secondaryText
                )
                .clipShape(DomeBackgroundShape())

                VStack(spacing: 5) {
                    // Interactive MAG | TRUE North switch at top of data
                    HStack(spacing: 2) {
                        northModeButton("MAG", isTrueNorth: false)
                        northModeButton("TRUE", isTrueNorth: true)
                    }
                    .padding(2)
                    .background(palette.background.opacity(0.85))
                    .overlay(Capsule().stroke(palette.cardBorder, lineWidth: 1))
                    .clipShape(Capsule())
                    .padding(.top, 28)

                    // Hero TIME & DIST with bold headers underneath
                    HStack(spacing: 24) {
                        VStack(spacing: 1) {
                            Text(store.formatElapsed(store.elapsedSeconds))
                                .font(.system(size: 20, weight: .heavy, design: .monospaced))
                                .foregroundStyle(palette.primaryText)
                            Text("TIME")
                                .font(.system(size: 9, weight: .black))
                                .foregroundStyle(palette.secondaryText)
                        }
                        VStack(spacing: 1) {
                            Text(distStr)
                                .font(.system(size: 20, weight: .heavy, design: .rounded))
                                .foregroundStyle(palette.primaryText)
                            Text("DIST")
                                .font(.system(size: 9, weight: .black))
                                .foregroundStyle(palette.secondaryText)
                        }
                    }

                    // Arched cockpit: symmetric wings flanking lifted AVG + Power Gauge + strict HR BPM
                    HStack(alignment: .bottom, spacing: 6) {
                        // Left Wing: CUR above ENERGY
                        VStack(spacing: 6) {
                            wingStat(value: curPaceStr, label: "CUR")
                                .padding(.leading, 14)
                            wingStat(value: energyStr, label: "ENERGY")
                        }
                        .frame(maxWidth: .infinity)

                        // Center Cockpit: Lifted AVG above 5-Zone Power Gauge + strictly HR-gated BPM
                        VStack(spacing: 2) {
                            VStack(spacing: 0) {
                                Text(avgPaceStr)
                                    .font(.system(size: 14, weight: .heavy, design: .monospaced))
                                    .foregroundStyle(palette.primaryText)
                                Text("AVG")
                                    .font(.system(size: 8, weight: .black))
                                    .foregroundStyle(palette.secondaryText)
                            }
                            .offset(y: -4)

                            ZStack {
                                MiniPowerArc(progress: 1.0)
                                    .stroke(palette.cardBorder.opacity(0.5), style: StrokeStyle(lineWidth: 8, lineCap: .round))
                                    .frame(width: 112, height: 56)

                                MiniPowerArc(progress: powerFraction)
                                    .stroke(
                                        AngularGradient(
                                            colors: palette.isRedNightVision
                                                ? [palette.secondaryText, palette.accent, palette.danger]
                                                : [.green, .yellow, .orange, .red],
                                            center: .bottom,
                                            startAngle: .degrees(180),
                                            endAngle: .degrees(360)
                                        ),
                                        style: StrokeStyle(lineWidth: 8, lineCap: .round)
                                    )
                                    .frame(width: 112, height: 56)
                                    .animation(.easeOut(duration: 0.3), value: powerFraction)

                                Text(store.formatPower(store.currentSmoothedWatts))
                                    .font(.system(size: 13, weight: .black, design: .rounded))
                                    .foregroundStyle(palette.primaryText)
                                    .offset(y: 12)
                            }

                            if store.isHeartRateSynced {
                                Text("♥ \(store.liveHeartRateBpm) BPM")
                                    .font(.system(size: 11, weight: .heavy))
                                    .foregroundStyle(palette.danger)
                                    .padding(.top, 4)
                            }
                        }
                        .frame(width: 120)

                        // Right Wing: ELEV above CAD
                        VStack(spacing: 6) {
                            wingStat(value: elevStr, label: "ELEV")
                                .padding(.trailing, 14)
                            wingStat(value: cadStr, label: "CAD")
                        }
                        .frame(maxWidth: .infinity)
                    }
                    .padding(.horizontal, 12)
                    .padding(.bottom, 10)
                }
            }
            .frame(height: 222)
            .padding(.horizontal, 10)
        }
    }

    private func northModeButton(_ label: String, isTrueNorth: Bool) -> some View {
        let active = (store.useTrueNorth == isTrueNorth)
        return Button {
            store.useTrueNorth = isTrueNorth
        } label: {
            Text(label)
                .font(.system(size: 9, weight: .black))
                .padding(.horizontal, 8)
                .padding(.vertical, 3)
                .background(active ? palette.accent : Color.clear)
                .foregroundStyle(active ? .white : palette.secondaryText)
                .clipShape(Capsule())
        }
    }

    private func wingStat(value: String, label: String) -> some View {
        VStack(spacing: 0) {
            Text(value)
                .font(.system(size: 13, weight: .bold, design: .rounded))
                .foregroundStyle(palette.primaryText)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
            Text(label)
                .font(.system(size: 8, weight: .black))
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

/// Far-bottom multifunctional Speed Heatmap Key + dynamic Map Scale Bar.
struct SpeedKeyAndScaleBar: View {
    let palette: RuckPalette
    let minSpeedMps: Double
    let maxSpeedMps: Double
    let cameraDistanceMeters: Double
    let isImperial: Bool

    var body: some View {
        HStack(spacing: 12) {
            // Speed Heatmap Key
            VStack(alignment: .leading, spacing: 2) {
                HStack {
                    Text(speedLabel(minSpeedMps))
                    Spacer()
                    Text("SPEED")
                    Spacer()
                    Text(speedLabel(maxSpeedMps))
                }
                .font(.system(size: 9, weight: .bold, design: .monospaced))
                .foregroundStyle(palette.secondaryText)

                LinearGradient(
                    colors: palette.isRedNightVision
                        ? [Color(red: 0.45, green: 0.05, blue: 0.05), palette.danger]
                        : SpeedHeatmapPalette.rampColors,
                    startPoint: .leading,
                    endPoint: .trailing
                )
                .frame(height: 5)
                .clipShape(Capsule())
            }
            .frame(maxWidth: .infinity)

            // Dynamic Map Scale Bar
            let scaleInfo = computeScaleBar(cameraDistanceMeters: cameraDistanceMeters, isImperial: isImperial)
            VStack(alignment: .trailing, spacing: 2) {
                Text(scaleInfo.label)
                    .font(.system(size: 9, weight: .bold, design: .monospaced))
                    .foregroundStyle(palette.primaryText)
                HStack(spacing: 0) {
                    Rectangle().frame(width: 1.5, height: 6)
                    Rectangle().frame(width: scaleInfo.widthPt, height: 2)
                    Rectangle().frame(width: 1.5, height: 6)
                }
                .foregroundStyle(palette.primaryText)
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(palette.cardBackground.opacity(0.90))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
        .cornerRadius(10)
    }

    private func speedLabel(_ mps: Double) -> String {
        if isImperial {
            return String(format: "%.1f mph", mps * 2.23694)
        } else {
            return String(format: "%.1f km/h", mps * 3.6)
        }
    }

    private func computeScaleBar(cameraDistanceMeters: Double, isImperial: Bool) -> (label: String, widthPt: CGFloat) {
        // Approximate ground span visible across ~25% of screen width
        let approxBarMeters = max(10.0, cameraDistanceMeters * 0.14)
        if isImperial {
            let feet = approxBarMeters * 3.28084
            if feet >= 2640 {
                let miles = feet / 5280.0
                let nice = niceStep(miles)
                return (nice >= 1 ? String(format: "%.0f mi", nice) : String(format: "%.2f mi", nice), 66)
            } else {
                let nice = niceStep(feet)
                return (String(format: "%.0f ft", nice), 66)
            }
        } else {
            if approxBarMeters >= 1000 {
                let km = approxBarMeters / 1000.0
                let nice = niceStep(km)
                return (nice >= 1 ? String(format: "%.0f km", nice) : String(format: "%.1f km", nice), 66)
            } else {
                let nice = niceStep(approxBarMeters)
                return (String(format: "%.0f m", nice), 66)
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

private struct DomeBackgroundShape: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        let corner = min(rect.width / 2, rect.height * 0.92)
        path.move(to: CGPoint(x: rect.minX, y: rect.maxY))
        path.addLine(to: CGPoint(x: rect.minX, y: rect.maxY - 12))
        path.addQuadCurve(
            to: CGPoint(x: rect.midX, y: rect.minY),
            control: CGPoint(x: rect.minX + corner * 0.15, y: rect.minY)
        )
        path.addQuadCurve(
            to: CGPoint(x: rect.maxX, y: rect.maxY - 12),
            control: CGPoint(x: rect.maxX - corner * 0.15, y: rect.minY)
        )
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY))
        path.closeSubpath()
        return path
    }
}

private struct CompassDomeTicksCanvas: View {
    let headingDegrees: Double
    let northGreen: Color
    let secondaryColor: Color

    var body: some View {
        Canvas { ctx, size in
            let center = CGPoint(x: size.width / 2, y: size.height + 24)
            let radius = min(size.width / 2, size.height) + 12

            for deg in stride(from: 0, to: 360, by: 15) {
                let relDeg = Double(deg) - headingDegrees
                let wrapped = ((relDeg + 540).truncatingRemainder(dividingBy: 360)) - 180
                if abs(wrapped) > 78 { continue }

                let rad = (wrapped - 90.0) * .pi / 180.0
                let isCardinal = (deg % 90 == 0)
                let isNorth = (deg == 0)
                let tickLen: CGFloat = isCardinal ? 11 : 6
                let pOuter = CGPoint(x: center.x + cos(rad) * radius, y: center.y + sin(rad) * radius)
                let pInner = CGPoint(x: center.x + cos(rad) * (radius - tickLen), y: center.y + sin(rad) * (radius - tickLen))

                var line = Path()
                line.move(to: pOuter)
                line.addLine(to: pInner)
                ctx.stroke(
                    line,
                    with: .color(isNorth ? northGreen : secondaryColor.opacity(isCardinal ? 0.9 : 0.45)),
                    lineWidth: isNorth ? 2.4 : (isCardinal ? 1.6 : 1.0)
                )

                if isCardinal {
                    let letter = deg == 0 ? "N" : (deg == 90 ? "E" : (deg == 180 ? "S" : "W"))
                    let labelPoint = CGPoint(
                        x: center.x + cos(rad) * (radius - 20),
                        y: center.y + sin(rad) * (radius - 20)
                    )
                    let text = Text(letter)
                        .font(.system(size: isNorth ? 13 : 10, weight: isNorth ? .black : .bold, design: .rounded))
                        .foregroundColor(isNorth ? northGreen : secondaryColor)
                    ctx.draw(text, at: labelPoint)
                }
            }
        }
        .allowsHitTesting(false)
    }
}

private struct MiniPowerArc: Shape {
    var progress: Double

    var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }

    func path(in rect: CGRect) -> Path {
        var path = Path()
        let radius = min(rect.width / 2 - 6, rect.height - 6)
        let center = CGPoint(x: rect.midX, y: rect.maxY - 4)
        path.addArc(
            center: center,
            radius: radius,
            startAngle: .degrees(180),
            endAngle: .degrees(180 + 180 * progress),
            clockwise: false
        )
        return path
    }
}
