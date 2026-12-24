import SwiftUI

struct SettingsDetailView: View {
    let destination: SettingsDestination
    @EnvironmentObject private var store: KryptonStore

    var body: some View {
        Form {
            switch destination {
            case .player:
                Section("Playback") {
                    Toggle("Resume where you left off", isOn: $store.resumePlayback)
                    Toggle("Keep screen awake while playing", isOn: $store.keepScreenAwake)
                    Toggle("Show seek buttons (±10s)", isOn: $store.showSeekButtons)
                    Toggle("Show remaining time", isOn: $store.showRemainingTime)
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Default playback speed")
                            Spacer()
                            Text(String(format: "%.2gx", store.defaultPlaybackSpeed))
                                .foregroundStyle(KryptonTheme.textSecondary)
                        }
                        Slider(value: $store.defaultPlaybackSpeed, in: 0.5...2.5, step: 0.25)
                            .tint(.white)
                    }
                }
            case .decoder:
                Section("Engine") {
                    Toggle("Hardware decoding (VideoToolbox)", isOn: $store.hardwareDecoding)
                    LabeledContent("Active backend", value: "AVPlayer (Phase 1)")
                    LabeledContent("Planned backend", value: "MPVKit + Metal")
                }
            case .audio:
                Section("Audio") {
                    Toggle("Background audio playback", isOn: $store.backgroundAudio)
                    TextField("Preferred audio language (e.g. en, ja)", text: $store.preferredAudioLanguage)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                }
            case .subtitle:
                Section("Subtitles") {
                    TextField("Preferred subtitle language (e.g. en)", text: $store.preferredSubtitleLanguage)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    Toggle("Bold subtitle text", isOn: $store.subtitleBold)
                    Toggle("Subtitle background box", isOn: $store.subtitleBackground)
                    Toggle("Apply embedded styles", isOn: $store.applyEmbeddedStyles)
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text("Subtitle size")
                            Spacer()
                            Text("\(Int(store.subtitleTextSize)) pt")
                                .foregroundStyle(KryptonTheme.textSecondary)
                        }
                        Slider(value: $store.subtitleTextSize, in: 12...36, step: 1)
                            .tint(.white)
                    }
                }
            case .lyrics:
                Section("Live Lyrics") {
                    Text("Synced lyrics studio is queued for Phase 2 alongside audio track analysis.")
                        .font(.subheadline)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }
            case .gestures:
                Section("Controls") {
                    Toggle("Double-tap to seek", isOn: $store.doubleTapSeekEnabled)
                    Toggle("Swipe right for volume", isOn: $store.volumeSwipeGesture)
                    Toggle("Swipe left for brightness", isOn: $store.brightnessSwipeGesture)
                }
            case .appearance:
                Section("Theme") {
                    Toggle("Pure Black AMOLED (#000000)", isOn: $store.pureBlackTheme)
                    Toggle("Use system font", isOn: $store.useSystemFont)
                    Toggle("High contrast dark mode", isOn: $store.highContrastDark)
                }
            case .mediaLibrary:
                Section("Files") {
                    LabeledContent("Imported videos", value: "\(store.localLibrary.count)")
                    Button("Import Video from Files") {
                        store.isShowingFileImporter = true
                    }
                    Button("Rescan On My iPhone Folder") {
                        store.scanDocumentsFolder()
                        store.showToast("Library rescanned")
                    }
                }
            case .general:
                Section("Profile") {
                    TextField("Display name", text: $store.displayName)
                }
                Section("Explore Metadata (TMDB)") {
                    SecureField("TMDB v3 API Key", text: $store.tmdbApiKey)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    TextField("Region (e.g. US, IN)", text: $store.tmdbRegion)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                }
            case .discord:
                Section("Discord Rich Presence") {
                    Toggle("Enable status sharing (Phase 3)", isOn: $store.discordRpcEnabled)
                    Text("Rust krypton-core integration will power live Gateway presence in Phase 3.")
                        .font(.caption)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }
            case .watchParty:
                Section("Watch Party") {
                    Toggle("Enable Watch Party (Phase 3)", isOn: $store.watchPartyEnabled)
                    Text("Requires static TDLib integration scheduled for Phase 3.")
                        .font(.caption)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }
            case .storage:
                Section("Usage") {
                    LabeledContent("Cache size", value: store.formattedByteCount(store.cacheSizeBytes))
                    LabeledContent("Stream history entries", value: "\(store.streamHistory.count)")
                    Button("Clear Cache", role: .destructive) {
                        store.clearCaches()
                    }
                    Button("Clear Stream History", role: .destructive) {
                        store.clearStreamHistory()
                    }
                }
            case .stats:
                Section("Activity") {
                    let minutes = Int(store.totalWatchedSeconds / 60)
                    LabeledContent("Total watched", value: minutes >= 60 ? "\(minutes / 60)h \(minutes % 60)m" : "\(minutes)m")
                    LabeledContent("Library items", value: "\(store.localLibrary.count)")
                }
            case .backup:
                Section("Backup & Restore") {
                    Text("Library and stream history are stored locally in Application Support. Export/import sync arrives in Phase 2.")
                        .font(.subheadline)
                        .foregroundStyle(KryptonTheme.textSecondary)
                }
            case .updates:
                Section("Release") {
                    LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0.16.143")
                    LabeledContent("Channel", value: "iOS Phase 1 (Sideload)")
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
    }
}
