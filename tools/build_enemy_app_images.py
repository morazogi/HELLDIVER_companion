#!/usr/bin/env python3
"""Build phone-sized enemy images for the Android app from the full-quality
library in assets/enemies/ (see tools/import_enemy_images.py).

Only the enemy icon and highlighted body-part images are copied, resized to
800px wide WebP (~35 KB each instead of ~2.8 MB), into:
    HellDIvers2WristPad_android_app/app/src/main/assets/enemies/
        <faction>/<enemy>/icon.webp
        <faction>/<enemy>/parts/<part>-<view>.webp

The SYSTEMS enemy screen discovers views by listing the asset directory, so
file naming must stay slug(part) + optional -<view>. Re-running regenerates
everything from assets/enemies/manifest.json.
"""

import json
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
MANIFEST = ROOT / "assets/enemies/manifest.json"
OUT = ROOT / "HellDIvers2WristPad_android_app/app/src/main/assets/enemies"
WIDTH, QUALITY = 800, 78


def main():
    manifest = json.loads(MANIFEST.read_text())
    count = total = 0
    for enemy, entry in sorted(manifest["enemies"].items()):
        for img in entry["images"]:
            if img["category"] not in ("icon", "parts"):
                continue
            src = ROOT / img["path"]
            rel = Path(img["path"]).relative_to("assets/enemies")
            dest = OUT / rel.with_suffix(".webp")
            dest.parent.mkdir(parents=True, exist_ok=True)
            with Image.open(src) as im:
                im = im.convert("RGB")
                im.thumbnail((WIDTH, WIDTH))
                im.save(dest, "WEBP", quality=QUALITY)
            count += 1
            total += dest.stat().st_size
    print(f"{count} app images, {total / 1048576:.1f} MB -> {OUT}")


if __name__ == "__main__":
    main()
