#!/usr/bin/env python3
"""Update docs/altstore-source.json from a GitHub Release VibeVault-ios.ipa."""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

SCRIPTS_DIR = Path(__file__).resolve().parent
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

from altstore_source import (
    DEFAULT_REPO,
    AltStoreSourceError,
    default_source_path,
    update_source_file,
    validate_source_file,
)


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Refresh the AltStore / SideStore source feed from a GitHub Release IPA."
    )
    parser.add_argument("--repo", default=DEFAULT_REPO, help="GitHub owner/name")
    parser.add_argument("--tag", default=None, help="Release tag such as v1.0.0; defaults to the latest v* IPA release")
    parser.add_argument("--ipa", default=None, help="Local VibeVault-ios.ipa path; downloaded from the release when omitted")
    parser.add_argument(
        "--output",
        default=str(default_source_path()),
        help="Destination source JSON path",
    )
    parser.add_argument(
        "--live",
        action="store_true",
        help="After writing, download the IPA and verify size, SHA-256, and version",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    output = Path(args.output)
    ipa_path = Path(args.ipa) if args.ipa else None
    try:
        source = update_source_file(
            output=output,
            repo=args.repo,
            tag=args.tag,
            ipa_path=ipa_path,
        )
        validate_source_file(output, repo=args.repo, live=args.live)
    except AltStoreSourceError as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 1

    latest = source["apps"][0]["versions"][0]
    print(f"Wrote {output}")
    print(f"version={latest['version']} buildVersion={latest['buildVersion']}")
    print(f"downloadURL={latest['downloadURL']}")
    print(f"size={latest['size']}")
    print(f"sha256={latest['sha256']}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
