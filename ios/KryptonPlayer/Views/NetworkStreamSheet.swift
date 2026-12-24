import SwiftUI

private enum NetworkStreamTab: Int, CaseIterable, Identifiable {
    case stream = 0
    case protocols = 1
    case library = 2
    case settings = 3

    var id: Int { rawValue }
    var title: String {
        switch self {
        case .stream: return "Stream"
        case .protocols: return "Hosts"
        case .library: return "Library"
        case .settings: return "Settings"
        }
    }
    var icon: String {
        switch self {
        case .stream: return "play.circle"
        case .protocols: return "magnifyingglass"
        case .library: return "tray.full"
        case .settings: return "slider.horizontal.3"
        }
    }
}

/// Matte Olive-Charcoal palette mirroring Android `NetworkStreamSheet.kt` (`NS_*` tokens).
private enum NSColors {
    static let bg = Color(hex: 0x10120F)
    static let navBg = Color(hex: 0x141613).opacity(0.96)
    static let navActive = Color(hex: 0x2B2F29)
    static let cardDark = Color(hex: 0x181B16).opacity(0.95)
    static let cardGlass = Color(hex: 0x21241F).opacity(0.92)
    static let inputBg = Color(hex: 0x111310).opacity(0.96)
    static let accent = Color(hex: 0xB5BAB1)
    static let accentDot = Color(hex: 0xC4D1BC)
    static let accentInk = Color(hex: 0x141613)
    static let textPrimary = Color(hex: 0xF3F5F1)
    static let textSecondary = Color(hex: 0xC7CBC2)
    static let textMuted = Color(hex: 0x989D94)
    static let danger = Color(hex: 0xF07A70)
    static let border = Color.white.opacity(0.10)
}

struct NetworkStreamSheet: View {
    @EnvironmentObject private var store: KryptonStore
    @Environment(\.dismiss) private var dismiss

    @State private var selectedTab: NetworkStreamTab = .stream
    @State private var urlText: String = ""
    @State private var customTitle: String = ""
    @State private var protocolQuery: String = ""
    @State private var selectedChip: String = "ALL"
    @State private var isResolving: Bool = false
    @State private var resolvedResult: ResolvedStreamResult?
    @State private var errorMessage: String?
    @State private var clipboardHint: String?
    @State private var expandHeaders: Bool = false

    @AppStorage("ns_autoResolve") private var autoResolveHosters: Bool = true
    @AppStorage("ns_downloadNotifications") private var downloadNotifications: Bool = true
    @AppStorage("ns_customReferer") private var customReferer: String = ""
    @AppStorage("ns_customUserAgent") private var customUserAgent: String = ""

    var body: some View {
        ZStack(alignment: .bottom) {
            NSColors.bg.ignoresSafeArea()

            VStack(spacing: 0) {
                topBar
                ScrollView(.vertical, showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 18) {
                        switch selectedTab {
                        case .stream: streamHomeContent
                        case .protocols: protocolsContent
                        case .library: libraryContent
                        case .settings: engineSettingsContent
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 12)
                    .padding(.bottom, 96)
                }
            }

            dockBar
                .padding(.horizontal, 24)
                .padding(.bottom, 12)
        }
        .preferredColorScheme(.dark)
        .onAppear {
            if let clip = UIPasteboard.general.string?.trimmingCharacters(in: .whitespacesAndNewlines),
               !clip.isEmpty,
               URLValidator.validatedPlayableURL(clip) != nil,
               clip != urlText {
                clipboardHint = clip
            }
        }
    }

    private var topBar: some View {
        HStack {
            HStack(spacing: 8) {
                Text("Network Stream")
                    .font(.headline.weight(.bold))
                    .foregroundStyle(NSColors.textPrimary)
                Text("BETA")
                    .font(.system(size: 9, weight: .bold))
                    .foregroundStyle(KryptonTheme.pausedAccent)
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .overlay(Capsule().strokeBorder(KryptonTheme.pausedAccent.opacity(0.65), lineWidth: 1))
            }
            Spacer()
            Button { dismiss() } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(NSColors.textSecondary)
                    .frame(width: 34, height: 34)
                    .background(Circle().fill(NSColors.cardGlass))
            }
        }
        .padding(.horizontal, 18)
        .padding(.vertical, 12)
    }

    private var streamHomeContent: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 10) {
                Text("40+ Supported Hosts")
                    .font(.caption.weight(.bold))
                    .tracking(0.8)
                    .foregroundStyle(NSColors.accentDot)
                Text("Stream Direct or Extract")
                    .font(.title2.weight(.bold))
                    .foregroundStyle(NSColors.textPrimary)
                Text("HLS (.m3u8), DASH (.mpd), MP4, MKV, RTSP, Google Drive, Dropbox, Pixeldrain, X/Twitter, Streamable, and embedded web video.")
                    .font(.caption)
                    .foregroundStyle(NSColors.textMuted)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(18)
            .background(
                RoundedRectangle(cornerRadius: 22, style: .continuous)
                    .fill(LinearGradient(colors: [Color(hex: 0x282D26), Color(hex: 0x1A1E18), Color(hex: 0x111310)], startPoint: .topLeading, endPoint: .bottomTrailing))
            )
            .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(NSColors.border, lineWidth: 1))

            if let hint = clipboardHint {
                HStack(spacing: 10) {
                    Image(systemName: "doc.on.clipboard")
                        .foregroundStyle(NSColors.accentDot)
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Detected from clipboard")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(NSColors.textPrimary)
                        Text(hint)
                            .font(.caption2)
                            .foregroundStyle(NSColors.textMuted)
                            .lineLimit(1)
                    }
                    Spacer()
                    Button("Use") {
                        urlText = hint
                        clipboardHint = nil
                    }
                    .font(.caption.weight(.bold))
                    .foregroundStyle(NSColors.accentInk)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(Capsule().fill(NSColors.accentDot))
                }
                .padding(12)
                .kryptonCard(cornerRadius: 16, fill: NSColors.cardDark, border: NSColors.border)
            }

            VStack(spacing: 10) {
                TextField("Paste stream or hoster URL", text: $urlText)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .keyboardType(.URL)
                    .foregroundStyle(NSColors.textPrimary)
                    .padding(14)
                    .kryptonCard(cornerRadius: 13, fill: NSColors.inputBg, border: NSColors.border)

                TextField("Optional display title", text: $customTitle)
                    .foregroundStyle(NSColors.textPrimary)
                    .padding(14)
                    .kryptonCard(cornerRadius: 13, fill: NSColors.inputBg, border: NSColors.border)
            }

            if let errorMessage {
                Text(errorMessage)
                    .font(.caption)
                    .foregroundStyle(NSColors.danger)
            }

            HStack(spacing: 10) {
                Button {
                    if let clip = UIPasteboard.general.string {
                        urlText = clip.trimmingCharacters(in: .whitespacesAndNewlines)
                        errorMessage = nil
                    }
                } label: {
                    Label("Paste", systemImage: "doc.on.clipboard")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(NSColors.textPrimary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .kryptonCard(cornerRadius: 23, fill: NSColors.cardGlass, border: NSColors.border)
                }

                Button {
                    Task { await resolveAndPlay() }
                } label: {
                    if isResolving {
                        ProgressView().tint(NSColors.accentInk)
                            .frame(maxWidth: .infinity)
                            .frame(height: 46)
                            .background(Capsule().fill(NSColors.accentDot))
                    } else {
                        Label("Resolve & Play", systemImage: "play.fill")
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(NSColors.accentInk)
                            .frame(maxWidth: .infinity)
                            .frame(height: 46)
                            .background(Capsule().fill(NSColors.accentDot))
                    }
                }
                .disabled(isResolving)
            }

            if let resolved = resolvedResult, resolved.sources.count > 1 {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Extracted Qualities (\(resolved.hostName))")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(NSColors.textSecondary)
                    ForEach(resolved.sources) { source in
                        Button {
                            if store.playStreamURL(source.urlString, customTitle: resolved.title ?? customTitle, headers: source.headers) {
                                dismiss()
                            }
                        } label: {
                            HStack {
                                Text(source.label).font(.subheadline.weight(.semibold)).foregroundStyle(NSColors.textPrimary)
                                Spacer()
                                Text(source.quality)
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(NSColors.accentInk)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 4)
                                    .background(Capsule().fill(NSColors.accentDot))
                            }
                            .padding(12)
                            .kryptonCard(cornerRadius: 14, fill: NSColors.cardDark, border: NSColors.border)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            if !store.streamHistory.isEmpty {
                recentList(store.streamHistory.prefix(6).map { $0 }, title: "Recent Streams")
            }
        }
    }

    private var protocolsContent: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Search & Providers")
                .font(.title3.weight(.bold))
                .foregroundStyle(NSColors.textPrimary)

            TextField("Filter hosts or saved URLs", text: $protocolQuery)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .foregroundStyle(NSColors.textPrimary)
                .padding(13)
                .kryptonCard(cornerRadius: 13, fill: NSColors.inputBg, border: NSColors.border)

            let filteredChips = StreamProviderCatalog.filterChips.filter {
                protocolQuery.isEmpty || $0.localizedCaseInsensitiveContains(protocolQuery)
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(filteredChips, id: \.self) { chip in
                        let active = (chip == selectedChip)
                        Button {
                            selectedChip = chip
                        } label: {
                            Text(chip)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(active ? NSColors.accentInk : NSColors.textSecondary)
                                .padding(.horizontal, 12)
                                .frame(height: 32)
                                .background(Capsule().fill(active ? NSColors.accentDot : NSColors.cardDark))
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            let matches = store.streamHistory.filter { entry in
                let chipOk = selectedChip == "ALL"
                    || entry.hostLabel.localizedCaseInsensitiveContains(selectedChip)
                    || entry.urlString.localizedCaseInsensitiveContains(selectedChip)
                let qOk = protocolQuery.isEmpty
                    || entry.title.localizedCaseInsensitiveContains(protocolQuery)
                    || entry.urlString.localizedCaseInsensitiveContains(protocolQuery)
                return chipOk && qOk
            }
            if matches.isEmpty {
                Text("No saved streams match \(selectedChip).")
                    .font(.subheadline)
                    .foregroundStyle(NSColors.textMuted)
                    .padding(.vertical, 24)
            } else {
                recentList(matches, title: "Matching Streams (\(matches.count))")
            }
        }
    }

    private var libraryContent: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("Stream Library")
                    .font(.title3.weight(.bold))
                    .foregroundStyle(NSColors.textPrimary)
                Spacer()
                if !store.streamHistory.isEmpty {
                    Button("Clear All") {
                        store.clearStreamHistory()
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(NSColors.danger)
                }
            }

            if store.streamHistory.isEmpty {
                VStack(spacing: 8) {
                    Image(systemName: "tray")
                        .font(.system(size: 28))
                        .foregroundStyle(NSColors.textMuted)
                    Text("No saved streams yet")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(NSColors.textPrimary)
                    Text("Played network links appear here for quick replay.")
                        .font(.caption)
                        .foregroundStyle(NSColors.textMuted)
                }
                .frame(maxWidth: .infinity)
                .padding(28)
                .kryptonCard(cornerRadius: 20, fill: NSColors.cardDark, border: NSColors.border)
            } else {
                recentList(store.streamHistory, title: "History (\(store.streamHistory.count))")
            }
        }
    }

    private var engineSettingsContent: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Stream Settings")
                .font(.title3.weight(.bold))
                .foregroundStyle(NSColors.textPrimary)

            VStack(spacing: 0) {
                Toggle("Auto-open hoster links", isOn: $autoResolveHosters)
                    .tint(NSColors.accentDot)
                    .foregroundStyle(NSColors.textPrimary)
                    .padding(14)
                Divider().background(Color.white.opacity(0.07))
                Toggle("Download notifications", isOn: $downloadNotifications)
                    .tint(NSColors.accentDot)
                    .foregroundStyle(NSColors.textPrimary)
                    .padding(14)
                Divider().background(Color.white.opacity(0.07))
                Toggle("Hardware video decoding", isOn: $store.hardwareDecoding)
                    .tint(NSColors.accentDot)
                    .foregroundStyle(NSColors.textPrimary)
                    .padding(14)
            }
            .kryptonCard(cornerRadius: 20, fill: NSColors.cardDark, border: NSColors.border)

            DisclosureGroup("Advanced: Website headers", isExpanded: $expandHeaders) {
                VStack(spacing: 10) {
                    TextField("Referer (https://...)", text: $customReferer)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .foregroundStyle(NSColors.textPrimary)
                        .font(.caption.monospaced())
                        .padding(12)
                        .kryptonCard(cornerRadius: 12, fill: NSColors.inputBg, border: NSColors.border)

                    TextField("User-Agent override", text: $customUserAgent)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .foregroundStyle(NSColors.textPrimary)
                        .font(.caption.monospaced())
                        .padding(12)
                        .kryptonCard(cornerRadius: 12, fill: NSColors.inputBg, border: NSColors.border)

                    Button("Reset Headers") {
                        customReferer = ""
                        customUserAgent = ""
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(NSColors.textSecondary)
                }
                .padding(.top, 10)
            }
            .foregroundStyle(NSColors.textPrimary)
            .padding(14)
            .kryptonCard(cornerRadius: 20, fill: NSColors.cardDark, border: NSColors.border)

            Text("Security Guard active: blocks APKs, EXEs, ad/tracker redirects, invalid ports, control characters, and non-video payloads before playback.")
                .font(.caption)
                .foregroundStyle(NSColors.textMuted)
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .kryptonCard(cornerRadius: 18, fill: NSColors.cardDark, border: NSColors.border)
        }
    }

    private func recentList(_ entries: [StreamHistoryEntry], title: String) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.caption.weight(.bold))
                .foregroundStyle(NSColors.textSecondary)
            ForEach(entries) { entry in
                Button {
                    if store.playStreamURL(entry.urlString, customTitle: entry.title) {
                        dismiss()
                    }
                } label: {
                    HStack(spacing: 12) {
                        Image(systemName: "play.circle.fill")
                            .font(.system(size: 22))
                            .foregroundStyle(NSColors.accentDot)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(entry.title)
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(NSColors.textPrimary)
                                .lineLimit(1)
                            Text(entry.hostLabel)
                                .font(.caption)
                                .foregroundStyle(NSColors.textMuted)
                        }
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(NSColors.textMuted)
                    }
                    .padding(12)
                    .kryptonCard(cornerRadius: 16, fill: NSColors.cardDark, border: NSColors.border)
                }
                .buttonStyle(.plain)
            }
        }
    }

    private var dockBar: some View {
        HStack(spacing: 4) {
            ForEach(NetworkStreamTab.allCases) { tab in
                let active = (tab == selectedTab)
                Button {
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                        selectedTab = tab
                    }
                } label: {
                    VStack(spacing: 2) {
                        Image(systemName: tab.icon)
                            .font(.system(size: 16, weight: active ? .semibold : .regular))
                        Text(tab.title)
                            .font(.system(size: 9.5, weight: .semibold))
                    }
                    .foregroundStyle(active ? NSColors.textPrimary : NSColors.textMuted)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .background(active ? Capsule().fill(NSColors.navActive) : Capsule().fill(Color.clear))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(5)
        .frame(height: 58)
        .background(Capsule().fill(NSColors.navBg))
        .overlay(Capsule().strokeBorder(NSColors.border, lineWidth: 1))
    }

    private func resolveAndPlay() async {
        errorMessage = nil
        resolvedResult = nil
        isResolving = true
        defer { isResolving = false }

        var headers: [String: String] = [:]
        if !customReferer.trimmingCharacters(in: .whitespaces).isEmpty {
            headers["Referer"] = customReferer.trimmingCharacters(in: .whitespaces)
        }
        if !customUserAgent.trimmingCharacters(in: .whitespaces).isEmpty {
            headers["User-Agent"] = customUserAgent.trimmingCharacters(in: .whitespaces)
        }

        let result = await StreamHostResolver.shared.resolve(
            rawURL: urlText,
            customHeaders: headers,
            autoResolveHosters: autoResolveHosters
        )
        resolvedResult = result
        if let first = result.sources.first, result.sources.count == 1 {
            if store.playStreamURL(first.urlString, customTitle: customTitle.isEmpty ? result.title : customTitle, headers: first.headers) {
                dismiss()
            }
        } else if result.sources.isEmpty {
            errorMessage = result.diagnostic ?? "Unable to extract a playable video stream."
        }
    }
}
