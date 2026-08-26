# Technical Specification: HD WristPad Windows Companion (C#)

## Project Goal
Create a Windows desktop application that acts as a WebSocket server to receive directional inputs and mode commands from the HD WristPad Android app and translate them into virtual keyboard inputs for Helldivers 2.

---

## Technical Stack
- **Language:** C# (.NET 8.0)
- **Framework:** Windows Presentation Foundation (WPF)
- **Networking:** `System.Net.WebSockets`
- **Input Simulation:** Windows `SendInput` API using Hardware Scan Codes.
- **Serialization:** `System.Text.Json`

---

## Core Features

### 1. WebSocket Server
- **Endpoint:** `ws://[PC_IP]:8765`
- **Behavior:**
    - Listen on all network interfaces.
    - Provide a "Connection Log" in the UI.
    - **Reliability:** Respond with an `ack` for every message containing an `id`.

### 2. Input Translation (Default Key Bindings)
The app will simulate the following default PC keys:
- **`mode_enter`**: Press and **HOLD** the `Left Control` key (Stratagem Menu).
- **`mode_exit`**: **RELEASE** the `Left Control` key.
- **`input`**:
    - `UP` -> `Up Arrow`
    - `DOWN` -> `Down Arrow`
    - `LEFT` -> `Left Arrow`
    - `RIGHT` -> `Right Arrow`
    - **Action:** Quick Tap (Press then Release).

### 3. Graphical User Interface (GUI)
- **Status Dashboard:**
    - Server State (Running/Stopped)
    - Client Connection Status (Connected/Disconnected)
    - Local IP Address Display.
- **Live Logs:** A scrollable text area showing incoming JSON messages and simulated key actions.
- **Controls:** Start/Stop Server buttons.

---

## Message Schema (Inbound)

### Directional Input
```json
{
  "id": "uuid-string",
  "type": "input",
  "direction": "UP"
}
```

### Mode Command
```json
{
  "id": "uuid-string",
  "type": "mode_enter"
}
```

---

## Implementation Details

### Scan Code Reference (DirectX Compatibility)
The implementation should use hardware scan codes to bypass common game anti-cheat/DirectX input filters:
- `Left Control`: `0x1D`
- `Up Arrow`: `0x48` (Extended: `0xE0 0x48`)
- `Down Arrow`: `0x50` (Extended: `0xE0 0x50`)
- `Left Arrow`: `0x4B` (Extended: `0xE0 0x4B`)
- `Right Arrow`: `0x4D` (Extended: `0xE0 0x4D`)

### Concurrency
The `Left Control` key must remain held down even while Arrow key tap messages are being processed.

---

## Success Criteria
- Zero dropped inputs during rapid swiping.
- Helldivers 2 recognizes the inputs while in-game.
- UI clearly shows the current connection state and PC IP.
