#!/usr/bin/env python3
"""AltStore / SideStore source feed generation and validation for VibeVault iOS."""

from __future__ import annotations

import hashlib
import json
import os
import plistlib
import re
import tempfile
import urllib.error
import urllib.request
import zipfile
from datetime import datetime, timezone
from pathlib import Path
from typing import Any
from urllib.parse import urlparse

DEFAULT_REPO = "BigMatrix006/VibeVault"
IPA_ASSET_NAME = "VibeVault-ios.ipa"
SOURCE_RELATIVE_PATH = "docs/altstore-source.json"
APP_BUNDLE_ID = "com.vibevault.ios"
SOURCE_IDENTIFIER = "com.vibevault.altstore"
APP_NAME = "VibeVault"
DEVELOPER_NAME = "VibeVault"
TINT_COLOR = "#A855F7"
MIN_OS_FALLBACK = "17.0"
USER_AGENT = "VibeVault-AltStore-Source/1.0"
SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
TAG_RE = re.compile(r"^v[0-9A-Za-z._-]+$")
DATE_RE = re.compile(
    r"^\d{4}-\d{2}-\d{2}(?:[T ]\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})?)?$"
)
HTTPS_RE = re.compile(r"^https://[^\s]+$")

SOURCE_REQUIRED_KEYS = ("name", "identifier", "sourceURL", "apps")
APP_REQUIRED_KEYS = (
    "name",
    "bundleIdentifier",
    "developerName",
    "localizedDescription",
    "iconURL",
    "version",
    "versionDate",
    "downloadURL",
    "size",
    "versions",
)
VERSION_REQUIRED_KEYS = (
    "version",
    "buildVersion",
    "date",
    "downloadURL",
    "size",
    "sha256",
)


class AltStoreSourceError(Exception):
    """Raised when feed generation or validation fails."""


def repo_root() -> Path:
    return Path(__file__).resolve().parent.parent


def default_source_path() -> Path:
    return repo_root() / SOURCE_RELATIVE_PATH


def icon_url(repo: str = DEFAULT_REPO) -> str:
    return (
        f"https://raw.githubusercontent.com/{repo}/main/"
        "iosApp/VibeVault/Assets.xcassets/AppIcon.appiconset/AppIcon.png"
    )


def source_url(repo: str = DEFAULT_REPO) -> str:
    return f"https://raw.githubusercontent.com/{repo}/main/{SOURCE_RELATIVE_PATH}"


def website_url(repo: str = DEFAULT_REPO) -> str:
    return f"https://github.com/{repo}"


def ipa_download_url(repo: str, tag: str) -> str:
    return f"https://github.com/{repo}/releases/download/{tag}/{IPA_ASSET_NAME}"


def release_page_url(repo: str, tag: str) -> str:
    return f"https://github.com/{repo}/releases/tag/{tag}"


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def sha256_bytes(payload: bytes) -> str:
    return hashlib.sha256(payload).hexdigest()


def _github_headers(token: str | None) -> dict[str, str]:
    headers = {
        "Accept": "application/vnd.github+json",
        "User-Agent": USER_AGENT,
        "X-GitHub-Api-Version": "2022-11-28",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    return headers


def http_get(url: str, token: str | None = None, timeout: int = 60) -> bytes:
    request = urllib.request.Request(url, headers=_github_headers(token) if "api.github.com" in url else {"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.read()
    except urllib.error.HTTPError as exc:
        raise AltStoreSourceError(f"HTTP {exc.code} fetching {url}") from exc
    except urllib.error.URLError as exc:
        raise AltStoreSourceError(f"Failed to fetch {url}: {exc.reason}") from exc


def http_get_json(url: str, token: str | None = None) -> Any:
    payload = http_get(url, token=token)
    try:
        return json.loads(payload.decode("utf-8"))
    except json.JSONDecodeError as exc:
        raise AltStoreSourceError(f"Invalid JSON from {url}") from exc


def github_token() -> str | None:
    for key in ("GITHUB_TOKEN", "GH_TOKEN"):
        value = os.environ.get(key, "").strip()
        if value:
            return value
    return None


def fetch_release(repo: str, tag: str | None, token: str | None = None) -> dict[str, Any]:
    token = token if token is not None else github_token()
    if tag:
        if not TAG_RE.match(tag):
            raise AltStoreSourceError(f"Release tag must match v*: {tag}")
        url = f"https://api.github.com/repos/{repo}/releases/tags/{tag}"
        release = http_get_json(url, token=token)
        if not isinstance(release, dict):
            raise AltStoreSourceError(f"Unexpected release payload for {tag}")
        return release

    url = f"https://api.github.com/repos/{repo}/releases?per_page=30"
    releases = http_get_json(url, token=token)
    if not isinstance(releases, list):
        raise AltStoreSourceError("Unexpected releases payload")
    for release in releases:
        if not isinstance(release, dict):
            continue
        if release.get("draft") or release.get("prerelease"):
            continue
        tag_name = str(release.get("tag_name") or "")
        if not TAG_RE.match(tag_name):
            continue
        if find_ipa_asset(release) is not None:
            return release
    raise AltStoreSourceError(f"No published v* release with {IPA_ASSET_NAME} found for {repo}")


def find_ipa_asset(release: dict[str, Any]) -> dict[str, Any] | None:
    assets = release.get("assets")
    if not isinstance(assets, list):
        return None
    for asset in assets:
        if isinstance(asset, dict) and asset.get("name") == IPA_ASSET_NAME:
            return asset
    return None


def read_ipa_metadata(ipa_path: Path) -> dict[str, str]:
    if not ipa_path.is_file():
        raise AltStoreSourceError(f"IPA not found: {ipa_path}")
    try:
        with zipfile.ZipFile(ipa_path) as archive:
            plist_name = _info_plist_name(archive.namelist())
            plist = plistlib.loads(archive.read(plist_name))
    except zipfile.BadZipFile as exc:
        raise AltStoreSourceError(f"IPA is not a valid zip archive: {ipa_path}") from exc
    except KeyError as exc:
        raise AltStoreSourceError(f"IPA is missing Info.plist: {ipa_path}") from exc

    if not isinstance(plist, dict):
        raise AltStoreSourceError("IPA Info.plist is not a dictionary")

    bundle_id = str(plist.get("CFBundleIdentifier") or "").strip()
    version = str(plist.get("CFBundleShortVersionString") or "").strip()
    build = str(plist.get("CFBundleVersion") or "").strip()
    display_name = str(plist.get("CFBundleDisplayName") or plist.get("CFBundleName") or APP_NAME).strip()
    min_os = str(plist.get("MinimumOSVersion") or MIN_OS_FALLBACK).strip()
    if bundle_id != APP_BUNDLE_ID:
        raise AltStoreSourceError(
            f"IPA bundle identifier {bundle_id!r} does not match {APP_BUNDLE_ID}"
        )
    if not version:
        raise AltStoreSourceError("IPA is missing CFBundleShortVersionString")
    if not build:
        raise AltStoreSourceError("IPA is missing CFBundleVersion")
    return {
        "bundleIdentifier": bundle_id,
        "version": version,
        "buildVersion": build,
        "displayName": display_name or APP_NAME,
        "minOSVersion": min_os or MIN_OS_FALLBACK,
    }


def _info_plist_name(names: list[str]) -> str:
    candidates = [
        name
        for name in names
        if name.startswith("Payload/") and name.endswith(".app/Info.plist") and name.count("/") == 2
    ]
    if not candidates:
        raise AltStoreSourceError("IPA does not contain Payload/*.app/Info.plist")
    preferred = f"Payload/{APP_NAME}.app/Info.plist"
    if preferred in candidates:
        return preferred
    return candidates[0]


def download_ipa(url: str, destination: Path, token: str | None = None) -> None:
    destination.parent.mkdir(parents=True, exist_ok=True)
    payload = http_get(url, token=token, timeout=120)
    if not payload:
        raise AltStoreSourceError(f"Downloaded empty IPA from {url}")
    destination.write_bytes(payload)


def _iso_date(value: str | None) -> str:
    if value:
        text = value.strip()
        if DATE_RE.match(text.replace("Z", "+00:00") if text.endswith("Z") else text) or DATE_RE.match(text):
            return text
        try:
            parsed = datetime.fromisoformat(text.replace("Z", "+00:00"))
            return parsed.astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        except ValueError:
            pass
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def _plain_release_notes(body: str | None, tag: str) -> str:
    text = (body or "").strip()
    if not text:
        return f"VibeVault {tag} iPhone beta. Sideload {IPA_ASSET_NAME} with AltStore or SideStore."
    cleaned = re.sub(r"\r\n?", "\n", text)
    cleaned = re.split(r"\n## What's Changed\b", cleaned, maxsplit=1)[0]
    cleaned = re.sub(r"<!--.*?-->", "", cleaned, flags=re.DOTALL)
    cleaned = re.sub(r"\[(.*?)\]\((.*?)\)", r"\1", cleaned)
    cleaned = re.sub(r"[*_`]+", "", cleaned)
    lines = []
    for raw_line in cleaned.split("\n"):
        line = raw_line.rstrip()
        stripped = line.lstrip(" ")
        indent = line[: len(line) - len(stripped)]
        stripped = re.sub(r"^#+\s*", "", stripped)
        stripped = re.sub(r"^>\s*", "", stripped)
        lines.append(f"{indent}{stripped}" if stripped else "")
    cleaned = re.sub(r"\n{3,}", "\n\n", "\n".join(lines)).strip()
    if not cleaned:
        return f"VibeVault {tag} iPhone beta. Sideload {IPA_ASSET_NAME} with AltStore or SideStore."
    if len(cleaned) > 1200:
        cleaned = cleaned[:1197].rstrip() + "..."
    return cleaned


def load_source(path: Path) -> dict[str, Any] | None:
    if not path.is_file():
        return None
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as exc:
        raise AltStoreSourceError(f"Existing source is not valid JSON: {path}") from exc
    if not isinstance(data, dict):
        raise AltStoreSourceError(f"Existing source must be a JSON object: {path}")
    return data


def _existing_app(source: dict[str, Any] | None) -> dict[str, Any] | None:
    if not source:
        return None
    apps = source.get("apps")
    if not isinstance(apps, list):
        return None
    for app in apps:
        if isinstance(app, dict) and app.get("bundleIdentifier") == APP_BUNDLE_ID:
            return app
    return None


def build_source(
    *,
    repo: str,
    tag: str,
    release: dict[str, Any],
    ipa_path: Path,
    existing: dict[str, Any] | None = None,
) -> dict[str, Any]:
    if not TAG_RE.match(tag):
        raise AltStoreSourceError(f"Release tag must match v*: {tag}")
    asset = find_ipa_asset(release)
    if asset is None:
        raise AltStoreSourceError(f"Release {tag} does not contain {IPA_ASSET_NAME}")

    metadata = read_ipa_metadata(ipa_path)
    size = ipa_path.stat().st_size
    digest = sha256_file(ipa_path)
    asset_size = asset.get("size")
    if isinstance(asset_size, int) and asset_size != size:
        raise AltStoreSourceError(
            f"Local IPA size {size} does not match GitHub asset size {asset_size}"
        )
    asset_digest = str(asset.get("digest") or "")
    if asset_digest.startswith("sha256:"):
        expected = asset_digest.split(":", 1)[1].lower()
        if expected != digest:
            raise AltStoreSourceError(
                f"Local IPA SHA-256 {digest} does not match GitHub asset digest {expected}"
            )

    download_url = str(asset.get("browser_download_url") or ipa_download_url(repo, tag))
    expected_url = ipa_download_url(repo, tag)
    if download_url != expected_url:
        raise AltStoreSourceError(
            f"Unexpected IPA download URL {download_url}; expected {expected_url}"
        )

    published = _iso_date(str(release.get("published_at") or release.get("created_at") or ""))
    notes = _plain_release_notes(str(release.get("body") or ""), tag)
    version_entry = {
        "version": metadata["version"],
        "buildVersion": metadata["buildVersion"],
        "marketingVersion": tag.lstrip("v"),
        "date": published,
        "localizedDescription": notes,
        "downloadURL": download_url,
        "size": size,
        "sha256": digest,
        "minOSVersion": metadata["minOSVersion"],
    }

    previous_versions: list[dict[str, Any]] = []
    previous_news: list[dict[str, Any]] = []
    existing_app = _existing_app(existing)
    if existing_app:
        for item in existing_app.get("versions") or []:
            if isinstance(item, dict) and item.get("downloadURL") != download_url:
                previous_versions.append(item)
    if existing:
        for item in existing.get("news") or []:
            if isinstance(item, dict) and item.get("identifier") != f"vibevault-{tag}":
                previous_news.append(item)

    versions = [version_entry, *previous_versions]
    news_item = {
        "title": f"{APP_NAME} {tag} for iPhone",
        "identifier": f"vibevault-{tag}",
        "caption": f"Install {IPA_ASSET_NAME} from the {tag} GitHub Release with AltStore or SideStore.",
        "date": published[:10],
        "tintColor": TINT_COLOR,
        "imageURL": icon_url(repo),
        "url": release_page_url(repo, tag),
        "appID": APP_BUNDLE_ID,
        "notify": True,
    }

    app_description = (
        "VibeVault is a Spotify-inspired music and video vault for iPhone. "
        "Search and play through official YouTube APIs, keep a personal Vault, "
        "and sideload beta IPAs from GitHub Releases with AltStore or SideStore."
    )
    source = {
        "name": APP_NAME,
        "identifier": SOURCE_IDENTIFIER,
        "sourceURL": source_url(repo),
        "subtitle": "Official VibeVault iPhone beta builds",
        "description": (
            "This source distributes unsigned VibeVault iPhone IPAs published on GitHub Releases. "
            "AltStore and SideStore re-sign each build with your Apple ID."
        ),
        "iconURL": icon_url(repo),
        "website": website_url(repo),
        "tintColor": TINT_COLOR,
        "nsfw": False,
        "featuredApps": [APP_BUNDLE_ID],
        "apps": [
            {
                "name": metadata["displayName"],
                "bundleIdentifier": APP_BUNDLE_ID,
                "developerName": DEVELOPER_NAME,
                "subtitle": "Music and video vault for iPhone",
                "localizedDescription": app_description,
                "iconURL": icon_url(repo),
                "tintColor": TINT_COLOR,
                "category": "entertainment",
                "version": metadata["version"],
                "versionDate": published,
                "versionDescription": notes,
                "downloadURL": download_url,
                "size": size,
                "sha256": digest,
                "beta": True,
                "permissions": [
                    {
                        "type": "network",
                        "usageDescription": (
                            "VibeVault uses the network to load the official YouTube catalog and player."
                        ),
                    }
                ],
                "versions": versions,
                "appPermissions": {"entitlements": [], "privacy": {}},
            }
        ],
        "news": [news_item, *previous_news],
    }
    validate_source(source, repo=repo)
    return source


def write_source(path: Path, source: dict[str, Any]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    encoded = json.dumps(source, indent=2, ensure_ascii=False) + "\n"
    with tempfile.NamedTemporaryFile(
        "w", encoding="utf-8", dir=path.parent, delete=False
    ) as handle:
        handle.write(encoded)
        temp_name = handle.name
    Path(temp_name).replace(path)


def update_source_file(
    *,
    output: Path,
    repo: str = DEFAULT_REPO,
    tag: str | None = None,
    ipa_path: Path | None = None,
    token: str | None = None,
) -> dict[str, Any]:
    release = fetch_release(repo, tag, token=token)
    resolved_tag = str(release.get("tag_name") or "")
    if not TAG_RE.match(resolved_tag):
        raise AltStoreSourceError(f"Release tag must match v*: {resolved_tag}")
    asset = find_ipa_asset(release)
    if asset is None:
        raise AltStoreSourceError(f"Release {resolved_tag} does not contain {IPA_ASSET_NAME}")

    cleanup_dir: tempfile.TemporaryDirectory[str] | None = None
    try:
        resolved_ipa = ipa_path
        if resolved_ipa is None:
            cleanup_dir = tempfile.TemporaryDirectory(prefix="vibevault-ipa-")
            resolved_ipa = Path(cleanup_dir.name) / IPA_ASSET_NAME
            download_url = str(asset.get("browser_download_url") or ipa_download_url(repo, resolved_tag))
            download_ipa(download_url, resolved_ipa, token=token)
        existing = load_source(output)
        source = build_source(
            repo=repo,
            tag=resolved_tag,
            release=release,
            ipa_path=resolved_ipa,
            existing=existing,
        )
        write_source(output, source)
        return source
    finally:
        if cleanup_dir is not None:
            cleanup_dir.cleanup()


def _require_https(url: Any, field: str) -> str:
    if not isinstance(url, str) or not HTTPS_RE.match(url):
        raise AltStoreSourceError(f"{field} must be an https URL, got {url!r}")
    parsed = urlparse(url)
    if parsed.scheme != "https" or not parsed.netloc:
        raise AltStoreSourceError(f"{field} must be an https URL, got {url!r}")
    return url


def _require_nonempty_str(value: Any, field: str) -> str:
    if not isinstance(value, str) or not value.strip():
        raise AltStoreSourceError(f"{field} must be a non-empty string")
    return value


def _require_positive_int(value: Any, field: str) -> int:
    if not isinstance(value, int) or isinstance(value, bool) or value <= 0:
        raise AltStoreSourceError(f"{field} must be a positive integer byte size")
    return value


def validate_download_url(url: str, repo: str = DEFAULT_REPO) -> str:
    _require_https(url, "downloadURL")
    parsed = urlparse(url)
    expected_prefix = f"/{repo}/releases/download/"
    if parsed.netloc != "github.com" or not parsed.path.startswith(expected_prefix):
        raise AltStoreSourceError(
            f"downloadURL must be a GitHub Release asset under {repo}: {url}"
        )
    parts = parsed.path.strip("/").split("/")
    # owner / repo / releases / download / tag / filename
    if len(parts) != 6 or parts[2] != "releases" or parts[3] != "download":
        raise AltStoreSourceError(f"downloadURL path is not a GitHub Release asset: {url}")
    tag = parts[4]
    filename = parts[5]
    if not TAG_RE.match(tag):
        raise AltStoreSourceError(f"downloadURL tag must match v*: {url}")
    if filename != IPA_ASSET_NAME:
        raise AltStoreSourceError(f"downloadURL must end with {IPA_ASSET_NAME}: {url}")
    if parsed.query or parsed.fragment:
        raise AltStoreSourceError(f"downloadURL must not include a query or fragment: {url}")
    return tag


def validate_source(
    source: dict[str, Any],
    *,
    repo: str = DEFAULT_REPO,
    live: bool = False,
    token: str | None = None,
) -> None:
    if not isinstance(source, dict):
        raise AltStoreSourceError("Source feed must be a JSON object")
    for key in SOURCE_REQUIRED_KEYS:
        if key not in source:
            raise AltStoreSourceError(f"Source is missing required key {key}")

    _require_nonempty_str(source.get("name"), "name")
    identifier = _require_nonempty_str(source.get("identifier"), "identifier")
    if identifier != SOURCE_IDENTIFIER:
        raise AltStoreSourceError(f"identifier must be {SOURCE_IDENTIFIER}")
    source_feed_url = _require_https(source.get("sourceURL"), "sourceURL")
    if source_feed_url != source_url(repo):
        raise AltStoreSourceError(f"sourceURL must be {source_url(repo)}")
    _require_https(source.get("iconURL"), "iconURL")
    if source.get("iconURL") != icon_url(repo):
        raise AltStoreSourceError(f"iconURL must be {icon_url(repo)}")
    website = source.get("website")
    if website is not None:
        _require_https(website, "website")
        if website != website_url(repo):
            raise AltStoreSourceError(f"website must be {website_url(repo)}")

    apps = source.get("apps")
    if not isinstance(apps, list) or not apps:
        raise AltStoreSourceError("apps must be a non-empty array")

    matching_apps = [
        app for app in apps if isinstance(app, dict) and app.get("bundleIdentifier") == APP_BUNDLE_ID
    ]
    if len(matching_apps) != 1:
        raise AltStoreSourceError(f"source must contain exactly one {APP_BUNDLE_ID} app")
    app = matching_apps[0]
    for key in APP_REQUIRED_KEYS:
        if key not in app:
            raise AltStoreSourceError(f"App is missing required key {key}")

    if app.get("bundleIdentifier") != APP_BUNDLE_ID:
        raise AltStoreSourceError(f"bundleIdentifier must be {APP_BUNDLE_ID}")
    _require_nonempty_str(app.get("name"), "apps[0].name")
    _require_nonempty_str(app.get("developerName"), "apps[0].developerName")
    _require_nonempty_str(app.get("localizedDescription"), "apps[0].localizedDescription")
    if app.get("iconURL") != icon_url(repo):
        raise AltStoreSourceError(f"app iconURL must be {icon_url(repo)}")
    _require_https(app.get("iconURL"), "apps[0].iconURL")

    versions = app.get("versions")
    if not isinstance(versions, list) or not versions:
        raise AltStoreSourceError("apps[0].versions must be a non-empty array")

    seen_urls: set[str] = set()
    latest = versions[0]
    if not isinstance(latest, dict):
        raise AltStoreSourceError("apps[0].versions[0] must be an object")

    for index, version in enumerate(versions):
        if not isinstance(version, dict):
            raise AltStoreSourceError(f"versions[{index}] must be an object")
        for key in VERSION_REQUIRED_KEYS:
            if key not in version:
                raise AltStoreSourceError(f"versions[{index}] is missing required key {key}")
        _require_nonempty_str(version.get("version"), f"versions[{index}].version")
        _require_nonempty_str(version.get("buildVersion"), f"versions[{index}].buildVersion")
        date_value = _require_nonempty_str(version.get("date"), f"versions[{index}].date")
        if not DATE_RE.match(date_value):
            raise AltStoreSourceError(f"versions[{index}].date must be ISO 8601: {date_value}")
        download = _require_https(version.get("downloadURL"), f"versions[{index}].downloadURL")
        validate_download_url(download, repo=repo)
        if download in seen_urls:
            raise AltStoreSourceError(f"duplicate downloadURL in versions: {download}")
        seen_urls.add(download)
        _require_positive_int(version.get("size"), f"versions[{index}].size")
        digest = _require_nonempty_str(version.get("sha256"), f"versions[{index}].sha256")
        if not SHA256_RE.match(digest):
            raise AltStoreSourceError(f"versions[{index}].sha256 must be 64 lowercase hex characters")

    latest_url = str(latest["downloadURL"])
    if app.get("downloadURL") != latest_url:
        raise AltStoreSourceError("legacy downloadURL must match versions[0].downloadURL")
    if app.get("version") != latest.get("version"):
        raise AltStoreSourceError("legacy version must match versions[0].version")
    if app.get("size") != latest.get("size"):
        raise AltStoreSourceError("legacy size must match versions[0].size")
    if app.get("sha256") != latest.get("sha256"):
        raise AltStoreSourceError("legacy sha256 must match versions[0].sha256")
    validate_download_url(str(app.get("downloadURL")), repo=repo)
    _require_positive_int(app.get("size"), "apps[0].size")
    if not SHA256_RE.match(str(app.get("sha256") or "")):
        raise AltStoreSourceError("apps[0].sha256 must be 64 lowercase hex characters")

    news = source.get("news", [])
    if news is None:
        news = []
    if not isinstance(news, list):
        raise AltStoreSourceError("news must be an array")
    seen_news: set[str] = set()
    for index, item in enumerate(news):
        if not isinstance(item, dict):
            raise AltStoreSourceError(f"news[{index}] must be an object")
        identifier_value = _require_nonempty_str(item.get("identifier"), f"news[{index}].identifier")
        if identifier_value in seen_news:
            raise AltStoreSourceError(f"duplicate news identifier {identifier_value}")
        seen_news.add(identifier_value)
        _require_nonempty_str(item.get("title"), f"news[{index}].title")
        _require_nonempty_str(item.get("caption"), f"news[{index}].caption")
        date_value = _require_nonempty_str(item.get("date"), f"news[{index}].date")
        if not DATE_RE.match(date_value):
            raise AltStoreSourceError(f"news[{index}].date must be ISO 8601: {date_value}")
        if "url" in item:
            _require_https(item.get("url"), f"news[{index}].url")
        if "imageURL" in item:
            _require_https(item.get("imageURL"), f"news[{index}].imageURL")

    if live:
        _validate_live(source, repo=repo, token=token)


def _validate_live(source: dict[str, Any], *, repo: str, token: str | None) -> None:
    token = token if token is not None else github_token()
    app = next(item for item in source["apps"] if item.get("bundleIdentifier") == APP_BUNDLE_ID)
    latest = app["versions"][0]
    download_url = str(latest["downloadURL"])
    payload = http_get(download_url, token=token, timeout=120)
    if len(payload) != latest["size"]:
        raise AltStoreSourceError(
            f"Live IPA size {len(payload)} does not match source size {latest['size']}"
        )
    digest = sha256_bytes(payload)
    if digest != latest["sha256"]:
        raise AltStoreSourceError(
            f"Live IPA SHA-256 {digest} does not match source sha256 {latest['sha256']}"
        )

    with tempfile.TemporaryDirectory(prefix="vibevault-live-ipa-") as temp_dir:
        ipa_path = Path(temp_dir) / IPA_ASSET_NAME
        ipa_path.write_bytes(payload)
        metadata = read_ipa_metadata(ipa_path)
    if metadata["version"] != latest["version"]:
        raise AltStoreSourceError(
            f"Live IPA version {metadata['version']} does not match source version {latest['version']}"
        )
    if metadata["buildVersion"] != latest["buildVersion"]:
        raise AltStoreSourceError(
            "Live IPA buildVersion "
            f"{metadata['buildVersion']} does not match source {latest['buildVersion']}"
        )

    icon_bytes = http_get(str(source["iconURL"]), timeout=60)
    if not icon_bytes.startswith(b"\x89PNG\r\n\x1a\n"):
        raise AltStoreSourceError("iconURL did not return a PNG image")

    tag = validate_download_url(download_url, repo=repo)
    release = fetch_release(repo, tag, token=token)
    asset = find_ipa_asset(release)
    if asset is None:
        raise AltStoreSourceError(f"GitHub release {tag} is missing {IPA_ASSET_NAME}")
    if asset.get("browser_download_url") != download_url:
        raise AltStoreSourceError("Source downloadURL does not match the GitHub Release asset URL")


def validate_source_file(
    path: Path,
    *,
    repo: str = DEFAULT_REPO,
    live: bool = False,
    token: str | None = None,
) -> dict[str, Any]:
    if not path.is_file():
        raise AltStoreSourceError(f"Source feed not found: {path}")
    try:
        data = json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as exc:
        raise AltStoreSourceError(f"Source feed is not valid JSON: {path}") from exc
    if not isinstance(data, dict):
        raise AltStoreSourceError("Source feed must be a JSON object")
    validate_source(data, repo=repo, live=live, token=token)
    return data
