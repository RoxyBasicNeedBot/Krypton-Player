import SwiftUI

struct NetworkStreamSheet: View {
    @EnvironmentObject private var store: KryptonStore
    @Environment(\.dismiss) private var dismiss

    @State private var urlText: String = ""
    @State private var customTitle: String = ""
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack(spacing: 8) {
                            Text("NETWORK STREAM")
                                .font(.caption.weight(.bold))
                                .tracking(1.0)
                                .foregroundStyle(KryptonTheme.textSection)
                            Text("BETA")
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(KryptonTheme.pausedAccent)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .overlay(
                                    Capsule()
                                        .strokeBorder(KryptonTheme.pausedAccent.opacity(0.6), lineWidth: 1)
                                )
                        }
                        Text("Paste any direct HLS (.m3u8), MP4, MOV, or RTSP stream link.")
                            .font(.subheadline)
                            .foregroundStyle(KryptonTheme.textSecondary)
                    }

                    VStack(spacing: 10) {
                        TextField("https://example.com/stream.m3u8", text: $urlText)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .keyboardType(.URL)
                            .foregroundStyle(.white)
                            .padding(14)
                            .kryptonCard(cornerRadius: 14, fill: KryptonTheme.cardSurface)

                        TextField("Optional title", text: $customTitle)
                            .foregroundStyle(.white)
                            .padding(14)
                            .kryptonCard(cornerRadius: 14, fill: KryptonTheme.cardSurface)
                    }

                    if let errorMessage {
                        Text(errorMessage)
                            .font(.caption)
                            .foregroundStyle(KryptonTheme.destructiveAccent)
                    }

                    HStack(spacing: 10) {
                        Button {
                            if let paste = UIPasteboard.general.string {
                                urlText = paste.trimmingCharacters(in: .whitespacesAndNewlines)
                                errorMessage = nil
                            }
                        } label: {
                            Label("Paste", systemImage: "doc.on.clipboard")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 48)
                                .kryptonCard(cornerRadius: 14, fill: KryptonTheme.elevatedSurface)
                        }

                        Button {
                            let ok = store.playStreamURL(urlText, customTitle: customTitle)
                            if ok {
                                dismiss()
                            } else {
                                errorMessage = "Invalid stream URL. Enter a clean http, https, or rtsp link."
                            }
                        } label: {
                            Label("Play Stream", systemImage: "play.fill")
                                .font(.subheadline.weight(.bold))
                                .foregroundStyle(KryptonTheme.inkOnWhite)
                                .frame(maxWidth: .infinity)
                                .frame(height: 48)
                                .background(
                                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                                        .fill(.white)
                                )
                        }
                    }

                    if !store.streamHistory.isEmpty {
                        VStack(alignment: .leading, spacing: 10) {
                            HStack {
                                Text("Recent Streams")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(KryptonTheme.textSection)
                                Spacer()
                                Button("Clear") {
                                    store.clearStreamHistory()
                                }
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(KryptonTheme.destructiveAccent)
                            }

                            ForEach(store.streamHistory) { entry in
                                Button {
                                    if store.playStreamURL(entry.urlString, customTitle: entry.title) {
                                        dismiss()
                                    }
                                } label: {
                                    HStack(spacing: 12) {
                                        Image(systemName: "play.circle")
                                            .font(.system(size: 20))
                                            .foregroundStyle(.white)
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(entry.title)
                                                .font(.subheadline.weight(.medium))
                                                .foregroundStyle(.white)
                                                .lineLimit(1)
                                            Text(entry.hostLabel)
                                                .font(.caption)
                                                .foregroundStyle(KryptonTheme.textMuted)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        Image(systemName: "chevron.right")
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(KryptonTheme.textMuted)
                                    }
                                    .padding(14)
                                    .kryptonCard(cornerRadius: 16, fill: KryptonTheme.settingsCard, border: KryptonTheme.settingsCardBorder)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.top, 6)
                    }
                }
                .padding(20)
            }
            .background(KryptonTheme.sheetBackground.ignoresSafeArea())
            .navigationTitle("Stream URL")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                        .foregroundStyle(.white)
                }
            }
        }
    }
}
