#!/usr/bin/env python3
"""Deterministic Android Compose vs iOS SwiftUI visual parity gate.

Compares theme color tokens, typography, bottom-navigation tabs, screen titles,
shared UI constants, and the no-on-device-API-key UI rule. Exits 0 when the
platforms match and 1 with exact diffs when they drift.
"""

from __future__ import annotations

import argparse
import re
import sys
from dataclasses import dataclass, field
from pathlib import Path
from typing import Sequence


ANDROID_THEME = Path("app/src/main/java/com/vibevault/app/ui/theme/Theme.kt")
ANDROID_APP = Path("app/src/main/java/com/vibevault/app/ui/VibeVaultApp.kt")
ANDROID_HOME = Path("app/src/main/java/com/vibevault/app/ui/screens/HomeScreen.kt")
ANDROID_SEARCH = Path("app/src/main/java/com/vibevault/app/ui/screens/SearchScreen.kt")
ANDROID_LIBRARY = Path("app/src/main/java/com/vibevault/app/ui/screens/LibraryScreen.kt")
ANDROID_PLAYER = Path("app/src/main/java/com/vibevault/app/ui/components/PlayerComponents.kt")
ANDROID_EQ = Path("app/src/main/java/com/vibevault/app/ui/components/AudioEnhanceSheet.kt")
ANDROID_APPLICATION = Path("app/src/main/java/com/vibevault/app/VibeVaultApplication.kt")
ANDROID_UI_ROOT = Path("app/src/main/java/com/vibevault/app/ui")

IOS_THEME_CANDIDATES = (
    Path("iosApp/VibeVault/VibeVaultTheme.swift"),
    Path("iosApp/VibeVault/Theme.swift"),
)
IOS_CONTENT = Path("iosApp/VibeVault/ContentView.swift")
IOS_HOME = Path("iosApp/VibeVault/HomeView.swift")
IOS_SEARCH = Path("iosApp/VibeVault/SearchView.swift")
IOS_LIBRARY = Path("iosApp/VibeVault/LibraryView.swift")
IOS_PLAYER = Path("iosApp/VibeVault/NowPlayingViews.swift")
IOS_EQ = Path("iosApp/VibeVault/AudioEnhanceSheet.swift")
IOS_SESSION = Path("iosApp/VibeVault/SessionStore.swift")
IOS_UI_ROOT = Path("iosApp/VibeVault")

# Android VibeColors name -> iOS VibeTheme name. Every token on either side must
# appear here so a newly added color cannot silently skip the gate.
COLOR_TOKEN_MAP: dict[str, str] = {
    "OnyxDeep": "onyxDeep",
    "OnyxMid": "onyxMid",
    "SmokedGlass": "smokedGlass",
    "PlatinumBright": "platinumBright",
    "PlatinumMid": "platinumMid",
    "PlatinumSlate": "platinumSlate",
    "PearlWarm": "pearlWarm",
    "PearlMist": "pearlMist",
    "PearlLavender": "pearlLavender",
    "PearlSand": "pearlSand",
    "ObsidianBg": "obsidian",
    "SurfaceLow": "surfaceLow",
    "SurfaceCard": "surfaceCard",
    "SurfaceElevated": "surfaceElevated",
    "BorderSubtle": "border",
    "Emerald": "emerald",
    "EmeraldGlow": "emeraldGlow",
    "YouTubeCrimson": "crimson",
    "VaultViolet": "violet",
    "TextPrimary": "textPrimary",
    "TextSecondary": "textSecondary",
    "TextMuted": "textMuted",
}

TYPOGRAPHY_TOKEN_MAP: dict[str, str] = {
    "headlineLarge": "headlineLarge",
    "headlineMedium": "headlineMedium",
    "titleLarge": "titleLarge",
    "titleMedium": "titleMedium",
    "bodyLarge": "bodyLarge",
    "bodyMedium": "bodyMedium",
    "labelLarge": "labelLarge",
    "labelSmall": "labelSmall",
}

ANDROID_WEIGHT_TO_CANONICAL = {
    "Bold": "bold",
    "SemiBold": "semibold",
    "Medium": "medium",
    "Normal": "regular",
    "Light": "light",
}

IOS_WEIGHT_TO_CANONICAL = {
    "bold": "bold",
    "semibold": "semibold",
    "medium": "medium",
    "regular": "regular",
    "light": "light",
}

GRADIENT_STOP_MAP: dict[str, tuple[str, tuple[str, ...], tuple[str, ...]]] = {
    "platinumText": (
        "platinumTextBrush",
        ("PlatinumBright", "PearlWarm", "PlatinumMid"),
        ("platinumBright", "pearlWarm", "platinumMid"),
    ),
    "motherOfPearlText": (
        "motherOfPearlTextBrush",
        ("PearlWarm", "PearlLavender", "PearlMist", "PearlSand"),
        ("pearlWarm", "pearlLavender", "pearlMist", "pearlSand"),
    ),
}

SCREEN_TITLE_CONTRACTS: tuple[tuple[str, Path, Path, str], ...] = (
    ("home sanctuary subtitle", ANDROID_HOME, IOS_HOME, "VibeVault • Your Personal Vibe Sanctuary"),
    ("home curated mixes", ANDROID_HOME, IOS_HOME, "Curated for Your Vault"),
    ("home jump back in", ANDROID_HOME, IOS_HOME, "Jump Back In"),
    ("home trending", ANDROID_HOME, IOS_HOME, "Trending on YouTube"),
    ("home heavy rotation", ANDROID_HOME, IOS_HOME, "Vaulted Heavy Rotation"),
    ("home fresh vibes", ANDROID_HOME, IOS_HOME, "Fresh Vibes to Vault"),
    ("home top hits fallback", ANDROID_HOME, IOS_HOME, "Top Hits Near You"),
    ("home loading", ANDROID_HOME, IOS_HOME, "Opening your Vault & tuning live streams..."),
    ("home discovery error", ANDROID_HOME, IOS_HOME, "Couldn't load live discovery feed"),
    ("search title", ANDROID_SEARCH, IOS_SEARCH, "Search"),
    ("search subtitle", ANDROID_SEARCH, IOS_SEARCH, "Explore YouTube songs, videos, or paste any link"),
    ("search placeholder", ANDROID_SEARCH, IOS_SEARCH, "Songs, artists, or youtube.com link..."),
    ("search explore vibes", ANDROID_SEARCH, IOS_SEARCH, "Explore Vibes"),
    ("search empty hint", ANDROID_SEARCH, IOS_SEARCH, "Try another keyword, switch filter chips, or paste a direct YouTube link."),
    ("search play all", ANDROID_SEARCH, IOS_SEARCH, "Play All"),
    ("vault title", ANDROID_LIBRARY, IOS_LIBRARY, "Your Vault"),
    ("vault subtitle", ANDROID_LIBRARY, IOS_LIBRARY, "Every song & video you treasure, kept safe"),
    ("vaulted vibes heading", ANDROID_LIBRARY, IOS_LIBRARY, "Vaulted Vibes"),
    ("vaulted vibes subtitle", ANDROID_LIBRARY, IOS_LIBRARY, "treasured YouTube songs & music videos"),
    ("empty mood vault title", ANDROID_LIBRARY, IOS_LIBRARY, "Create your first Mood Vault"),
    (
        "empty mood vault body",
        ANDROID_LIBRARY,
        IOS_LIBRARY,
        "Collect your favorite YouTube songs and music videos inside curated Mood Vaults.",
    ),
    ("now playing header", ANDROID_PLAYER, IOS_PLAYER, "NOW PLAYING"),
    ("save to vault", ANDROID_PLAYER, IOS_PLAYER, "Save to Vault"),
    ("up next", ANDROID_PLAYER, IOS_PLAYER, "Up Next"),
    ("audio enhance title", ANDROID_EQ, IOS_EQ, "Audio Enhance & EQ"),
)

SEARCH_FILTER_LABELS: tuple[str, ...] = ("All", "Songs", "Music Videos", "Artists")
BOTTOM_NAV_LABELS: tuple[str, ...] = ("Home", "Search", "Vault")
SHARED_VAULT_TAB_LABELS: tuple[str, ...] = ("Mood Vaults", "Vaulted Vibes", "History")

# User-facing on-device API key UI. Build-time key reads live outside these files.
API_KEY_UI_PATTERNS: tuple[re.Pattern[str], ...] = (
    re.compile(r"[\"']youtube_api_key[\"']", re.IGNORECASE),
    re.compile(r"paste your (?:youtube )?(?:data )?api key", re.IGNORECASE),
    re.compile(r"enter (?:your )?(?:youtube )?(?:data )?api key", re.IGNORECASE),
    re.compile(r"save (?:your )?(?:youtube )?api key", re.IGNORECASE),
    re.compile(r"[\"'][^\"']*API[ _-]?[Kk]ey[^\"']*[\"']"),
    re.compile(r"SecureField\([^)]*[Kk]ey"),
    re.compile(r"YouTube Data API(?: v3)? key", re.IGNORECASE),
)

IOS_UI_SUFFIXES = (
    "View.swift",
    "Views.swift",
    "Sheet.swift",
    "ContentView.swift",
    "VibeVaultApp.swift",
    "Theme.swift",
    "VibeVaultTheme.swift",
)


@dataclass(frozen=True)
class ParityDiff:
    category: str
    subject: str
    android: str
    ios: str
    detail: str = ""

    def render(self) -> str:
        lines = [
            f"{self.category} DRIFT: {self.subject}",
            f"  Android: {self.android}",
            f"  iOS:     {self.ios}",
        ]
        if self.detail:
            lines.append(f"  Detail:  {self.detail}")
        return "\n".join(lines)


@dataclass
class ParityReport:
    diffs: list[ParityDiff] = field(default_factory=list)
    checks: int = 0

    def add(self, diff: ParityDiff) -> None:
        self.diffs.append(diff)

    def ok(self) -> bool:
        return not self.diffs


class ParityError(Exception):
    """Raised when a required source file cannot be read or parsed."""


def repo_root_from(start: Path | None = None) -> Path:
    if start is not None:
        return start.resolve()
    return Path(__file__).resolve().parent.parent


def read_text(root: Path, relative: Path) -> str:
    path = root / relative
    if not path.is_file():
        raise ParityError(f"Required source file missing: {relative.as_posix()}")
    return path.read_text(encoding="utf-8")


def resolve_ios_theme(root: Path) -> Path:
    for candidate in IOS_THEME_CANDIDATES:
        if (root / candidate).is_file():
            return candidate
    names = ", ".join(path.as_posix() for path in IOS_THEME_CANDIDATES)
    raise ParityError(f"iOS theme file missing; expected one of: {names}")


def normalize_hex(raw: str) -> str:
    value = raw.upper()
    if len(value) == 8:
        alpha, rgb = value[:2], value[2:]
        if alpha != "FF":
            return value
        return rgb
    if len(value) == 6:
        return value
    raise ParityError(f"Unsupported color literal: {raw}")


def parse_android_colors(source: str) -> dict[str, str]:
    block = _extract_object_body(source, "VibeColors")
    colors: dict[str, str] = {}
    for name, hex_value in re.findall(
        r"val\s+(\w+)\s*=\s*Color\(0x([0-9A-Fa-f]{6,8})\)",
        block,
    ):
        colors[name] = normalize_hex(hex_value)
    if not colors:
        raise ParityError("No VibeColors tokens found in Android Theme.kt")
    return colors


def parse_ios_colors(source: str) -> dict[str, str]:
    block = _extract_enum_body(source, "VibeTheme")
    colors: dict[str, str] = {}
    for name, hex_value in re.findall(
        r"static\s+let\s+(\w+)\s*=\s*Color\(hex:\s*0x([0-9A-Fa-f]{6,8})\)",
        block,
    ):
        colors[name] = normalize_hex(hex_value)
    if not colors:
        raise ParityError("No VibeTheme color tokens found in the iOS theme file")
    return colors


def parse_android_typography(source: str) -> dict[str, tuple[int, str]]:
    block = _extract_named_assignment(source, "VibeTypography")
    tokens: dict[str, tuple[int, str]] = {}
    for name, body in re.findall(
        r"(\w+)\s*=\s*TextStyle\((.*?)\)",
        block,
        flags=re.DOTALL,
    ):
        size_match = re.search(r"fontSize\s*=\s*(\d+)\.sp", body)
        weight_match = re.search(r"fontWeight\s*=\s*FontWeight\.(\w+)", body)
        if not size_match or not weight_match:
            raise ParityError(f"Incomplete Android typography token: {name}")
        weight = ANDROID_WEIGHT_TO_CANONICAL.get(weight_match.group(1))
        if weight is None:
            raise ParityError(f"Unknown Android font weight {weight_match.group(1)} on {name}")
        tokens[name] = (int(size_match.group(1)), weight)
    if not tokens:
        raise ParityError("No VibeTypography tokens found in Android Theme.kt")
    return tokens


def parse_ios_typography(source: str) -> dict[str, tuple[int, str]]:
    block = _extract_enum_body(source, "VibeType")
    tokens: dict[str, tuple[int, str]] = {}
    for name, size, weight in re.findall(
        r"static\s+let\s+(\w+)\s*=\s*Font\.system\(size:\s*(\d+),\s*weight:\s*\.(\w+)\)",
        block,
    ):
        canonical = IOS_WEIGHT_TO_CANONICAL.get(weight)
        if canonical is None:
            raise ParityError(f"Unknown iOS font weight .{weight} on {name}")
        tokens[name] = (int(size), canonical)
    if not tokens:
        raise ParityError("No VibeType tokens found in the iOS theme file")
    return tokens


def parse_android_nav_tabs(source: str) -> list[str]:
    labels = re.findall(
        r"NavigationBarItem\([\s\S]*?label\s*=\s*\{\s*Text\(\"([^\"]+)\"\)\s*\}",
        source,
    )
    if not labels:
        raise ParityError("No Android NavigationBarItem tab labels found in VibeVaultApp.kt")
    return labels


def parse_ios_nav_tabs(source: str) -> list[str]:
    pairs = re.findall(
        r"tabButton\(\s*index:\s*(\d+)\s*,\s*title:\s*\"([^\"]+)\"",
        source,
    )
    if not pairs:
        raise ParityError("No iOS tabButton titles found in ContentView.swift")
    ordered = sorted(((int(index), title) for index, title in pairs), key=lambda item: item[0])
    expected_indices = list(range(len(ordered)))
    actual_indices = [index for index, _ in ordered]
    if actual_indices != expected_indices:
        raise ParityError(
            "iOS tab indices are not a contiguous 0..n sequence: "
            + ", ".join(str(index) for index in actual_indices)
        )
    return [title for _, title in ordered]


def parse_android_vault_tabs(source: str) -> list[str]:
    block_match = re.search(
        r"enum class VaultTab\(val label: String\)\s*\{(.*?)^\}",
        source,
        flags=re.DOTALL | re.MULTILINE,
    )
    if not block_match:
        raise ParityError("Android VaultTab enum not found in LibraryScreen.kt")
    labels = re.findall(r"\w+\(\"([^\"]+)\"\)", block_match.group(1))
    if not labels:
        raise ParityError("Android VaultTab labels could not be parsed")
    return labels


def parse_ios_vault_tabs(source: str) -> list[str]:
    block_match = re.search(
        r"enum VaultTab: String, CaseIterable, Hashable\s*\{(.*?)^\}",
        source,
        flags=re.DOTALL | re.MULTILINE,
    )
    if not block_match:
        raise ParityError("iOS VaultTab enum not found in LibraryView.swift")
    labels = re.findall(r"case\s+\w+\s*=\s*\"([^\"]+)\"", block_match.group(1))
    if not labels:
        raise ParityError("iOS VaultTab labels could not be parsed")
    return labels


def parse_android_search_filters(source: str) -> list[str]:
    labels = re.findall(
        r"SearchFilter\.\w+\s*->\s*\"([^\"]+)\"",
        source,
    )
    if not labels:
        raise ParityError("Android search filter labels not found in SearchScreen.kt")
    return labels


def parse_ios_search_filters(source: str) -> list[str]:
    labels = re.findall(
        r"filterChip\(\"([^\"]+)\",\s*\.\w+\)",
        source,
    )
    if not labels:
        raise ParityError("iOS search filter labels not found in SearchView.swift")
    return labels


SCREEN_GRADIENT_RE = re.compile(
    r"Brush\.verticalGradient\(\s*listOf\(\s*"
    r"VibeColors\.Emerald\.copy\(alpha\s*=\s*([0-9.]+)f\)\s*,\s*"
    r"VibeColors\.OnyxMid\s*,\s*VibeColors\.OnyxDeep",
    flags=re.DOTALL,
)


def parse_android_gradient_alpha(source: str, *, occurrence: int = 0) -> str:
    matches = list(SCREEN_GRADIENT_RE.finditer(source))
    if occurrence >= len(matches):
        raise ParityError("Android emerald screen-gradient alpha not found")
    return _canonical_alpha(matches[occurrence].group(1))


def parse_android_vault_home_gradient_alpha(source: str) -> str:
    match = re.search(
        r"Brush\.verticalGradient\(\s*listOf\(\s*"
        r"VibeColors\.Emerald\.copy\(alpha\s*=\s*([0-9.]+)f\)\s*,\s*"
        r"VibeColors\.OnyxMid\s*,\s*VibeColors\.OnyxDeep\s*\)\s*\)\s*\)?\s*"
        r"\.padding\(top\s*=\s*16\.dp\)",
        source,
        flags=re.DOTALL,
    )
    if not match:
        raise ParityError("Android Your Vault screen-gradient alpha not found")
    return _canonical_alpha(match.group(1))


def parse_ios_gradient_alpha(source: str) -> str:
    match = re.search(r"screenGradient\(emeraldAlpha:\s*([0-9.]+)\)", source)
    if not match:
        raise ParityError("iOS screenGradient emeraldAlpha not found")
    return _canonical_alpha(match.group(1))


def parse_android_gradient_stops(source: str, brush_name: str) -> tuple[str, ...]:
    match = re.search(
        rf"val\s+{re.escape(brush_name)}:\s*Brush\s*=\s*Brush\.linearGradient\(\s*listOf\((.*?)\)\s*\)",
        source,
        flags=re.DOTALL,
    )
    if not match:
        raise ParityError(f"Android gradient {brush_name} not found")
    stops = tuple(re.findall(r"VibeColors\.(\w+)", match.group(1)))
    if not stops:
        raise ParityError(f"Android gradient {brush_name} has no color stops")
    return stops


def parse_ios_gradient_stops(source: str, gradient_name: str) -> tuple[str, ...]:
    match = re.search(
        rf"static\s+let\s+{re.escape(gradient_name)}\s*=\s*LinearGradient\(\s*colors:\s*\[(.*?)]",
        source,
        flags=re.DOTALL,
    )
    if not match:
        raise ParityError(f"iOS gradient {gradient_name} not found")
    stops = tuple(re.findall(r"\b([a-z][A-Za-z0-9]*)\b", match.group(1)))
    if not stops:
        raise ParityError(f"iOS gradient {gradient_name} has no color stops")
    return stops


def scan_api_key_ui(root: Path) -> list[tuple[str, int, str]]:
    hits: list[tuple[str, int, str]] = []
    for path in _android_ui_files(root) + _ios_ui_files(root):
        relative = path.relative_to(root).as_posix()
        for line_number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
            stripped = line.strip()
            if stripped.startswith("//") or stripped.startswith("*") or stripped.startswith("/*"):
                continue
            if "BuildConfig.YOUTUBE_API_KEY" in line:
                continue
            for pattern in API_KEY_UI_PATTERNS:
                if pattern.search(line):
                    hits.append((relative, line_number, stripped))
                    break
    return hits


def check_parity(root: Path) -> ParityReport:
    report = ParityReport()
    ios_theme_path = resolve_ios_theme(root)
    android_theme = read_text(root, ANDROID_THEME)
    ios_theme = read_text(root, ios_theme_path)

    _compare_colors(report, android_theme, ios_theme, ios_theme_path)
    _compare_typography(report, android_theme, ios_theme, ios_theme_path)
    _compare_gradients(report, android_theme, ios_theme, ios_theme_path)
    _compare_nav_tabs(report, root)
    _compare_vault_tabs(report, root)
    _compare_search_filters(report, root)
    _compare_screen_titles(report, root)
    _compare_ui_constants(report, root)
    _compare_api_key_rules(report, root)
    return report


def format_report(report: ParityReport) -> str:
    if report.ok():
        return (
            f"Visual parity check passed: {report.checks} contracts matched "
            "across Android Compose and iOS SwiftUI."
        )
    lines = [
        f"Visual parity check failed: {len(report.diffs)} drift(s) "
        f"across {report.checks} contracts.",
        "",
    ]
    lines.extend(diff.render() for diff in report.diffs)
    return "\n".join(lines)


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="Fail when Android and iOS visual contracts drift.",
    )
    parser.add_argument(
        "--root",
        type=Path,
        default=None,
        help="Repository root. Defaults to the parent of scripts/.",
    )
    args = parser.parse_args(argv)
    root = repo_root_from(args.root)
    try:
        report = check_parity(root)
    except ParityError as exc:
        print(f"Visual parity check failed: {exc}", file=sys.stderr)
        return 1
    output = format_report(report)
    if report.ok():
        print(output)
        return 0
    print(output, file=sys.stderr)
    return 1


def _compare_colors(
    report: ParityReport,
    android_theme: str,
    ios_theme: str,
    ios_theme_path: Path,
) -> None:
    android_colors = parse_android_colors(android_theme)
    ios_colors = parse_ios_colors(ios_theme)
    mapped_android = set(COLOR_TOKEN_MAP)
    mapped_ios = set(COLOR_TOKEN_MAP.values())

    for extra in sorted(set(android_colors) - mapped_android):
        report.checks += 1
        report.add(
            ParityDiff(
                "COLOR",
                extra,
                f"{ANDROID_THEME.as_posix()} #{android_colors[extra]}",
                f"{ios_theme_path.as_posix()} <unmapped>",
                "Android VibeColors token is missing from the parity map",
            )
        )
    for extra in sorted(set(ios_colors) - mapped_ios):
        report.checks += 1
        report.add(
            ParityDiff(
                "COLOR",
                extra,
                f"{ANDROID_THEME.as_posix()} <unmapped>",
                f"{ios_theme_path.as_posix()} #{ios_colors[extra]}",
                "iOS VibeTheme token is missing from the parity map",
            )
        )

    for android_name, ios_name in COLOR_TOKEN_MAP.items():
        report.checks += 1
        android_value = android_colors.get(android_name)
        ios_value = ios_colors.get(ios_name)
        if android_value is None or ios_value is None or android_value != ios_value:
            report.add(
                ParityDiff(
                    "COLOR",
                    f"{android_name} / {ios_name}",
                    f"{ANDROID_THEME.as_posix()} "
                    + (f"#{android_value}" if android_value else "<missing>"),
                    f"{ios_theme_path.as_posix()} "
                    + (f"#{ios_value}" if ios_value else "<missing>"),
                )
            )


def _compare_typography(
    report: ParityReport,
    android_theme: str,
    ios_theme: str,
    ios_theme_path: Path,
) -> None:
    android_type = parse_android_typography(android_theme)
    ios_type = parse_ios_typography(ios_theme)
    for android_name, ios_name in TYPOGRAPHY_TOKEN_MAP.items():
        report.checks += 1
        android_value = android_type.get(android_name)
        ios_value = ios_type.get(ios_name)
        if android_value != ios_value:
            report.add(
                ParityDiff(
                    "TYPE",
                    f"{android_name} / {ios_name}",
                    f"{ANDROID_THEME.as_posix()} {_format_type(android_value)}",
                    f"{ios_theme_path.as_posix()} {_format_type(ios_value)}",
                )
            )


def _compare_gradients(
    report: ParityReport,
    android_theme: str,
    ios_theme: str,
    ios_theme_path: Path,
) -> None:
    for ios_name, (android_name, expected_android, expected_ios) in GRADIENT_STOP_MAP.items():
        report.checks += 1
        android_stops = parse_android_gradient_stops(android_theme, android_name)
        ios_stops = parse_ios_gradient_stops(ios_theme, ios_name)
        mapped_ios = tuple(COLOR_TOKEN_MAP[stop] for stop in android_stops if stop in COLOR_TOKEN_MAP)
        if android_stops != expected_android or ios_stops != expected_ios or mapped_ios != ios_stops:
            report.add(
                ParityDiff(
                    "GRADIENT",
                    f"{android_name} / {ios_name}",
                    f"{ANDROID_THEME.as_posix()} {list(android_stops)}",
                    f"{ios_theme_path.as_posix()} {list(ios_stops)}",
                )
            )


def _compare_nav_tabs(report: ParityReport, root: Path) -> None:
    android_tabs = parse_android_nav_tabs(read_text(root, ANDROID_APP))
    ios_tabs = parse_ios_nav_tabs(read_text(root, IOS_CONTENT))
    report.checks += 1
    if android_tabs != list(BOTTOM_NAV_LABELS) or ios_tabs != android_tabs:
        report.add(
            ParityDiff(
                "TAB",
                "bottom navigation",
                f"{ANDROID_APP.as_posix()} {android_tabs}",
                f"{IOS_CONTENT.as_posix()} {ios_tabs}",
                f"Expected ordered labels {list(BOTTOM_NAV_LABELS)}",
            )
        )
    limit = max(len(android_tabs), len(ios_tabs))
    for index in range(limit):
        report.checks += 1
        android_label = android_tabs[index] if index < len(android_tabs) else "<missing>"
        ios_label = ios_tabs[index] if index < len(ios_tabs) else "<missing>"
        if android_label != ios_label:
            report.add(
                ParityDiff(
                    "TAB",
                    f"bottom navigation index {index}",
                    f"{ANDROID_APP.as_posix()} {android_label}",
                    f"{IOS_CONTENT.as_posix()} {ios_label}",
                )
            )


def _compare_vault_tabs(report: ParityReport, root: Path) -> None:
    android_tabs = parse_android_vault_tabs(read_text(root, ANDROID_LIBRARY))
    ios_tabs = parse_ios_vault_tabs(read_text(root, IOS_LIBRARY))
    android_shared = [label for label in android_tabs if label in SHARED_VAULT_TAB_LABELS]
    report.checks += 1
    if android_shared != list(SHARED_VAULT_TAB_LABELS):
        report.add(
            ParityDiff(
                "TAB",
                "shared vault tabs on Android",
                f"{ANDROID_LIBRARY.as_posix()} {android_tabs}",
                f"expected shared labels {list(SHARED_VAULT_TAB_LABELS)}",
            )
        )
    report.checks += 1
    if ios_tabs != list(SHARED_VAULT_TAB_LABELS):
        report.add(
            ParityDiff(
                "TAB",
                "vault tabs",
                f"{ANDROID_LIBRARY.as_posix()} shared={android_shared} all={android_tabs}",
                f"{IOS_LIBRARY.as_posix()} {ios_tabs}",
                "iOS vault tabs must match the shared Android labels in order",
            )
        )
    for label in ios_tabs:
        report.checks += 1
        if label not in android_tabs:
            report.add(
                ParityDiff(
                    "TAB",
                    f"vault tab {label!r}",
                    f"{ANDROID_LIBRARY.as_posix()} {android_tabs}",
                    f"{IOS_LIBRARY.as_posix()} {label}",
                    "iOS vault tab label is absent from Android VaultTab",
                )
            )


def _compare_search_filters(report: ParityReport, root: Path) -> None:
    android_filters = parse_android_search_filters(read_text(root, ANDROID_SEARCH))
    ios_filters = parse_ios_search_filters(read_text(root, IOS_SEARCH))
    report.checks += 1
    if android_filters != list(SEARCH_FILTER_LABELS) or ios_filters != android_filters:
        report.add(
            ParityDiff(
                "TAB",
                "search filter chips",
                f"{ANDROID_SEARCH.as_posix()} {android_filters}",
                f"{IOS_SEARCH.as_posix()} {ios_filters}",
                f"Expected ordered labels {list(SEARCH_FILTER_LABELS)}",
            )
        )


def _compare_screen_titles(report: ParityReport, root: Path) -> None:
    for subject, android_path, ios_path, needle in SCREEN_TITLE_CONTRACTS:
        report.checks += 1
        android_source = read_text(root, android_path)
        ios_source = read_text(root, ios_path)
        android_present = needle in android_source
        ios_present = needle in ios_source
        if not android_present or not ios_present:
            report.add(
                ParityDiff(
                    "TITLE",
                    subject,
                    f"{android_path.as_posix()} "
                    + ("present" if android_present else f"missing {needle!r}"),
                    f"{ios_path.as_posix()} "
                    + ("present" if ios_present else f"missing {needle!r}"),
                )
            )


def _compare_ui_constants(report: ParityReport, root: Path) -> None:
    pairs = (
        ("home emerald gradient alpha", ANDROID_HOME, IOS_HOME, parse_android_gradient_alpha),
        ("search emerald gradient alpha", ANDROID_SEARCH, IOS_SEARCH, parse_android_gradient_alpha),
        ("vault emerald gradient alpha", ANDROID_LIBRARY, IOS_LIBRARY, parse_android_vault_home_gradient_alpha),
    )
    for subject, android_path, ios_path, android_parser in pairs:
        report.checks += 1
        android_alpha = android_parser(read_text(root, android_path))
        ios_alpha = parse_ios_gradient_alpha(read_text(root, ios_path))
        if android_alpha != ios_alpha:
            report.add(
                ParityDiff(
                    "CONST",
                    subject,
                    f"{android_path.as_posix()} {android_alpha}",
                    f"{ios_path.as_posix()} {ios_alpha}",
                )
            )

    report.checks += 1
    android_card = "RoundedCornerShape(16.dp)" in read_text(root, ANDROID_SEARCH)
    ios_card = "cornerRadius: 16" in read_text(root, IOS_SEARCH)
    ios_theme_card = "cornerRadius: 16" in read_text(root, resolve_ios_theme(root))
    if not android_card or not ios_card or not ios_theme_card:
        report.add(
            ParityDiff(
                "CONST",
                "search/card corner radius 16",
                f"{ANDROID_SEARCH.as_posix()} "
                + ("16.dp present" if android_card else "16.dp missing"),
                f"{IOS_SEARCH.as_posix()} "
                + (
                    "16 present"
                    if ios_card and ios_theme_card
                    else "cornerRadius 16 missing"
                ),
            )
        )

    report.checks += 1
    android_hairline = "0.75.dp" in read_text(root, ANDROID_APP)
    ios_hairline = "height: 0.75" in read_text(root, IOS_CONTENT)
    if not android_hairline or not ios_hairline:
        report.add(
            ParityDiff(
                "CONST",
                "tab bar hairline 0.75",
                f"{ANDROID_APP.as_posix()} "
                + ("0.75.dp present" if android_hairline else "0.75.dp missing"),
                f"{IOS_CONTENT.as_posix()} "
                + ("0.75 present" if ios_hairline else "0.75 missing"),
            )
        )

    report.checks += 1
    android_indicator = "Emerald.copy(alpha = 0.16f)" in read_text(root, ANDROID_APP)
    ios_indicator = "emerald.opacity(0.16)" in read_text(root, IOS_CONTENT)
    if not android_indicator or not ios_indicator:
        report.add(
            ParityDiff(
                "CONST",
                "selected tab indicator alpha 0.16",
                f"{ANDROID_APP.as_posix()} "
                + ("0.16 present" if android_indicator else "0.16 missing"),
                f"{IOS_CONTENT.as_posix()} "
                + ("0.16 present" if ios_indicator else "0.16 missing"),
            )
        )


def _compare_api_key_rules(report: ParityReport, root: Path) -> None:
    report.checks += 1
    hits = scan_api_key_ui(root)
    if hits:
        rendered = "; ".join(f"{path}:{line}: {text}" for path, line, text in hits)
        report.add(
            ParityDiff(
                "API_KEY_UI",
                "on-device YouTube API key UI",
                rendered,
                rendered,
                "Neither platform may expose on-device API key entry UI",
            )
        )

    report.checks += 1
    android_app = read_text(root, ANDROID_APPLICATION)
    android_host = read_text(root, ANDROID_APP)
    if "BuildConfig.YOUTUBE_API_KEY" not in android_app or "BuildConfig.YOUTUBE_API_KEY" not in android_host:
        report.add(
            ParityDiff(
                "API_KEY_UI",
                "Android build-time YouTube key",
                f"{ANDROID_APPLICATION.as_posix()} / {ANDROID_APP.as_posix()} "
                "must read BuildConfig.YOUTUBE_API_KEY",
                "iOS reads Info.plist YOUTUBE_API_KEY",
            )
        )

    report.checks += 1
    ios_session = read_text(root, IOS_SESSION)
    if 'forInfoDictionaryKey: "YOUTUBE_API_KEY"' not in ios_session:
        report.add(
            ParityDiff(
                "API_KEY_UI",
                "iOS build-time YouTube key",
                "Android reads BuildConfig.YOUTUBE_API_KEY",
                f"{IOS_SESSION.as_posix()} must read Info.plist YOUTUBE_API_KEY",
            )
        )


def _android_ui_files(root: Path) -> list[Path]:
    ui_root = root / ANDROID_UI_ROOT
    if not ui_root.is_dir():
        raise ParityError(f"Android UI root missing: {ANDROID_UI_ROOT.as_posix()}")
    return sorted(path for path in ui_root.rglob("*.kt") if path.is_file())


def _ios_ui_files(root: Path) -> list[Path]:
    ui_root = root / IOS_UI_ROOT
    if not ui_root.is_dir():
        raise ParityError(f"iOS UI root missing: {IOS_UI_ROOT.as_posix()}")
    files: list[Path] = []
    for path in sorted(ui_root.glob("*.swift")):
        if path.name.endswith(IOS_UI_SUFFIXES) or path.name in {
            "ContentView.swift",
            "VibeVaultApp.swift",
            "Theme.swift",
            "VibeVaultTheme.swift",
        }:
            files.append(path)
    if not files:
        raise ParityError("No iOS UI Swift files found")
    return files


def _extract_object_body(source: str, name: str) -> str:
    match = re.search(rf"object\s+{re.escape(name)}\s*\{{", source)
    if not match:
        raise ParityError(f"Kotlin object {name} not found")
    return _brace_body(source, match.end() - 1)


def _extract_enum_body(source: str, name: str) -> str:
    match = re.search(rf"enum\s+{re.escape(name)}\s*\{{", source)
    if not match:
        raise ParityError(f"Swift enum {name} not found")
    return _brace_body(source, match.end() - 1)


def _extract_named_assignment(source: str, name: str) -> str:
    match = re.search(rf"{re.escape(name)}\s*=\s*Typography\s*\(", source)
    if not match:
        raise ParityError(f"Kotlin assignment {name} not found")
    return _paren_body(source, match.end() - 1)


def _brace_body(source: str, open_index: int) -> str:
    return _delimited_body(source, open_index, "{", "}")


def _paren_body(source: str, open_index: int) -> str:
    return _delimited_body(source, open_index, "(", ")")


def _delimited_body(source: str, open_index: int, opener: str, closer: str) -> str:
    depth = 0
    for index in range(open_index, len(source)):
        char = source[index]
        if char == opener:
            depth += 1
        elif char == closer:
            depth -= 1
            if depth == 0:
                return source[open_index + 1 : index]
    raise ParityError(f"Unbalanced {opener}{closer} while parsing source")


def _canonical_alpha(raw: str) -> str:
    return f"{float(raw):.2f}"


def _format_type(value: tuple[int, str] | None) -> str:
    if value is None:
        return "<missing>"
    size, weight = value
    return f"{size}pt/{weight}"


if __name__ == "__main__":
    sys.exit(main())
