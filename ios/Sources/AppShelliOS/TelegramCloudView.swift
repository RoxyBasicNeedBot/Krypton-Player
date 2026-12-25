#if os(iOS)
import SwiftUI
import UIKit

/// Obsidian monochrome Telegram Cloud view matching Android's `TelegramConnectScreen`
/// and `TelegramScreen` — strictly token-based verification via `@kryptonplayerbot` (no phone login).
struct TelegramCloudView: View {
    @ObservedObject private var service = KryptonTelegramService.shared
    @ObservedObject private var tdlib = TDLibClient.shared
    @Environment(\.dismiss) private var dismiss

    private enum CloudTab: String, CaseIterable {
        case cloud = "Cloud"
        case channels = "Channels"
    }

    @State private var codeInput = ""
    @State private var searchQuery = ""
    @State private var activeTab: CloudTab = .cloud
    @State private var showGuideSheet = false
    @State private var showAddChannelSheet = false
    @State private var newChannelInput = ""
    @State private var playingItem: KryptonPlayableItem?

    // Android monochrome obsidian tokens (exact match to TelegramConnectScreen)
    private let canvas = Color.black
    private let surface = Color(red: 0x14 / 255.0, green: 0x15 / 255.0, blue: 0x19 / 255.0)
    private let fieldBg = Color(red: 0x1C / 255.0, green: 0x1C / 255.0, blue: 0x1E / 255.0)
    private let pillBg = Color(red: 0x28 / 255.0, green: 0x28 / 255.0, blue: 0x2E / 255.0)
    private let lightDisc = Color(red: 0xE5 / 255.0, green: 0xE5 / 255.0, blue: 0xEA / 255.0)
    private let darkInk = Color(red: 0x11 / 255.0, green: 0x11 / 255.0, blue: 0x14 / 255.0)
    private let muted = Color(red: 0x8E / 255.0, green: 0x8E / 255.0, blue: 0x93 / 255.0)
    private let errorTint = Color(red: 0xF0 / 255.0, green: 0x7A / 255.0, blue: 0x70 / 255.0)
    private let botURL = URL(string: "https://t.me/kryptonplayerbot")!

    private var cleanedCode: String { KryptonTelegramService.cleanToken(codeInput) }
    private var showDetectedHint: Bool {
        !codeInput.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty &&
        !cleanedCode.isEmpty &&
        cleanedCode != codeInput.trimmingCharacters(in: .whitespacesAndNewlines)
    }
    private var canSubmit: Bool { !service.isLinking && !cleanedCode.isEmpty }

    var body: some View {
        ZStack {
            canvas.ignoresSafeArea()
            if service.isLinked {
                connectedView
            } else {
                connectView
            }
        }
        .preferredColorScheme(.dark)
        .sheet(isPresented: $showGuideSheet) {
            guideSheet
        }
        .sheet(isPresented: $showAddChannelSheet) {
            addChannelSheet
        }
        .fullScreenCover(item: $playingItem) { item in
            KryptonNativePlayerSheet(item: item)
        }
        .task {
            if service.isLinked && service.cloudVideos.isEmpty && service.channels.isEmpty {
                await service.refreshAll()
            }
        }
    }

    // MARK: - Token Verification Screen (Android TelegramConnectScreen parity)

    private var connectView: some View {
        VStack(spacing: 0) {
            // Top bar: Back circle + Guide pill
            HStack {
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 40, height: 40)
                        .background(fieldBg, in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Back"))

                Spacer()

                Button {
                    showGuideSheet = true
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "shield.fill")
                            .font(.system(size: 12, weight: .semibold))
                        Text("Guide")
                            .font(.system(size: 13, weight: .semibold))
                    }
                    .foregroundStyle(.white)
                    .padding(.horizontal, 14)
                    .frame(height: 36)
                    .background(fieldBg, in: Capsule())
                    .overlay(Capsule().strokeBorder(Color.white.opacity(0.08), lineWidth: 0.7))
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 24)
            .padding(.top, 14)
            .padding(.bottom, 6)

            ScrollView {
                VStack(alignment: .leading, spacing: 26) {
                    // Pairing Hero: Krypton mark <-> 3-dot link <-> Telegram plane
                    VStack(alignment: .leading, spacing: 18) {
                        HStack(spacing: 12) {
                            ZStack {
                                Circle()
                                    .fill(fieldBg)
                                    .frame(width: 56, height: 56)
                                    .overlay(Circle().strokeBorder(Color.white.opacity(0.1), lineWidth: 0.75))
                                Image(systemName: "play.circle.fill")
                                    .font(.system(size: 28, weight: .semibold))
                                    .foregroundStyle(.white)
                            }

                            HStack(spacing: 5) {
                                ForEach(0..<3, id: \.self) { idx in
                                    Circle()
                                        .fill(canSubmit || service.isLinking ? Color.white : Color.white.opacity(0.28))
                                        .frame(width: idx == 1 ? 5 : 3.5, height: idx == 1 ? 5 : 3.5)
                                }
                            }

                            ZStack {
                                Circle()
                                    .fill(service.isLinking ? fieldBg : lightDisc)
                                    .frame(width: 56, height: 56)
                                    .overlay(
                                        Circle().strokeBorder(
                                            service.isLinking ? Color.white.opacity(0.14) : Color.clear,
                                            lineWidth: 0.75
                                        )
                                    )
                                if service.isLinking {
                                    ProgressView().tint(.white)
                                } else {
                                    Image(systemName: "paperplane.fill")
                                        .font(.system(size: 24, weight: .semibold))
                                        .foregroundStyle(darkInk)
                                }
                            }
                        }

                        VStack(alignment: .leading, spacing: 8) {
                            Text("Telegram Cloud")
                                .font(.system(size: 34, weight: .bold))
                                .tracking(-1.0)
                                .foregroundStyle(.white)
                            Text("Paste the code from @kryptonplayerbot to stream and save your Telegram videos in HD.")
                                .font(.system(size: 15))
                                .foregroundStyle(muted)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }

                    // LINKING CODE pill input
                    VStack(alignment: .leading, spacing: 10) {
                        Text("LINKING CODE")
                            .font(.system(size: 11, weight: .semibold, design: .monospaced))
                            .tracking(1.0)
                            .foregroundStyle(muted)
                            .padding(.leading, 4)

                        HStack(spacing: 10) {
                            Image(systemName: "key.horizontal.fill")
                                .font(.system(size: 16, weight: .medium))
                                .foregroundStyle(codeInput.isEmpty ? muted : .white)

                            TextField("", text: $codeInput, prompt: Text("ARCH-XXXX or bot link").foregroundStyle(muted.opacity(0.65)))
                                .font(.system(size: 14, weight: .semibold, design: .monospaced))
                                .foregroundStyle(.white)
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                                .disabled(service.isLinking)
                                .submitLabel(.done)
                                .onSubmit {
                                    if canSubmit {
                                        Task { _ = await service.linkAccount(rawInput: codeInput) }
                                    }
                                }

                            if !codeInput.isEmpty {
                                Button {
                                    codeInput = ""
                                    service.linkError = nil
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(.white.opacity(0.85))
                                        .frame(width: 36, height: 36)
                                        .background(pillBg, in: Circle())
                                }
                                .buttonStyle(.plain)
                                .disabled(service.isLinking)
                            } else {
                                Button {
                                    let pasted = UIPasteboard.general.string?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                                    if !pasted.isEmpty {
                                        codeInput = pasted
                                        service.linkError = nil
                                    } else {
                                        service.linkError = "Clipboard is empty"
                                    }
                                } label: {
                                    HStack(spacing: 5) {
                                        Image(systemName: "doc.on.clipboard")
                                            .font(.system(size: 12, weight: .bold))
                                        Text("Paste")
                                            .font(.system(size: 12.5, weight: .bold))
                                    }
                                    .foregroundStyle(darkInk)
                                    .padding(.horizontal, 14)
                                    .frame(height: 36)
                                    .background(lightDisc, in: Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.leading, 18)
                        .padding(.trailing, 8)
                        .frame(height: 56)
                        .background(fieldBg, in: Capsule())
                        .overlay(
                            Capsule().strokeBorder(
                                service.linkError != nil
                                    ? errorTint.opacity(0.48)
                                    : (canSubmit ? Color.white.opacity(0.22) : Color.white.opacity(0.08)),
                                lineWidth: 0.75
                            )
                        )

                        if showDetectedHint {
                            HStack(spacing: 6) {
                                Image(systemName: "checkmark.circle.fill")
                                    .font(.system(size: 13))
                                    .foregroundStyle(.white.opacity(0.85))
                                Text("Detected code: \(cleanedCode)")
                                    .font(.system(size: 11.5, design: .monospaced))
                                    .foregroundStyle(.white.opacity(0.7))
                                    .lineLimit(1)
                            }
                            .padding(.horizontal, 6)
                        }

                        if let err = service.linkError {
                            HStack(spacing: 8) {
                                Image(systemName: "exclamationmark.circle")
                                    .font(.system(size: 15))
                                    .foregroundStyle(errorTint)
                                Text(err)
                                    .font(.system(size: 13))
                                    .foregroundStyle(errorTint)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 11)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(Color(red: 0x23 / 255.0, green: 0x16 / 255.0, blue: 0x19 / 255.0), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                    }

                    // Primary Connect button
                    Button {
                        Task { _ = await service.linkAccount(rawInput: codeInput) }
                    } label: {
                        HStack(spacing: 10) {
                            if service.isLinking {
                                ProgressView().tint(darkInk)
                                Text("Verifying Token…")
                            } else {
                                Text("Connect Telegram Cloud")
                                Image(systemName: "arrow.right")
                                    .font(.system(size: 14, weight: .bold))
                            }
                        }
                        .font(.system(size: 15.5, weight: .bold))
                        .foregroundStyle(canSubmit ? darkInk : muted)
                        .frame(maxWidth: .infinity)
                        .frame(height: 54)
                        .background(canSubmit ? Color.white : fieldBg, in: Capsule())
                        .overlay(
                            Capsule().strokeBorder(canSubmit ? Color.clear : Color.white.opacity(0.08), lineWidth: 0.75)
                        )
                    }
                    .buttonStyle(.plain)
                    .disabled(!canSubmit)

                    // How to get a token card
                    VStack(alignment: .leading, spacing: 14) {
                        Text("HOW TO GET YOUR CODE")
                            .font(.system(size: 11, weight: .semibold, design: .monospaced))
                            .tracking(1.0)
                            .foregroundStyle(muted)

                        stepRow(number: "1", text: "Open @kryptonplayerbot in Telegram")
                        stepRow(number: "2", text: "Send /token to generate your linking code")
                        stepRow(number: "3", text: "Paste it above — no phone number or OTP required")

                        Link(destination: botURL) {
                            HStack(spacing: 8) {
                                Image(systemName: "paperplane.fill")
                                    .font(.system(size: 14, weight: .semibold))
                                Text("Open @kryptonplayerbot")
                                    .font(.system(size: 14, weight: .semibold))
                                Spacer()
                                Image(systemName: "arrow.up.right")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(muted)
                            }
                            .foregroundStyle(.white)
                            .padding(.horizontal, 14)
                            .frame(height: 46)
                            .background(fieldBg, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Color.white.opacity(0.08), lineWidth: 0.7))
                        }
                    }
                    .padding(18)
                    .background(surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(Color.white.opacity(0.07), lineWidth: 0.75))
                }
                .padding(.horizontal, 24)
                .padding(.top, 20)
                .padding(.bottom, 36)
            }
        }
    }

    private func stepRow(number: String, text: String) -> some View {
        HStack(spacing: 12) {
            Text(number)
                .font(.system(size: 12, weight: .bold, design: .monospaced))
                .foregroundStyle(darkInk)
                .frame(width: 24, height: 24)
                .background(lightDisc, in: Circle())
            Text(text)
                .font(.system(size: 14))
                .foregroundStyle(.white.opacity(0.86))
            Spacer()
        }
    }

    // MARK: - Connected Cloud & Channels Browser (Android TelegramScreen parity)

    private var connectedView: some View {
        VStack(spacing: 0) {
            // Header
            HStack(spacing: 12) {
                Button {
                    if service.selectedChannel != nil {
                        service.selectedChannel = nil
                        service.channelVideos = []
                        searchQuery = ""
                    } else {
                        dismiss()
                    }
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 40, height: 40)
                        .background(fieldBg, in: Circle())
                }
                .buttonStyle(.plain)

                VStack(alignment: .leading, spacing: 2) {
                    Text(service.selectedChannel?.title ?? "Telegram Cloud")
                        .font(.system(size: 18, weight: .bold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                    Text(statusSubtitle)
                        .font(.system(size: 12))
                        .foregroundStyle(muted)
                        .lineLimit(1)
                }

                Spacer()

                if activeTab == .channels && service.selectedChannel == nil {
                    Button {
                        showAddChannelSheet = true
                    } label: {
                        Image(systemName: "plus")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 38, height: 38)
                            .background(fieldBg, in: Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(Text("Add Channel"))
                }

                Menu {
                    Button {
                        Task { await service.refreshAll() }
                    } label: {
                        Label("Refresh", systemImage: "arrow.clockwise")
                    }
                    Button(role: .destructive) {
                        service.disconnect()
                    } label: {
                        Label("Disconnect Account", systemImage: "link.badge.plus")
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 38, height: 38)
                        .background(fieldBg, in: Circle())
                }
            }
            .padding(.horizontal, 18)
            .padding(.top, 12)
            .padding(.bottom, 10)

            // Segmented Tabs (Cloud / Channels)
            if service.selectedChannel == nil {
                HStack(spacing: 8) {
                    ForEach(CloudTab.allCases, id: \.self) { tab in
                        let selected = activeTab == tab
                        Button {
                            activeTab = tab
                            searchQuery = ""
                        } label: {
                            Text(tab == .cloud
                                 ? "Cloud (\(service.cloudVideos.count))"
                                 : "Channels (\(service.channels.count))")
                                .font(.system(size: 13.5, weight: .semibold))
                                .foregroundStyle(selected ? darkInk : .white.opacity(0.75))
                                .frame(maxWidth: .infinity)
                                .frame(height: 38)
                                .background(selected ? Color.white : fieldBg, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 18)
                .padding(.bottom, 10)
            }

            // Search bar
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 14))
                    .foregroundStyle(muted)
                TextField("", text: $searchQuery, prompt: Text(activeTab == .channels && service.selectedChannel == nil ? "Search channels…" : "Search videos…").foregroundStyle(muted.opacity(0.7)))
                    .font(.system(size: 14))
                    .foregroundStyle(.white)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                if !searchQuery.isEmpty {
                    Button { searchQuery = "" } label: {
                        Image(systemName: "xmark.circle.fill").foregroundStyle(muted)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 14)
            .frame(height: 42)
            .background(fieldBg, in: Capsule())
            .padding(.horizontal, 18)
            .padding(.bottom, 10)

            if let msg = service.statusMessage, !msg.isEmpty {
                Text(msg)
                    .font(.caption)
                    .foregroundStyle(.white.opacity(0.75))
                    .padding(.horizontal, 18)
                    .padding(.bottom, 6)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }

            ScrollView {
                LazyVStack(spacing: 10) {
                    if let channel = service.selectedChannel {
                        videosContent(
                            videos: filtered(videos: service.channelVideos),
                            isLoading: service.isLoadingChannelVideos,
                            emptyTitle: "No videos in \(channel.title)",
                            emptySubtitle: "Pull to refresh once videos are posted."
                        )
                    } else if activeTab == .cloud {
                        videosContent(
                            videos: filtered(videos: service.cloudVideos),
                            isLoading: service.isLoadingVideos,
                            emptyTitle: "No cloud videos yet",
                            emptySubtitle: "Forward or send videos to @kryptonplayerbot to stream them here."
                        )
                    } else {
                        channelsContent
                    }
                }
                .padding(.horizontal, 18)
                .padding(.bottom, 40)
            }
            .refreshable {
                await service.refreshAll()
            }
        }
    }

    private var statusSubtitle: String {
        if let ch = service.selectedChannel {
            return ch.username.isEmpty ? "\(service.channelVideos.count) videos" : "@\(ch.username)"
        }
        let name = service.profile?.firstName.isEmpty == false ? service.profile!.firstName : (service.profile?.username ?? "Connected")
        let tdlibTag = tdlib.authState == .ready ? " · TDLib" : ""
        return "\(name)\(tdlibTag)"
    }

    private func filtered(videos: [KryptonTelegramVideo]) -> [KryptonTelegramVideo] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return videos }
        return videos.filter { $0.fileName.lowercased().contains(q) }
    }

    @ViewBuilder
    private func videosContent(
        videos: [KryptonTelegramVideo],
        isLoading: Bool,
        emptyTitle: String,
        emptySubtitle: String
    ) -> some View {
        if isLoading && videos.isEmpty {
            ProgressView().tint(.white).padding(.top, 48)
        } else if videos.isEmpty {
            VStack(spacing: 12) {
                Image(systemName: "film.stack")
                    .font(.system(size: 32))
                    .foregroundStyle(muted)
                Text(emptyTitle)
                    .font(.headline)
                    .foregroundStyle(.white)
                Text(emptySubtitle)
                    .font(.subheadline)
                    .foregroundStyle(muted)
                    .multilineTextAlignment(.center)
            }
            .padding(32)
            .frame(maxWidth: .infinity)
            .background(surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        } else {
            ForEach(videos) { video in
                Button {
                    if let item = service.makePlayableItem(for: video) {
                        playingItem = item
                    }
                } label: {
                    HStack(spacing: 14) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .fill(fieldBg)
                                .frame(width: 56, height: 48)
                            Image(systemName: video.isImage ? "photo" : "play.fill")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(.white)
                        }
                        VStack(alignment: .leading, spacing: 4) {
                            Text(video.fileName)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                                .lineLimit(2)
                                .multilineTextAlignment(.leading)
                            HStack(spacing: 8) {
                                if !video.formattedDuration.isEmpty {
                                    Text(video.formattedDuration)
                                }
                                if !video.formattedSize.isEmpty {
                                    Text(video.formattedSize)
                                }
                            }
                            .font(.caption)
                            .foregroundStyle(muted)
                        }
                        Spacer()
                        Image(systemName: "play.circle.fill")
                            .font(.system(size: 24))
                            .foregroundStyle(.white.opacity(0.9))
                    }
                    .padding(12)
                    .background(surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Color.white.opacity(0.06), lineWidth: 0.7))
                }
                .buttonStyle(.plain)
                .contextMenu {
                    if video.dbId != nil && service.selectedChannel == nil {
                        Button(role: .destructive) {
                            Task { await service.deleteVideo(video) }
                        } label: {
                            Label("Delete from Cloud", systemImage: "trash")
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var channelsContent: some View {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let list = q.isEmpty ? service.channels : service.channels.filter {
            $0.title.lowercased().contains(q) || $0.username.lowercased().contains(q)
        }
        if service.isLoadingChannels && list.isEmpty {
            ProgressView().tint(.white).padding(.top, 48)
        } else if list.isEmpty {
            VStack(spacing: 12) {
                Image(systemName: "antenna.radiowaves.left.and.right")
                    .font(.system(size: 32))
                    .foregroundStyle(muted)
                Text("No channels added")
                    .font(.headline)
                    .foregroundStyle(.white)
                Text("Tap + to connect a public Telegram channel.")
                    .font(.subheadline)
                    .foregroundStyle(muted)
                    .multilineTextAlignment(.center)
                Button {
                    showAddChannelSheet = true
                } label: {
                    Text("Add Channel")
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(darkInk)
                        .padding(.horizontal, 20)
                        .frame(height: 40)
                        .background(Color.white, in: Capsule())
                }
                .buttonStyle(.plain)
                .padding(.top, 4)
            }
            .padding(32)
            .frame(maxWidth: .infinity)
            .background(surface, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        } else {
            ForEach(list) { channel in
                Button {
                    searchQuery = ""
                    Task { await service.fetchChannelVideos(channel: channel) }
                } label: {
                    HStack(spacing: 14) {
                        ZStack {
                            Circle().fill(fieldBg).frame(width: 48, height: 48)
                            Image(systemName: "megaphone.fill")
                                .font(.system(size: 18))
                                .foregroundStyle(.white)
                        }
                        VStack(alignment: .leading, spacing: 3) {
                            Text(channel.title)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                                .lineLimit(1)
                            Text(channel.username.isEmpty ? "\(channel.videoCount) videos" : "@\(channel.username) · \(channel.videoCount) videos")
                                .font(.caption)
                                .foregroundStyle(muted)
                        }
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(muted)
                    }
                    .padding(12)
                    .background(surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(Color.white.opacity(0.06), lineWidth: 0.7))
                }
                .buttonStyle(.plain)
                .contextMenu {
                    Button(role: .destructive) {
                        Task { await service.removeChannel(channel) }
                    } label: {
                        Label("Remove Channel", systemImage: "trash")
                    }
                }
            }
        }
    }

    // MARK: - Supporting Sheets

    private var guideSheet: some View {
        NavigationStack {
            ZStack {
                canvas.ignoresSafeArea()
                VStack(alignment: .leading, spacing: 18) {
                    Text("Token-only auth keeps your Telegram account private — Krypton Player never asks for your phone number, OTP, or 2FA password.")
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.82))
                    VStack(alignment: .leading, spacing: 12) {
                        stepRow(number: "1", text: "Open @kryptonplayerbot inside Telegram.")
                        stepRow(number: "2", text: "Send /token and copy the ARCH-XXXX code or link.")
                        stepRow(number: "3", text: "Tap Paste and Connect Telegram Cloud.")
                        stepRow(number: "4", text: "Forward videos to the bot or add channels to stream instantly.")
                    }
                    .padding(18)
                    .background(surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    Spacer()
                }
                .padding(20)
            }
            .navigationTitle("Telegram Cloud Guide")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { showGuideSheet = false }
                        .foregroundStyle(.white)
                }
            }
        }
        .preferredColorScheme(.dark)
        .presentationDetents([.medium])
    }

    private var addChannelSheet: some View {
        NavigationStack {
            ZStack {
                canvas.ignoresSafeArea()
                VStack(spacing: 16) {
                    TextField("", text: $newChannelInput, prompt: Text("@channelusername").foregroundStyle(muted))
                        .font(.system(size: 15))
                        .foregroundStyle(.white)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .padding(.horizontal, 16)
                        .frame(height: 50)
                        .background(fieldBg, in: Capsule())
                    Button {
                        let value = newChannelInput
                        Task {
                            if await service.addChannel(username: value) {
                                newChannelInput = ""
                                showAddChannelSheet = false
                            }
                        }
                    } label: {
                        Text("Add Channel")
                            .font(.headline)
                            .foregroundStyle(darkInk)
                            .frame(maxWidth: .infinity)
                            .frame(height: 50)
                            .background(Color.white, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    Spacer()
                }
                .padding(20)
            }
            .navigationTitle("Add Channel")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Cancel") { showAddChannelSheet = false }
                        .foregroundStyle(.white.opacity(0.75))
                }
            }
        }
        .preferredColorScheme(.dark)
        .presentationDetents([.fraction(0.32)])
    }
}
#endif
