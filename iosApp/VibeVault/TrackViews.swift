import Shared
import SwiftUI

struct ArtworkView: View {
    let urlString: String?
    var corner: CGFloat = 10

    var body: some View {
        ZStack {
            VibeTheme.surfaceElevated
            if let urlString, let url = URL(string: urlString) {
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let image):
                        image.resizable().scaledToFill()
                    case .failure:
                        Image(systemName: "music.note")
                            .foregroundStyle(VibeTheme.violet)
                    default:
                        ProgressView().tint(VibeTheme.violet)
                    }
                }
            } else {
                Image(systemName: "music.note")
                    .foregroundStyle(VibeTheme.violet)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
    }
}

struct TrackRowView: View {
    let track: Track
    let isCurrent: Bool
    let isLiked: Bool
    let onPlay: () -> Void
    let onLike: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Button(action: onPlay) {
                HStack(spacing: 12) {
                    ArtworkView(urlString: track.artworkUrl)
                        .frame(width: 56, height: 56)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(track.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(isCurrent ? VibeTheme.emerald : VibeTheme.textPrimary)
                            .lineLimit(1)
                        Text(track.artist)
                            .font(.caption)
                            .foregroundStyle(VibeTheme.textSecondary)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
            }
            .buttonStyle(.plain)

            Button(action: onLike) {
                Image(systemName: isLiked ? "heart.fill" : "heart")
                    .foregroundStyle(isLiked ? VibeTheme.violet : VibeTheme.textMuted)
                    .frame(width: 36, height: 36)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isLiked ? "Remove from Vault" : "Save to Vault")
        }
        .padding(.vertical, 4)
    }
}

struct TrackCardView: View {
    let track: Track
    let onPlay: () -> Void

    var body: some View {
        Button(action: onPlay) {
            VStack(alignment: .leading, spacing: 8) {
                ArtworkView(urlString: track.artworkUrl, corner: 14)
                    .frame(width: 148, height: 148)
                Text(track.title)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VibeTheme.textPrimary)
                    .lineLimit(2)
                    .frame(width: 148, alignment: .leading)
                Text(track.artist)
                    .font(.caption2)
                    .foregroundStyle(VibeTheme.textSecondary)
                    .lineLimit(1)
                    .frame(width: 148, alignment: .leading)
            }
        }
        .buttonStyle(.plain)
    }
}

func formatDuration(_ ms: Int64) -> String {
    guard ms > 0 else { return "0:00" }
    let total = Int(ms / 1000)
    return String(format: "%d:%02d", total / 60, total % 60)
}
