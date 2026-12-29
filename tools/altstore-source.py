#!/usr/bin/env python3
"""AltStore / SideStore source for the .ipa of a release (https://faq.altstore.io/developers/make-a-source).

Everything is read from the .ipa itself (version, build, bundle id, minimum iOS, usage descriptions),
so that what AltStore checks always matches what it installs.

    altstore-source.py FreeGrindRetro-1.4.0.ipa > altstore.json
"""
import datetime
import json
import os
import plistlib
import sys
import zipfile

REPO = "1992Ade/freegrindretro"

ipa = sys.argv[1]
with zipfile.ZipFile(ipa) as z:
    name = next(n for n in z.namelist() if n.count("/") == 2 and n.startswith("Payload/") and n.endswith(".app/Info.plist"))
    info = plistlib.loads(z.read(name))

version = info["CFBundleShortVersionString"]
asset = os.path.basename(ipa)

source = {
    "name": "Free Grind Retro",
    "identifier": "io.github.1992ade.freegrindretro.source",
    "subtitle": "Grindr on old phones",
    "description": "The latest Free Grind Retro release, straight from GitHub.",
    "iconURL": f"https://raw.githubusercontent.com/{REPO}/main/docs/icon.png",
    "website": f"https://github.com/{REPO}",
    "apps": [{
        "name": "Free Grind Retro",
        "bundleIdentifier": info["CFBundleIdentifier"],
        "developerName": "1992Ade",
        "subtitle": "A light, native Grindr client for old phones",
        "localizedDescription": (
            "Native, unofficial Grindr client made to keep old phones working (iOS 12 and later). "
            "It runs on Open Grind's core (grindr.rs) with its own light interface: grid, profiles, messages, "
            "albums, video calls, notifications, and sign-in by QR code from another device already signed in. "
            "Not affiliated with Grindr. Source code and details: github.com/" + REPO
        ),
        "iconURL": f"https://raw.githubusercontent.com/{REPO}/main/docs/icon.png",
        "category": "social",
        "versions": [{
            "version": version,
            "buildVersion": str(info.get("CFBundleVersion", version)),
            "date": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
            "localizedDescription": f"See what's new: https://github.com/{REPO}/releases/tag/v{version}",
            "downloadURL": f"https://github.com/{REPO}/releases/download/v{version}/{asset}",
            "size": os.path.getsize(ipa),
            "minOSVersion": str(info.get("MinimumOSVersion", "12.0")),
        }],
        # Only the app's own identifiers are signed in (AltStore adds those itself): no other entitlement.
        "appPermissions": {
            "entitlements": [],
            "privacy": {k: v for k, v in info.items() if k.endswith("UsageDescription")},
        },
    }],
    "news": [],
}
json.dump(source, sys.stdout, indent=2, ensure_ascii=False)
sys.stdout.write("\n")
