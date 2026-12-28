#!/usr/bin/env python3
"""Generate advisor data assets from the existing stratagem JSON files.

Outputs (into app/src/main/assets/):
  stratagem_roles.json   - role/coverage tags per stratagem (first pass, hand-tuned rules)
  damage_profiles.json   - structured damage components parsed from the existing
                           free-text damage / armor_penetration strings.

Honesty rules baked into the output:
  * Parsed numbers are marked confidence="parsed_unverified" - they come from the
    strings already in this repo, which have not been re-verified against the
    current game patch.
  * Durable damage is only filled where the mechanic is known: explosion damage
    deals 100% durable damage (Helldivers Wiki, Damage page). Projectile durable
    damage is left null (unknown) instead of guessed.
  * Anything unparseable stays null with the original string preserved.
"""
import json
import re
import glob
import os

ROOT = os.path.join(os.path.dirname(__file__), "..")
ASSETS = os.path.join(ROOT, "HellDIvers2WristPad_android_app/app/src/main/assets")


def slug(name):
    return name.lower().replace(" ", "_").replace("-", "_")


def load_all():
    out = []
    for f in sorted(glob.glob(os.path.join(ASSETS, "stratagems_*.json"))):
        out += json.load(open(f))
    for s in out:
        s["_id"] = s.get("id") or slug(s["name"])
    return out


# ---------------------------------------------------------------- roles
# strength: 3 = primary job, 2 = solid secondary, 1 = incidental
R = {
    "ANTI_TANK": "ANTI_TANK", "ANTI_HEAVY": "ANTI_HEAVY",
    "CROWD_CLEAR": "CROWD_CLEAR", "AREA_DENIAL": "AREA_DENIAL",
    "SUPPORT": "SUPPORT", "DEFENSE": "DEFENSE",
    "MOBILITY": "MOBILITY", "UTILITY": "UTILITY",
}

# Explicit first-pass assignments by name. Anything not listed falls back to
# category heuristics below and is flagged for review.
EXPLICIT = {
    # Support weapons
    "Machine Gun": [("CROWD_CLEAR", 3), ("ANTI_HEAVY", 1)],
    "Anti-Materiel Rifle": [("ANTI_HEAVY", 3), ("UTILITY", 1)],
    "Stalwart": [("CROWD_CLEAR", 3)],
    "Expendable Anti-Tank": [("ANTI_TANK", 3)],
    "Recoilless Rifle": [("ANTI_TANK", 3), ("ANTI_HEAVY", 2)],
    "Flamethrower": [("CROWD_CLEAR", 3), ("AREA_DENIAL", 2), ("ANTI_HEAVY", 1)],
    "Autocannon": [("ANTI_HEAVY", 3), ("CROWD_CLEAR", 2), ("ANTI_TANK", 1)],
    "Heavy Machine Gun": [("ANTI_HEAVY", 2), ("CROWD_CLEAR", 2)],
    "Airburst Rocket Launcher": [("CROWD_CLEAR", 3), ("AREA_DENIAL", 1)],
    "Commando": [("ANTI_TANK", 3), ("ANTI_HEAVY", 2)],
    "Railgun": [("ANTI_HEAVY", 3), ("ANTI_TANK", 2)],
    "Spear": [("ANTI_TANK", 3)],
    "TX-41 Sterilizer": [("CROWD_CLEAR", 2), ("UTILITY", 2), ("AREA_DENIAL", 1)],
    "S-11 Speargun": [("ANTI_HEAVY", 2), ("UTILITY", 2)],
    "M-1000 Maxigun": [("CROWD_CLEAR", 3), ("ANTI_HEAVY", 1)],
    "LAS-98 Laser Cannon": [("ANTI_HEAVY", 3), ("CROWD_CLEAR", 1)],
    "StA-X3 W.A.S.P. Launcher": [("ANTI_HEAVY", 3), ("CROWD_CLEAR", 2)],
    "LAS-99 Quasar Cannon": [("ANTI_TANK", 3), ("ANTI_HEAVY", 2)],
    "ARC-3 Arc Thrower": [("CROWD_CLEAR", 3), ("ANTI_HEAVY", 2)],
    "GL-21 Grenade Launcher": [("CROWD_CLEAR", 3), ("AREA_DENIAL", 2)],
    "CQC-20 Breaching Hammer": [("ANTI_HEAVY", 2), ("UTILITY", 1)],
    "PLAS-45 Epoch": [("ANTI_HEAVY", 2), ("CROWD_CLEAR", 2)],
    "MGX-42 Bullet Storm": [("CROWD_CLEAR", 3)],
    "CQC-9 Defoliation Tool": [("CROWD_CLEAR", 2), ("UTILITY", 1)],
    "EAT-700 Expendable Napalm": [("AREA_DENIAL", 3), ("CROWD_CLEAR", 2)],
    "EAT-411 Leveller": [("ANTI_TANK", 3), ("ANTI_HEAVY", 2)],
    "GL-52 De-Escalator": [("UTILITY", 3), ("CROWD_CLEAR", 1)],
    "GL-28 Belt-Fed Grenade Launcher": [("CROWD_CLEAR", 3), ("AREA_DENIAL", 2)],
    "MS-11 Solo Silo": [("ANTI_TANK", 3)],
    "B/FLAM-80 Cremator": [("CROWD_CLEAR", 3), ("AREA_DENIAL", 2), ("ANTI_HEAVY", 1)],
    "CQC-1 One True Flag": [("UTILITY", 2), ("ANTI_HEAVY", 1)],
    "B/MD C4 Pack": [("ANTI_TANK", 2), ("AREA_DENIAL", 2), ("UTILITY", 1)],
    # Eagles
    "Eagle Strafing Run": [("CROWD_CLEAR", 2), ("ANTI_HEAVY", 1)],
    "Eagle Airstrike": [("ANTI_HEAVY", 3), ("CROWD_CLEAR", 2), ("ANTI_TANK", 1)],
    "Eagle Cluster Bomb": [("CROWD_CLEAR", 3)],
    "Eagle Napalm Airstrike": [("AREA_DENIAL", 3), ("CROWD_CLEAR", 2)],
    "Eagle Smoke Strike": [("UTILITY", 3), ("MOBILITY", 1)],
    "Eagle 110mm Rocket Pods": [("ANTI_TANK", 3), ("ANTI_HEAVY", 2)],
    "Eagle 500kg Bomb": [("ANTI_TANK", 3), ("ANTI_HEAVY", 2), ("CROWD_CLEAR", 1)],
    "Eagle Rearm": [("UTILITY", 1)],
    # Orbitals
    "Orbital Gatling Barrage": [("CROWD_CLEAR", 3), ("AREA_DENIAL", 2)],
    "Orbital Airburst Strike": [("CROWD_CLEAR", 3)],
    "Orbital 120mm HE Barrage": [("AREA_DENIAL", 3), ("ANTI_HEAVY", 2), ("CROWD_CLEAR", 2)],
    "Orbital 380mm HE Barrage": [("AREA_DENIAL", 3), ("ANTI_TANK", 2), ("ANTI_HEAVY", 2)],
    "Orbital Walking Barrage": [("AREA_DENIAL", 3), ("ANTI_HEAVY", 2)],
    "Orbital Laser": [("ANTI_TANK", 2), ("ANTI_HEAVY", 3), ("CROWD_CLEAR", 2)],
    "Orbital Railcannon Strike": [("ANTI_TANK", 3)],
    "Orbital Napalm Barrage": [("AREA_DENIAL", 3), ("CROWD_CLEAR", 2)],
    "Orbital Precision Strike": [("ANTI_TANK", 2), ("ANTI_HEAVY", 3)],
    "Orbital Gas Strike": [("AREA_DENIAL", 3), ("CROWD_CLEAR", 2), ("UTILITY", 1)],
    "Orbital EMS Strike": [("UTILITY", 3), ("AREA_DENIAL", 2)],
    "Orbital Smoke Strike": [("UTILITY", 3), ("MOBILITY", 1)],
    # Backpacks
    "Jump Pack": [("MOBILITY", 3)],
    "LIFT-860 Hover Pack": [("MOBILITY", 3)],
    "LIFT-182 Warp Pack": [("MOBILITY", 3), ("UTILITY", 1)],
    "Supply Pack": [("SUPPORT", 3)],
    "Guard Dog Rover": [("CROWD_CLEAR", 2), ("SUPPORT", 1)],
    "AX/FLAM-75 Guard Dog Hot Dog": [("CROWD_CLEAR", 2), ("AREA_DENIAL", 1)],
    "AX/TX-13 Guard Dog Dog Breath": [("CROWD_CLEAR", 2), ("UTILITY", 2)],
    "AX/ARC-3 Guard Dog K-9": [("CROWD_CLEAR", 3), ("ANTI_HEAVY", 1)],
    "Guard Dog": [("CROWD_CLEAR", 2), ("SUPPORT", 1)],
    "Ballistic Shield Backpack": [("DEFENSE", 3), ("SUPPORT", 1)],
    "SH-51 Directional Shield": [("DEFENSE", 3)],
    "Shield Generator Pack": [("DEFENSE", 3), ("SUPPORT", 1)],
    # Sentries
    "Machine Gun Sentry": [("DEFENSE", 3), ("CROWD_CLEAR", 2)],
    "Gatling Sentry": [("DEFENSE", 3), ("CROWD_CLEAR", 3)],
    "Mortar Sentry": [("DEFENSE", 3), ("AREA_DENIAL", 2), ("CROWD_CLEAR", 2)],
    "Autocannon Sentry": [("DEFENSE", 3), ("ANTI_HEAVY", 3), ("ANTI_TANK", 1)],
    "Rocket Sentry": [("DEFENSE", 3), ("ANTI_HEAVY", 2), ("ANTI_TANK", 2)],
    "EMS Mortar Sentry": [("DEFENSE", 3), ("UTILITY", 3), ("AREA_DENIAL", 2)],
    "A/FLAM-40 Flame Sentry": [("DEFENSE", 3), ("AREA_DENIAL", 3), ("CROWD_CLEAR", 2)],
    "A/LAS-98 Laser Sentry": [("DEFENSE", 3), ("ANTI_HEAVY", 2), ("CROWD_CLEAR", 2)],
    "A/TX-11 Gas Mortar Sentry": [("DEFENSE", 3), ("AREA_DENIAL", 3), ("UTILITY", 1)],
    "Tesla Tower": [("DEFENSE", 3), ("AREA_DENIAL", 3), ("CROWD_CLEAR", 2)],
    # Emplacements
    "HMG Emplacement": [("DEFENSE", 3), ("ANTI_HEAVY", 2), ("CROWD_CLEAR", 2)],
    "Shield Generator Relay": [("DEFENSE", 3), ("SUPPORT", 2)],
    "Anti-Personnel Minefield": [("AREA_DENIAL", 3), ("DEFENSE", 2)],
    "Incendiary Minefield": [("AREA_DENIAL", 3), ("DEFENSE", 2), ("CROWD_CLEAR", 1)],
    "MD-17 Anti-Tank Mines": [("AREA_DENIAL", 3), ("ANTI_TANK", 2), ("DEFENSE", 2)],
    "E/AT-12 Anti-Tank Emplacement": [("DEFENSE", 3), ("ANTI_TANK", 3)],
    "MD-8 Gas Mines": [("AREA_DENIAL", 3), ("UTILITY", 2)],
    "E/GL-21 Grenadier Battlement": [("DEFENSE", 3), ("CROWD_CLEAR", 3)],
    # Vehicles
    "Patriot Exosuit": [("ANTI_TANK", 2), ("CROWD_CLEAR", 2), ("ANTI_HEAVY", 2)],
    "Emancipator Exosuit": [("ANTI_HEAVY", 3), ("CROWD_CLEAR", 2)],
    "EXO-51 Lumberer Exosuit": [("ANTI_TANK", 2), ("CROWD_CLEAR", 2)],
    "EXO-55 Breakthrough Exosuit": [("CROWD_CLEAR", 3), ("ANTI_HEAVY", 2)],
    "M-102 Fast Recon Vehicle": [("MOBILITY", 3), ("CROWD_CLEAR", 1)],
    "TD-220 Bastion (Bastion Tank)": [("ANTI_TANK", 3), ("ANTI_HEAVY", 2), ("DEFENSE", 1)],
    "M-103 Supply FRV": [("MOBILITY", 3), ("SUPPORT", 2)],
    "M-104 Incinerator FRV": [("MOBILITY", 3), ("CROWD_CLEAR", 2), ("AREA_DENIAL", 1)],
    # Mission
    "Reinforce": [("UTILITY", 3)],
    "SOS Beacon": [("UTILITY", 3)],
    "Resupply": [("SUPPORT", 3)],
    "SEAF Artillery": [("ANTI_HEAVY", 2), ("UTILITY", 2)],
    "Hellbomb": [("ANTI_TANK", 3), ("UTILITY", 1)],
    "Portable Hellbomb": [("ANTI_TANK", 3), ("UTILITY", 1)],
}

CATEGORY_FALLBACK = {
    "Support Weapons": [("ANTI_HEAVY", 2)],
    "Eagle Strikes": [("CROWD_CLEAR", 2)],
    "Orbital Strikes": [("AREA_DENIAL", 2)],
    "Backpacks": [("SUPPORT", 2)],
    "Sentries": [("DEFENSE", 3)],
    "Emplacements": [("DEFENSE", 2)],
    "Vehicles": [("MOBILITY", 2)],
    "Mission Stratagems": [("UTILITY", 2)],
}


def roles_for(s):
    if s["name"] in EXPLICIT:
        return EXPLICIT[s["name"]], "hand_tuned_first_pass"
    return CATEGORY_FALLBACK.get(s.get("category"), [("UTILITY", 1)]), "category_fallback_needs_review"


# ---------------------------------------------------------------- damage
NUM = r"([\d,]+(?:\.\d+)?)"


def fnum(x):
    return float(x.replace(",", ""))


def parse_ap(ap_str):
    """Return list of (label, ap) pairs found in an armor_penetration string."""
    if not ap_str or ap_str.strip() == "N/A":
        return []
    pairs = []
    for part in ap_str.split("/"):
        m = re.search(r"AP\s*(\d+)", part)
        if m:
            label = part.split(":")[0].strip() if ":" in part else "main"
            pairs.append((label.lower(), int(m.group(1))))
    return pairs


def parse_damage(s):
    dmg = (s.get("damage") or "").strip()
    ap_pairs = parse_ap(s.get("armor_penetration"))
    ap_by_label = dict(ap_pairs)
    default_ap = ap_pairs[0][1] if ap_pairs else None
    components = []

    def add(kind, standard, per, label=None, ap=None, durable="auto"):
        if durable == "auto":
            # Explosion damage deals 100% durable damage (wiki Damage page).
            durable_val = standard if kind == "explosion" else None
        else:
            durable_val = durable
        components.append({
            "kind": kind,
            "label": label,
            "standard_damage": standard,
            "durable_damage": durable_val,
            "armor_penetration": ap if ap is not None else default_ap,
            "per": per,
            "confidence": "parsed_unverified",
        })

    if dmg.startswith("Varies"):
        return components, "no_damage_or_varies"
    if not dmg or (dmg.startswith("N/A") and "explosion" not in dmg):
        return components, "no_damage_or_varies"
    # "Warp Arrival Explosion: 250", "N/A (Hellpod impact deals 300 explosion)"
    m = re.search(r"[Ee]xplosion:?\s*" + NUM, dmg) or re.search(NUM + r"\s*explosion", dmg)
    if dmg.startswith("N/A") or "Arrival Explosion" in dmg:
        if m:
            add("explosion", fnum(m.group(1)), "per_hit")
            return components, "parsed"
        return components, "no_damage_or_varies"
    # "300 projectile + 50 damage/tick", "150 projectile + Gas DoT"
    m = re.search(NUM + r"\s*projectile\s*\+", dmg)
    if m and "explosion" not in dmg:
        add("projectile", fnum(m.group(1)), "per_hit", ap=ap_by_label.get("projectile", default_ap))
        m2 = re.search(r"\+\s*" + NUM + r"\s*damage/tick", dmg)
        if m2:
            add("dot", fnum(m2.group(1)), "per_tick", label="damage over time", durable=None)
        return components, "parsed"
    # "Flak Cannon: 350 per clusterlet / Shield Bash: 400"
    if "/" in dmg and "per" in dmg:
        for seg in dmg.split("/"):
            mm = re.search(NUM + r"\s*per\s*(\w+)", seg)
            if mm:
                add("projectile", fnum(mm.group(1)), "per_" + mm.group(2), label=seg.split(":")[0].strip())
                continue
            mm = re.search(r":\s*" + NUM + r"\s*$", seg.strip())
            if mm:
                add("melee", fnum(mm.group(1)), "per_hit", label=seg.split(":")[0].strip(), durable=None)
        if components:
            return components, "parsed"

    # "650 projectile + 150 explosion (per X)"
    m = re.search(NUM + r"\s*projectile\s*\+\s*" + NUM + r"\s*explosion", dmg)
    if m:
        per = "per_round"
        if "per bomb" in dmg: per = "per_bomb"
        elif "per rocket" in dmg: per = "per_rocket"
        elif "per shell" in dmg: per = "per_shell"
        add("projectile", fnum(m.group(1)), per, ap=ap_by_label.get("projectile", default_ap))
        add("explosion", fnum(m.group(2)), per, ap=ap_by_label.get("explosion", default_ap))
        return components, "parsed"

    # ranges "150-300 per round", "600-900 per round", "60-80 per round", "30-50 per tick"
    m = re.search(NUM + r"\s*-\s*" + NUM + r"\s*per\s*(\w+)", dmg)
    if m:
        add("projectile", fnum(m.group(2)), "per_" + m.group(3),
            label=f"range {m.group(1)}-{m.group(2)} (max stored)")
        return components, "parsed_range_max"

    # "X damage/sec", "X per round/bomb/mine/arc/cluster bomb/clusterlet/charge/shell"
    m = re.search(NUM + r"\s*(?:damage/sec|per\s+([\w ]+?))(?:\s*\(|\s*\+|$)", dmg)
    if m and ("per" in dmg or "damage/sec" in dmg):
        if "damage/sec" in dmg:
            per = "per_second"
        else:
            per = "per_" + (m.group(2) or "hit").strip().replace(" ", "_")
        kind = "explosion" if "explosion" in dmg.lower() else "projectile"
        add(kind, fnum(m.group(1)), per)
        # secondary DoT tick e.g. "250 explosion + 60 damage/tick"
        m2 = re.search(r"\+\s*" + NUM + r"\s*damage/tick", dmg)
        if m2:
            add("dot", fnum(m2.group(1)), "per_tick", label="damage over time", durable=None)
        return components, "parsed"

    # "X explosion" / "X Melee Strike" / plain number "10,000"
    m = re.search(NUM + r"\s*explosion", dmg)
    if m:
        add("explosion", fnum(m.group(1)), "per_hit")
        return components, "parsed"
    m = re.search(NUM + r"\s*Melee", dmg)
    if m:
        add("melee", fnum(m.group(1)), "per_hit", durable=None)
        return components, "parsed"
    m = re.fullmatch(NUM, dmg)
    if m:
        add("projectile", fnum(m.group(1)), "per_hit")
        return components, "parsed"

    return components, "unparsed"


def main():
    strats = load_all()
    roles_out, dmg_out = [], []
    unreviewed = []
    for s in strats:
        roles, source = roles_for(s)
        if source.endswith("needs_review"):
            unreviewed.append(s["name"])
        roles_out.append({
            "id": s["_id"], "name": s["name"],
            "roles": [{"role": r, "strength": st} for r, st in roles],
            "source": source,
        })
        comps, status = parse_damage(s)
        dmg_out.append({
            "id": s["_id"], "name": s["name"],
            "raw_damage": s.get("damage"),
            "raw_armor_penetration": s.get("armor_penetration"),
            "components": comps,
            "parse_status": status,
        })
    with open(os.path.join(ASSETS, "stratagem_roles.json"), "w") as fh:
        json.dump(roles_out, fh, indent=2)
    with open(os.path.join(ASSETS, "damage_profiles.json"), "w") as fh:
        json.dump(dmg_out, fh, indent=2)
    parsed = sum(1 for d in dmg_out if d["components"])
    print(f"{len(strats)} stratagems; roles hand-tuned {len(strats)-len(unreviewed)}, "
          f"fallback {len(unreviewed)}: {unreviewed}")
    print(f"damage components parsed for {parsed}/{len(dmg_out)}")


if __name__ == "__main__":
    main()
