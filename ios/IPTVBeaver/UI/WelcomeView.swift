import SwiftUI

struct WelcomeView: View {
    let initialUrl: String
    let syncState: SyncState
    let onLoadPlaylist: (String) -> Void

    @State private var urlText: String = ""

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                Spacer(minLength: 40)

                Image("BrandLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 84, height: 84)
                    .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))

                Spacer().frame(height: 20)

                (Text("Welcome to IPTV").foregroundColor(BeaverTheme.onSurface) +
                 Text("Beaver").foregroundColor(BeaverTheme.brandBlue))
                    .font(.system(size: 25, weight: .semibold))
                    .multilineTextAlignment(.center)

                Spacer().frame(height: 8)

                Text("Paste your M3U or Xtream playlist link to browse groups, channels, favorites, and stream with AirPlay & PiP.")
                    .font(.system(size: 14))
                    .foregroundColor(BeaverTheme.onSurfaceVariant)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 12)

                Spacer().frame(height: 24)

                VStack(alignment: .leading, spacing: 6) {
                    Text("Playlist URL")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundColor(BeaverTheme.onSurfaceVariant)
                        .padding(.leading, 4)

                    TextField(
                        "http://.../get.php?username=...&type=m3u_plus",
                        text: $urlText
                    )
                    .textInputAutocapitalization(.never)
                    .disableAutocorrection(true)
                    .keyboardType(.URL)
                    .disabled(syncState.isSyncing)
                    .font(.system(size: 14))
                    .foregroundColor(BeaverTheme.onSurface)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 13)
                    .background(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .fill(BeaverTheme.surfaceContainerLow)
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .stroke(BeaverTheme.outlineVariant, lineWidth: 1)
                    )
                }

                Spacer().frame(height: 16)

                Button {
                    onLoadPlaylist(urlText)
                } label: {
                    HStack(spacing: 10) {
                        if syncState.isSyncing {
                            ProgressView()
                                .progressViewStyle(CircularProgressViewStyle(tint: BeaverTheme.onPrimary))
                                .scaleEffect(0.85)
                            Text("Loading… \(formatCount(syncState.loadedCount)) channels")
                                .font(.system(size: 15, weight: .semibold))
                        } else {
                            Text("Load playlist")
                                .font(.system(size: 15, weight: .semibold))
                        }
                    }
                    .foregroundColor(BeaverTheme.onPrimary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 48)
                    .background(
                        Capsule()
                            .fill(canLoad ? BeaverTheme.primary : BeaverTheme.primary.opacity(0.4))
                    )
                }
                .disabled(!canLoad)

                if let error = syncState.error {
                    Spacer().frame(height: 14)
                    Text(error)
                        .font(.system(size: 13))
                        .foregroundColor(BeaverTheme.onErrorContainer)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(12)
                        .background(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .fill(BeaverTheme.errorContainer)
                        )
                }

                Spacer(minLength: 40)
            }
            .padding(24)
            .frame(maxWidth: 520)
            .frame(maxWidth: .infinity)
        }
        .onAppear {
            if urlText.isEmpty && !initialUrl.isEmpty {
                urlText = initialUrl
            }
        }
    }

    private var canLoad: Bool {
        !syncState.isSyncing && !urlText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private func formatCount(_ count: Int) -> String {
        NumberFormatter.localizedString(from: NSNumber(value: count), number: .decimal)
    }
}
