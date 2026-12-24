import SwiftUI

enum AudioEnhancePreset: String, CaseIterable, Identifiable {
    case flat = "Flat"
    case bassVault = "Bass Vault"
    case studioClarity = "Studio Clarity"
    case nightListening = "Night Listening"
    case concertHall = "Concert Hall"
    case custom = "Custom"

    var id: String { rawValue }
}

struct AudioEnhanceConfig: Equatable {
    var enabled: Bool = false
    var preset: AudioEnhancePreset = .studioClarity
    var bandLevelsDb: [Double] = [0, 0, 0, 0, 0]
    var bassBoostStrength: Double = 0.25
    var loudnessGainDb: Double = 0

    static let bandLabels = ["60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz"]

    static func curve(for preset: AudioEnhancePreset) -> (bands: [Double], bass: Double, loudness: Double) {
        switch preset {
        case .flat: return ([0, 0, 0, 0, 0], 0, 0)
        case .bassVault: return ([6, 3.5, -1, 0.5, 1.5], 0.65, 1)
        case .studioClarity: return ([1, 0.5, 0, 2, 2.5], 0.15, 0.5)
        case .nightListening: return ([-3, -1, 2, 1.5, -1.5], 0, 3)
        case .concertHall: return ([3.5, 1.5, -0.5, 1.5, 3], 0.35, 1.5)
        case .custom: return ([0, 0, 0, 0, 0], 0.25, 0)
        }
    }

    mutating func apply(preset: AudioEnhancePreset) {
        self.preset = preset
        enabled = true
        if preset != .custom {
            let curve = Self.curve(for: preset)
            bandLevelsDb = curve.bands
            bassBoostStrength = curve.bass
            loudnessGainDb = curve.loudness
        }
    }

    mutating func clamp() {
        if bandLevelsDb.count != 5 {
            bandLevelsDb = (0..<5).map { bandLevelsDb.indices.contains($0) ? bandLevelsDb[$0] : 0 }
        }
        bandLevelsDb = bandLevelsDb.map { min(8, max(-8, $0)) }
        bassBoostStrength = min(0.75, max(0, bassBoostStrength))
        loudnessGainDb = min(4, max(0, loudnessGainDb))
    }
}

struct AudioEnhanceSheet: View {
    @Binding var config: AudioEnhanceConfig
    var onDismiss: () -> Void

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    header
                    statusRow
                    Text("Presets")
                        .font(VibeType.labelLarge)
                        .foregroundStyle(VibeTheme.platinumMid)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(AudioEnhancePreset.allCases) { preset in
                                Button {
                                    config.apply(preset: preset)
                                } label: {
                                    Text(preset.rawValue)
                                        .font(VibeType.labelLarge)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 8)
                                        .background(config.preset == preset ? VibeTheme.pearlWarm : VibeTheme.smokedGlass)
                                        .foregroundStyle(config.preset == preset ? VibeTheme.onyxDeep : VibeTheme.platinumMid)
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    equalizer
                }
                .padding(20)
            }
            .background(VibeTheme.onyxDeep.ignoresSafeArea())
            .toolbar(.hidden, for: .navigationBar)
        }
    }

    private var header: some View {
        HStack {
            Image(systemName: "slider.vertical.3")
                .foregroundStyle(VibeTheme.pearlWarm)
            Text("Audio Enhance & EQ")
                .font(VibeType.titleLarge)
                .foregroundStyle(VibeTheme.motherOfPearlText)
            Spacer()
            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .foregroundStyle(VibeTheme.platinumMid)
                    .frame(width: 32, height: 32)
            }
            .accessibilityLabel("Close Audio Enhance & EQ")
        }
    }

    private var statusRow: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text(config.enabled ? "Saved Preset" : "Off")
                    .font(VibeType.labelLarge)
                    .foregroundStyle(VibeTheme.pearlWarm)
                Text(config.enabled ? "Preset saved; YouTube IFrame playback keeps the official stream" : "Enhancement is off")
                    .font(VibeType.bodyMedium)
                    .foregroundStyle(VibeTheme.platinumSlate)
                    .lineLimit(2)
            }
            Spacer()
            Text(config.enabled ? "On" : "Off")
                .font(VibeType.labelLarge)
                .foregroundStyle(VibeTheme.platinumMid)
            Toggle("", isOn: $config.enabled)
                .labelsHidden()
                .tint(VibeTheme.pearlWarm)
        }
        .padding(14)
        .vibeCard()
    }

    private var equalizer: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("5-Band Equalizer")
                    .font(VibeType.labelLarge)
                    .foregroundStyle(VibeTheme.platinumMid)
                Spacer()
                Button("Reset") {
                    let enabled = config.enabled
                    config = AudioEnhanceConfig()
                    config.apply(preset: .flat)
                    config.enabled = enabled
                }
                .font(VibeType.labelLarge)
                .foregroundStyle(VibeTheme.emeraldGlow)
            }
            ForEach(0..<5, id: \.self) { index in
                toneSlider(
                    label: AudioEnhanceConfig.bandLabels[index],
                    value: Binding(
                        get: { config.bandLevelsDb.indices.contains(index) ? config.bandLevelsDb[index] : 0 },
                        set: { newValue in
                            config.preset = .custom
                            config.enabled = true
                            if config.bandLevelsDb.count != 5 { config.bandLevelsDb = [0, 0, 0, 0, 0] }
                            config.bandLevelsDb[index] = min(8, max(-8, newValue))
                        }
                    ),
                    range: -8...8,
                    valueText: String(format: "%+.1f dB", config.bandLevelsDb.indices.contains(index) ? config.bandLevelsDb[index] : 0)
                )
            }
            toneSlider(
                label: "Bass Boost",
                value: Binding(
                    get: { config.bassBoostStrength },
                    set: {
                        config.preset = .custom
                        config.enabled = true
                        config.bassBoostStrength = min(0.75, max(0, $0))
                    }
                ),
                range: 0...0.75,
                valueText: "\(Int((config.bassBoostStrength * 100).rounded()))%"
            )
            toneSlider(
                label: "Night Clarity / Loudness",
                value: Binding(
                    get: { config.loudnessGainDb },
                    set: {
                        config.preset = .custom
                        config.enabled = true
                        config.loudnessGainDb = min(4, max(0, $0))
                    }
                ),
                range: 0...4,
                valueText: String(format: "%.1f dB", config.loudnessGainDb)
            )
        }
        .opacity(config.enabled ? 1 : 0.55)
    }

    private func toneSlider(label: String, value: Binding<Double>, range: ClosedRange<Double>, valueText: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(label)
                    .font(VibeType.bodyMedium)
                    .foregroundStyle(VibeTheme.platinumMid)
                Spacer()
                Text(valueText)
                    .font(VibeType.labelSmall)
                    .foregroundStyle(VibeTheme.pearlWarm)
            }
            Slider(value: value, in: range)
                .tint(VibeTheme.emerald)
                .disabled(!config.enabled)
        }
    }
}
