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
