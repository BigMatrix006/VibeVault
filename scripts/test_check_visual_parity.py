#!/usr/bin/env python3
"""Unit tests for the Android/iOS visual parity checker."""

from __future__ import annotations

import io
import shutil
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPTS_DIR.parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import check_visual_parity as parity  # noqa: E402


FIXTURE_PATHS = (
    Path("app/src/main/java/com/vibevault/app/VibeVaultApplication.kt"),
    Path("app/src/main/java/com/vibevault/app/ui"),
    Path("iosApp/VibeVault"),
)


class VisualParityCheckerTest(unittest.TestCase):
    def test_current_main_passes_cleanly(self) -> None:
        report = parity.check_parity(REPO_ROOT)
        self.assertTrue(report.ok(), parity.format_report(report))
        self.assertGreaterEqual(report.checks, 70)
        stdout = io.StringIO()
        with redirect_stdout(stdout):
            exit_code = parity.main(["--root", str(REPO_ROOT)])
        self.assertEqual(0, exit_code)
        self.assertIn("Visual parity check passed", stdout.getvalue())

    def test_color_drift_reports_exact_hex_values(self) -> None:
        with copied_repo() as root:
            theme = root / parity.ANDROID_THEME
            theme.write_text(
                theme.read_text(encoding="utf-8").replace(
                    "val Emerald = Color(0xFF1DB954)",
                    "val Emerald = Color(0xFF1ED760)",
                ),
                encoding="utf-8",
            )
            report = parity.check_parity(root)
            rendered = parity.format_report(report)
            self.assertFalse(report.ok())
            self.assertIn("COLOR DRIFT: Emerald / emerald", rendered)
            self.assertIn("#1ED760", rendered)
            self.assertIn("#1DB954", rendered)
            self.assertEqual(1, _cli_exit(root))

    def test_ios_color_drift_reports_exact_hex_values(self) -> None:
        with copied_repo() as root:
            theme = root / "iosApp/VibeVault/Theme.swift"
            theme.write_text(
                theme.read_text(encoding="utf-8").replace(
                    "static let emerald = Color(hex: 0x1DB954)",
                    "static let emerald = Color(hex: 0x00FF00)",
                ),
                encoding="utf-8",
            )
            rendered = parity.format_report(parity.check_parity(root))
            self.assertIn("COLOR DRIFT: Emerald / emerald", rendered)
            self.assertIn("#1DB954", rendered)
            self.assertIn("#00FF00", rendered)

    def test_tab_label_drift_reports_both_platforms(self) -> None:
        with copied_repo() as root:
            content = root / parity.IOS_CONTENT
            content.write_text(
                content.read_text(encoding="utf-8").replace(
                    'tabButton(index: 2, title: "Vault"',
                    'tabButton(index: 2, title: "Library"',
                ),
                encoding="utf-8",
            )
            rendered = parity.format_report(parity.check_parity(root))
            self.assertIn("TAB DRIFT: bottom navigation", rendered)
            self.assertIn("Vault", rendered)
            self.assertIn("Library", rendered)
            self.assertIn("TAB DRIFT: bottom navigation index 2", rendered)

    def test_screen_title_drift_reports_missing_copy(self) -> None:
        with copied_repo() as root:
            search = root / parity.IOS_SEARCH
            search.write_text(
                search.read_text(encoding="utf-8").replace(
                    'Text("Explore YouTube songs, videos, or paste any link")',
                    'Text("Find something to play")',
                ),
                encoding="utf-8",
            )
            rendered = parity.format_report(parity.check_parity(root))
            self.assertIn("TITLE DRIFT: search subtitle", rendered)
            self.assertIn("Explore YouTube songs, videos, or paste any link", rendered)
            self.assertIn("missing", rendered)

    def test_android_api_key_ui_fails_the_gate(self) -> None:
        with copied_repo() as root:
            search = root / parity.ANDROID_SEARCH
            search.write_text(
                search.read_text(encoding="utf-8")
                + '\nprivate const val KEY_HINT = "Paste your YouTube API key"\n',
                encoding="utf-8",
            )
            rendered = parity.format_report(parity.check_parity(root))
            self.assertIn("API_KEY_UI DRIFT: on-device YouTube API key UI", rendered)
            self.assertIn("Paste your YouTube API key", rendered)
            self.assertIn("SearchScreen.kt", rendered)

    def test_ios_api_key_ui_fails_the_gate(self) -> None:
        with copied_repo() as root:
            search = root / parity.IOS_SEARCH
            search.write_text(
                search.read_text(encoding="utf-8")
                + '\nprivate let keyHint = "Enter your YouTube API key"\n',
                encoding="utf-8",
            )
            rendered = parity.format_report(parity.check_parity(root))
            self.assertIn("API_KEY_UI DRIFT: on-device YouTube API key UI", rendered)
            self.assertIn("Enter your YouTube API key", rendered)
            self.assertIn("SearchView.swift", rendered)

    def test_build_time_api_key_reads_are_allowed(self) -> None:
        hits = parity.scan_api_key_ui(REPO_ROOT)
        self.assertEqual([], hits)
        android_host = (REPO_ROOT / parity.ANDROID_APP).read_text(encoding="utf-8")
        self.assertIn("BuildConfig.YOUTUBE_API_KEY", android_host)

    def test_typography_drift_reports_size_and_weight(self) -> None:
        with copied_repo() as root:
            theme = root / "iosApp/VibeVault/Theme.swift"
            theme.write_text(
                theme.read_text(encoding="utf-8").replace(
                    "static let headlineLarge = Font.system(size: 28, weight: .bold)",
                    "static let headlineLarge = Font.system(size: 32, weight: .bold)",
                ),
                encoding="utf-8",
            )
            rendered = parity.format_report(parity.check_parity(root))
            self.assertIn("TYPE DRIFT: headlineLarge / headlineLarge", rendered)
            self.assertIn("28pt/bold", rendered)
            self.assertIn("32pt/bold", rendered)

    def test_missing_android_theme_fails_with_path(self) -> None:
        with copied_repo() as root:
            (root / parity.ANDROID_THEME).unlink()
            stderr = io.StringIO()
            with redirect_stderr(stderr):
                exit_code = parity.main(["--root", str(root)])
            self.assertEqual(1, exit_code)
            self.assertIn("Theme.kt", stderr.getvalue())

    def test_vibe_vault_theme_swift_alias_is_accepted(self) -> None:
        with copied_repo() as root:
            original = root / "iosApp/VibeVault/Theme.swift"
            alias = root / "iosApp/VibeVault/VibeVaultTheme.swift"
            original.rename(alias)
            report = parity.check_parity(root)
            self.assertTrue(report.ok(), parity.format_report(report))

    def test_unmapped_android_color_token_fails(self) -> None:
        with copied_repo() as root:
            theme = root / parity.ANDROID_THEME
            theme.write_text(
                theme.read_text(encoding="utf-8").replace(
                    "val TextMuted = Color(0xFF8E8EA2)",
                    "val TextMuted = Color(0xFF8E8EA2)\n    val NeonPink = Color(0xFFFF00AA)",
                ),
                encoding="utf-8",
            )
            rendered = parity.format_report(parity.check_parity(root))
            self.assertIn("COLOR DRIFT: NeonPink", rendered)
            self.assertIn("#FF00AA", rendered)
            self.assertIn("missing from the parity map", rendered)

    def test_search_filter_chip_drift_fails(self) -> None:
        with copied_repo() as root:
            search = root / parity.IOS_SEARCH
            search.write_text(
                search.read_text(encoding="utf-8").replace(
                    'filterChip("Music Videos", .videos)',
                    'filterChip("Videos", .videos)',
                ),
                encoding="utf-8",
            )
            rendered = parity.format_report(parity.check_parity(root))
            self.assertIn("TAB DRIFT: search filter chips", rendered)
            self.assertIn("Music Videos", rendered)
            self.assertIn("Videos", rendered)

    def test_cli_failure_writes_diffs_to_stderr(self) -> None:
        with copied_repo() as root:
            app = root / parity.ANDROID_APP
            app.write_text(
                app.read_text(encoding="utf-8").replace(
                    'label = { Text("Home") }',
                    'label = { Text("Start") }',
                ),
                encoding="utf-8",
            )
            stderr = io.StringIO()
            stdout = io.StringIO()
            with redirect_stdout(stdout), redirect_stderr(stderr):
                exit_code = parity.main(["--root", str(root)])
            self.assertEqual(1, exit_code)
            self.assertEqual("", stdout.getvalue())
            self.assertIn("TAB DRIFT", stderr.getvalue())
            self.assertIn("Start", stderr.getvalue())
            self.assertIn("Home", stderr.getvalue())


class copied_repo:
    def __enter__(self) -> Path:
        self._tmp = tempfile.TemporaryDirectory(prefix="vibevault-parity-")
        root = Path(self._tmp.name)
        for relative in FIXTURE_PATHS:
            source = REPO_ROOT / relative
            destination = root / relative
            if source.is_dir():
                shutil.copytree(source, destination)
            else:
                destination.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(source, destination)
        return root

    def __exit__(self, exc_type, exc, tb) -> None:
        self._tmp.cleanup()


def _cli_exit(root: Path) -> int:
    stdout = io.StringIO()
    stderr = io.StringIO()
    with redirect_stdout(stdout), redirect_stderr(stderr):
        return parity.main(["--root", str(root)])


if __name__ == "__main__":
    unittest.main(verbosity=2)
