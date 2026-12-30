"""Prepare a fresh, static Vercel upload directory pointing at a GitHub release."""
import argparse
import hashlib
import json
import re
from pathlib import Path
from shutil import copyfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("destination", type=Path, help="New or empty directory outside the repo")
dest = parser.parse_args().destination.resolve()
root = Path(__file__).resolve().parents[1]
site = root / "website"
downloads = site / "downloads"
if dest.is_relative_to(root) or (dest.exists() and any(dest.iterdir())):
    parser.error("Use an empty directory outside the repo to avoid uploading unrelated files.")

metadata = json.loads((downloads / "release.json").read_text())
version = metadata["PhoneThis.apk"]["version"]
if not re.fullmatch(r"\d+\.\d+\.\d+", version):
    raise SystemExit("Expected a numeric release version")
repo = "https://github.com/MehdiCherkane/phonethis"
latest = f"{repo}/releases/latest"
assets = f"{latest}/download"
for name in ("PhoneThis.apk", "PhoneThis-extension.zip"):
    with (downloads / name).open("rb") as file:
        digest = hashlib.file_digest(file, "sha256").hexdigest()
    if metadata[name]["sha256"] != digest or metadata[name]["version"] != version:
        raise SystemExit(f"Repackage {name} before releasing")

dest.mkdir(parents=True, exist_ok=True)
copyfile(root / "LICENSE", dest / "LICENSE.txt")
for filename in ("index.html", "privacy.html"):
    html = (site / filename).read_text()
    html = html.replace('href="downloads/', f'href="{assets}/')
    html = html.replace(f'{assets}/release.json', f'{assets}/SHA256SUMS.txt')
    if filename == "index.html":
        if html.count(f'{assets}/PhoneThis.apk') != 2 or html.count(f'{assets}/PhoneThis-extension.zip') != 3:
            raise SystemExit("Review download links after template changes")
        # A static version or size would go stale on the next release. Each latest
        # release includes the source archives for its own tag, even without JS.
        html, count = re.subn('<span data-release>[^<]*</span>',
                              f'<a href="{latest}">Latest release and source</a>', html)
        if count != 1:
            raise SystemExit("Missing latest release link")
    (dest / filename).write_text(html)

for file in ("site.js", "style.css", "assets/phone.png", "assets/sunset.webp",
             "assets/fonts/inter-latin.woff2", "assets/fonts/space-grotesk-latin.woff2",
             "assets/fonts/OFL-Inter.txt", "assets/fonts/OFL-SpaceGrotesk.txt"):
    (dest / file).parent.mkdir(parents=True, exist_ok=True)
    copyfile(site / file, dest / file)
print(f"Site prepared for {latest} in {dest}")
