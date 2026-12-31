#!/usr/bin/env python3
"""Unit tests for the VibeVault AltStore / SideStore source feed."""

from __future__ import annotations

import json
import plistlib
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPTS_DIR.parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

from altstore_source import (  # noqa: E402
    APP_BUNDLE_ID,
    DEFAULT_REPO,
    IPA_ASSET_NAME,
    SOURCE_IDENTIFIER,
    AltStoreSourceError,
    build_source,
    default_source_path,
    icon_url,
    ipa_download_url,
    read_ipa_metadata,
    sha256_file,
    source_url,
    validate_download_url,
    validate_source,
    validate_source_file,
    write_source,
)


def _write_ipa(path: Path, *, version: str = "0.2.1", build: str = "3") -> None:
    info = {
        "CFBundleIdentifier": APP_BUNDLE_ID,
        "CFBundleShortVersionString": version,
        "CFBundleVersion": build,
        "CFBundleDisplayName": "VibeVault",
        "CFBundleName": "VibeVault",
        "MinimumOSVersion": "17.0",
    }
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("Payload/VibeVault.app/Info.plist", plistlib.dumps(info))
        archive.writestr("Payload/VibeVault.app/VibeVault", b"mach-o-fixture")


def _release_for(ipa_path: Path, tag: str = "v1.0.0") -> dict:
    digest = sha256_file(ipa_path)
    size = ipa_path.stat().st_size
    return {
        "tag_name": tag,
        "published_at": "2026-12-24T11:32:38Z",
        "created_at": "2026-12-24T11:07:31Z",
        "body": "First public distribution build of VibeVault across Android and iOS.",
        "assets": [
            {
                "name": IPA_ASSET_NAME,
                "size": size,
                "digest": f"sha256:{digest}",
                "browser_download_url": ipa_download_url(DEFAULT_REPO, tag),
            }
        ],
    }


class AltStoreSourceTests(unittest.TestCase):
    def test_committed_feed_matches_schema_and_urls(self) -> None:
        path = default_source_path()
        self.assertTrue(path.is_file(), f"missing {path}")
        source = validate_source_file(path, repo=DEFAULT_REPO, live=False)
        app = source["apps"][0]
        latest = app["versions"][0]
        tag = validate_download_url(latest["downloadURL"], repo=DEFAULT_REPO)
        self.assertEqual(source["identifier"], SOURCE_IDENTIFIER)
        self.assertEqual(source["sourceURL"], source_url(DEFAULT_REPO))
        self.assertEqual(source["iconURL"], icon_url(DEFAULT_REPO))
        self.assertEqual(app["bundleIdentifier"], APP_BUNDLE_ID)
        self.assertEqual(latest["downloadURL"], ipa_download_url(DEFAULT_REPO, tag))
        self.assertEqual(app["downloadURL"], latest["downloadURL"])
        self.assertEqual(app["sha256"], latest["sha256"])
        self.assertEqual(app["size"], latest["size"])
        self.assertTrue(latest["downloadURL"].startswith("https://github.com/"))
        self.assertTrue(latest["downloadURL"].endswith("/" + IPA_ASSET_NAME))

    def test_read_ipa_metadata_from_payload(self) -> None:
        with tempfile.TemporaryDirectory() as temp_dir:
            ipa_path = Path(temp_dir) / IPA_ASSET_NAME
            _write_ipa(ipa_path, version="0.2.1", build="3")
            metadata = read_ipa_metadata(ipa_path)
            self.assertEqual(metadata["bundleIdentifier"], APP_BUNDLE_ID)
            self.assertEqual(metadata["version"], "0.2.1")
            self.assertEqual(metadata["buildVersion"], "3")
            self.assertEqual(metadata["minOSVersion"], "17.0")

    def test_build_source_records_url_version_size_and_sha256(self) -> None:
        with tempfile.TemporaryDirectory() as temp_dir:
            ipa_path = Path(temp_dir) / IPA_ASSET_NAME
            _write_ipa(ipa_path)
            release = _release_for(ipa_path, tag="v1.0.0")
            source = build_source(
                repo=DEFAULT_REPO,
                tag="v1.0.0",
                release=release,
                ipa_path=ipa_path,
            )
            latest = source["apps"][0]["versions"][0]
            self.assertEqual(latest["downloadURL"], ipa_download_url(DEFAULT_REPO, "v1.0.0"))
            self.assertEqual(latest["version"], "0.2.1")
            self.assertEqual(latest["buildVersion"], "3")
            self.assertEqual(latest["marketingVersion"], "1.0.0")
            self.assertEqual(latest["size"], ipa_path.stat().st_size)
            self.assertEqual(latest["sha256"], sha256_file(ipa_path))
            validate_source(source, repo=DEFAULT_REPO, live=False)

    def test_build_source_prepends_new_release_and_keeps_history(self) -> None:
        with tempfile.TemporaryDirectory() as temp_dir:
            first_ipa = Path(temp_dir) / "first.ipa"
            second_ipa = Path(temp_dir) / "second.ipa"
            _write_ipa(first_ipa, version="0.2.1", build="3")
            _write_ipa(second_ipa, version="0.2.2", build="4")
            first = build_source(
                repo=DEFAULT_REPO,
                tag="v1.0.0",
                release=_release_for(first_ipa, tag="v1.0.0"),
                ipa_path=first_ipa,
            )
            second = build_source(
                repo=DEFAULT_REPO,
                tag="v1.1.0",
                release=_release_for(second_ipa, tag="v1.1.0"),
                ipa_path=second_ipa,
                existing=first,
            )
            versions = second["apps"][0]["versions"]
            self.assertEqual(len(versions), 2)
            self.assertEqual(versions[0]["downloadURL"], ipa_download_url(DEFAULT_REPO, "v1.1.0"))
            self.assertEqual(versions[1]["downloadURL"], ipa_download_url(DEFAULT_REPO, "v1.0.0"))
            self.assertEqual(second["apps"][0]["version"], "0.2.2")
            self.assertEqual(second["news"][0]["identifier"], "vibevault-v1.1.0")
            self.assertEqual(second["news"][1]["identifier"], "vibevault-v1.0.0")

    def test_rejects_http_download_url(self) -> None:
        with self.assertRaises(AltStoreSourceError):
            validate_download_url(
                "http://github.com/BigMatrix006/VibeVault/releases/download/v1.0.0/VibeVault-ios.ipa"
            )

    def test_rejects_non_release_download_url(self) -> None:
        with self.assertRaises(AltStoreSourceError):
            validate_download_url(
                "https://github.com/BigMatrix006/VibeVault/raw/main/VibeVault-ios.ipa"
            )

    def test_rejects_wrong_ipa_filename(self) -> None:
        with self.assertRaises(AltStoreSourceError):
            validate_download_url(
                "https://github.com/BigMatrix006/VibeVault/releases/download/v1.0.0/app.ipa"
            )

    def test_rejects_missing_sha256(self) -> None:
        source = validate_source_file(default_source_path(), repo=DEFAULT_REPO, live=False)
        broken = json.loads(json.dumps(source))
        del broken["apps"][0]["versions"][0]["sha256"]
        with self.assertRaises(AltStoreSourceError):
            validate_source(broken, repo=DEFAULT_REPO, live=False)

    def test_rejects_legacy_fields_that_drift_from_latest_version(self) -> None:
        source = validate_source_file(default_source_path(), repo=DEFAULT_REPO, live=False)
        broken = json.loads(json.dumps(source))
        broken["apps"][0]["size"] = broken["apps"][0]["size"] + 1
        with self.assertRaises(AltStoreSourceError):
            validate_source(broken, repo=DEFAULT_REPO, live=False)

    def test_rejects_mismatched_github_digest(self) -> None:
        with tempfile.TemporaryDirectory() as temp_dir:
            ipa_path = Path(temp_dir) / IPA_ASSET_NAME
            _write_ipa(ipa_path)
            release = _release_for(ipa_path)
            release["assets"][0]["digest"] = "sha256:" + ("0" * 64)
            with self.assertRaises(AltStoreSourceError):
                build_source(
                    repo=DEFAULT_REPO,
                    tag="v1.0.0",
                    release=release,
                    ipa_path=ipa_path,
                )

    def test_write_and_validate_round_trip(self) -> None:
        with tempfile.TemporaryDirectory() as temp_dir:
            ipa_path = Path(temp_dir) / IPA_ASSET_NAME
            output = Path(temp_dir) / "altstore-source.json"
            _write_ipa(ipa_path)
            source = build_source(
                repo=DEFAULT_REPO,
                tag="v1.0.0",
                release=_release_for(ipa_path),
                ipa_path=ipa_path,
            )
            write_source(output, source)
            loaded = validate_source_file(output, repo=DEFAULT_REPO, live=False)
            self.assertEqual(loaded["apps"][0]["versions"][0]["sha256"], sha256_file(ipa_path))


if __name__ == "__main__":
    unittest.main(verbosity=2)
