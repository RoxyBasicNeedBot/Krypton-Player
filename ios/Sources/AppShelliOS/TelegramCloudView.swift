#if os(iOS)
import SwiftUI

/// Obsidian monochrome Telegram Cloud browser and streaming sheet backed by TDLib.
struct TelegramCloudView: View {
    @ObservedObject private var client = TDLibClient.shared
    @Environment(\.dismiss) private var dismiss

    @State private var phoneInput = ""
    @State private var codeInput = ""
    @State private var passwordInput = ""
    @State private var selectedChat: TelegramChatItem?
    @State private var preparingVideoID: String?
    @State private var playingItem: KryptonPlayableItem?
    @State private var localNotice: String?

    var body: some View {
        NavigationStack {
            ZStack {
                Color(red: 0.02, green: 0.02, blue: 0.03).ignoresSafeArea()
                Group {
                    if !client.isTDLibLinked || client.authState == .unconfigured {
                        unconfiguredCard
                    } else if client.authState == .initializing || client.authState == .loggingOut {
                        VStack(spacing: 14) {
                            ProgressView()
                                .tint(.white)
                                .controlSize(.large)
                            Text(client.authState == .loggingOut ? "Signing out…" : "Connecting to Telegram…")
                                .font(.subheadline)
                                .foregroundStyle(.white.opacity(0.65))
                        }
                    } else if client.authState == .ready {
                        if let chat = selectedChat {
                            videosList(for: chat)
                        } else {
                            chatsList
                        }
                    } else {
                        authCard
                    }
                }
            }
            .navigationTitle(selectedChat?.title ?? "Telegram Cloud")
            .navigationBarTitleDisplayMode(.inline)
            .toolbarColorScheme(.dark, for: .navigationBar)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    if selectedChat != nil {
                        Button {
                            selectedChat = nil
                        } label: {
                            Label("Chats", systemImage: "chevron.left")
                                .foregroundStyle(.white)
                        }
                    } else {
                        Button("Close") { dismiss() }
                            .foregroundStyle(.white.opacity(0.85))
                    }
                }
                if client.authState == .ready {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button("Log Out") { client.logout() }
                            .foregroundStyle(.white.opacity(0.65))
                    }
                }
            }
            .onAppear {
                client.startIfConfigured()
            }
            .fullScreenCover(item: $playingItem) { item in
                KryptonNativePlayerSheet(item: item)
            }
        }
        .preferredColorScheme(.dark)
    }

    private var unconfiguredCard: some View {
        VStack(spacing: 18) {
            ZStack {
                Circle()
                    .fill(Color.white.opacity(0.08))
                    .frame(width: 72, height: 72)
                Image(systemName: "paperplane.fill")
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundStyle(.white)
            }
            Text("Telegram Cloud Unavailable")
                .font(.title3.weight(.semibold))
                .foregroundStyle(.white)
            Text(client.isTDLibLinked
                 ? "This build is missing Telegram API credentials (`API_ID` and `API_HASH`). Ensure GitHub Secrets are configured before building."
                 : "TDLibFramework is not linked in this build configuration.")
                .font(.subheadline)
                .foregroundStyle(.white.opacity(0.62))
                .multilineTextAlignment(.center)
                .padding(.horizontal, 12)
        }
        .padding(28)
        .background(Color(white: 0.06), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(Color.white.opacity(0.1), lineWidth: 1))
        .padding(20)
    }

    private var authCard: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                HStack(spacing: 14) {
                    ZStack {
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .fill(Color.white.opacity(0.1))
                            .frame(width: 50, height: 50)
                        Image(systemName: "paperplane.fill")
                            .font(.system(size: 22, weight: .semibold))
                            .foregroundStyle(.white)
                    }
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Telegram Cloud")
                            .font(.title3.weight(.bold))
                            .foregroundStyle(.white)
                        Text(authSubtitle)
                            .font(.footnote)
                            .foregroundStyle(.white.opacity(0.6))
                    }
                }

                if case let .error(message) = client.authState {
                    noticeBanner(message)
                }
                if let status = client.statusMessage {
                    noticeBanner(status)
                }

                switch client.authState {
                case .waitPhoneNumber:
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Phone Number")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.white.opacity(0.6))
                        TextField("+91 9876543210", text: $phoneInput)
                            .keyboardType(.phonePad)
                            .textContentType(.telephoneNumber)
                            .padding(14)
                            .background(Color.white.opacity(0.07), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Color.white.opacity(0.12), lineWidth: 1))
                            .foregroundStyle(.white)
                        primaryButton("Send Verification Code") {
                            client.submitPhoneNumber(phoneInput)
                        }
                    }
                case .waitCode:
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Verification Code")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.white.opacity(0.6))
                        TextField("12345", text: $codeInput)
                            .keyboardType(.numberPad)
                            .textContentType(.oneTimeCode)
                            .padding(14)
                            .background(Color.white.opacity(0.07), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Color.white.opacity(0.12), lineWidth: 1))
                            .foregroundStyle(.white)
                        primaryButton("Verify Code") {
                            client.submitCode(codeInput)
                        }
                    }
                case .waitPassword:
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Two-Step Verification Password")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(.white.opacity(0.6))
                        SecureField("Password", text: $passwordInput)
                            .textContentType(.password)
                            .padding(14)
                            .background(Color.white.opacity(0.07), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(Color.white.opacity(0.12), lineWidth: 1))
                            .foregroundStyle(.white)
                        primaryButton("Sign In") {
                            client.submitPassword(passwordInput)
                        }
                    }
                default:
                    EmptyView()
                }
            }
            .padding(24)
            .background(Color(white: 0.06), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(Color.white.opacity(0.1), lineWidth: 1))
            .padding(20)
        }
    }

    private var chatsList: some View {
        List {
            if !client.currentUserLabel.isEmpty {
                Section {
                    HStack(spacing: 12) {
                        Image(systemName: "person.crop.circle.fill")
                            .font(.system(size: 28))
                            .foregroundStyle(.white.opacity(0.85))
                        VStack(alignment: .leading, spacing: 2) {
                            Text(client.currentUserLabel)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                            Text("\(client.chats.count) chats & channels")
                                .font(.caption)
                                .foregroundStyle(.white.opacity(0.55))
                        }
                        Spacer()
                        Button {
                            client.loadChats()
                        } label: {
                            Image(systemName: "arrow.clockwise")
                                .foregroundStyle(.white.opacity(0.75))
                        }
                    }
                    .listRowBackground(Color(white: 0.06))
                }
            }

            Section("Chats & Channels") {
                if client.chats.isEmpty {
                    Text("No chats loaded yet. Pull down or tap refresh.")
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.55))
                        .listRowBackground(Color(white: 0.06))
                } else {
                    ForEach(client.chats) { chat in
                        Button {
                            selectedChat = chat
                            client.loadVideos(in: chat.id)
                        } label: {
                            HStack(spacing: 12) {
                                ZStack {
                                    Circle()
                                        .fill(Color.white.opacity(0.1))
                                        .frame(width: 40, height: 40)
                                    Image(systemName: chat.isChannel ? "megaphone.fill" : "bubble.left.fill")
                                        .font(.system(size: 15))
                                        .foregroundStyle(.white)
                                }
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(chat.title)
                                        .font(.subheadline.weight(.medium))
                                        .foregroundStyle(.white)
                                        .lineLimit(1)
                                    Text(chat.isChannel ? "Channel" : "Chat")
                                        .font(.caption)
                                        .foregroundStyle(.white.opacity(0.5))
                                }
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(.white.opacity(0.35))
                            }
                            .padding(.vertical, 4)
                        }
                        .listRowBackground(Color(white: 0.06))
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .refreshable { client.loadChats() }
    }

    private func videosList(for chat: TelegramChatItem) -> some View {
        let chatVideos = client.videos.filter { $0.chatId == chat.id }
        return List {
            if let localNotice {
                Section {
                    noticeBanner(localNotice)
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets())
                }
            }

            Section("\(chatVideos.count) Videos") {
                if chatVideos.isEmpty {
                    Text("No videos found in this chat yet.")
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.55))
                        .listRowBackground(Color(white: 0.06))
                } else {
                    ForEach(chatVideos) { video in
                        VStack(alignment: .leading, spacing: 10) {
                            HStack(spacing: 12) {
                                ZStack {
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .fill(Color.white.opacity(0.08))
                                        .frame(width: 48, height: 48)
                                    Image(systemName: "film.fill")
                                        .foregroundStyle(.white.opacity(0.85))
                                }
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(video.title)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.white)
                                        .lineLimit(2)
                                    Text("\(KryptonLocalMediaStore.formatBytes(video.sizeBytes)) · \(KryptonLocalMediaStore.formatDuration(Double(video.durationSeconds)))")
                                        .font(.caption)
                                        .foregroundStyle(.white.opacity(0.55))
                                }
                                Spacer()
                            }

                            if video.isDownloading || (video.downloadedBytes > 0 && !video.isCompleted) {
                                ProgressView(value: video.progress)
                                    .tint(.white)
                            }

                            HStack(spacing: 10) {
                                Button {
                                    Task {
                                        preparingVideoID = video.id
                                        localNotice = nil
                                        if video.isCompleted, !video.localPath.isEmpty {
                                            playingItem = KryptonPlayableItem(
                                                title: video.title,
                                                url: URL(fileURLWithPath: video.localPath)
                                            )
                                        } else if let url = await client.prepareStreamingURL(for: video) {
                                            playingItem = KryptonPlayableItem(title: video.title, url: url)
                                        } else {
                                            localNotice = "Starting download — tap Stream again in a few seconds."
                                        }
                                        preparingVideoID = nil
                                    }
                                } label: {
                                    HStack(spacing: 6) {
                                        if preparingVideoID == video.id {
                                            ProgressView().tint(.black).controlSize(.mini)
                                        } else {
                                            Image(systemName: "play.fill")
                                        }
                                        Text(video.isCompleted ? "Play" : "Stream")
                                    }
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(.black)
                                    .padding(.horizontal, 16)
                                    .padding(.vertical, 8)
                                    .background(Color.white, in: Capsule())
                                }
                                .buttonStyle(.plain)

                                if video.isDownloading {
                                    Button {
                                        client.cancelDownload(fileId: video.fileId)
                                    } label: {
                                        Label("Cancel", systemImage: "xmark")
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(.white.opacity(0.85))
                                            .padding(.horizontal, 14)
                                            .padding(.vertical, 8)
                                            .background(Color.white.opacity(0.1), in: Capsule())
                                    }
                                    .buttonStyle(.plain)
                                } else if !video.isCompleted {
                                    Button {
                                        client.startDownload(fileId: video.fileId)
                                    } label: {
                                        Label("Download", systemImage: "arrow.down")
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(.white.opacity(0.85))
                                            .padding(.horizontal, 14)
                                            .padding(.vertical, 8)
                                            .background(Color.white.opacity(0.1), in: Capsule())
                                    }
                                    .buttonStyle(.plain)
                                } else {
                                    Label("Saved", systemImage: "checkmark.circle.fill")
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(.white.opacity(0.65))
                                }
                                Spacer()
                            }
                        }
                        .padding(.vertical, 6)
                        .listRowBackground(Color(white: 0.06))
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .refreshable { client.loadVideos(in: chat.id) }
    }

    private var authSubtitle: String {
        switch client.authState {
        case .waitPhoneNumber: "Sign in with your Telegram phone number"
        case .waitCode: "Enter the code sent by Telegram"
        case .waitPassword: "Enter your 2FA cloud password"
        default: "Direct cloud streaming via TDLib"
        }
    }

    private func primaryButton(_ title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.subheadline.weight(.bold))
                .foregroundStyle(.black)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 14)
                .background(Color.white, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    private func noticeBanner(_ text: String) -> some View {
        Text(text)
            .font(.footnote)
            .foregroundStyle(.white.opacity(0.85))
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}
#endif
