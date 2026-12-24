import SwiftUI

struct KryptonNavigationDock: View {
    @Binding var selectedTab: KryptonTab
    @Namespace private var pillNamespace

    var body: some View {
        HStack(spacing: 4) {
            ForEach(KryptonTab.allCases) { tab in
                let isSelected = (selectedTab == tab)
                Button {
                    if selectedTab != tab {
                        let generator = UIImpactFeedbackGenerator(style: .light)
                        generator.impactOccurred()
                        withAnimation(.spring(response: 0.30, dampingFraction: 0.80)) {
                            selectedTab = tab
                        }
                    }
                } label: {
                    ZStack {
                        if isSelected {
                            Capsule()
                                .fill(KryptonTheme.pillHighlight)
                                .matchedGeometryEffect(id: "dockPill", in: pillNamespace)
                        }
                        if tab == .settings {
                            Image("KryptonLogo")
                                .resizable()
                                .renderingMode(.template)
                                .scaledToFit()
                                .frame(width: 22, height: 22)
                                .foregroundStyle(isSelected ? .white : KryptonTheme.unlitIcon)
                        } else {
                            Image(systemName: isSelected ? tab.selectedSystemIcon : tab.systemIcon)
                                .font(.system(size: 19, weight: isSelected ? .semibold : .regular))
                                .foregroundStyle(isSelected ? .white : KryptonTheme.unlitIcon)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(tab.title)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
        .padding(KryptonTheme.dockInset)
        .frame(height: KryptonTheme.dockHeight)
        .frame(maxWidth: 320)
        .background(
            Capsule()
                .fill(KryptonTheme.chromeBase.opacity(0.86))
                .background(
                    Capsule()
                        .fill(.ultraThinMaterial)
                )
        )
        .overlay(
            Capsule()
                .strokeBorder(KryptonTheme.chromeOutline, lineWidth: 1)
        )
        .overlay(
            Capsule()
                .fill(
                    LinearGradient(
                        colors: [.white.opacity(0.08), .clear],
                        startPoint: .top,
                        endPoint: .center
                    )
                )
                .allowsHitTesting(false)
        )
        .shadow(color: .black.opacity(0.45), radius: 18, x: 0, y: 10)
    }
}
