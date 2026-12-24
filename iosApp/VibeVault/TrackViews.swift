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
                            .foregroundStyle(VibeTheme.emeraldGlow)
                    default:
                        ProgressView().tint(VibeTheme.emerald)
                    }
                }
            } else {
                Image(systemName: "music.note")
                    .foregroundStyle(VibeTheme.emeraldGlow)
            }
        }
        .clipShape(RoundedRectangle(cornerRadius: corner, style: .continuous))
    }
}

struct SourceBadge: View {
    var body: some View {
        HStack(spacing: 3) {
            Image(systemName: "play.rectangle.fill")
                .font(.system(size: 11))
            Text("YouTube")
                .font(VibeType.labelSmall)
        }
        .foregroundStyle(VibeTheme.crimson)
        .padding(.horizontal, 6)
        .padding(.vertical, 2)
        .background(VibeTheme.crimson.opacity(0.16))
        .overlay(
            RoundedRectangle(cornerRadius: 6, style: .continuous)
                .stroke(VibeTheme.crimson.opacity(0.38), lineWidth: 0.5)
        )
        .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
    }
}

struct TrackRowView: View {
    let track: Track
    let isCurrent: Bool
    let isLiked: Bool
    let onPlay: () -> Void
    let onLike: () -> Void
    var onAddToPlaylist: (() -> Void)? = nil

    var body: some View {
        HStack(spacing: 12) {
            Button(action: onPlay) {
                HStack(spacing: 12) {
                    ArtworkView(urlString: track.artworkUrl)
                        .frame(width: 56, height: 56)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(track.title)
                            .font(VibeType.titleMedium)
                            .foregroundStyle(isCurrent ? VibeTheme.emeraldGlow : VibeTheme.textPrimary)
                            .lineLimit(1)
                        HStack(spacing: 6) {
                            SourceBadge()
                            Text(track.durationMs > 0 ? "\(track.artist) • \(formatDuration(track.durationMs))" : track.artist)
                                .font(VibeType.bodyMedium)
                                .foregroundStyle(VibeTheme.textSecondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer(minLength: 0)
                }
            }
            .buttonStyle(.plain)

            Button(action: onLike) {
                Image(systemName: isLiked ? "heart.fill" : "heart")
                    .foregroundStyle(isLiked ? VibeTheme.emeraldGlow : VibeTheme.textMuted)
                    .frame(width: 36, height: 36)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(isLiked ? "Remove from Vault" : "Save to Vault")

            if let onAddToPlaylist {
                Button(action: onAddToPlaylist) {
                    Image(systemName: "text.badge.plus")
                        .foregroundStyle(VibeTheme.platinumMid)
                        .frame(width: 32, height: 32)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Add to Mood Vault")
            }
        }
        .padding(.vertical, 4)
    }
}

struct TrackCardView: View {
    let track: Track
    var isCurrent: Bool = false
    let onPlay: () -> Void

    var body: some View {
        Button(action: onPlay) {
            VStack(alignment: .leading, spacing: 8) {
                ArtworkView(urlString: track.artworkUrl, corner: 14)
                    .frame(width: 148, height: 148)
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(isCurrent ? VibeTheme.emeraldGlow : Color.clear, lineWidth: 1.5)
                    )
                Text(track.title)
                    .font(VibeType.labelLarge)
                    .foregroundStyle(isCurrent ? VibeTheme.emeraldGlow : VibeTheme.textPrimary)
                    .lineLimit(2)
                    .frame(width: 148, alignment: .leading)
                Text(track.artist)
                    .font(VibeType.labelSmall)
                    .foregroundStyle(VibeTheme.textSecondary)
                    .lineLimit(1)
                    .frame(width: 148, alignment: .leading)
            }
        }
        .buttonStyle(.plain)
    }
}

struct QuickPickTile: View {
    let track: Track
    let isCurrent: Bool
    let onPlay: () -> Void

    var body: some View {
        Button(action: onPlay) {
            HStack(spacing: 0) {
                ArtworkView(urlString: track.artworkUrl, corner: 0)
                    .frame(width: 56, height: 56)
                Text(track.title)
                    .font(VibeType.labelLarge)
                    .foregroundStyle(isCurrent ? VibeTheme.emeraldGlow : VibeTheme.textPrimary)
                    .lineLimit(2)
                    .padding(.horizontal, 10)
                Spacer(minLength: 0)
            }
            .frame(height: 56)
            .background(isCurrent ? VibeTheme.emerald.opacity(0.22) : VibeTheme.smokedGlass)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
    }
}

func formatDuration(_ ms: Int64) -> String {
    guard ms > 0 else { return "0:00" }
    let total = Int(ms / 1000)
    return String(format: "%d:%02d", total / 60, total % 60)
}
