# HD WristPad - Product Specification for Android Studio + Gemini

## Project Goal

Create an Android application that transforms a smartphone mounted on the user's forearm into a Helldivers-inspired wrist computer.

The application allows the user to:

* Select equipped stratagems
* Enter directional inputs using swipe gestures
* View stratagem progression in real time
* Communicate with a Windows companion application through WebSockets
* Receive haptic feedback for success and failure

The application must not automate stratagem completion.

The user must always enter every arrow manually.

---

# Technology Requirements

## Required Stack

### Language

* Kotlin

### UI

* Jetpack Compose

### Architecture

* MVVM

### Networking

* Ktor WebSockets or OkHttp WebSockets

### Serialization

* kotlinx.serialization

### Dependency Injection

* Hilt

### Minimum SDK

* Android 10

### Target SDK

* Latest stable

---

# Design Principles

The application should feel like:

* A military wrist computer
* A wearable gaming peripheral
* A Helldivers-inspired device

The application should not feel like:

* A generic Android app
* A mobile game
* A macro tool

---

# Global Requirements

## Landscape Only

The application must:

* Always run in landscape orientation
* Never rotate to portrait

---

## Fullscreen

The application must:

* Hide status bar
* Hide navigation bar
* Use immersive mode

---

## Screen Awake

The application must:

* Keep the screen awake while open
* Prevent automatic sleep

---

# Feature 1: Main Navigation Screen

## Description

The application launches into a three-panel dashboard.

## Layout

Three horizontal sections:

* Stratagems
* Map
* Systems

### Example

```text
[ STRATAGEMS ] [ MAP ] [ SYSTEMS ]
```

## Behavior

### Tapping Stratagems

* Opens Stratagem Module

### Tapping Map

* Opens placeholder screen

### Tapping Systems

* Opens placeholder screen

---

# Feature 2: Connection Screen

## Description

User must be able to connect to the Windows companion.

## UI Elements

* IP Address field
* Port field
* Connect button
* Disconnect button
* Connection status

### Example

```text
IP:
192.168.1.100

Port:
8765

Status:
Connected
```

---

# Feature 3: Stratagem Database

## Description

Application contains a local database of stratagems.

## Data Structure

Each stratagem contains:

* id
* name
* icon
* sequence

### Example

```json
{
  "id": "orbital_laser",
  "name": "Orbital Laser",
  "sequence": [
    "UP",
    "RIGHT",
    "DOWN",
    "DOWN"
  ]
}
```

## Storage

JSON file in assets.

---

# Feature 4: Loadout Selection

## Description

Before entering a mission the user selects equipped stratagems.

## Requirements

User can select:

* 1 to 8 stratagems

Selected stratagems become active for the session.

## Out Of Scope

* Automatic game integration
* Automatic loadout detection

---

# Feature 5: Stratagem Module

## Description

Primary application feature.

## Entry Behavior

When entering:

Send:

```json
{
  "type": "mode_enter"
}
```

to Windows companion.

Windows will hold L1 equivalent.

---

## Exit Behavior

Provide dedicated EXIT button.

Do not use Android Back.

When exiting:

Send:

```json
{
  "type": "mode_exit"
}
```

Clear current sequence.

Return to dashboard.

---

# Feature 6: Stratagem Screen Layout

## Layout

Top Bar:

```text
STRATAGEM COMPUTER
[ EXIT ]
```

Body:

Scrollable list of active stratagems.

Each row contains:

* Icon
* Name
* Direction sequence

### Example

```text
Orbital Laser
↑ → ↓ ↓

Supply Pack
↓ ← ↓ ↑ → ↓
```

---

## Important Requirement

There must be no dedicated swipe area.

The entire screen is a gesture surface.

Only the EXIT button is excluded.

Users must be able to swipe anywhere.

---

# Feature 7: Gesture Recognition

## Supported Gestures

* Swipe Up
* Swipe Down
* Swipe Left
* Swipe Right

## Requirements

* Recognize intentional directional swipes
* Ignore taps
* Ignore small movements

## Output

Generate:

```text
UP
DOWN
LEFT
RIGHT
```

events.

---

# Feature 8: Input Processing

## Description

Every swipe is immediately processed.

### Example

Current Input:

```text
UP
```

Next Swipe:

```text
RIGHT
```

Result:

```text
UP RIGHT
```

## Actions

* Send direction to Windows companion
* Update candidate stratagem list
* Refresh UI

---

# Feature 9: Candidate Filtering

## Description

Only stratagems matching the current sequence remain active.

### Example

Current Input:

```text
UP
```

Stratagem A:

```text
UP RIGHT DOWN RIGHT
```

Active

Stratagem B:

```text
UP LEFT DOWN LEFT
```

Active

Stratagem C:

```text
DOWN LEFT DOWN UP
```

Inactive

## UI Behavior

### Active Stratagems

* Full brightness

### Inactive Stratagems

* Gray out

---

# Feature 10: Progress Visualization

## Description

Entered arrows should be highlighted.

### Example

```text
Orbital Laser

[↑][→] ↓ ↓

Supply Pack

(gray)
```

This is the only progress indicator.

Do not display a separate input history.

---

# Feature 11: Stratagem Success

## Condition

Current input exactly matches a stratagem sequence.

## Actions

* Vibrate success pattern
* Highlight completed stratagem
* Clear current sequence
* Reset candidate filtering

## Vibration

```text
50ms
Pause
50ms
```

---

# Feature 12: Stratagem Failure

## Condition

No active candidate stratagems remain.

## Actions

* Strong vibration
* Brief red flash
* Clear sequence
* Reset candidate filtering

## Vibration

```text
250ms
Maximum amplitude
```

---

# Feature 13: WebSocket Communication

## Connection

Client connects to Windows companion.

### Example

```text
ws://192.168.1.100:8765
```

---

## Messages

### Mode Enter

```json
{
  "type": "mode_enter"
}
```

### Mode Exit

```json
{
  "type": "mode_exit"
}
```

### Input

```json
{
  "type": "input",
  "direction": "UP"
}
```

### Ping

```json
{
  "type": "ping"
}
```

---

# Feature 14: Reliability

## Requirement

Every outgoing message must contain a unique id.

### Example

```json
{
  "id": "123",
  "type": "input",
  "direction": "UP"
}
```

## ACK Support

Windows responds:

```json
{
  "id": "123",
  "type": "ack"
}
```

## Retry

If ACK not received:

* Retry transmission

Maximum retries:

* 3

---

# Feature 15: Connection Loss

## Behavior

If connection drops:

Show:

```text
CONNECTION LOST
```

Actions:

* Disable gesture processing
* Allow reconnect

---

# Non-Functional Requirements

## Performance

Gesture-to-message latency should feel instantaneous.

Target:

```text
<100ms
```

---

## Reliability

Connection loss must not crash the application.

---

## Battery

Battery optimization is less important than reliability.

Screen should remain awake.

---

# Explicitly Out Of Scope For V1

Do not implement:

* Map functionality
* Systems functionality
* Automatic loadout detection
* QR pairing
* Wear OS support
* Statistics
* Voice control
* Audio effects
* Mission timers
* Game memory reading
* Auto-completion of stratagems
* Automatic stratagem execution
