import SwiftUI
import UniformTypeIdentifiers

struct RootView: View {
    @EnvironmentObject private var store: KryptonStore

    var body: some View {
        ZStack(alignment: .bottom) {
            Group {
                switch store.selectedTab {
                case .home:
                    HomeView()
                case .search:
                    SearchView()
                case .explore:
                    ExploreView()
                case .settings:
                    SettingsHubView()
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            LinearGradient(
                colors: [.clear, KryptonTheme.appBackground(pureBlack: store.pureBlackTheme).opacity(0.92)],
                startPoint: .top,
                endPoint: .bottom
            )
            .frame(height: 110)
            .ignoresSafeArea(edges: .bottom)
            .allowsHitTesting(false)

            VStack(spacing: 12) {
                if let toast = store.toastMessage {
                    Text(toast)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 9)
                        .kryptonCard(cornerRadius: 20, fill: KryptonTheme.elevatedSurface)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }

                KryptonNavigationDock(selectedTab: $store.selectedTab)
            }
            .padding(.horizontal, 18)
            .padding(.bottom, 10)
        }
        .preferredColorScheme(.dark)
        .tint(.white)
        .sheet(isPresented: $store.isShowingStreamSheet) {
            NetworkStreamSheet()
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $store.isShowingTelegramSheet) {
            TelegramCloudView()
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
        }
        .fileImporter(
            isPresented: $store.isShowingFileImporter,
            allowedContentTypes: [.movie, .video, .mpeg4Movie, .quickTimeMovie, .audiovisualContent],
            allowsMultipleSelection: true
        ) { result in
            if case let .success(urls) = result {
                for url in urls {
                    store.importDocument(url: url)
                }
            }
        }
        .fullScreenCover(item: $store.activePlaybackItem) { item in
            PlayerView(item: item)
        }
    }
}
