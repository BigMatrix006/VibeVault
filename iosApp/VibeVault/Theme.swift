import SwiftUI

/// Exact VibeVault tokens from `app/src/main/java/com/vibevault/app/ui/theme/Theme.kt`.
enum VibeTheme {
    static let onyxDeep = Color(hex: 0x050608)
    static let onyxMid = Color(hex: 0x0D0F14)
    static let smokedGlass = Color(hex: 0x181C24)
    static let platinumBright = Color(hex: 0xF8FAFC)
    static let platinumMid = Color(hex: 0xCBD5E1)
    static let platinumSlate = Color(hex: 0x8A9BB0)
    static let pearlWarm = Color(hex: 0xFFFDF9)
    static let pearlMist = Color(hex: 0xDCEEF2)
    static let pearlLavender = Color(hex: 0xF3EEF8)
    static let pearlSand = Color(hex: 0xEFE6DC)

    static let obsidian = Color(hex: 0x0B0B0F)
    static let surfaceLow = Color(hex: 0x121218)
    static let surfaceCard = Color(hex: 0x1A1A24)
    static let surfaceElevated = Color(hex: 0x242433)
    static let border = Color(hex: 0x2B2B3D)

    static let emerald = Color(hex: 0x1DB954)
    static let emeraldGlow = Color(hex: 0x34E072)
    static let crimson = Color(hex: 0xFF3B5C)
    static let violet = Color(hex: 0xA855F7)

    static let textPrimary = Color(hex: 0xF6F6FA)
    static let textSecondary = Color(hex: 0xA1A1B5)
    static let textMuted = Color(hex: 0x8E8EA2)

    static let platinumText = LinearGradient(
        colors: [platinumBright, pearlWarm, platinumMid],
        startPoint: .leading,
        endPoint: .trailing
    )
    static let motherOfPearlText = LinearGradient(
        colors: [pearlWarm, pearlLavender, pearlMist, pearlSand],
        startPoint: .leading,
        endPoint: .trailing
    )
    static let brushedPlatinumBorder = LinearGradient(
        colors: [platinumBright.opacity(0.38), platinumMid.opacity(0.21), platinumSlate.opacity(0.29)],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )

    static func screenGradient(emeraldAlpha: Double) -> LinearGradient {
        LinearGradient(
            colors: [emerald.opacity(emeraldAlpha), onyxMid, onyxDeep],
            startPoint: .top,
            endPoint: .bottom
        )
    }
}

enum VibeType {
    static let headlineLarge = Font.system(size: 28, weight: .bold)
    static let headlineMedium = Font.system(size: 22, weight: .bold)
    static let titleLarge = Font.system(size: 18, weight: .semibold)
    static let titleMedium = Font.system(size: 15, weight: .semibold)
    static let bodyLarge = Font.system(size: 15, weight: .regular)
    static let bodyMedium = Font.system(size: 13, weight: .regular)
    static let labelLarge = Font.system(size: 13, weight: .semibold)
    static let labelSmall = Font.system(size: 11, weight: .semibold)
}

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255,
            opacity: alpha
        )
    }
}

struct VibeCardBackground: ViewModifier {
    func body(content: Content) -> some View {
        content
            .background(VibeTheme.smokedGlass)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .stroke(VibeTheme.brushedPlatinumBorder, lineWidth: 0.75)
            )
    }
}

extension View {
    func vibeCard() -> some View {
        modifier(VibeCardBackground())
    }
}
