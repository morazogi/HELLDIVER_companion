#!/usr/bin/env python3
"""Download enemy images (icon, highlighted body parts, attacks) from the
Helldivers Wiki (helldivers.wiki.gg) into an organized asset library.

Enemies come from the app's enemy_parts.json, so the library always matches
the damage database. Only enemy-specific files are kept (file titles starting
with the enemy name); shared armor/damage icons are skipped, as are files
belonging to a longer-named enemy shown as a variant (e.g. the Charger
Behemoth icon on the Charger page).

Layout:
    assets/enemies/<faction>/<enemy>/icon.<ext>
    assets/enemies/<faction>/<enemy>/parts/<part>-<view>.<ext>
    assets/enemies/<faction>/<enemy>/attacks/<name>.<ext>
    assets/enemies/<faction>/<enemy>/gallery/<name>.<ext>
    assets/enemies/manifest.json

Originals are downloaded at full quality. Re-running is idempotent: files
already present with the expected size are not fetched again.

Wiki content is CC BY-NC-SA; see DATA_SOURCES.md.
"""

import hashlib
import json
import re
import sys
import time
import urllib.parse
import urllib.request
from datetime import date
from pathlib import Path

API = "https://helldivers.wiki.gg/api.php"
UA = "HELLDIVER_companion enemy image importer (github/morazogi)"
ROOT = Path(__file__).resolve().parent.parent
PARTS_JSON = ROOT / "HellDIvers2WristPad_android_app/app/src/main/assets/enemy_parts.json"
OUT = ROOT / "assets/enemies"
VIEWS = ("Front", "Side", "Rear", "Back", "Top", "Bottom", "Left", "Right")


def api(params):
    url = API + "?" + urllib.parse.urlencode({**params, "format": "json"})
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.load(r)


def slug(text):
    return re.sub(r"[^a-z0-9]+", "-", text.lower()).strip("-")


def norm(text):
    return re.sub(r"[^a-z0-9]+", " ", text.lower()).strip()


def load_enemies():
    parts = json.loads(PARTS_JSON.read_text())
    enemies = {}
    for p in parts:
        e = enemies.setdefault(p["enemy"], {"faction": p["faction"], "parts": []})
        if p["part"] not in e["parts"]:
            e["parts"].append(p["part"])
    return enemies


def page_images(title):
    d = api({"action": "query", "titles": title, "prop": "images", "imlimit": "500"})
    page = next(iter(d["query"]["pages"].values()))
    return [i["title"] for i in page.get("images", [])]


def image_info(titles):
    info = {}
    for i in range(0, len(titles), 50):
        batch = titles[i:i + 50]
        d = api({"action": "query", "titles": "|".join(batch),
                 "prop": "imageinfo", "iiprop": "url|size|mime"})
        for page in d["query"]["pages"].values():
            if "imageinfo" in page:
                info[page["title"]] = page["imageinfo"][0]
    return info


# File-title prefixes that differ from the enemy's page name.
PREFIXES = {"Annihilator Tank": ["Annihilator Tank", "Annihilator", "Tank Annihilator", "Tank"]}
# Highlight-image names that differ from the anatomy-table part name,
# keyed by normalized image base name. Enemy-specific first, then global.
ALIASES = {
    "Bile Titan": {"upper bile sac": "Upper Sac", "lower bile sac": "Lower Sac"},
    "Elevated Overseer": {"torso armor": "Chest Armor"},
    "Overseer": {"bare torso": "Torso", "half bare torso": "Torso",
                 "bare leg": "Legs", "half bare legs": "Legs"},
    "Impaler": {"crest armor": "Head Armor"},
    "Factory Strider": {"gatling guns": "Fusion Gatling Guns"},
    "Annihilator Tank": {"hull main health": "Tank Main", "hull": "Hull Front",
                         "hull sides 1": "Hull Side", "hull sides 2": "Hull Side",
                         "hull sides 3": "Hull Side", "turret": "Turret Front",
                         "engine bay": "Hull Rear"},
}
GLOBAL_ALIASES = {"main health": "Main", "vent": "Heatsink", "back vent": "Heatsink"}


def classify(enemy, part_names, all_enemies, file_title):
    """Return (category, part, view, stem) or None to skip the file."""
    name = file_title.removeprefix("File:")
    stem, _, ext = name.rpartition(".")
    rest = None
    for prefix in PREFIXES.get(enemy, [enemy]):
        if stem.startswith(prefix + " "):
            rest = stem[len(prefix) + 1:]
            break
    if rest is None:
        return None
    # Variant thumbnails of a longer-named enemy, e.g. "Charger Behemoth ..."
    # on the Charger page, belong to that enemy, not this one.
    for other in all_enemies:
        if other != enemy and len(other) > len(enemy) and stem.startswith(other + " "):
            return None
    if rest == "Enemy Icon":
        return ("icon", None, None, "icon")
    view = None
    base = rest
    for v in VIEWS:
        if rest.endswith(" " + v):
            base, view = rest[:-(len(v) + 1)], v.lower()
            break
    candidates = {norm(p): p for p in part_names}
    # Part vocabulary from every enemy, so e.g. Charger Behemoth highlights
    # classify as parts even though only its Head is in the database yet.
    for other in all_enemies.values():
        for p in other["parts"]:
            candidates.setdefault(norm(p), p)
    candidates.update(GLOBAL_ALIASES)
    candidates.update(ALIASES.get(enemy, {}))
    part = candidates.get(norm(base))
    if part:
        stem_out = slug(part) + (f"-{view}" if view else "")
        # Hull Sides 1/2/3 would collide; keep the distinguishing number.
        if norm(base) not in (norm(part),) and base.rsplit(" ", 1)[-1].isdigit():
            stem_out += "-" + base.rsplit(" ", 1)[-1]
        return ("parts", part, view, stem_out)
    # Remaining enemy-specific images: weapon/attack art vs. everything else.
    # Attack art on the wiki is small square-ish icons; decided by caller via
    # dimensions, defaulting to gallery here.
    return ("gallery", None, view, slug(rest))


MAGIC = {".png": b"\x89PNG\r\n\x1a\n", ".jpg": b"\xff\xd8\xff",
         ".jpeg": b"\xff\xd8\xff", ".gif": b"GIF8", ".webp": b"RIFF"}


def download(url, dest):
    # The wiki CDN recompresses PNGs, so served bytes differ from the
    # imageinfo size; validate by magic bytes instead of exact size.
    if dest.exists() and dest.stat().st_size > 0:
        return False
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    tmp = dest.with_suffix(dest.suffix + ".part")
    with urllib.request.urlopen(req, timeout=120) as r, open(tmp, "wb") as f:
        while chunk := r.read(1 << 20):
            f.write(chunk)
    magic = MAGIC.get(dest.suffix.lower())
    if magic and not tmp.read_bytes()[:len(magic)] == magic:
        tmp.unlink()
        raise IOError(f"not an image: {dest.name}")
    tmp.replace(dest)
    return True


def main():
    enemies = load_enemies()
    # Reclassification between runs moves files instead of re-downloading.
    old_paths = {}
    old_manifest = OUT / "manifest.json"
    if old_manifest.exists():
        for entry in json.loads(old_manifest.read_text())["enemies"].values():
            for img in entry["images"]:
                old_paths[img["wiki_file"]] = ROOT / img["path"]
    manifest = {"source": "https://helldivers.wiki.gg",
                "license": "CC BY-NC-SA (wiki content); game imagery (c) Arrowhead",
                "retrieved_at": str(date.today()),
                "enemies": {}}
    total_files = total_bytes = fetched = 0
    for enemy in sorted(enemies):
        meta = enemies[enemy]
        titles = page_images(enemy)
        picked = []
        for t in titles:
            c = classify(enemy, meta["parts"], enemies, t)
            if c:
                picked.append((t, c))
        info = image_info([t for t, _ in picked])
        entry = {"faction": meta["faction"],
                 "page": f"https://helldivers.wiki.gg/wiki/{urllib.parse.quote(enemy.replace(' ', '_'))}",
                 "parts_in_database": meta["parts"],
                 "images": []}
        for title, (category, part, view, stem) in sorted(picked):
            ii = info.get(title)
            if not ii:
                print(f"  ! no imageinfo for {title}", file=sys.stderr)
                continue
            # Small square art is attack/weapon iconography, not a gallery shot.
            if category == "gallery" and ii["width"] <= 600 and ii["height"] <= 600:
                category = "attacks"
            ext = Path(title).suffix.lower()
            rel = Path(slug(meta["faction"])) / slug(enemy)
            dest = OUT / rel / (f"{stem}{ext}" if category == "icon"
                                else f"{category}/{stem}{ext}")
            dest.parent.mkdir(parents=True, exist_ok=True)
            old = old_paths.get(title)
            if not dest.exists() and old and old.exists() and old != dest:
                old.replace(dest)
            if download(ii["url"], dest):
                fetched += 1
                time.sleep(0.2)
            sha = hashlib.sha256(dest.read_bytes()).hexdigest()
            entry["images"].append({
                "category": category, "part": part, "view": view,
                "path": str(Path("assets/enemies") / rel /
                            (dest.name if category == "icon" else f"{category}/{dest.name}")),
                "wiki_file": title, "source_url": ii["url"],
                "width": ii["width"], "height": ii["height"],
                "bytes": dest.stat().st_size, "wiki_bytes": ii["size"], "sha256": sha})
            total_files += 1
            total_bytes += dest.stat().st_size
        # Which database parts have no highlight image on the wiki?
        covered = {i["part"] for i in entry["images"] if i["category"] == "parts"}
        entry["parts_without_highlight"] = [p for p in meta["parts"] if p not in covered]
        manifest["enemies"][enemy] = entry
        print(f"{enemy}: {len(entry['images'])} images "
              f"({sum(1 for i in entry['images'] if i['category'] == 'parts')} part highlights), "
              f"missing highlights: {entry['parts_without_highlight'] or 'none'}")
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "manifest.json").write_text(json.dumps(manifest, indent=1, ensure_ascii=False))
    print(f"\n{total_files} files, {total_bytes / 1048576:.1f} MB total, "
          f"{fetched} downloaded this run -> {OUT}")


if __name__ == "__main__":
    main()
