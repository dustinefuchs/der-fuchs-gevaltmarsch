import SwiftUI
import RuckCore

/// Shared tactical color palette honoring Red Night Vision everywhere while preserving
/// bright-green Compass North (#00E676) across all themes.
struct RuckPalette {
    let isRedNightVision: Bool
    let background: Color
    let cardBackground: Color
    let cardBorder: Color
    let primaryText: Color
    let secondaryText: Color
    let accent: Color
    let warning: Color
    let danger: Color
    /// Compass North is always bright green (#00E676) in all themes, including Red Night Vision.
    let compassNorthGreen: Color = Color(red: 0.0, green: 0.902, blue: 0.463)

    static func forNightMode(_ mode: NightModePreference, colorScheme: ColorScheme) -> RuckPalette {
        if mode == .redNightVision {
            return RuckPalette(
                isRedNightVision: true,
                background: Color(red: 0.03, green: 0.0, blue: 0.0),
                cardBackground: Color(red: 0.11, green: 0.015, blue: 0.015),
                cardBorder: Color(red: 0.42, green: 0.06, blue: 0.06),
                primaryText: Color(red: 1.0, green: 0.28, blue: 0.24),
                secondaryText: Color(red: 0.78, green: 0.22, blue: 0.20),
                accent: Color(red: 0.95, green: 0.18, blue: 0.16),
                warning: Color(red: 1.0, green: 0.38, blue: 0.22),
                danger: Color(red: 1.0, green: 0.16, blue: 0.16)
            )
        }

        let isDark: Bool
        if mode == .dark {
            isDark = true
        } else if mode == .light {
            isDark = false
        } else {
            isDark = (colorScheme == .dark)
        }

        if isDark {
            return RuckPalette(
                isRedNightVision: false,
                background: Color(red: 0.06, green: 0.07, blue: 0.08),
                cardBackground: Color(red: 0.12, green: 0.135, blue: 0.155),
                cardBorder: Color(red: 0.22, green: 0.25, blue: 0.29),
                primaryText: Color.white,
                secondaryText: Color(red: 0.68, green: 0.73, blue: 0.78),
                accent: Color(red: 0.95, green: 0.48, blue: 0.14),
                warning: Color(red: 1.0, green: 0.72, blue: 0.18),
                danger: Color(red: 1.0, green: 0.23, blue: 0.19)
            )
        } else {
            return RuckPalette(
                isRedNightVision: false,
                background: Color(red: 0.95, green: 0.96, blue: 0.97),
                cardBackground: Color.white,
                cardBorder: Color(red: 0.85, green: 0.87, blue: 0.90),
                primaryText: Color(red: 0.10, green: 0.12, blue: 0.14),
                secondaryText: Color(red: 0.40, green: 0.45, blue: 0.50),
                accent: Color(red: 0.86, green: 0.36, blue: 0.07),
                warning: Color(red: 0.85, green: 0.50, blue: 0.0),
                danger: Color(red: 0.85, green: 0.14, blue: 0.12)
            )
        }
    }

    static func preferredColorScheme(for mode: NightModePreference) -> ColorScheme? {
        if mode == .light { return .light }
        if mode == .dark || mode == .redNightVision { return .dark }
        return nil
    }
}

/// Renders the Der Fuchs Gewaltmarsch rucksack-and-fox app icon cleanly inside a rounded badge,
/// matching Android's `AppHeaderIcon` across Light, Dark, and Red Night Vision themes.
struct AppHeaderIconBadge: View {
    let palette: RuckPalette
    var size: CGFloat = 28

    var body: some View {
        Image("AppHeaderIcon")
            .resizable()
            .scaledToFill()
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: size * 0.26, style: .continuous))
            .overlay(
                palette.isRedNightVision
                    ? Color(red: 0.55, green: 0.0, blue: 0.0)
                        .opacity(0.35)
                        .clipShape(RoundedRectangle(cornerRadius: size * 0.26, style: .continuous))
                    : nil
            )
            .overlay(
                RoundedRectangle(cornerRadius: size * 0.26, style: .continuous)
                    .stroke(palette.cardBorder, lineWidth: 1)
            )
    }
}

/// Crisp geometric 8-tooth settings gear vector matching Android's `SettingsCogIcon`.
struct SettingsCogIconView: View {
    var size: CGFloat = 16
    var tint: Color = .white

    var body: some View {
        Canvas { ctx, canvasSize in
            let minDim = min(canvasSize.width, canvasSize.height)
            let center = CGPoint(x: canvasSize.width / 2.0, y: canvasSize.height / 2.0)
            let outerR = minDim * 0.44
            let baseR = minDim * 0.30
            let innerR = minDim * 0.14
            let strokeW = minDim * 0.12

            for i in 0..<8 {
                let angle = Double(i) * (2.0 * .pi / 8.0)
                var tooth = Path()
                tooth.move(to: CGPoint(x: center.x + cos(angle) * baseR, y: center.y + sin(angle) * baseR))
                tooth.addLine(to: CGPoint(x: center.x + cos(angle) * outerR, y: center.y + sin(angle) * outerR))
                ctx.stroke(tooth, with: .color(tint), style: StrokeStyle(lineWidth: strokeW, lineCap: .round))
            }

            let ringRect = CGRect(x: center.x - baseR, y: center.y - baseR, width: baseR * 2.0, height: baseR * 2.0)
            ctx.stroke(Path(ellipseIn: ringRect), with: .color(tint), lineWidth: strokeW)

            let innerRect = CGRect(x: center.x - innerR, y: center.y - innerR, width: innerR * 2.0, height: innerR * 2.0)
            ctx.fill(Path(ellipseIn: innerRect), with: .color(tint.opacity(0.28)))
        }
        .frame(width: size, height: size)
    }
}

/// Tactical Fox & Gear composite emblem for the Settings screen header, pairing the Der Fuchs
/// geometric fox badge with an overlapping 8-tooth precision gear in a dark cutout halo.
struct FoxAndGearHeaderIcon: View {
    let palette: RuckPalette
    var size: CGFloat = 30

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            AppHeaderIconBadge(palette: palette, size: size)
                .padding(.trailing, 5)
                .padding(.bottom, 3)

            ZStack {
                Circle()
                    .fill(palette.cardBackground)
                    .frame(width: size * 0.58, height: size * 0.58)
                    .overlay(Circle().stroke(palette.accent.opacity(0.85), lineWidth: 1.2))
                SettingsCogIconView(size: size * 0.44, tint: palette.accent)
            }
        }
        .frame(width: size + 5, height: size + 3)
    }
}
