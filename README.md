# Smart Watch Workout LX

A standalone **Wear OS** workout and repetition-tracking app (working title in the design specification: **RepPulse Wear**), designed for circular AMOLED smartwatches such as the **Samsung Galaxy Watch 4 Classic** (Wear OS 3+ / 4 / 5).

> **Project Status:** This repository currently holds the architectural blueprint, sensor-pipeline specification, and wireless ADB sideloading guide in [`docs/`](docs/). The Kotlin / Jetpack Compose for Wear OS implementation will be built out following the phased plan in [`docs/wearos_rep_tracker_plan.md`](docs/wearos_rep_tracker_plan.md).

## Planned Features

- **100% Standalone Wear OS Experience:** Runs directly on the watch (`com.google.android.wearable.standalone = true`) with no companion phone app required.
- **IMU Sensor-Based Rep Counting:** Samples `TYPE_LINEAR_ACCELERATION` and `TYPE_GYROSCOPE` at ~50 Hz (`SENSOR_DELAY_GAME`), smooths signals with a low-pass filter, and counts reps via a pure-Kotlin hysteresis peak-valley state machine (`RepDetectorEngine`) with ghost-rep rejection and a 3-rep quick calibration flow.
- **Variable Rep Schemes & Rest Timers:** Supports straight sets, pyramid sets (e.g., `15 -> 12 -> 10 -> 8`), drop sets, and custom per-set rep targets and rest intervals stored locally with Room.
- **Haptic & Watch Speaker Feedback:** Delivers distinct `VibrationEffect` patterns, low-latency `SoundPool` chimes, and optional `TextToSpeech` cues (with transient audio-focus ducking) for each rep, halfway milestones, final 3 reps, set completion, and rest countdowns.
- **Galaxy Watch Ergonomics:** Pure `#000000` AMOLED dark theme using Jetpack Compose for Wear OS, physical rotating bezel scrolling and number pickers, and a Foreground Service (`FOREGROUND_SERVICE_HEALTH`) with `OngoingActivity` and a partial `WakeLock` to keep tracking when the wrist drops.

## Planned Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language** | Kotlin 2.x, Coroutines, `StateFlow` |
| **UI** | Jetpack Compose for Wear OS (`androidx.wear.compose:compose-material3`, `compose-foundation`, `compose-navigation`) |
| **Sensors** | Android `SensorManager` (`TYPE_LINEAR_ACCELERATION`, `TYPE_GYROSCOPE`) |
| **Background Execution** | Foreground Service (`FOREGROUND_SERVICE_HEALTH`), `androidx.wear.ongoing`, partial `WakeLock` |
| **Persistence** | Room (`androidx.room`), DataStore Preferences, Kotlinx Serialization |
| **Feedback** | `VibratorManager` / `VibrationEffect`, `SoundPool`, `TextToSpeech` |
| **SDK Targets** | `minSdk = 30` (Wear OS 3+), `compileSdk = 35`, `targetSdk = 35` |

## Repository Structure

```text
Smart Watch Workout LX/
├── docs/
│   ├── wearos_rep_tracker_plan.md          # Architecture, sensor pipeline, UX & 6-phase build plan
│   └── sideload_galaxy_watch_4_classic.md  # Wireless ADB build & sideloading guide for Galaxy Watch 4 Classic
├── .gitignore
├── LICENSE                                 # Apache License 2.0
└── README.md
```

## Documentation

- **[Wear OS Rep Tracker Build Plan](docs/wearos_rep_tracker_plan.md)** — Full system architecture, signal processing design, data model, haptic/audio feedback matrix, and phased build plan.
- **[Sideloading Guide for Samsung Galaxy Watch 4 Classic](docs/sideload_galaxy_watch_4_classic.md)** — Step-by-step instructions for building APKs on Windows and deploying over Wireless ADB without the Play Store.

## Building & Sideloading (Once Scaffolded)

```powershell
# Run unit tests (including RepDetectorEngine synthetic signal tests)
.\gradlew.bat testDebugUnitTest

# Build a debug APK
.\gradlew.bat assembleDebug

# Pair & connect to Galaxy Watch 4 Classic via Wireless ADB, then install
adb pair <WATCH_IP>:<PAIR_PORT> <PAIR_CODE>
adb connect <WATCH_IP>:<CONNECT_PORT>
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

See [docs/sideload_galaxy_watch_4_classic.md](docs/sideload_galaxy_watch_4_classic.md) for detailed pairing, release signing, and troubleshooting steps.

## License

Licensed under the **Apache License, Version 2.0**. See [LICENSE](LICENSE) for the full license text.
