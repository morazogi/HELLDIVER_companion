# Data coverage report

Generated 2026-12-28 by `tools/import_wiki_data.py --validate` (local, no network).
Before = base 343a68a seed data; After = current shipped assets.

| Metric | Before | After |
|---|---|---|
| Damage profiles | 101 | 101 |
| Profiles with components | 76 | 78 |
| Components | 102 | 107 |
| Components with durable damage | 35 | 61 |
| Components with AP | 102 | 106 |
| Components with ap_by_angle | 0 | 32 |
| Components with element | 0 | 7 |
| Components with demo | 0 | 32 |
| Components with stun | 0 | 31 |
| Components with push | 0 | 31 |
| Components with explosion radii | 0 | 6 |
| Components with status effects | 0 | 7 |
| Wiki-retrieved components | 0 | 38 |
| Enemy parts | 9 | 95 |

Parse status (after): `{"no_damage": 17, "parsed": 75, "parsed_range_max": 3, "status_only_no_damage": 2, "unparsed": 3, "varies_by_shell": 1}`

Empty profiles (after, 23): `jump_pack`, `lift_860_hover_pack`, `supply_pack`, `ax/flam_75_guard_dog_hot_dog`, `ballistic_shield_backpack`, `sh_51_directional_shield`, `shield_generator_pack`, `eagle_smoke_strike`, `eagle_rearm`, `shield_generator_relay`, `sos_beacon`, `resupply`, `seaf_artillery`, `prospecting_drill`, `super_earth_flag`, `upload_data`, `sssd_delivery`, `seismic_probe`, `orbital_ems_strike`, `orbital_smoke_strike`, `ems_mortar_sentry`, `a/flam_40_flame_sentry`, `m_103_supply_frv`

Enemies covered (11): Annihilator Tank, Bile Titan, Charger, Charger Behemoth, Elevated Overseer, Factory Strider, Hulk Bruiser, Hulk Firebomber, Hulk Scorcher, Impaler, Overseer

Enemy parts by faction: `{"Automatons": 42, "Illuminate": 19, "Terminids": 34}`

