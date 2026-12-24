import SwiftUI

private enum TelegramTab: Int, CaseIterable, Identifiable {
    case myCloud = 0
    case channels = 1
    case library = 2

    var id: Int { rawValue }
    var title: String {
        switch self {
        case .myCloud: return "My Cloud"
        case .channels: return "Channels"
        case .library: return "Library"
        }
    }
    var icon: String {
        switch self {
        case .myCloud: return "cloud"
        case .channels: return "megaphone"
        case .library: return "folder"
        }
    }
}

/// Telegram Cloud view mirroring Android's `TelegramScreen.kt` obsidian monochrome UX:
/// supports Bot link code (`ARCH-XXXX` via `KryptonGatewayClient`) and native `TDLibFramework`
/// phone/OTP/2FA streaming with local loopback HTTP range proxy.
struct TelegramCloudView: View {
    @EnvironmentObject private var store: KryptonStore
    @StateObject private var tdlib = TDLibClient.shared
    @Environment(\.dismiss) private var dismiss

    @State private var selectedTab: TelegramTab = .myCloud
    @State private var botCode: String = ""
    @State private var phoneInput: String = ""
    @State private var otpInput: String = ""
    @State private var passwordInput: String = ""
    @State private var showGuide: Bool = false
    @State private var useNativeTDLibAuth: Bool = false
    @State private var authError: String?
    @State private var isConnecting: Bool = false
    @State private var selectedChat: TelegramChatItem?
    @State private var isTokenLinked: Bool = !KeychainStore.string(for: "krypton_approval_token").orEmpty.isEmpty

    var body: some View {
        ZStack(alignment: .bottom) {
            KryptonTheme.pureBlack.ignoresSafeArea()

            VStack(spacing: 0) {
                topBar
                if tdlib.authState == .ready || isTokenLinked {
                    authenticatedContent
                } else {
                    connectScreen
                }
            }

            if tdlib.authState == .ready || isTokenLinked {
                bottomCapsule
                    .padding(.bottom, 12)
            }
        }
        .preferredColorScheme(.dark)
        .onAppear {
            if useNativeTDLibAuth {
                tdlib.startIfConfigured()
            }
        }
    }

    private var topBar: some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text("Telegram Cloud")
                    .font(.headline.weight(.bold))
                    .foregroundStyle(.white)
                HStack(spacing: 6) {
                    Circle()
                        .fill((tdlib.authState == .ready || isTokenLinked) ? Color(hex: 0x4ADE80) : KryptonTheme.textMuted)
                        .frame(width: 7, height: 7)
                    Text(statusSubtitle)
                        .font(.caption2)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }
            }
            Spacer()
            if tdlib.authState == .ready || isTokenLinked {
                Menu {
                    Button("Refresh Chats") { tdlib.loadChats() }
                    Button("Disconnect", role: .destructive) {
                        KeychainStore.delete(for: "krypton_approval_token")
                        isTokenLinked = false
                        tdlib.logout()
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .foregroundStyle(.white)
                        .frame(width: 36, height: 36)
                        .kryptonCard(cornerRadius: 18, fill: KryptonTheme.cardSurface)
                }
            }
            Button { dismiss() } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(KryptonTheme.textSilver)
                    .frame(width: 36, height: 36)
                    .kryptonCard(cornerRadius: 18, fill: KryptonTheme.cardSurface)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
    }

    private var statusSubtitle: String {
        if tdlib.authState == .ready { return tdlib.currentUserLabel.isEmpty ? "TDLib connected" : tdlib.currentUserLabel }
        if isTokenLinked { return "Bot token linked" }
        return tdlib.isTDLibLinked ? "Ready to connect" : "Gateway mode"
    }

    private var connectScreen: some View {
        ScrollView(.vertical, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 18) {
                VStack(alignment: .leading, spacing: 8) {
                    Image(systemName: "paperplane.fill")
                        .font(.system(size: 28))
                        .foregroundStyle(Color(hex: 0x111114))
                        .frame(width: 56, height: 56)
                        .background(Circle().fill(Color(hex: 0xE5E5EA)))
                    Text("Connect Telegram Cloud")
                        .font(.title2.weight(.bold))
                        .foregroundStyle(.white)
                    Text("Paste the code from @kryptonplayerbot to stream and save your Telegram videos in HD.")
                        .font(.subheadline)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }

                if !useNativeTDLibAuth {
                    HStack(spacing: 8) {
                        TextField("ARCH-XXXX or bot link", text: $botCode)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .foregroundStyle(.white)
                            .padding(14)
                            .kryptonCard(cornerRadius: 14, fill: Color(hex: 0x1C1C1E))
                        Button {
                            if let clip = UIPasteboard.general.string {
                                botCode = clip.trimmingCharacters(in: .whitespacesAndNewlines)
                            }
                        } label: {
                            Text("Paste")
                                .font(.caption.weight(.bold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 14)
                                .frame(height: 48)
                                .kryptonCard(cornerRadius: 14, fill: Color(hex: 0x28282E))
                        }
                    }

                    HStack(spacing: 8) {
                        Link("Open Bot", destination: URL(string: "https://t.me/kryptonplayerbot")!)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .kryptonCard(cornerRadius: 16, fill: Color(hex: 0x1C1C1E))
                        ForEach(["/start", "/token", "/learn"], id: \.self) { cmd in
                            Button(cmd) {
                                UIPasteboard.general.string = cmd
                                store.showToast("Copied \(cmd)")
                            }
                            .font(.caption.monospaced().weight(.semibold))
                            .foregroundStyle(KryptonTheme.textSilver)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .kryptonCard(cornerRadius: 16, fill: Color(hex: 0x1C1C1E))
                        }
                    }

                    if let authError {
                        Text(authError)
                            .font(.caption)
                            .foregroundStyle(KryptonTheme.destructiveAccent)
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .kryptonCard(cornerRadius: 12, fill: KryptonTheme.destructiveSurface)
                    }

                    Button {
                        Task { await linkWithBotCode() }
                    } label: {
                        Group {
                            if isConnecting { ProgressView().tint(Color(hex: 0x111114)) }
                            else { Text("Link Account").font(.subheadline.weight(.bold)) }
                        }
                        .foregroundStyle(Color(hex: 0x111114))
                        .frame(maxWidth: .infinity)
                        .frame(height: 50)
                        .background(Capsule().fill(Color(hex: 0xE5E5EA)))
                    }

                    Text("Token only • Never asks for phone number or OTP")
                        .font(.caption2)
                        .foregroundStyle(KryptonTheme.textMuted)
                        .frame(maxWidth: .infinity)
                } else {
                    nativeTDLibAuthCard
                }

                DisclosureGroup("How Telegram Cloud works", isExpanded: $showGuide) {
                    VStack(alignment: .leading, spacing: 10) {
                        guideBullet("Stream directly in HD", "Adaptive byte-range playback via local loopback proxy without waiting for full downloads.")
                        guideBullet("Offline downloads & auto-cache", "Save videos from channels or Saved Messages with automatic cleanup.")
                        guideBullet("Channels & Watch Party", "Organize channels and sync playback with friends.")
                    }
                    .padding(.top, 10)
                }
                .foregroundStyle(.white)
                .padding(14)
                .kryptonCard(cornerRadius: 18, fill: Color(hex: 0x141519))

                if tdlib.isTDLibLinked && KryptonConfig.hasBundledTelegram {
                    Button(useNativeTDLibAuth ? "Switch to Bot Link Code" : "Use Direct TDLib Login (Phone)") {
                        useNativeTDLibAuth.toggle()
                        if useNativeTDLibAuth { tdlib.startIfConfigured() }
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(KryptonTheme.textSection)
                    .frame(maxWidth: .infinity)
                }
            }
            .padding(20)
        }
    }

    private var nativeTDLibAuthCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            switch tdlib.authState {
            case .waitPhoneNumber:
                TextField("+1234567890", text: $phoneInput)
                    .keyboardType(.phonePad)
                    .foregroundStyle(.white)
                    .padding(14)
                    .kryptonCard(cornerRadius: 14, fill: Color(hex: 0x1C1C1E))
                Button("Send Code") { tdlib.submitPhoneNumber(phoneInput) }
                    .buttonStyle(PrimaryMonoButtonStyle())
            case .waitCode:
                TextField("Telegram OTP Code", text: $otpInput)
                    .keyboardType(.numberPad)
                    .foregroundStyle(.white)
                    .padding(14)
                    .kryptonCard(cornerRadius: 14, fill: Color(hex: 0x1C1C1E))
                Button("Verify Code") { tdlib.submitCode(otpInput) }
                    .buttonStyle(PrimaryMonoButtonStyle())
            case .waitPassword:
                SecureField("2FA Cloud Password", text: $passwordInput)
                    .foregroundStyle(.white)
                    .padding(14)
                    .kryptonCard(cornerRadius: 14, fill: Color(hex: 0x1C1C1E))
                Button("Unlock") { tdlib.submitPassword(passwordInput) }
                    .buttonStyle(PrimaryMonoButtonStyle())
            case .unconfigured:
                Text("API_ID and API_HASH secrets are not bundled in this build.")
                    .font(.caption)
                    .foregroundStyle(KryptonTheme.textSecondary)
            default:
                ProgressView().tint(.white)
                    .frame(maxWidth: .infinity)
                    .padding()
            }
            if let status = tdlib.statusMessage {
                Text(status).font(.caption).foregroundStyle(KryptonTheme.textSecondary)
            }
        }
    }

    private var authenticatedContent: some View {
        ScrollView(.vertical, showsIndicators: false) {
            VStack(alignment: .leading, spacing: 16) {
                switch selectedTab {
                case .myCloud:
                    cloudVideosList(tdlib.videos, emptyTitle: "Your Cloud Videos", emptySubtitle: "Select a channel or send videos to Saved Messages via @kryptonplayerbot.")
                case .channels:
                    if tdlib.chats.isEmpty {
                        emptyCard(icon: "megaphone", title: "No channels loaded", subtitle: isTokenLinked ? "Channel feed syncs via your gateway when online." : "Pull or tap refresh to load your Telegram channels.")
                    } else {
                        ForEach(tdlib.chats) { chat in
                            Button {
                                selectedChat = chat
                                tdlib.loadVideos(in: chat.id)
                                selectedTab = .myCloud
                            } label: {
                                HStack(spacing: 12) {
                                    Circle()
                                        .fill(LinearGradient(colors: [Color(hex: 0x2AABEE), Color(hex: 0x229ED9)], startPoint: .topLeading, endPoint: .bottomTrailing))
                                        .frame(width: 44, height: 44)
                                        .overlay(Text(String(chat.title.prefix(2)).uppercased()).font(.caption.weight(.bold)).foregroundStyle(.white))
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(chat.title).font(.subheadline.weight(.semibold)).foregroundStyle(.white).lineLimit(1)
                                        Text(chat.isChannel ? "Channel" : "Chat").font(.caption).foregroundStyle(KryptonTheme.textMuted)
                                    }
                                    Spacer()
                                    Image(systemName: "chevron.right").foregroundStyle(KryptonTheme.textMuted)
                                }
                                .padding(12)
                                .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                case .library:
                    cloudVideosList(tdlib.activeDownloads, emptyTitle: "Downloads & Offline Cache", emptySubtitle: "Active and completed Telegram downloads appear here.")
                }
            }
            .padding(16)
            .padding(.bottom, 96)
        }
    }

    private func cloudVideosList(_ list: [TelegramVideoItem], emptyTitle: String, emptySubtitle: String) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            if let chat = selectedChat, selectedTab == .myCloud {
                HStack {
                    Text(chat.title).font(.subheadline.weight(.bold)).foregroundStyle(.white)
                    Spacer()
                    Button("All") { selectedChat = nil }.font(.caption).foregroundStyle(KryptonTheme.textSection)
                }
            }
            if list.isEmpty {
                emptyCard(icon: "film.stack", title: emptyTitle, subtitle: emptySubtitle)
            } else {
                ForEach(list) { video in
                    Button {
                        Task {
                            if let streamURL = await tdlib.prepareStreamingURL(for: video) {
                                _ = store.playStreamURL(streamURL.absoluteString, customTitle: video.title)
                                dismiss()
                            } else {
                                store.showToast("Downloading initial buffer...")
                            }
                        }
                    } label: {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(spacing: 12) {
                                Image(systemName: video.isCompleted ? "checkmark.circle.fill" : "play.circle.fill")
                                    .font(.system(size: 24))
                                    .foregroundStyle(video.isCompleted ? KryptonTheme.successAccent : .white)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(video.title).font(.subheadline.weight(.medium)).foregroundStyle(.white).lineLimit(1)
                                    Text("\(ByteCountFormatter.string(fromByteCount: video.sizeBytes, countStyle: .file)) • \(video.durationSeconds)s")
                                        .font(.caption).foregroundStyle(KryptonTheme.textMuted)
                                }
                                Spacer()
                            }
                            if video.isDownloading {
                                ProgressView(value: video.progress).tint(.white)
                            }
                        }
                        .padding(14)
                        .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func emptyCard(icon: String, title: String, subtitle: String) -> some View {
        VStack(spacing: 10) {
            Image(systemName: icon).font(.system(size: 28)).foregroundStyle(KryptonTheme.textMuted)
            Text(title).font(.subheadline.weight(.semibold)).foregroundStyle(.white)
            Text(subtitle).font(.caption).foregroundStyle(KryptonTheme.textSecondary).multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(28)
        .kryptonCard(cornerRadius: 20, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
    }

    private func guideBullet(_ title: String, _ desc: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title).font(.caption.weight(.bold)).foregroundStyle(.white)
            Text(desc).font(.caption2).foregroundStyle(KryptonTheme.textSecondary)
        }
    }

    private var bottomCapsule: some View {
        HStack(spacing: 4) {
            ForEach(TelegramTab.allCases) { tab in
                let active = (selectedTab == tab)
                Button {
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                        selectedTab = tab
                    }
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: tab.icon).font(.system(size: 14))
                        Text(tab.title).font(.caption.weight(.semibold))
                    }
                    .foregroundStyle(active ? .white : KryptonTheme.textMuted)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(active ? Capsule().fill(Color.white.opacity(0.14)) : Capsule().fill(Color.clear))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(5)
        .frame(maxWidth: 320)
        .frame(height: 52)
        .background(Capsule().fill(Color(hex: 0x101114).opacity(0.92)))
        .overlay(Capsule().strokeBorder(Color.white.opacity(0.10), lineWidth: 0.85))
    }

    private func linkWithBotCode() async {
        authError = nil
        let trimmed = botCode.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            authError = "Paste the code from @kryptonplayerbot first."
            return
        }
        guard KryptonConfig.hasBundledArchAPI else {
            authError = "Gateway secrets (ARCH_API_URL / ARCH_CLIENT_KEY) are not configured in this build."
            return
        }
        isConnecting = true
        defer { isConnecting = false }
        do {
            _ = try await KryptonGatewayClient.shared.verifyBotLinkCode(trimmed)
            isTokenLinked = true
            store.showToast("Telegram Cloud linked")
        } catch {
            authError = "Invalid or expired link code."
        }
    }
}

private struct PrimaryMonoButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.subheadline.weight(.bold))
            .foregroundStyle(Color(hex: 0x111114))
            .frame(maxWidth: .infinity)
            .frame(height: 48)
            .background(Capsule().fill(Color(hex: 0xE5E5EA).opacity(configuration.isPressed ? 0.8 : 1)))
    }
}

private extension Optional where Wrapped == String {
    var orEmpty: String { self ?? "" }
}
