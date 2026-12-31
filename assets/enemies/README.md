# Enemy image library — what was found and how it works

Built 2026-12-31 from the Helldivers Wiki (https://helldivers.wiki.gg) for
the 11 enemies in the app's damage database (`enemy_parts.json`).

## The discovery

Every enemy page on the wiki has an **Anatomy** table (part name, health,
armor value, durable %, %-to-main, fatal, explosion resistance — the same
table our damage database came from). Its **Location** column contains, for
almost every body part, a rendered image of the enemy with that part
highlighted in green, usually in two views (Front / Side, sometimes Rear,
Left, Right or Back). That is exactly the "part button → highlighted image"
interaction the SYSTEMS enemy screen wants, with no 3D model needed.

File titles on the wiki follow a strict convention:

```
<Enemy> Enemy Icon.png            the enemy portrait
<Enemy> <Part> <View>.png         highlighted part, e.g. Charger Head Front.png
<Enemy> <Part>.png                view-less highlight, e.g. Charger Inner Flesh.png
<Enemy> Main Health.png           the Main health-pool highlight
```

Images are large: typically 2000×1333 PNG, ~2.8 MB each. One enemy
(Charger) is ~59 MB; the whole 11-enemy library is 242 files / ~632 MB.

## Layout

```
assets/enemies/
  manifest.json                  tracked; full provenance per file
  <faction>/<enemy>/
    icon.png                     enemy portrait
    parts/<part>-<view>.png      highlighted body parts
    attacks/<name>.png           attack/weapon art (small icons)
    gallery/<name>.png           other enemy-specific images
```

Counts: 208 part highlights, 11 icons, 8 attack images, 15 gallery images.
Shared UI icons (armor, damage types, difficulty) that appear on every page
are deliberately excluded — only enemy-specific files are kept, including
excluding variant thumbnails of other enemies shown on the page (the Charger
Behemoth icon on the Charger page belongs to the Behemoth).

The full-quality originals are **git-ignored** (632 MB does not belong in
the repo). `manifest.json` is tracked and records, per file: category, part,
view, local path, wiki file title, source URL, dimensions, byte size and
SHA-256, plus each enemy's database parts and which of them have no
highlight image. Regenerate or refresh the library any time with:

```
python3 tools/import_enemy_images.py
```

It reads the enemy list from `enemy_parts.json` (so the library grows with
the database), queries the wiki's MediaWiki API, and is idempotent:
existing files are kept, reclassified files are moved, only missing files
download.

## Naming quirks the importer handles

The wiki is consistent, but not perfectly. Aliases baked into
`tools/import_enemy_images.py`:

- **Annihilator Tank** images are prefixed `Annihilator …` or
  `Tank Annihilator …`, not the page name. Its `Hull Main Health` is the
  Tank Main part; `Hull Sides 1/2/3` are three Hull Side views;
  `Engine Bay` is the Hull Rear highlight.
- **Bile Titan** sacs are `Upper/Lower Bile Sac` in file names but
  `Upper/Lower Sac` in the anatomy table.
- **Hulk** heatsinks are `Vent` / `Back Vent` in file names.
- **Elevated Overseer** `Torso Armor` images are the Chest Armor part.
- **Overseer** bare-torso / bare-leg images are the Torso / Legs parts
  (the unarmored flesh under the armor).
- **Impaler** `Crest Armor` is the Head Armor part.
- **Factory Strider** `Gatling Guns` images are the Fusion Gatling Guns.
- **Charger Behemoth** has a full highlight set even though only its Head
  is in the damage database so far; the images are classified against the
  shared part vocabulary so they are ready when its data lands.

## Genuinely missing highlights

These database parts have no highlighted image on the wiki (checked
2026-12-31); the app says so explicitly instead of showing a wrong picture:

- Elevated Overseer: Torso, Arms, Legs
- Factory Strider: Stratagem Scrambler
- Overseer: Shield

## Serving quirks

The wiki CDN recompresses PNGs: served bytes are smaller than the size the
API reports (e.g. the Annihilator Tank icon reports 2,032,228 bytes, serves
1,657,943). The importer therefore validates downloads by image magic
bytes, not exact size, and the manifest records both `bytes` (actual) and
`wiki_bytes` (API-reported).

## App copies

Originals are far too heavy for an APK, so
`tools/build_enemy_app_images.py` derives phone-sized copies — icon and
part highlights only, 800px wide WebP at quality 78, ~35 KB each,
219 files / 8.3 MB total — into:

```
HellDIvers2WristPad_android_app/app/src/main/assets/enemies/
  <faction>/<enemy>/icon.webp
  <faction>/<enemy>/parts/<part>-<view>.webp
```

The SYSTEMS → ENEMIES screen lists that asset directory at runtime
(`systems/EnemyImageLogic.kt` holds the pure naming/view logic, unit-tested
in `EnemyImageLogicTest`), shows the enemy icon, part buttons, view buttons
when a part has several views, the highlighted image, and the part's stats.

## Licensing

Wiki content is CC BY-NC-SA; the underlying game imagery is Arrowhead's.
Attribution is recorded in `DATA_SOURCES.md` and shown in the app under
each highlighted image.

Note on pushing: the app WebP copies are committed locally, but Muse's
GitHub snapshot push only carries UTF-8 text, so binary images do not reach
GitHub through it. Anyone cloning the repo regenerates them with the two
scripts above (import, then build); the app degrades gracefully without
them (no portrait, parts report no highlighted image).
