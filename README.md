# Helldivers 2 Companion App (Wrist Pad)

A dedicated, real-time companion application designed for **Helldivers 2**. This project bridges an Android device and your Windows PC, effectively turning your phone into an interactive "wrist pad" to call in stratagems seamlessly while you play. 

The project consists of two main components:
1. **Windows Companion App**: A local server that receives commands from your phone and simulates the necessary keyboard inputs into the game.
2. **Android App**: A sleek, interactive touch interface where you select your loadout and physically swipe the directional codes to deploy your stratagems.

---

## 🚀 Features

- **Real-Time Input Simulation**: Send stratagem arrow sequences instantly from your phone to your PC over your local network.
- **Smart Cooldown & Inventory Tracking**: Automatically tracks the cooldowns and remaining uses of your stratagems.
- **Advanced Eagle Logic**: Built-in support for Eagle strikes, tracking shared cooldowns, and the Eagle Rearm logic.
- **Dynamic Grid UI**: Responsive, immersive "Stratagem Computer" interface that dynamically sizes your selected stratagem icons.
- **Free Input Mode**: A dedicated mode to freely send directional inputs (useful for terminals or entering codes on the fly).
- **Haptic & Visual Feedback**: Vibrates on incorrect inputs and grays-out successfully entered arrows for a physical, tactile feel.
- **Live Feedback System**: Non-blocking in-app banners (ready after cooldown, Eagle rearm started/done, last use, depleted, connection lost/restored, unused reminder) with priorities and de-duplication, distinct vibration patterns per event kind, and a VIBRATE on/off toggle. Tiles pulse on READY, show cooldown progress, LAST USE / DEPLETED / UNUSED states, and the input screen highlights the next arrow with explicit success/failure text. A mission-intel strip shows what is ready now, what frees up next, and how many stratagems are still unused.
- **Loadout Advisor**: Role-coverage analysis (8 roles) with faction / mission-type / difficulty context weighting, cooldown- and uses-aware candidate ranking (shared Eagle pool, backpack/support-weapon conflicts, diminishing returns for duplicate roles, optional squad coverage), and a written explanation for every recommendation and penalty.
- **Damage Database & Breakpoints**: Structured standard/durable damage, armor penetration (including by impact angle), demolition/stun/push, element/status, pellets and explosion radii for stratagems, plus enemy-part anatomy (HP, armor, durable %, percent-to-main, fatal, explosion resistance) across all three factions. Includes a damage calculator (hits to break/kill via main HP, inner/outer explosion zones, DPS/TTK when fire rate is known) and head-to-head stratagem comparison against a chosen enemy part. See `DATA_SOURCES.md` for provenance and confidence markers - values retrieved from helldivers.wiki.gg (CC BY-NC-SA) on 2026-12-28 are marked as such, unknowns stay unknown.
- **Usage Tracking & Debrief**: Per-mission usage counts with USED/UNUSED states, session history, and debrief insights (most/least used, repeatedly unused, lifetime totals).

> Status (2026-12-28): the feedback/advisor/damage work above is on branch `feature/loadout-advisor` with 43 unit tests for the pure logic, but a full Android build has **not** been verified yet (no JDK/Android SDK in the dev environment used). First step: open `HellDIvers2WristPad_android_app` in Android Studio, build, run the unit tests, and try it on the phone. Data import tooling lives in `tools/` (`import_wiki_data.py --validate` checks the shipped assets and prints coverage).

---

## 🛠️ How to Setup and Run

### 1. The Windows Companion App (PC)

The Windows app acts as a local WebSocket server. It listens for your phone and simulates keystrokes (pressing `CTRL` to open the stratagem menu and `UP/DOWN/LEFT/RIGHT` to input the codes).

**Requirements**: 
- Windows OS
- [.NET 8.0 SDK](https://dotnet.microsoft.com/en-us/download) (or newer) installed.

**Running the Server**:
1. Open a terminal (PowerShell or Command Prompt).
2. Navigate to the Windows app directory:
   ```bash
   cd windows_companion_windows_app
   ```
3. Run the application:
   ```bash
   dotnet run
   ```
4. Upon starting, the console will display the server's local IP address (e.g., `ws://192.168.1.XX:8080`). **Write down the IP address** — you will need to enter this into the Android app.
5. Leave the terminal running while you play.

### 2. The Android App (Phone)

**Requirements**:
- An Android device connected to the **same local Wi-Fi network** as your PC.
- (If building from source) Android Studio.

**Running the App**:
1. Open the `HellDIvers2WristPad_android_app` folder in Android Studio and deploy it to your device, or install the built APK.
2. Launch the app on your phone.
3. On the **Configuration Screen**, enter the IP address of your PC that was displayed in the Windows terminal (e.g., `192.168.1.XX`). 
4. Tap **Connect**. A green indicator confirms a successful connection.

---

## 🎮 How to Use While Playing

1. **Select Your Loadout**: Once connected, you will see a list of available stratagems. Select up to 4 stratagems you are bringing into the mission.
2. **Launch the Computer**: Tap the **LAUNCH** button to enter the Stratagem Computer interface. You will see your selected stratagems laid out in a grid.
3. **Call in a Stratagem**: 
   - Tap a stratagem icon. This will open the Input Screen and **automatically hold down the `CTRL` key** on your PC to open the in-game menu.
   - Swipe the screen in the directions shown by the arrows.
   - On a successful sequence, the menu will close, releasing `CTRL` and throwing the beacon.
   - If you make a mistake, the phone will vibrate, briefly release and re-press `CTRL` to reset the in-game menu, and let you try again.
4. **Free Input Mode**: Tap **FREE INPUT** in the top right to open an unrestricted swipe screen. This simulates holding `CTRL` for as long as you stay on the screen, allowing you to freely chain arrow inputs (great for objective terminals).

---

## 🧠 Additional Technical Details

### Architecture
- **Communication Protocol**: WebSocket connection over port `8080`.
- **Payload Structure**: The apps communicate using structured JSON messages. Commands include `mode_enter` (holds CTRL), `mode_exit` (releases CTRL), and `input` (directional arrows).
- **Android Tech Stack**: Built entirely with modern **Jetpack Compose** (Kotlin). Uses Kotlin Coroutines, StateFlows for state management, and Coil for asynchronous SVG image rendering.
- **Windows Tech Stack**: Built with C# and `.NET`. Uses `Fleck` for the WebSocket server and `WindowsInput` to interface directly with the Windows API to simulate low-level keystrokes.

### Contributing & Customization
- **Adding Stratagems**: Stratagem data is loaded locally. You can update `stratagems.json` on the Android side and provide the relevant `.svg` icons in the `assets` folder to add newly released stratagems.
- **Network Troubleshooting**: If the phone fails to connect, ensure that your PC's firewall allows incoming connections on port `8080`, and verify that the network profile is set to "Private" rather than "Public".

### Disclaimer
This is a fan-made companion app and is not affiliated with Arrowhead Game Studios or Sony Interactive Entertainment. Used for accessibility and immersion purposes in private lobbies.
---

## Loadout Advisor, Usage Tracking & Damage Data (phase 1, branch `feature/loadout-advisor`)

Phone-first expansion of the wrist pad - real-time help during play, no overlay yet:

- **Usage tracking**: every successful call-in increments a per-stratagem counter.
  Tiles show `USED xN`, or a highlighted `UNUSED` badge until first called this
  mission. The **DEBRIEF** screen (from the stratagem computer) shows this
  mission's counts, what is still unused, and archived past missions
  (persisted locally as JSON in app storage).
- **Loadout advisor**: from the loadout screen, **ADVISOR** lets you pick a
  loadout (up to 4) and one stratagem you want to try. It computes role
  coverage (anti-tank, anti-heavy, crowd clear, area denial, support, defense,
  mobility, utility), flags gaps/thin spots, and recommends complementary
  stratagems with reasons. Role tags live in `stratagem_roles.json`
  (hand-tuned first pass, generated by `tools/generate_advisor_data.py`).
- **Damage database**: structured damage components (standard + durable
  damage, AP, per round/bomb/second) parsed from the existing asset strings
  into `damage_profiles.json`, plus a small cited enemy-part seed set
  (`enemy_parts.json`). The **DAMAGE + BREAKPOINTS** button on the loadout
  info panel shows components and rough hits-to-break per enemy part.
  Unknown durable damage is shown as unknown, never guessed.

Data honesty: parsed values are marked `parsed_unverified` and some repo
strings predate balance patches. See [DATA_SOURCES.md](DATA_SOURCES.md)
before trusting a breakpoint.

Unit tests for the advisor/damage/usage logic:
`app/src/test/java/com/example/helldivers2wrist_pad/advisor/AdvisorTest.kt`.

