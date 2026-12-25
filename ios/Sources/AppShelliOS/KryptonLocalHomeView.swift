#if os(iOS)
import SwiftUI
import UniformTypeIdentifiers

/// Monochrome Local Home screen mirroring Android's Home: Krypton Player header,
/// dedicated Telegram Cloud paper-plane button, local storage folders & videos.
struct KryptonLocalHomeView: View {
    @StateObject private var mediaStore = KryptonLocalMediaStore.shared
    @ObservedObject private var telegramService = KryptonTelegramService.shared

    let onAddServer: () -> Void
    let onShowSettings: () -> Void

    @State private var showTelegram = false
    @State private var showFileImporter = false
    @State private var showFolderImporter = false
    @State private var playingItem: KryptonPlayableItem?
    @State private var durations: [String: Double] = [:]

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            ScrollView {
                VStack(alignment: .leading, spacing: 24) {
                    headerBar
                    quickActionsRow
                    if let error = mediaStore.lastError {
                        Text(error)
                            .font(.footnote)
                            .foregroundStyle(.white.opacity(0.8))
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Color.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    foldersSection
                    videosSection
                }
                .padding(.horizontal, 18)
                .padding(.top, 8)
                .padding(.bottom, 100)
            }
            .refreshable { mediaStore.reload() }
        }
        .toolbar(.hidden, for: .navigationBar)
        .onAppear { mediaStore.reload() }
        .sheet(isPresented: $showTelegram) {
            TelegramCloudView()
        }
        .fileImporter(
            isPresented: $showFolderImporter,
            allowedContentTypes: [.folder],
            allowsMultipleSelection: false
        ) { result in
            if case let .success(urls) = result, let url = urls.first {
                mediaStore.addExternalURL(url)
            }
        }
        .fileImporter(
            isPresented: $showFileImporter,
            allowedContentTypes: KryptonLocalMediaStore.supportedContentTypes,
            allowsMultipleSelection: true
        ) { result in
            if case let .success(urls) = result {
                for url in urls {
                    mediaStore.addExternalURL(url)
                }
                if let first = urls.first {
                    playingItem = KryptonPlayableItem(
                        title: first.deletingPathExtension().lastPathComponent,
                        url: first,
                        needsSecurityScope: true
                    )
                }
            }
        }
        .fullScreenCover(item: $playingItem) { item in
            KryptonNativePlayerSheet(item: item)
        }
    }

    private var headerBar: some View {
        HStack(spacing: 12) {
            HStack(spacing: 8) {
                Image(systemName: "play.circle.fill")
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(.white)
                Text("Krypton Player")
                    .font(.system(size: 22, weight: .bold, design: .rounded))
                    .foregroundStyle(.white)
            }
            Spacer()
            // Dedicated Telegram Cloud icon button matching Android Home.
            Button {
                showTelegram = true
            } label: {
                ZStack(alignment: .topTrailing) {
                    Circle()
                        .fill(Color.white.opacity(0.1))
                        .frame(width: 40, height: 40)
                        .overlay(Circle().strokeBorder(Color.white.opacity(0.16), lineWidth: 1))
                    Image(systemName: "paperplane.fill")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 40, height: 40)
                    if telegramService.isLinked {
                        Circle()
                            .fill(Color.white)
                            .frame(width: 9, height: 9)
                            .offset(x: -1, y: 1)
                    }
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Telegram Cloud"))

            Button(action: onAddServer) {
                Image(systemName: "plus")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 40, height: 40)
                    .background(Color.white.opacity(0.1), in: Circle())
                    .overlay(Circle().strokeBorder(Color.white.opacity(0.16), lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Connect Server"))

            Button(action: onShowSettings) {
                Image(systemName: "gearshape.fill")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 40, height: 40)
                    .background(Color.white.opacity(0.1), in: Circle())
                    .overlay(Circle().strokeBorder(Color.white.opacity(0.16), lineWidth: 1))
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("Settings"))
        }
    }

    private var quickActionsRow: some View {
        VStack(spacing: 12) {
            Button {
                showTelegram = true
            } label: {
                HStack(spacing: 14) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(Color.white)
                            .frame(width: 44, height: 44)
                        Image(systemName: "paperplane.fill")
                            .font(.system(size: 19, weight: .bold))
                            .foregroundStyle(.black)
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Telegram Cloud")
                            .font(.headline)
                            .foregroundStyle(.white)
                        Text(telegramService.isLinked
                             ? "\(telegramService.cloudVideos.count) cloud · \(telegramService.channels.count) channels"
                             : "Link with token from @kryptonplayerbot")
                            .font(.caption)
                            .foregroundStyle(.white.opacity(0.6))
                    }
                    Spacer()
                    Image(systemName: "chevron.right")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.white.opacity(0.45))
                }
                .padding(14)
                .background(Color(white: 0.08), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(Color.white.opacity(0.12), lineWidth: 1))
            }
            .buttonStyle(.plain)

            HStack(spacing: 10) {
                Button {
                    showFolderImporter = true
                } label: {
                    Label("Add Folder", systemImage: "folder.badge.plus")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 13)
                        .background(Color(white: 0.08), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Color.white.opacity(0.12), lineWidth: 1))
                }
                .buttonStyle(.plain)

                Button {
                    showFileImporter = true
                } label: {
                    Label("Open Video", systemImage: "play.rectangle.fill")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.black)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 13)
                        .background(Color.white, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var foldersSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Folders")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(.white)
                Spacer()
                Text("\(mediaStore.folders.count)")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.white.opacity(0.55))
            }

            ForEach(mediaStore.folders) { folder in
                NavigationLink {
                    KryptonLocalFolderDetailView(folder: folder, mediaStore: mediaStore)
                } label: {
                    HStack(spacing: 14) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .fill(Color.white.opacity(0.08))
                                .frame(width: 52, height: 52)
                            Image(systemName: folder.isAppDocuments ? "iphone" : "folder.fill")
                                .font(.system(size: 22))
                                .foregroundStyle(.white.opacity(0.9))
                        }
                        VStack(alignment: .leading, spacing: 3) {
                            Text(folder.name)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                                .lineLimit(1)
                            Text(folder.videoCount == 1 ? "1 Video" : "\(folder.videoCount) Videos")
                                .font(.caption)
                                .foregroundStyle(.white.opacity(0.55))
                        }
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.white.opacity(0.35))
                    }
                    .padding(12)
                    .background(Color(white: 0.06), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Color.white.opacity(0.08), lineWidth: 1))
                }
                .buttonStyle(.plain)
                .contextMenu {
                    if folder.isSecurityScoped {
                        Button(role: .destructive) {
                            mediaStore.removeFolder(folder)
                        } label: {
                            Label("Remove Folder", systemImage: "trash")
                        }
                    }
                }
            }
        }
    }

    private var videosSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Local Videos")
                .font(.title3.weight(.bold))
                .foregroundStyle(.white)

            if mediaStore.videos.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: "film.stack")
                        .font(.system(size: 30))
                        .foregroundStyle(.white.opacity(0.45))
                    Text("No local videos yet")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white.opacity(0.85))
                    Text("Copy files into On My iPhone → Krypton Player, or tap Add Folder / Open Video above.")
                        .font(.caption)
                        .foregroundStyle(.white.opacity(0.5))
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 28)
                .padding(.horizontal, 16)
                .background(Color(white: 0.06), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(Color.white.opacity(0.08), lineWidth: 1))
            } else {
                ForEach(mediaStore.videos) { video in
                    videoRow(video)
                }
            }
        }
    }

    private func videoRow(_ video: KryptonLocalVideo) -> some View {
        Button {
            playingItem = KryptonPlayableItem(
                title: video.title,
                url: video.url,
                needsSecurityScope: video.isSecurityScoped
            )
        } label: {
            HStack(spacing: 14) {
                ZStack {
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(Color.white.opacity(0.08))
                        .frame(width: 56, height: 42)
                    Image(systemName: "play.fill")
                        .font(.system(size: 16))
                        .foregroundStyle(.white)
                }
                VStack(alignment: .leading, spacing: 3) {
                    Text(video.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    HStack(spacing: 6) {
                        Text(video.fileExtension)
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(.white.opacity(0.8))
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(Color.white.opacity(0.12), in: Capsule())
                        Text(KryptonLocalMediaStore.formatBytes(video.sizeBytes))
                            .font(.caption)
                            .foregroundStyle(.white.opacity(0.55))
                        if let duration = durations[video.id] {
                            Text("· \(KryptonLocalMediaStore.formatDuration(duration))")
                                .font(.caption)
                                .foregroundStyle(.white.opacity(0.55))
                        }
                    }
                }
                Spacer()
            }
            .padding(12)
            .background(Color(white: 0.06), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Color.white.opacity(0.08), lineWidth: 1))
        }
        .buttonStyle(.plain)
        .task(id: video.id) {
            if durations[video.id] == nil, let sec = await mediaStore.loadDuration(for: video) {
                durations[video.id] = sec
            }
        }
    }
}

struct KryptonLocalFolderDetailView: View {
    let folder: KryptonLocalFolder
    @ObservedObject var mediaStore: KryptonLocalMediaStore
    @State private var items: [KryptonLocalVideo] = []
    @State private var playingItem: KryptonPlayableItem?

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            List {
                if items.isEmpty {
                    Text("No supported media files in this folder.")
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.55))
                        .listRowBackground(Color(white: 0.06))
                } else {
                    ForEach(items) { video in
                        Button {
                            playingItem = KryptonPlayableItem(
                                title: video.title,
                                url: video.url,
                                needsSecurityScope: video.isSecurityScoped
                            )
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "play.circle.fill")
                                    .font(.system(size: 24))
                                    .foregroundStyle(.white)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(video.title)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.white)
                                        .lineLimit(1)
                                    Text("\(video.fileExtension) · \(KryptonLocalMediaStore.formatBytes(video.sizeBytes))")
                                        .font(.caption)
                                        .foregroundStyle(.white.opacity(0.55))
                                }
                                Spacer()
                            }
                            .padding(.vertical, 4)
                        }
                        .listRowBackground(Color(white: 0.06))
                    }
                }
            }
            .listStyle(.insetGrouped)
            .scrollContentBackground(.hidden)
        }
        .navigationTitle(folder.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarColorScheme(.dark, for: .navigationBar)
        .onAppear { items = mediaStore.videos(in: folder) }
        .fullScreenCover(item: $playingItem) { item in
            KryptonNativePlayerSheet(item: item)
        }
    }
}
#endif
