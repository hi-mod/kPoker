# Poker

A full-stack, real-time multiplayer poker application built with **Kotlin Multiplatform** and **Compose Multiplatform**. It runs on Android, iOS, Web (Wasm), and Desktop from a single codebase, backed by a Ktor WebSocket server. The project uses the [Kotlin Toolchain](https://kotlin-toolchain.org/) build system (`module.yaml` modules and the `kotlin` wrapper), not Gradle.

## Features

- **3 Variants** — Texas Hold'em, Omaha, Omaha Hi-Lo (8-or-better)
- **Betting Structures** — No Limit, Pot Limit, Fixed Limit
- **Real-time Multiplayer** — WebSocket-based with instant state sync
- **Rake System** — Configurable percentage and cap, no-flop-no-drop
- **Antes & Blinds** — Fully configurable per table
- **Side Pots** — Automatic calculation for all-in scenarios
- **Sit Out** — Players can sit out and return between hands
- **Spectator Mode** — Watch games without a seat
- **Crash Recovery** — Server persists game state to disk
- **Cross-Platform** — Single Compose UI shared across Android, iOS, Web, and Desktop

## Quick Start

### Prerequisites

- JDK 21+
- Android SDK (for Android builds)
- Xcode (for iOS builds)

### Run the Server

```bash
./kotlin run -m server
```

The server starts on port 8080 (configurable via `PORT` env var).

### Run a Client

```bash
# Desktop (JVM)
./kotlin run -m desktopApp

# Web (Wasm)
./kotlin run -m webApp

# Android on a connected device or emulator
./kotlin run -m androidApp

# iOS: open app/iosApp/module.xcodeproj in Xcode
```

## Architecture

Eight Kotlin Toolchain modules with strict separation of concerns:

```
poker/
├── kPoker/       # Pure Kotlin poker engine (no UI deps)
├── core/         # Client ↔ Server message protocol
├── server/       # Ktor WebSocket server
└── app/
    ├── shared/      # Compose Multiplatform UI and client networking
    ├── androidApp/  # Android entry point
    ├── desktopApp/  # Desktop (JVM) entry point
    ├── iosApp/      # iOS entry point (Xcode project)
    └── webApp/      # Web (Wasm) entry point
```

### kPoker

The core engine — pure Kotlin Multiplatform with zero UI dependencies. Handles game state, hand evaluation, betting logic, pot management, and variant rules.

- **Immutable state** — `GameState` uses copy-on-write; transitions create new instances
- **Event-driven** — `GameEvent` emissions for all state changes
- **Strategy pattern** — `PokerVariant` interface for pluggable game rules
- **4 hand evaluators** — Standard, Omaha, Lo, and Omaha Hi-Lo

### core

Defines `ClientMessage` and `ServerMessage` sealed classes: the WebSocket protocol contract between client and server. It uses `kotlinx.serialization`.

### server

Ktor server (Netty) managing rooms, player connections, and game lifecycle. Uses `Mutex` for thread-safe room operations and broadcasts state updates via `ConnectionManager`. Persists game state to `/data/rooms/` for crash recovery.

### app/shared

Shared UI layer using Compose Multiplatform. The per-platform app modules (`androidApp`, `desktopApp`, `iosApp`, `webApp`) supply thin entry points. It follows the **MVI** (Model-View-Intent) architecture with `ViewModel`, `Intent`, and `UiState` patterns. It connects to the server through the Ktor WebSocket client.

**Platform targets:** Android, iOS (arm64 + simulator), Desktop (JVM), Web (Wasm)

## Testing

```bash
# All tests
./kotlin test

# Engine tests only
./kotlin test -m kPoker

# Specific test class
./kotlin test --include-classes "com.aaronchancey.poker.kpoker.HandEvaluatorTest"
```

## Deployment

Docker multi-stage build targeting Google Cloud Run:

```bash
docker build -t gcr.io/kpoker-483701/poker-server .
docker push gcr.io/kpoker-483701/poker-server
gcloud run deploy poker-server \
  --image gcr.io/kpoker-483701/poker-server \
  --platform managed \
  --allow-unauthenticated
```

The Docker image bundles both the Ktor server JAR and the Wasm/JS frontend static files, served together on port 8080.

## Tech Stack

| Layer | Technology |
|-------|-----------|
| Language | Kotlin 2.3 (Multiplatform) |
| UI | Compose Multiplatform 1.10 |
| Server | Ktor 3.4 (Netty) |
| Networking | Ktor WebSockets + kotlinx.serialization |
| DI | Koin 4.2 |
| Navigation | Jetpack Navigation3 (Multiplatform) |
| Build | Kotlin Toolchain (`module.yaml`) |
| Deploy | Docker → Google Cloud Run |

## License

[CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/) — Non-commercial use with attribution and share-alike.
