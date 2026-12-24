import SwiftUI
import UniformTypeIdentifiers

struct SettingsDetailView: View {
    let destination: SettingsDestination
    @EnvironmentObject private var store: KryptonStore
    @StateObject private var discord = DiscordRPCService.shared
    @StateObject private var watchParty = WatchPartyClient.shared

    @State private var tmdbOverrideInput: String = KeychainStore.string(for: "tmdb_api_key_override") ?? ""
    @State private var fanartOverrideInput: String = KeychainStore.string(for: "fanart_api_key_override") ?? ""
    @State private var openSubOverrideInput: String = KeychainStore.string(for: "opensubtitles_api_key_override") ?? ""
    @State private var discordTokenInput: String = ""
    @State private var lyricsSearchInput: String = ""
    @State private var lyricsPreview: [LyricLine] = []
    @State private var partyRoomInput: String = ""
    @State private var backupExportedText: String?
    @State private var showBackupImporter: Bool = false

    var body: some View {
        Form {
            switch destination {
            case .player:
                Section("Playback") {
                    Toggle("Resume where you left off", isOn: $store.resumePlayback)
                    Toggle("Keep screen awake while playing", isOn: $store.keepScreenAwake)
                    Toggle("Auto-play next item", isOn: $store.autoPlayNext)
                    Toggle("Show seek buttons (±\(Int(store.seekIncrementSeconds))s)", isOn: $store.showSeekButtons)
                    Toggle("Show remaining time", isOn: $store.showRemainingTime)
                    Picker("Default aspect ratio", selection: Binding(
                        get: { store.aspectRatioPreset },
                        set: { store.aspectRatioPreset = $0 }
                    )) {
                        ForEach(AspectRatioPreset.allCases) { preset in
                            Text(preset.rawValue).tag(preset)
                        }
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Default playback speed")
                            Spacer()
                            Text(String(format: "%.2gx", store.defaultPlaybackSpeed)).foregroundStyle(KryptonTheme.textSecondary)
                        }
                        Slider(value: $store.defaultPlaybackSpeed, in: 0.25...3.0, step: 0.25).tint(.white)
                    }
                }
            case .decoder:
                Section("Video Engine") {
                    Toggle("Hardware decoding (VideoToolbox)", isOn: $store.hardwareDecoding)
                    Toggle("HDR / EDR Metal tone-mapping", isOn: $store.hdrEnabled)
                    Picker("Anime4K preset", selection: $store.anime4kMode) {
                        Text("Off").tag("Off")
                        Text("Fast").tag("Fast")
                        Text("HQ").tag("HQ")
                    }
                    #if canImport(Libmpv)
                    LabeledContent("Active backend", value: "MPVKit + MoltenVK")
                    #else
                    LabeledContent("Active backend", value: "AVPlayer (fallback)")
                    #endif
                }
            case .audio:
                Section("Audio") {
                    Toggle("Background audio playback", isOn: $store.backgroundAudio)
                    TextField("Preferred audio language (e.g. en, ja)", text: $store.preferredAudioLanguage)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Volume boost")
                            Spacer()
                            Text("\(Int(store.audioBoostPercent))%").foregroundStyle(KryptonTheme.textSecondary)
                        }
                        Slider(value: $store.audioBoostPercent, in: 0...200, step: 5).tint(.white)
                    }
                }
            case .subtitle:
                Section("Subtitles") {
                    TextField("Preferred subtitle language (e.g. en)", text: $store.preferredSubtitleLanguage)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Toggle("Bold subtitle text", isOn: $store.subtitleBold)
                    Toggle("Subtitle background box", isOn: $store.subtitleBackground)
                    Toggle("Apply embedded ASS styles", isOn: $store.applyEmbeddedStyles)
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Subtitle size")
                            Spacer()
                            Text("\(Int(store.subtitleTextSize))").foregroundStyle(KryptonTheme.textSecondary)
                        }
                        Slider(value: $store.subtitleTextSize, in: 20...64, step: 2).tint(.white)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Default delay")
                            Spacer()
                            Text(String(format: "%+.1fs", store.subtitleDelaySeconds)).foregroundStyle(KryptonTheme.textSecondary)
                        }
                        Slider(value: $store.subtitleDelaySeconds, in: -5...5, step: 0.1).tint(.white)
                    }
                }
            case .lyrics:
                Section("LRCLIB Synced Lyrics Tester") {
                    TextField("Search track title...", text: $lyricsSearchInput)
                        .autocorrectionDisabled()
                    Button("Fetch Synced Lyrics") {
                        Task {
                            lyricsPreview = (try? await LyricsService.shared.searchSyncedLyrics(trackTitle: lyricsSearchInput)) ?? []
                            if lyricsPreview.isEmpty { store.showToast("No lyrics found") }
                        }
                    }
                }
                if !lyricsPreview.isEmpty {
                    Section("Preview (\(lyricsPreview.count) lines)") {
                        ForEach(lyricsPreview.prefix(25)) { line in
                            Text(line.text)
                                .font(.subheadline)
                                .foregroundStyle(.white)
                        }
                    }
                }
            case .gestures:
                Section("Touch Controls") {
                    Toggle("Double-tap to seek", isOn: $store.doubleTapSeekEnabled)
                    Toggle("Swipe right for volume", isOn: $store.volumeSwipeGesture)
                    Toggle("Swipe left for brightness", isOn: $store.brightnessSwipeGesture)
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Seek step")
                            Spacer()
                            Text("\(Int(store.seekIncrementSeconds))s").foregroundStyle(KryptonTheme.textSecondary)
                        }
                        Slider(value: $store.seekIncrementSeconds, in: 5...60, step: 5).tint(.white)
                    }
                }
            case .appearance:
                Section("Theme & Layout") {
                    Toggle("Pure Black AMOLED (#000000)", isOn: $store.pureBlackTheme)
                    Toggle("Grid layout in Settings", isOn: $store.gridSettingsLayout)
                    Toggle("Grid view in Library", isOn: $store.libraryGridView)
                    Toggle("Use system font", isOn: $store.useSystemFont)
                    Toggle("High contrast dark mode", isOn: $store.highContrastDark)
                }
            case .mediaLibrary:
                Section("Files") {
                    LabeledContent("Imported videos", value: "\(store.localLibrary.count)")
                    Picker("Sort order", selection: Binding(
                        get: { store.librarySortOrder },
                        set: { store.librarySortOrder = $0 }
                    )) {
                        ForEach(LibrarySortOrder.allCases) { order in
                            Text(order.rawValue).tag(order)
                        }
                    }
                    Button("Import Video from Files") { store.isShowingFileImporter = true }
                    Button("Rescan On My iPhone Folder") {
                        store.scanDocumentsFolder()
                        store.showToast("Library rescanned")
                    }
                }
            case .general:
                Section("Profile") {
                    TextField("Display name", text: $store.displayName)
                    TextField("Cinema bio", text: $store.memberBio)
                    TextField("Region (e.g. US, IN)", text: $store.tmdbRegion)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                }
                Section("API Services Status") {
                    statusRow("Firebase Crashlytics", active: KryptonConfig.hasBundledFirebase)
                    statusRow("Arch Gateway", active: KryptonConfig.hasBundledArchAPI)
                    statusRow("TMDB Metadata", active: KryptonConfig.hasBundledTMDB || !store.effectiveTMDBKey.isEmpty)
                    statusRow("Fanart Artwork", active: KryptonConfig.hasBundledFanart || !KryptonConfig.fanartApiKey.isEmpty)
                    statusRow("OpenSubtitles", active: KryptonConfig.hasBundledOpenSubtitles || !KryptonConfig.openSubtitlesApiKey.isEmpty)
                    statusRow("Discord Client ID", active: KryptonConfig.hasBundledDiscord)
                    statusRow("Telegram TDLib", active: KryptonConfig.hasBundledTelegram)
                }
                Section("Keychain Overrides (Optional)") {
                    SecureField("TMDB v3 API key override", text: $tmdbOverrideInput)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    SecureField("Fanart API key override", text: $fanartOverrideInput)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    SecureField("OpenSubtitles API key override", text: $openSubOverrideInput)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button("Save Overrides to Keychain") {
                        saveKeychainOverride(tmdbOverrideInput, key: "tmdb_api_key_override")
                        saveKeychainOverride(fanartOverrideInput, key: "fanart_api_key_override")
                        saveKeychainOverride(openSubOverrideInput, key: "opensubtitles_api_key_override")
                        store.notifyConfigChanged()
                        store.showToast("Saved securely to Keychain")
                    }
                }
            case .discord:
                Section("Discord Rich Presence") {
                    Toggle("Enable status sharing", isOn: $store.discordRpcEnabled)
                    LabeledContent("Status", value: discord.statusText)
                    if let url = discord.oauthAuthorizeURL() {
                        Link("Authorize via Discord OAuth", destination: url)
                    }
                    SecureField("Discord session token", text: $discordTokenInput)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button(discord.isConnected ? "Reconnect" : "Connect with Token") {
                        Task {
                            let ok = await discord.connectWithToken(discordTokenInput)
                            store.showToast(ok ? "Discord connected" : discord.statusText)
                        }
                    }
                    if discord.isConnected {
                        Button("Disconnect", role: .destructive) {
                            discord.disconnect()
                        }
                    }
                    TextField("Activity template", text: $discord.activityTemplate)
                    Text("Preview: \(discord.formattedPreview(title: store.lastPlayedItem?.title ?? "Blade Runner 2049"))")
                        .font(.caption)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }
            case .watchParty:
                Section("Watch Party") {
                    Toggle("Enable Watch Party sync", isOn: $store.watchPartyEnabled)
                    TextField("Room ID", text: $partyRoomInput)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Button(watchParty.isConnected ? "Leave Room" : "Join Room") {
                        if watchParty.isConnected {
                            watchParty.disconnect()
                        } else {
                            let token = KeychainStore.string(for: "krypton_approval_token") ?? ""
                            watchParty.connect(roomID: partyRoomInput, token: token)
                        }
                    }
                    if let status = watchParty.statusMessage {
                        Text(status).font(.caption).foregroundStyle(KryptonTheme.textSecondary)
                    }
                }
            case .storage:
                Section("Usage") {
                    LabeledContent("Cache size", value: store.formattedByteCount(store.cacheSizeBytes))
                    LabeledContent("Stream history entries", value: "\(store.streamHistory.count)")
                    Button("Clear Cache", role: .destructive) { store.clearCaches() }
                    Button("Clear Stream History", role: .destructive) { store.clearStreamHistory() }
                }
            case .stats:
                Section("Activity") {
                    let minutes = Int(store.totalWatchedSeconds / 60)
                    LabeledContent("Total watched", value: minutes >= 60 ? "\(minutes / 60)h \(minutes % 60)m" : "\(minutes)m")
                    LabeledContent("Completed titles", value: "\(store.videosCompletedCount)")
                    LabeledContent("Library items", value: "\(store.localLibrary.count)")
                    LabeledContent("Saved streams", value: "\(store.streamHistory.count)")
                }
            case .backup:
                Section("Export & Restore") {
                    Button("Copy JSON Backup to Clipboard") {
                        if let data = store.exportBackupJSON(), let text = String(data: data, encoding: .utf8) {
                            UIPasteboard.general.string = text
                            backupExportedText = "Copied \(data.count) bytes to clipboard."
                            store.showToast("Backup copied")
                        }
                    }
                    Button("Restore from Clipboard JSON") {
                        if let raw = UIPasteboard.general.string, let data = raw.data(using: .utf8) {
                            _ = store.importBackupJSON(data)
                        }
                    }
                    Button("Import Backup File (.json)") {
                        showBackupImporter = true
                    }
                    if let note = backupExportedText {
                        Text(note).font(.caption).foregroundStyle(KryptonTheme.textSecondary)
                    }
                }
            case .updates:
                Section("Release") {
                    LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.16.143")
                    LabeledContent("Channel", value: "iOS Native (MPVKit + TDLib)")
                    Link("Open GitHub Releases", destination: URL(string: "https://github.com/RoxyBasicNeedBot/Krypton-Player/releases")!)
                }
            case .about:
                Section("Krypton Player") {
                    LabeledContent("Platform", value: "iOS (SwiftUI)")
                    LabeledContent("License", value: "AGPL-3.0")
                    Link("GitHub Repository", destination: URL(string: "https://github.com/RoxyBasicNeedBot/Krypton-Player")!)
                    Link("Telegram Community", destination: URL(string: "https://t.me/KryptonPlayer")!)
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(KryptonTheme.appBackground(pureBlack: store.pureBlackTheme).ignoresSafeArea())
        .navigationTitle(destination.title)
        .navigationBarTitleDisplayMode(.inline)
        .fileImporter(
            isPresented: $showBackupImporter,
            allowedContentTypes: [.json],
            allowsMultipleSelection: false
        ) { result in
            if case let .success(urls) = result, let url = urls.first {
                let access = url.startAccessingSecurityScopedResource()
                defer { if access { url.stopAccessingSecurityScopedResource() } }
                if let data = try? Data(contentsOf: url) {
                    _ = store.importBackupJSON(data)
                }
            }
        }
    }

    private func statusRow(_ label: String, active: Bool) -> some View {
        HStack {
            Text(label)
            Spacer()
            HStack(spacing: 6) {
                Circle()
                    .fill(active ? KryptonTheme.updateBadge : KryptonTheme.textDisabled)
                    .frame(width: 7, height: 7)
                Text(active ? "Ready" : "Missing")
                    .font(.caption)
                    .foregroundStyle(active ? KryptonTheme.updateBadge : KryptonTheme.textMuted)
            }
        }
    }

    private func saveKeychainOverride(_ value: String, key: String) {
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty {
            KeychainStore.delete(for: key)
        } else {
            KeychainStore.set(trimmed, for: key)
        }
    }
}
