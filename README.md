# Helldivers 2 Companion (Wrist Pad)

A phone-first companion app for **Helldivers 2**. It started as a wrist pad:
the Android app sends stratagem arrow sequences over the local network to a
small Windows companion, which simulates the keystrokes in game. On top of
that input layer, the `feature/loadout-advisor` branch adds a loadout
advisor, a damage/breakpoints database, live in-mission feedback, a live
galactic war map with Major Order pace tracking, and a categorized SYSTEMS
data hub.

The three modules on the main screen:

- **STRATAGEMS** — the wrist pad itself (needs the PC uplink).
- **MAP** — live galactic war map (works without the PC uplink).
- **SYSTEMS** — all game data, divided into categories (works without the
  PC uplink).

> Status (2026-12-29): everything below is on branch
> `feature/loadout-advisor`. There are 70 unit tests for the pure logic, but
> a full Android build has **not** been verified yet (no JDK/Android SDK in
> the environment the code was written in). First step: open
> `HellDIvers2WristPad_android_app` in Android Studio, build, run the unit
> tests, and try it on the phone.

---

## Changelog — what was added on `feature/loadout-advisor`

### Phase 1 — usage tracking, advisor, damage data (2026-12-28)

- **Usage tracking**: every successful call-in increments a per-stratagem
  counter. Tiles show `USED xN`, or a highlighted `UNUSED` badge until first
  called this mission.
- **DEBRIEF screen**: this mission's usage counts, what is still unused,
  archiving, and past-session history persisted locally as JSON.
- **Loadout advisor (first version)**: pick a loadout (up to 4) and one
  stratagem you want to try; role coverage over 8 roles (anti-tank,
  anti-heavy, crowd clear, area denial, support, defense, mobility,
  utility) flags gaps and recommends complementary stratagems with reasons.
  Role tags for all 101 stratagems live in `stratagem_roles.json`.
- **Damage database (first version)**: structured damage components
  (standard + durable damage, AP) in `damage_profiles.json`, a cited
  enemy-part seed set in `enemy_parts.json`, and a **DAMAGE + BREAKPOINTS**
  screen. Unknown values are shown as unknown, never guessed.

### Track 1 — UI and game feel (2026-12-28)

- **Live feedback banners**: non-blocking banners above every screen (never
  Toasts) for stratagem ready after cooldown, Eagle rearm started/completed,
  last use, depleted, connection lost/restored, input success/failure, and
  one unused-stratagem reminder per mission. Priority queue with TTL,
  de-duplication/coalescing, and explicit text labels — meaning is never
  conveyed by color alone.
- **Haptics**: a distinct vibration pattern per event kind, with a persisted
  `VIBRATE: ON/OFF` toggle.
- **Live tile states**: READY pulse, cooldown progress with "% READY",
  orange LAST USE, DEPLETED/REARMING, prominent UNUSED, animated usage
  counter. (LAST USE/DEPLETED currently apply to Eagle stratagems, the only
  ones with tracked remaining uses.)
- **Input screen**: next arrow enlarged and emphasized, `n / m ENTERED`
  progress, explicit `SEQUENCE ACCEPTED` / `WRONG INPUT` text.
- **Mission-intel strip** above the grid: ready now, next stratagem to free
  up, and how many stratagems are still unused.

### Track 2 — wiki data (2026-12-28)

Data was expanded from [helldivers.wiki.gg](https://helldivers.wiki.gg/)
(CC BY-NC-SA; see [DATA_SOURCES.md](DATA_SOURCES.md) for provenance,
contradictions found, and known gaps):

- Damage schema extended: AP by impact angle, element/status, demolition /
  stun / push, pellets, explosion radii, fire rate, source and retrieval
  date. Enemy parts gained main HP, overflow and constitution where known.
- Reproducible importer in `tools/import_wiki_data.py` (with
  `tools/wiki_name_mapping.json`, `tools/wiki_overrides.json` and
  `tools/coverage_report.md`). `python3 tools/import_wiki_data.py --validate`
  checks the shipped assets and prints coverage.
- Measured coverage change:
  - Damage profiles with components: 76/101 → **78/101** (107 components).
  - Components with known durable damage: 35/102 → **61/107**.
  - AP-by-angle / demolition / stun / push: 0 → 32 / 32 / 31 / 31 known.
  - Enemy body parts: 9 → **95 parts across 11 enemies** (Terminids,
    Automatons, Illuminate).
  - Stale anti-tank values corrected (e.g. Recoilless Rifle 650 → 3200,
    Spear 1000 → 4000).
- Unknowns stay unknown: 23 profiles still have no damage components (17
  genuinely deal no direct damage, 2 are status-only EMS, SEAF Artillery
  varies by shell, 3 unparsed), and some wiki values may lag balance
  patches.

### Track 3 — functionality (2026-12-28)

- **Context-aware advisor**: enemy faction, mission type and difficulty
  change role weights, with textual explanations. Candidate ranking is aware
  of cooldown length, limited uses, the shared Eagle pool,
  backpack/support-weapon conflicts, diminishing returns for duplicated
  roles, and optional squad coverage at half weight. Every penalty and
  recommendation is explained.
- **Mission intel logic**: ready-now, next-available timing, warnings.
- **DEBRIEF insights**: most/least used, repeatedly unused stratagems,
  lifetime totals across recorded sessions.
- **Damage calculator**: percent-to-main routing, main-HP and fatal-part
  handling, explosion inner/outer zones with explosion-damage resistance,
  pellets, DPS/TTK when fire rate is known, and head-to-head comparison of
  two stratagems against a chosen enemy part.

### MAP — live galactic war map (2026-12-28/29)

- Live data from the community API at `api.helldivers2.dev` (unofficial;
  planets + Major Orders), with the required identification headers, an
  on-device disk cache, 5-minute auto-refresh, a spam-guarded manual
  refresh, and an explicit STALE state when a refresh fails.
- Canvas map: waypoint connection lines, faction-colored planet dots sized
  by player count, rings for active planets and defence events, labels,
  pinch zoom/pan (1x–6x), tap-to-select.
- Filter chips (All / Active / per faction), planet/sector search,
  active-planet list sorted by players, and a full planet detail panel
  (liberation/defence %, health, regen, players, biome, hazards, event
  countdown, regions).
- Reachable from the connection screen — no PC uplink needed. This is
  war-level data only: there is no official source for a live mission map
  or player position, and none is shown.

### SYSTEMS — categorized data hub (2026-12-28/29)

All data and information lives under SYSTEMS, in six categories with live
counts computed from the loaded data:

1. **Stratagems & Weapons** — search, category filters, damage summary per
   profile; tap opens the damage screen.
2. **Enemies** — faction filter, grouped by enemy, expandable body parts
   with full anatomy stats; missing values show as unknown. Each enemy
   shows its portrait plus part buttons that display the wiki's
   highlighted body-part image (front/side/rear views) with the part's
   stats; parts with no highlight on the wiki say so explicitly.
3. **Damage & Breakpoints** — how standard/durable blending and AP vs armor
   work, plus stratagem selection into the calculator.
4. **Loadout Advisor** — explanation and entry into the advisor.
5. **Roles & Coverage** — all 8 roles with gap hints and stratagems sorted
   by strength.
6. **Data Sources & Coverage** — what is known, what is missing, and where
   it came from.

### Major Order pace tracking (2026-12-29)

- Assignment tasks are decoded (liberate / hold / complete missions /
  extract / eradicate, target planet, target amount) and shown as named
  objectives with progress bars, divers on target, and planet regen.
- Pace is **measured, not fetched**: the app records a sample (assignment
  progress + target-planet liberation) on each successful refresh, keeps a
  week of samples on device, and compares the observed rate with the rate
  required to finish before the deadline — **ON PACE / BEHIND PACE /
  COMPLETE** per objective and overall, with measured vs required rate and
  ETA. Until ~20 minutes of samples exist it shows COLLECTING RATE DATA
  plus the required rate; no rate is ever inferred from player counts.
- Tapping an objective selects its planet on the map.
- Known limitation: one-time liberation bonuses (city / Mega Factory) look
  like a huge rate spike to the sampler and can distort the ETA for a
  while. Deliberately left as-is for now.

---

## Setup and run

### Windows companion (PC)

Local WebSocket server; receives commands from the phone and simulates
keystrokes (holds `CTRL` to open the stratagem menu, sends arrow keys).

- Requirements: Windows, [.NET 8.0 SDK](https://dotnet.microsoft.com/en-us/download).
- Run: `cd windows_companion_windows_app && dotnet run`
- The console prints the server address (e.g. `ws://192.168.1.XX:8080`);
  enter that IP in the Android app. Allow port `8080` through the firewall
  and use a Private network profile if the phone cannot connect.

### Android app (phone)

- Requirements: Android device on the same Wi-Fi as the PC (only for the
  STRATAGEMS module; MAP and SYSTEMS work anywhere), Android Studio to
  build from source.
- Open `HellDIvers2WristPad_android_app` in Android Studio and deploy, or
  install a built APK.
- Enter the PC's IP on the configuration screen and tap **Connect**, or use
  the MAP / SYSTEMS buttons under "NO UPLINK NEEDED".

## Using it while playing

1. **Select your loadout** (up to 4 stratagems), optionally checking the
   **ADVISOR** and **DAMAGE + BREAKPOINTS** screens first.
2. **Launch** the stratagem computer grid.
3. **Tap a stratagem** and swipe its arrow sequence; success closes the
   in-game menu and throws the beacon, a mistake vibrates and resets.
4. Watch tiles/banners for READY, LAST USE and UNUSED states; open
   **DEBRIEF** after the mission for usage counts and insights.
5. **FREE INPUT** sends unrestricted directional swipes (terminals, codes).
   Note: free input bypasses the feedback-banner system.

## Technical notes

- **Protocol**: WebSocket on port `8080`, JSON messages (`mode_enter`,
  `mode_exit`, `input`, `ping`, `ack`). Input-only — nothing is read from
  the game.
- **Android**: Kotlin + Jetpack Compose, Coroutines/StateFlow, Coil for SVG
  icons, Ktor client, kotlinx.serialization. Pure logic (advisor, damage,
  feedback, galaxy, systems, pace) is kept Android-free and unit-tested
  under `app/src/test/`.
- **Windows**: C#/.NET, Fleck WebSocket server, WindowsInput keystrokes.
- **Data assets** (`app/src/main/assets/`): `stratagems.json`,
  `stratagem_roles.json`, `damage_profiles.json`, `enemy_parts.json`.
  Adding a stratagem means updating `stratagems.json` plus its SVG icon,
  and ideally its role tags and damage profile.
- **Data honesty**: see [DATA_SOURCES.md](DATA_SOURCES.md) before trusting
  a breakpoint. Wiki-derived values are marked with source and retrieval
  date; unknowns are explicit.

## Not built yet / ideas

- In-game overlay (phone first, overlay later).
- Manual mission map / PC screen-capture HUD recognition (investigated;
  memory reading and injection are ruled out).
- Interactive 3D enemy models in SYSTEMS: rotatable model with per-part
  buttons, anchor markers and camera presets. The 2D version shipped
  2026-12-31 using the wiki's highlighted part images (see
  [assets/enemies/README.md](assets/enemies/README.md)); 3D model
  sourcing/licensing remains the bottleneck for going further.
- Full Android build/test verification in Android Studio, and a first live
  run of the galactic map on a phone to confirm API schema fit.

## Disclaimer

Fan-made companion app, not affiliated with Arrowhead Game Studios or Sony
Interactive Entertainment. Galactic war data comes from the unofficial
community API; damage/anatomy data from helldivers.wiki.gg (CC BY-NC-SA).
