#!/usr/bin/env python3
"""Import Helldivers 2 attack data from the Helldivers Wiki (helldivers.wiki.gg).

Primary source (documented, fetched only when YOU run this with network):
    https://helldivers.wiki.gg/wiki/Module:Decodedata-Attacks/data.json
Wiki content is CC BY-NC-SA; keep attribution (see DATA_SOURCES.md).

The module JSON structure resolved here:
    weapon -> attacks[] {type, name, count?}
           -> projectile/explosion/beam/arc/status_effect/damage entry
           -> damageid -> damage {dmg, dmg2, ap1..ap4, demo, stun, push,
                                   element_name, status_name, status_name2}
    explosion entries also carry r1/r2/r3 (inner/outer/shockwave radii, metres)
    projectile entries may carry pellets; weapon entries may carry rpm.

Modes:
  (default)            fetch module JSON (network), map to our 101 profile ids
                       via tools/wiki_name_mapping.json, write candidate
                       profiles + coverage/unmapped report. Does NOT touch
                       the shipped assets unless --write-assets is given.
  --input FILE         read a previously downloaded module JSON locally.
  --dry-run            resolve + report only, write nothing.
  --apply-overrides    merge tools/wiki_overrides.json (hand-retrieved wiki
                       values, each with source/retrieved_at) into the shipped
                       damage_profiles.json. Local only, no network.
  --validate           validate shipped assets (JSON, ids, types, ranges)
                       and print coverage. Local only, no network.
  --coverage-report F  also write a Markdown coverage report to F.

Unknown values stay null. Nothing is guessed: unmapped ids are reported.
"""
import argparse
import datetime
import json
import os
import sys
import urllib.request

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
ASSETS = os.path.join(ROOT, "HellDIvers2WristPad_android_app/app/src/main/assets")
TOOLS = os.path.join(ROOT, "tools")
MODULE_URL = "https://helldivers.wiki.gg/wiki/Module:Decodedata-Attacks/data.json"
# Raw JSON endpoint of the same module page (MediaWiki action=raw).
MODULE_RAW_URL = ("https://helldivers.wiki.gg/index.php?"
                  "title=Module:Decodedata-Attacks/data.json&action=raw")
CONFIDENCE = "wiki_retrieved_2026-12-28"
RETRIEVED_AT = "2026-12-28"

COMPONENT_FIELDS = {
    "kind", "label", "standard_damage", "durable_damage", "armor_penetration",
    "per", "confidence", "ap_by_angle", "element", "demo", "stun", "push",
    "pellets", "explosion_inner_radius_m", "explosion_outer_radius_m",
    "explosion_max_radius_m", "status_effects", "fire_rate_rpm", "source",
    "retrieved_at",
}
PROFILE_FIELDS = {"id", "name", "raw_damage", "raw_armor_penetration",
                  "components", "parse_status", "source", "retrieved_at",
                  "game_version"}
ENEMY_FIELDS = {"enemy", "faction", "part", "hp", "armor_value",
                "durable_percent", "percent_to_main", "fatal",
                "explosion_damage_resistance_percent", "confidence", "source",
                "main_hp", "overflow_percent", "constitution", "retrieved_at",
                "game_version"}


def load_json(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def dump_json(obj, path):
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, indent=2)
        f.write("\n")


def fetch_module(url):
    req = urllib.request.Request(url, headers={"User-Agent": "hd-companion-data-import"})
    with urllib.request.urlopen(req, timeout=60) as resp:  # noqa: S310 (fixed wiki URL)
        text = resp.read().decode("utf-8", "replace")
    start = text.find("{")
    if start < 0:
        raise ValueError("no JSON object found in fetched module page")
    return json.loads(text[start:])


# ---------------------------------------------------------------- resolution
def resolve_attack(module, attack):
    """weapon attack {type,name} -> (kind, entry, damage_dict) or None."""
    atype, name = attack.get("type"), attack.get("name")
    if not atype or not name:
        return None
    if atype == "damage":  # attack name is itself a damage id
        dmg = module.get("damage", {}).get(name)
        return ("projectile", {}, dmg) if dmg else None
    section = module.get(atype, {})
    entry = section.get(name)
    if entry is None:
        # entries are sometimes keyed with a type prefix, e.g. Rocket_75mm_HEAT
        # under "projectile" vs damage id Projectile_Rocket_75mm_HEAT.
        for key, val in section.items():
            if key.lower().endswith(name.lower()):
                entry = val
                break
    if entry is None:
        return None
    damage_id = entry.get("damageid")
    dmg = module.get("damage", {}).get(damage_id) if damage_id else None
    if dmg is None:
        return None
    kind = {"projectile": "projectile", "explosion": "explosion",
            "beam": "projectile", "arc": "projectile",
            "status_effect": "dot"}.get(atype, "projectile")
    return kind, entry, dmg


def component_from(module, attack, weapon, source):
    resolved = resolve_attack(module, attack)
    if not resolved:
        return None
    kind, entry, dmg = resolved
    if dmg.get("dmg") is None or dmg["dmg"] < 0:
        return None  # -1 = indestructible/no-damage marker in the module
    ap = [dmg.get(f"ap{i}") for i in range(1, 5)]
    statuses = [s for s in (dmg.get("status_name"), dmg.get("status_name2")) if s]
    comp = {
        "kind": kind,
        "label": dmg.get("name") or attack.get("name"),
        "standard_damage": float(dmg["dmg"]),
        "durable_damage": float(dmg["dmg2"]) if dmg.get("dmg2") is not None else None,
        "armor_penetration": ap[0],
        "per": "per_hit",
        "confidence": CONFIDENCE,
        "ap_by_angle": ap if any(a is not None for a in ap) else None,
        "element": dmg.get("element_name"),
        "demo": dmg.get("demo"),
        "stun": dmg.get("stun"),
        "push": dmg.get("push"),
        "pellets": entry.get("pellets"),
        "explosion_inner_radius_m": entry.get("r1") if kind == "explosion" else None,
        "explosion_outer_radius_m": entry.get("r2") if kind == "explosion" else None,
        "explosion_max_radius_m": entry.get("r3") if kind == "explosion" else None,
        "status_effects": statuses,
        "fire_rate_rpm": weapon.get("rpm"),
        "source": source,
        "retrieved_at": RETRIEVED_AT,
    }
    if attack.get("count"):
        comp["label"] = f"{comp['label']} (x{attack['count']})"
    return comp


def find_weapon(module, candidates):
    weapons = module.get("weapon", {})
    for cand in candidates or []:
        if cand in weapons:
            return cand, weapons[cand]
    lowered = {k.lower(): k for k in weapons}
    by_name = {}
    for key, val in weapons.items():
        if isinstance(val, dict) and val.get("name"):
            by_name.setdefault(val["name"].lower(), key)
    for cand in candidates or []:
        key = lowered.get(cand.lower()) or by_name.get(cand.lower())
        if key:
            return key, weapons[key]
    return None, None


def import_module(module, mapping, profiles, source=MODULE_URL):
    """Return (candidate_profiles, report_dict). Pure/local: no I/O."""
    candidates, unmapped, unresolved = [], [], []
    for profile in profiles:
        pid = profile["id"]
        spec = mapping.get(pid)
        cand_names = spec.get("wiki_weapons") if isinstance(spec, dict) else spec
        if not cand_names:
            unmapped.append(pid)
            continue
        key, weapon = find_weapon(module, cand_names)
        if weapon is None:
            unmapped.append(pid)
            continue
        comps = []
        for attack in weapon.get("attacks", []):
            comp = component_from(module, attack, weapon, source)
            if comp:
                comps.append(comp)
            else:
                unresolved.append(f"{pid}: {attack}")
        cand = dict(profile)
        cand["components"] = comps
        cand["parse_status"] = "parsed" if comps else "unparsed"
        cand["source"] = source
        cand["retrieved_at"] = RETRIEVED_AT
        candidates.append(cand)
    report = {
        "profiles_total": len(profiles),
        "mapped": len(candidates),
        "unmapped": unmapped,
        "unresolved_attacks": unresolved,
        "components": sum(len(c["components"]) for c in candidates),
        "durable_known": sum(1 for c in candidates for x in c["components"]
                             if x.get("durable_damage") is not None),
    }
    return candidates, report


# ------------------------------------------------------------------ overrides
def apply_overrides(profiles, overrides):
    """Merge hand-retrieved components into profiles (upsert by kind+label)."""
    by_id = {p["id"]: p for p in profiles}
    applied = []
    for pid, spec in overrides.items():
        if pid.startswith("_"):
            continue
        profile = by_id.get(pid)
        if profile is None:
            raise KeyError(f"override for unknown profile id: {pid}")
        if spec.get("replace_components"):
            profile["components"] = []
        existing = {(c["kind"], c.get("label")): c for c in profile["components"]}
        for comp in spec.get("components", []):
            comp = dict(comp)
            comp.setdefault("confidence", CONFIDENCE)
            if comp.get("source") is None and comp["confidence"] == CONFIDENCE:
                comp["source"] = spec.get("source")
            if comp["confidence"] == CONFIDENCE:
                comp.setdefault("retrieved_at", RETRIEVED_AT)
            comp.setdefault("status_effects", [])
            key = (comp["kind"], comp.get("label"))
            if key in existing:
                existing[key].update(comp)
            else:
                profile["components"].append(comp)
                existing[key] = comp
        if spec.get("parse_status"):
            profile["parse_status"] = spec["parse_status"]
        elif profile["components"] and profile["parse_status"] in (
                "unparsed", "no_damage_or_varies", "parsed_range_max"):
            profile["parse_status"] = "parsed"
        if spec.get("source"):
            profile["source"] = spec["source"]
            profile["retrieved_at"] = RETRIEVED_AT
        applied.append(pid)
    return applied


# ----------------------------------------------------------------- validation
def _is_num(x):
    return isinstance(x, (int, float)) and not isinstance(x, bool)


def validate(profiles, enemies):
    errors, warnings = [], []
    ids = [p.get("id") for p in profiles]
    if len(ids) != len(set(ids)):
        errors.append("duplicate profile ids")
    for p in profiles:
        extra = set(p) - PROFILE_FIELDS
        if extra:
            errors.append(f"{p.get('id')}: unknown profile fields {sorted(extra)}")
        if not isinstance(p.get("components"), list):
            errors.append(f"{p.get('id')}: components not a list")
            continue
        for c in p["components"]:
            where = f"{p['id']}/{c.get('kind')}/{c.get('label')}"
            extra = set(c) - COMPONENT_FIELDS
            if extra:
                errors.append(f"{where}: unknown component fields {sorted(extra)}")
            if not _is_num(c.get("standard_damage")) or c["standard_damage"] < 0:
                errors.append(f"{where}: bad standard_damage {c.get('standard_damage')!r}")
            for f in ("durable_damage", "explosion_inner_radius_m",
                      "explosion_outer_radius_m", "explosion_max_radius_m"):
                if c.get(f) is not None and (not _is_num(c[f]) or c[f] < 0):
                    errors.append(f"{where}: bad {f} {c[f]!r}")
            ap = c.get("armor_penetration")
            if ap is not None and not (isinstance(ap, int) and 0 <= ap <= 10):
                errors.append(f"{where}: armor_penetration out of 0..10: {ap!r}")
            aba = c.get("ap_by_angle")
            if aba is not None:
                if not (isinstance(aba, list) and len(aba) == 4 and
                        all(a is None or (isinstance(a, int) and 0 <= a <= 10)
                            for a in aba)):
                    errors.append(f"{where}: bad ap_by_angle {aba!r}")
                elif ap is not None and aba[0] is not None and aba[0] != ap:
                    warnings.append(f"{where}: armor_penetration {ap} != ap_by_angle[0] {aba[0]}")
            for f in ("demo", "stun", "push", "pellets", "fire_rate_rpm"):
                if c.get(f) is not None and not isinstance(c[f], int):
                    errors.append(f"{where}: {f} not int: {c[f]!r}")
            if not isinstance(c.get("status_effects", []), list):
                errors.append(f"{where}: status_effects not a list")
            if c.get("confidence") == CONFIDENCE and not c.get("source"):
                errors.append(f"{where}: wiki component without source")
    seen = set()
    for e in enemies:
        where = f"{e.get('enemy')}/{e.get('part')}"
        extra = set(e) - ENEMY_FIELDS
        if extra:
            errors.append(f"{where}: unknown enemy fields {sorted(extra)}")
        if (e.get("enemy"), e.get("part")) in seen:
            errors.append(f"{where}: duplicate enemy part")
        seen.add((e.get("enemy"), e.get("part")))
        if not (isinstance(e.get("armor_value"), int) and 0 <= e["armor_value"] <= 10):
            errors.append(f"{where}: bad armor_value {e.get('armor_value')!r}")
        if not (isinstance(e.get("durable_percent"), int)
                and 0 <= e["durable_percent"] <= 100):
            errors.append(f"{where}: bad durable_percent {e.get('durable_percent')!r}")
        for f in ("hp", "main_hp", "constitution"):
            if e.get(f) is not None and not (isinstance(e[f], int) and e[f] > 0):
                errors.append(f"{where}: bad {f} {e[f]!r}")
        for f in ("percent_to_main", "overflow_percent",
                  "explosion_damage_resistance_percent"):
            if e.get(f) is not None and not (isinstance(e[f], int) and 0 <= e[f] <= 300):
                errors.append(f"{where}: bad {f} {e[f]!r}")
        if not e.get("source"):
            errors.append(f"{where}: missing source")
    return errors, warnings


def coverage(profiles, enemies):
    comps = [c for p in profiles for c in p["components"]]
    from collections import Counter
    return {
        "profiles": len(profiles),
        "profiles_with_components": sum(1 for p in profiles if p["components"]),
        "profiles_empty": [p["id"] for p in profiles if not p["components"]],
        "parse_status": dict(Counter(p["parse_status"] for p in profiles)),
        "components": len(comps),
        "durable_known": sum(1 for c in comps if c.get("durable_damage") is not None),
        "ap_known": sum(1 for c in comps if c.get("armor_penetration") is not None),
        "ap_by_angle_known": sum(1 for c in comps if c.get("ap_by_angle")),
        "element_known": sum(1 for c in comps if c.get("element")),
        "demo_known": sum(1 for c in comps if c.get("demo") is not None),
        "stun_known": sum(1 for c in comps if c.get("stun") is not None),
        "push_known": sum(1 for c in comps if c.get("push") is not None),
        "radii_known": sum(1 for c in comps
                           if c.get("explosion_inner_radius_m") is not None),
        "status_known": sum(1 for c in comps if c.get("status_effects")),
        "wiki_components": sum(1 for c in comps if c.get("confidence") == CONFIDENCE),
        "enemy_parts": len(enemies),
        "enemies": sorted({e["enemy"] for e in enemies}),
        "factions": dict(Counter(e["faction"] for e in enemies)),
    }


def coverage_markdown(before, after, extra_lines=()):
    def row(label, key):
        return f"| {label} | {before.get(key, '-')} | {after.get(key, '-')} |"
    lines = [
        "# Data coverage report",
        "",
        f"Generated {datetime.date.today().isoformat()} by "
        "`tools/import_wiki_data.py --validate` (local, no network).",
        "Before = base 343a68a seed data; After = current shipped assets.",
        "",
        "| Metric | Before | After |",
        "|---|---|---|",
        row("Damage profiles", "profiles"),
        row("Profiles with components", "profiles_with_components"),
        row("Components", "components"),
        row("Components with durable damage", "durable_known"),
        row("Components with AP", "ap_known"),
        row("Components with ap_by_angle", "ap_by_angle_known"),
        row("Components with element", "element_known"),
        row("Components with demo", "demo_known"),
        row("Components with stun", "stun_known"),
        row("Components with push", "push_known"),
        row("Components with explosion radii", "radii_known"),
        row("Components with status effects", "status_known"),
        row("Wiki-retrieved components", "wiki_components"),
        row("Enemy parts", "enemy_parts"),
        "",
        f"Parse status (after): `{json.dumps(after['parse_status'], sort_keys=True)}`",
        "",
        f"Empty profiles (after, {len(after['profiles_empty'])}): "
        + ", ".join(f"`{i}`" for i in after["profiles_empty"]),
        "",
        f"Enemies covered ({len(after['enemies'])}): "
        + ", ".join(after["enemies"]),
        "",
        f"Enemy parts by faction: `{json.dumps(after['factions'], sort_keys=True)}`",
        "",
    ]
    lines.extend(extra_lines)
    return "\n".join(lines) + "\n"


# Baseline (base commit 343a68a) for the before/after report.
BASELINE = {
    "profiles": 101, "profiles_with_components": 76, "components": 102,
    "durable_known": 35, "ap_known": 102, "ap_by_angle_known": 0,
    "element_known": 0, "demo_known": 0, "stun_known": 0, "push_known": 0,
    "radii_known": 0, "status_known": 0, "wiki_components": 0,
    "enemy_parts": 9,
}


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__,
                                 formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--input", help="local module JSON file (no network)")
    ap.add_argument("--url", default=MODULE_RAW_URL,
                    help=f"module URL to fetch (default: raw JSON of {MODULE_URL})")
    ap.add_argument("--dry-run", action="store_true",
                    help="resolve and report only; write nothing")
    ap.add_argument("--write-assets", action="store_true",
                    help="overwrite shipped damage_profiles.json with imported "
                         "candidates merged over current profiles (review first!)")
    ap.add_argument("--out", help="write candidate profiles JSON here")
    ap.add_argument("--apply-overrides", action="store_true",
                    help="merge tools/wiki_overrides.json into shipped assets (local)")
    ap.add_argument("--validate", action="store_true",
                    help="validate shipped assets and print coverage (local)")
    ap.add_argument("--coverage-report", metavar="FILE",
                    help="write Markdown before/after coverage report to FILE")
    args = ap.parse_args(argv)

    profiles = load_json(os.path.join(ASSETS, "damage_profiles.json"))
    enemies = load_json(os.path.join(ASSETS, "enemy_parts.json"))

    if args.apply_overrides:
        overrides = load_json(os.path.join(TOOLS, "wiki_overrides.json"))
        applied = apply_overrides(profiles, overrides)
        if args.dry_run:
            print(f"dry-run: would apply overrides to {len(applied)} profiles: {applied}")
        else:
            dump_json(profiles, os.path.join(ASSETS, "damage_profiles.json"))
            print(f"applied overrides to {len(applied)} profiles")

    if args.validate or args.coverage_report:
        errors, warnings = validate(profiles, enemies)
        cov = coverage(profiles, enemies)
        print(json.dumps(cov, indent=1, sort_keys=True))
        for w in warnings:
            print(f"WARNING: {w}")
        for e in errors:
            print(f"ERROR: {e}", file=sys.stderr)
        if args.coverage_report and not args.dry_run:
            with open(args.coverage_report, "w", encoding="utf-8") as f:
                f.write(coverage_markdown(BASELINE, cov))
            print(f"wrote {args.coverage_report}")
        return 1 if errors else 0

    if args.apply_overrides:
        return 0

    # Import mode (network only when --input is not given).
    module = load_json(args.input) if args.input else fetch_module(args.url)
    mapping = load_json(os.path.join(TOOLS, "wiki_name_mapping.json"))
    candidates, report = import_module(module, mapping, profiles)
    print(json.dumps(report, indent=1, sort_keys=True))
    if args.dry_run:
        print("dry-run: nothing written")
        return 0
    if args.out:
        dump_json(candidates, args.out)
        print(f"wrote {len(candidates)} candidate profiles to {args.out}")
    if args.write_assets:
        by_id = {c["id"]: c for c in candidates}
        merged = [by_id.get(p["id"], p) for p in profiles]
        dump_json(merged, os.path.join(ASSETS, "damage_profiles.json"))
        print("wrote shipped damage_profiles.json (mapped profiles replaced; "
              "unmapped kept as-is). Re-run --apply-overrides + --validate.")
    if not args.out and not args.write_assets:
        print("nothing written (pass --out FILE or --write-assets)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
