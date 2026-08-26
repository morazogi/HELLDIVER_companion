# HD WristPad — Complete Project Walkthrough

## What Is This Project?

This is a **Helldivers 2 Stratagem input system** split into two cooperating apps:

| App | Tech | Role |
|-----|------|------|
| **HellDIvers2WristPad** (Android) | Kotlin / Jetpack Compose / Hilt | The "remote control" — you swipe stratagem codes on your phone |
| **windows_companion** (Windows) | C# / WPF / ASP.NET WebSockets | The "keyboard robot" — receives swipes and presses actual keys into the game |

They talk to each other over **WebSocket** on your local WiFi network.

---

## Directory Structure

```
HELLDIVER_companion/
├── HellDIvers2WristPad_android_app/       ← Android phone app
│   ├── app/
│   │   ├── src/main/
│   │   │   ├── AndroidManifest.xml        ← App declaration & permissions
│   │   │   ├── assets/                    ← Stratagem JSON data + icons (SVG/WebP)
│   │   │   │   ├── stratagems_*.json      ← 8 files of stratagem definitions
│   │   │   │   ├── a/                     ← Arrow direction SVG icons
│   │   │   │   ├── i/                     ← Stratagem SVG icons (by category)
│   │   │   │   └── p/                     ← Armor penetration WebP icons
│   │   │   └── java/com/example/helldivers2wrist_pad/
│   │   │       ├── HDWristPadApp.kt       ← Application class (Hilt + Coil setup)
│   │   │       ├── MainActivity.kt        ← All UI screens (Compose)
│   │   │       ├── di/AppModule.kt        ← Hilt dependency injection
│   │   │       ├── model/
│   │   │       │   ├── Direction.kt       ← UP/DOWN/LEFT/RIGHT enum
│   │   │       │   └── Stratagem.kt       ← Stratagem data class
│   │   │       ├── network/
│   │   │       │   ├── Protocol.kt        ← WebSocket message types
│   │   │       │   └── WebSocketManager.kt← WebSocket client
│   │   │       ├── ui/theme/
│   │   │       │   ├── Color.kt           ← Color palette
│   │   │       │   └── Type.kt            ← Typography
│   │   │       └── viewmodel/
│   │   │           └── StratagemViewModel.kt ← Core logic (input, cooldowns, etc.)
│   │   └── build.gradle.kts               ← App-level dependencies
│   ├── gradle/libs.versions.toml          ← Version catalog
│   ├── build.gradle.kts                   ← Project-level build
│   └── settings.gradle.kts                ← Project settings
│
└── windows_companion_windows_app/         ← Windows PC app
    ├── App.xaml                            ← WPF application definition
    ├── App.xaml.cs                         ← App code-behind (empty)
    ├── MainWindow.xaml                     ← UI layout (IP, port, status)
    ├── MainWindow.xaml.cs                  ← Startup logic (wires everything)
    ├── HDWristPadCompanion.csproj          ← .NET project file
    ├── Models/
    │   └── Messages.cs                    ← JSON message models
    └── Services/
        ├── InputSimulator.cs              ← Win32 keyboard press simulator
        └── WebSocketServerService.cs      ← WebSocket server (ASP.NET Kestrel)
```

---

## The Big Picture — How It All Works

```mermaid
sequenceDiagram
    participant Phone as 📱 Android App
    participant PC as 🖥️ Windows Companion
    participant Game as 🎮 Helldivers 2

    Phone->>PC: WebSocket connect (ws://IP:8765/)
    Note over Phone: User enters Stratagem Module

    Phone->>PC: {"type":"mode_enter", "id":"..."}
    PC->>Game: Hold Left Ctrl (scancode 0x1D)
    PC->>Phone: {"type":"ack", "id":"..."}

    loop Each swipe gesture
        Phone->>PC: {"type":"input", "id":"...", "direction":"UP"}
        PC->>Game: Tap Arrow Key ↑ (scancode 0x48)
        PC->>Phone: {"type":"ack", "id":"..."}
    end

    Phone->>PC: {"type":"mode_exit", "id":"..."}
    PC->>Game: Release Left Ctrl
    PC->>Phone: {"type":"ack", "id":"..."}
```

In Helldivers 2, you call in stratagems by **holding Ctrl** and then pressing a sequence of
**arrow keys** (e.g. ↑→↓↓↓ for Eagle 500kg Bomb). This project lets you do that from your
phone instead of your keyboard.

---

# PART 1: THE ANDROID APP

## Startup Sequence

```mermaid
flowchart TD
    A["Android OS launches app"] --> B["AndroidManifest.xml"]
    B -->|"android:name=.HDWristPadApp"| C["HDWristPadApp.kt — Application class"]
    B -->|"intent-filter MAIN/LAUNCHER"| D["MainActivity.kt — the only Activity"]
    C -->|"@HiltAndroidApp"| E["Hilt DI container initializes"]
    E -->|"Provides Vibrator, WebSocketManager"| D
    D -->|"setContent { }"| F["HDWristPadContent Composable"]
    F --> G{"connectionState?"}
    G -->|Disconnected/Failed| H["ConnectionScreen"]
    G -->|Connecting| I["Loading spinner"]
    G -->|Connected| J["Screen navigation"]
    J --> K["LOADOUT_SELECT"]
    K --> L["MAIN"]
    L --> M["STRATAGEM_MODULE"]
```

---

## File-by-File Breakdown

### 📄 Models

| File | Purpose |
|------|---------|
| [Direction.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/model/Direction.kt) | Simple serializable enum: `UP`, `DOWN`, `LEFT`, `RIGHT` — represents a single swipe direction |
| [Stratagem.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/model/Stratagem.kt) | Data class holding a stratagem's info: name, sequence of directions, icon path, cooldown, damage, armor penetration, uses, etc. |

### 🌐 Network

| File | Purpose |
|------|---------|
| [Protocol.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/network/Protocol.kt) | Defines the **5 message types** that can be sent/received over WebSocket: `ModeEnter`, `ModeExit`, `Input`, `Ping`, `Ack` |
| [WebSocketManager.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/network/WebSocketManager.kt) | The **WebSocket client**. Manages connecting/disconnecting, sending messages with retry+ack, heartbeat pings, and exposes `connectionState` as a `StateFlow` |

### 💉 DI (Dependency Injection)

| File | Purpose |
|------|---------|
| [AppModule.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/di/AppModule.kt) | Hilt module that provides a `Vibrator` instance (for haptic feedback on success/failure) |

> [!NOTE]
> `WebSocketManager` is provided automatically by Hilt via its `@Singleton` + `@Inject constructor()` — no explicit provider needed.

### 🧠 ViewModel

| File | Purpose |
|------|---------|
| [StratagemViewModel.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/viewmodel/StratagemViewModel.kt) | The **brain** of the app. Manages loadout selection, gesture input processing, sequence matching, cooldowns, Eagle rearm logic, and haptic feedback |

### 🖥️ UI (all in MainActivity.kt)

All UI composables live inside [MainActivity.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/MainActivity.kt). There are **3 screens**:

| Screen Enum | Composable | What It Does |
|-------------|------------|--------------|
| — | `ConnectionScreen` | Shows IP+port text fields. Saves last used IP to SharedPreferences. Tap "CONNECT" to WebSocket-connect to the PC. |
| `LOADOUT_SELECT` | `LoadoutSelectionScreen` | Grid of all stratagems grouped by category. Tap to select up to 20 for your loadout. Right panel shows stratagem details. |
| `MAIN` | `MainScreen` | Hub with 3 panels: STRATAGEMS (active), MAP (offline), SYSTEMS (offline). Tap STRATAGEMS to enter the input module. |
| `STRATAGEM_MODULE` | `StratagemModule` | **The core gameplay screen.** Shows your loadout in a grid. You swipe to input directions. Matching stratagems highlight in real-time. Success = green flash + vibrate. Failure = red flash + vibrate. Shows cooldown timers and Eagle use counts. |

### 🎨 Theme

| File | Purpose |
|------|---------|
| [Color.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/ui/theme/Color.kt) | Defines the color palette: `Amber`, `MilitaryYellow`, `NearBlack`, `DarkGray`, `SuccessGreen`, `FailureRed` |
| [Type.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/ui/theme/Type.kt) | Typography definitions |

### ⚙️ Build & Config

| File | Purpose |
|------|---------|
| [AndroidManifest.xml](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/AndroidManifest.xml) | App declaration: permissions (`INTERNET`, `VIBRATE`), landscape lock, cleartext traffic, single Activity with launcher intent-filter |
| [HDWristPadApp.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/HDWristPadApp.kt) | `@HiltAndroidApp` Application class. Also configures Coil image loader with SVG decoder for stratagem icons |
| [build.gradle.kts](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/build.gradle.kts) | App-level dependencies: Compose, Hilt, Ktor WebSocket, Coil SVG, Kotlin Serialization |
| [libs.versions.toml](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/gradle/libs.versions.toml) | Version catalog: AGP 9.3.1, Kotlin 2.2.10, Hilt 2.56.2, Ktor 2.3.10, Coil 2.6.0 |

### 📦 Assets

The `assets/` folder contains:

| Content | Path |
|---------|------|
| **Stratagem data** (8 JSON files) | `stratagems_*.json` — each stratagem's name, arrow sequence, cooldown, uses, icon path, etc. |
| **Arrow icons** | `a/Stratagem_Arrow_Up.svg`, `...Down.svg`, `...Left.svg`, `...Right.svg` |
| **Stratagem icons** | `i/<Category>/<Name>_Stratagem_Icon.svg` |
| **Armor penetration icons** | `p/Armor_AV<N>_Icon.webp` |

Example stratagem entry from [stratagems_eagle.json](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/assets/stratagems_eagle.json):
```json
{
  "name": "Eagle 500kg Bomb",
  "sequence": ["UP", "RIGHT", "DOWN", "DOWN", "DOWN"],
  "cooldown": "15s",
  "call_in_time": "0s",
  "uses": "1",
  "category": "Eagle Strikes",
  "damage": "1400 projectile + 1200 explosion",
  "armor_penetration": "Projectile: AP 7 (Massive) / Explosion: AP 6 (Heavy)",
  "icon_path": "Eagle_Strikes/Eagle_500kg_Bomb_Stratagem_Icon.svg"
}
```

---

## The Gesture → Keypress Flow (Android Side)

```mermaid
flowchart LR
    A["User swipes on screen"] --> B["detectDragGestures in StratagemModule"]
    B --> C["Calculates dx/dy, determines Direction"]
    C --> D["viewModel.onGesture(direction)"]
    D --> E["Appends to inputBuffer"]
    D --> F["webSocketManager.sendMessage(Input)"]
    D --> G["Filters candidates matching buffer"]
    G -->|No candidates| H["handleFailure: vibrate, flash red, reset"]
    G -->|Exact match found| I["handleSuccess: vibrate, flash green, start cooldown, reset"]
    G -->|Partial match| J["UI highlights matching stratagems"]
```

---

## Deep Dive: StratagemViewModel

[StratagemViewModel.kt](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/HellDIvers2WristPad_android_app/app/src/main/java/com/example/helldivers2wrist_pad/viewmodel/StratagemViewModel.kt) is the **brain** of the app. Here's what each section does:

### Data Loading
- `loadStratagems()` — reads 8 JSON files from assets, deserializes them into `Stratagem` objects, prepends icon paths with `file:///android_asset/i/`

### Loadout Management
- `toggleSelection(id)` — adds/removes stratagems from the selected loadout (max 20)
- Auto-adds Eagle Rearm when any Eagle strike is selected
- Auto-removes Eagle Rearm when all Eagle strikes are deselected

### Gesture Processing (the core loop)
- `onGesture(direction)` — called on each swipe. Appends to `inputBuffer`, sends `Input` message over WebSocket, filters candidates
- No candidates → `handleFailure()` (vibrate, red flash, reset)
- Exact match → `handleSuccess()` (vibrate, green flash, cooldown, reset)

### Cooldown System
- `startCooldown(stratagem)` — starts a timer based on the stratagem's cooldown string
- `cooldowns` map stores `stratagemId → endTimeMillis`
- UI polls `System.currentTimeMillis()` every 100ms to animate progress bars

### Eagle Strike System

```mermaid
flowchart TD
    A["Eagle Strike used"] --> B["Deduct 1 use"]
    B --> C["Apply 15s universal Eagle cooldown"]
    C --> D{"All Eagle uses = 0?"}
    D -->|Yes| E["Auto-trigger Eagle Rearm (120s)"]
    D -->|No| F["Wait for next input"]
    E --> G["All Eagles locked for 120s"]
    G --> H["Restore all Eagle uses to max"]
    H --> F
```

---

# PART 2: THE WINDOWS COMPANION APP

## Startup Sequence

```mermaid
flowchart TD
    A["Windows launches .exe"] --> B["App.xaml"]
    B -->|"StartupUri=MainWindow.xaml"| C["MainWindow constructor"]
    C --> D["Creates InputSimulator"]
    C --> E["Creates WebSocketServerService"]
    C --> F["Calls _server.StartAsync()"]
    F --> G["ASP.NET Kestrel starts on port 8765"]
    G --> H["Listening for WebSocket connections on ws://0.0.0.0:8765/"]
    C --> I["DisplayLocalIPs — shows your PC IP addresses"]
```

---

## File-by-File Breakdown

### 🚪 Entry Point

| File | Purpose |
|------|---------|
| [App.xaml](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/windows_companion_windows_app/App.xaml) | WPF application definition. `StartupUri="MainWindow.xaml"` tells WPF which window to open first. |
| [App.xaml.cs](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/windows_companion_windows_app/App.xaml.cs) | Empty code-behind — no custom startup logic. |

### 🪟 Main Window

| File | Purpose |
|------|---------|
| [MainWindow.xaml](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/windows_companion_windows_app/MainWindow.xaml) | The UI layout: shows the PC's IP address, port (8765), connection status, and last received command. Dark themed (450×450). |
| [MainWindow.xaml.cs](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/windows_companion_windows_app/MainWindow.xaml.cs) | **Constructor wires everything up:** creates `InputSimulator` + `WebSocketServerService`, hooks up event handlers, auto-starts the server, and displays local IPs. On close, stops the server. |

### 📨 Models

| File | Purpose |
|------|---------|
| [Messages.cs](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/windows_companion_windows_app/Models/Messages.cs) | `BaseMessage` (has `Id` + `Type`), `InputMessage` (adds `Direction`), `AckMessage` (for acknowledgments) |

### ⚙️ Services

| File | Purpose |
|------|---------|
| [WebSocketServerService.cs](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/windows_companion_windows_app/Services/WebSocketServerService.cs) | **The WebSocket server.** Uses ASP.NET's `WebApplication` + Kestrel to listen on port 8765. Accepts WebSocket upgrades, parses JSON messages, routes them to `InputSimulator`, sends back `ack` responses. |
| [InputSimulator.cs](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/windows_companion_windows_app/Services/InputSimulator.cs) | **The keyboard robot.** Uses Win32 `SendInput` API with hardware scancodes to press/release keys. Three methods: `ModeEnter()` (hold Left Ctrl), `ModeExit()` (release Left Ctrl), `TapDirection(string)` (press+release an arrow key). |

### 📋 Project Config

| File | Purpose |
|------|---------|
| [HDWristPadCompanion.csproj](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/windows_companion_windows_app/HDWristPadCompanion.csproj) | .NET project file. Targets `net8.0-windows`, enables WPF, references `Microsoft.AspNetCore.App` framework. |
| [Windows_Companion_Technical_Spec.md](file:///c:/Users/Moraz/AndroidStudioProjects/HELLDIVER_companion/windows_companion_windows_app/Windows_Companion_Technical_Spec.md) | Technical specification document for the Windows companion. |

---

## The Message → Keypress Flow (Windows Side)

```mermaid
flowchart LR
    A["WebSocket message arrives"] --> B["ProcessMessageAsync parses JSON"]
    B -->|"type = mode_enter"| C["InputSimulator.ModeEnter — holds Left Ctrl"]
    B -->|"type = input"| D["InputSimulator.TapDirection — taps arrow key"]
    B -->|"type = mode_exit"| E["InputSimulator.ModeExit — releases Left Ctrl"]
    B -->|"type = ping"| F["Just ack, no key action"]
    C & D & E & F --> G["Send ack JSON back to phone"]
```

> [!IMPORTANT]
> The `InputSimulator` uses **hardware scancodes** (not virtual key codes). This is critical because many games (including Helldivers 2) only respond to scancode-based input, ignoring virtual key events.

### Scancodes Used

| Key | Scancode | Flag |
|-----|----------|------|
| Left Ctrl | `0x1D` | — |
| Up Arrow | `0x48` | `KEYEVENTF_EXTENDEDKEY` |
| Down Arrow | `0x50` | `KEYEVENTF_EXTENDEDKEY` |
| Left Arrow | `0x4B` | `KEYEVENTF_EXTENDEDKEY` |
| Right Arrow | `0x4D` | `KEYEVENTF_EXTENDEDKEY` |

---

## The WebSocket Protocol

Every message has an `id` field (UUID). The Windows server always responds with
`{"type":"ack","id":"<same-id>"}`. The Android client waits up to 500ms for this ack
and retries up to 3 times if it doesn't arrive.

| Message | Direction | JSON Example | What Happens on PC |
|---------|-----------|-------------|-------------------|
| `mode_enter` | Phone → PC | `{"type":"mode_enter","id":"uuid"}` | Holds down Left Ctrl |
| `input` | Phone → PC | `{"type":"input","id":"uuid","direction":"UP"}` | Taps ↑ arrow key |
| `mode_exit` | Phone → PC | `{"type":"mode_exit","id":"uuid"}` | Releases Left Ctrl |
| `ping` | Phone → PC | `{"type":"ping","id":"uuid"}` | Nothing (heartbeat, every 30s) |
| `ack` | PC → Phone | `{"type":"ack","id":"uuid"}` | Confirms message receipt |

---

## How To Run

### Step 1: Start the Windows Companion (on your PC)

```bash
cd windows_companion_windows_app
dotnet run
```

A window will pop up showing your PC's **IP address** and **port 8765**.
Leave it running.

> [!WARNING]
> If Windows Firewall prompts you, click **Allow**. Otherwise your phone won't be able to connect.

### Step 2: Install the Android App (on your phone)

**Option A — From Android Studio:**
1. Open `HellDIvers2WristPad_android_app` in Android Studio
2. Connect your phone via USB (USB Debugging must be enabled)
3. Click the green ▶ Run button

**Option B — From command line:**
```bash
cd HellDIvers2WristPad_android_app
.\gradlew.bat installDebug
```

> [!NOTE]
> Your phone needs **Android 13+** (API 33) since `minSdk = 33`.

### Step 3: Connect Them

1. Make sure your **phone and PC are on the same WiFi network**
2. On the phone app, enter the **IP address** shown on the Windows companion window
3. Port should be **8765** (default)
4. Tap **CONNECT**
5. The Windows app should show "**App Connected!**" in green

### Step 4: Use It With Helldivers 2

1. Launch **Helldivers 2** on your PC
2. On the phone: pick your loadout → tap **CONFIRM LOADOUT** → tap **STRATAGEMS**
3. This sends `mode_enter` → PC holds **Ctrl**
4. **Swipe** directions on your phone screen to input the stratagem code
5. Tap **EXIT** when done → releases Ctrl

---

## Summary: What Starts What

### Android

```mermaid
flowchart LR
    A["OS starts app"] --> B["HDWristPadApp"]
    B -->|"Hilt DI boots"| C["MainActivity"]
    C -->|"Injects WebSocketManager"| D["ConnectionScreen"]
    D -->|"User taps CONNECT"| E["WebSocket opens"]
    E --> F["User picks loadout"]
    F --> G["Stratagem Module"]
    G -->|"Swiping"| H["mode_enter + input messages"]
```

### Windows

```mermaid
flowchart LR
    A["OS runs .exe"] --> B["App.xaml"]
    B --> C["MainWindow"]
    C --> D["InputSimulator + WebSocketServerService"]
    D --> E["Server on port 8765"]
    E -->|"Phone connects"| F["Receives messages"]
    F --> G["InputSimulator presses keys"]
    G --> H["Helldivers 2 receives stratagem"]
```
