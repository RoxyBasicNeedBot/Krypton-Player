#if canImport(SwiftUI)
import CoreModels
import SwiftUI

public struct OnboardingBrandMark: View {
    let brand: PlozzLogoChoice
    let modernAssets: Bundle
    @Environment(\.themePalette) private var palette

    public init(brand: PlozzLogoChoice, modernAssets: Bundle) {
        self.brand = brand
        self.modernAssets = modernAssets
    }

    public var body: some View {
        VStack(spacing: 10) {
            Image(systemName: "play.circle.fill")
                .font(.system(size: 46, weight: .semibold))
                .foregroundStyle(palette.primaryText)
            Text(verbatim: "Krypton Player")
                .font(.system(size: 28, weight: .bold, design: .rounded))
                .tracking(-0.5)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
                .foregroundStyle(palette.primaryText)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(verbatim: "Krypton Player"))
    }
}
#endif
