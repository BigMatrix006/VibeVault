import SwiftUI

enum VibeTheme {
    static let obsidian = Color(red: 11 / 255, green: 11 / 255, blue: 15 / 255)
    static let surfaceLow = Color(red: 18 / 255, green: 18 / 255, blue: 24 / 255)
    static let surfaceCard = Color(red: 26 / 255, green: 26 / 255, blue: 36 / 255)
    static let surfaceElevated = Color(red: 36 / 255, green: 36 / 255, blue: 51 / 255)
    static let border = Color(red: 43 / 255, green: 43 / 255, blue: 61 / 255)
    static let emerald = Color(red: 29 / 255, green: 185 / 255, blue: 84 / 255)
    static let violet = Color(red: 168 / 255, green: 85 / 255, blue: 247 / 255)
    static let crimson = Color(red: 255 / 255, green: 59 / 255, blue: 92 / 255)
    static let textPrimary = Color(red: 246 / 255, green: 246 / 255, blue: 250 / 255)
    static let textSecondary = Color(red: 161 / 255, green: 161 / 255, blue: 181 / 255)
    static let textMuted = Color(red: 110 / 255, green: 110 / 255, blue: 130 / 255)

    static let backgroundGradient = LinearGradient(
        colors: [obsidian, Color(red: 16 / 255, green: 10 / 255, blue: 28 / 255), obsidian],
        startPoint: .topLeading,
        endPoint: .bottomTrailing
    )
}

struct VibeCardBackground: ViewModifier {
    func body(content: Content) -> some View {
        content
            .background(VibeTheme.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .stroke(VibeTheme.border, lineWidth: 1)
            )
    }
}

extension View {
    func vibeCard() -> some View {
        modifier(VibeCardBackground())
    }
}
