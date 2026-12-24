import SwiftUI

enum KryptonTheme {
    // Pure obsidian monochrome palette matching Android MochiTokens & FamPlayerMonochrome
    static let pureBlack = Color(hex: 0x000000)
    static let charcoalBackground = Color(hex: 0x0F1014)
    static let sheetBackground = Color(hex: 0x0D0D10)
    static let chromeBase = Color(hex: 0x101114)
    static let surface1 = Color(hex: 0x121212)
    static let settingsCard = Color(hex: 0x171718)
    static let settingsCardPressed = Color(hex: 0x212124)
    static let cardSurface = Color(hex: 0x1A1B20)
    static let elevatedSurface = Color(hex: 0x23242A)
    static let controlSurface = Color(hex: 0x26262B)
    static let handle = Color(hex: 0x45454E)
    static let destructiveSurface = Color(hex: 0x231619)
    static let destructiveAccent = Color(hex: 0xF07A70)
    static let pausedAccent = Color(hex: 0xF5E27A)
    static let successAccent = Color(hex: 0x86EF7F)
    static let updateBadge = Color(hex: 0x4ADE80)
    static let textPrimary = Color.white
    static let textSilver = Color(hex: 0xD6D6DC)
    static let textSecondary = Color.white.copyAlpha(0.62)
    static let textSection = Color(hex: 0xAEAEB2)
    static let textMuted = Color(hex: 0x8E8E96)
    static let textDisabled = Color(hex: 0x64646C)
    static let inkOnWhite = Color(hex: 0x0E0E10)
    static let hairlineBorder = Color.white.copyAlpha(0.09)
    static let settingsCardBorder = Color.white.copyAlpha(0.055)
    static let chromeOutline = Color(hex: 0x2C2F3A).copyAlpha(0.58)
    static let pillHighlight = Color.white.copyAlpha(0.12)
    static let unlitIcon = Color.white.copyAlpha(0.70)

    static let dockHeight: CGFloat = 64
    static let dockInset: CGFloat = 8
    static let settingsCardCornerRadius: CGFloat = 20
    static let settingsCardHeight: CGFloat = 108
    static let settingsGridGap: CGFloat = 10
    static let sheetCornerRadius: CGFloat = 24

    static func appBackground(pureBlack: Bool) -> Color {
        pureBlack ? Self.pureBlack : Self.charcoalBackground
    }
}

extension Color {
    init(hex: UInt32, opacity: Double = 1.0) {
        let red = Double((hex >> 16) & 0xFF) / 255.0
        let green = Double((hex >> 8) & 0xFF) / 255.0
        let blue = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: red, green: green, blue: blue, opacity: opacity)
    }

    func copyAlpha(_ opacity: Double) -> Color {
        self.opacity(opacity)
    }
}

struct KryptonCardModifier: ViewModifier {
    var cornerRadius: CGFloat = KryptonTheme.settingsCardCornerRadius
    var fill: Color = KryptonTheme.cardSurface
    var border: Color = KryptonTheme.hairlineBorder

    func body(content: Content) -> some View {
        content
            .background(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .fill(fill)
            )
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .strokeBorder(border, lineWidth: 1)
            )
    }
}

extension View {
    func kryptonCard(
        cornerRadius: CGFloat = KryptonTheme.settingsCardCornerRadius,
        fill: Color = KryptonTheme.cardSurface,
        border: Color = KryptonTheme.hairlineBorder
    ) -> some View {
        modifier(KryptonCardModifier(cornerRadius: cornerRadius, fill: fill, border: border))
    }
}
