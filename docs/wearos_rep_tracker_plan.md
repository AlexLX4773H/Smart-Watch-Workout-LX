# Wear OS Sensor-Based Workout & Rep Tracker — Build Plan

This specification is structured as an implementation blueprint for building a standalone Wear OS workout and repetition-tracking app using **Google Antigravity (Gemini 4 Hydrogen)**.

---

## 1. Project Overview & Target Hardware

- **App Name (Working Title):** RepPulse Wear
- **Primary Target Device:** Samsung Galaxy Watch 4 Classic (Wear OS 4 / Wear OS 5, One UI Watch, circular AMOLED screen, physical rotating bezel, built-in speaker, linear haptic motor)
- **Standalone Mode:** Must run 100% standalone on the watch (`com.google.android.wearable.standalone = true`) with no companion phone app required.
- **Core Capabilities:**
  1. Real-time repetition counting using the watch's onboard IMU sensors (accelerometer + gyroscope), similar to Samsung Health's built-in exercise tracking.
  2. Full workout structure supporting **variable rep targets per set** (e.g., Set 1: 15 reps, Set 2: 12 reps, Set 3: 10 reps, Set 4: 8 reps) and configurable rest timers between sets.
  3. Multi-modal feedback via the watch's **vibration motor (haptics)** and **built-in speaker (tones + optional voice announcements)** for rep counts, halfway milestones, final countdowns, set completion, and rest intervals.

---

## 2. Tech Stack & Dependencies

| Layer | Technology / Library | Purpose |
| :--- | :--- | :--- |
| Language | Kotlin 2.x + Coroutines + `StateFlow` | Reactive sensor pipelines, timers, and UI state |
| UI Framework | Jetpack Compose for Wear OS (`androidx.wear.compose:compose-material3`, `compose-foundation`, `compose-navigation`) | Circular-screen UI, curved text, progress indicators, and rotating bezel scroll support |
| Sensors | Android `SensorManager` (`TYPE_LINEAR_ACCELERATION`, `TYPE_GYROSCOPE`) | Raw 50 Hz wrist motion capture for rep detection |
| Background Execution | Foreground Service (`FOREGROUND_SERVICE_TYPE_HEALTH`) + `androidx.wear.ongoing` + Partial `WakeLock` | Keeps sensor sampling and rest timers alive when wrist drops or screen enters ambient mode |
| Persistence | Room Database (`androidx.room`) + Kotlinx Serialization | Local storage of workout templates, per-set rep schemes, custom sensor calibrations, and workout history |
| Haptics | `VibratorManager` / `VibrationEffect` | Distinct tactile waveforms for rep, halfway, set done, and rest cues |
| Audio | `SoundPool` (short crisp chimes) + Android `TextToSpeech` (optional voice callouts) | Watch speaker feedback with volume/mute controls |
| SDK Targets | `minSdk = 30` (Wear OS 3+), `compileSdk = 35`, `targetSdk = 35` | Full compatibility with Galaxy Watch 4 Classic |

### Required Manifest Permissions & Features

- `<uses-feature android:name="android.hardware.type.watch" />`
- `<meta-data android:name="com.google.android.wearable.standalone" android:value="true" />`
- `android.permission.VIBRATE`
- `android.permission.WAKE_LOCK`
- `android.permission.FOREGROUND_SERVICE`
- `android.permission.FOREGROUND_SERVICE_HEALTH`
- `android.permission.POST_NOTIFICATIONS` (for the ongoing workout notification)
- `android.permission.ACTIVITY_RECOGNITION` (if extending to step/activity metrics later)

---

## 3. Core System Architecture

### 3.1 Package Structure

```text
com.reppulse.wear/
├── data/
│   ├── db/
│   │   ├── AppDatabase.kt
│   │   ├── WorkoutDao.kt
│   │   └── Entities.kt          # WorkoutTemplate, ExerciseBlock, SetPlan, WorkoutSession, LoggedSet
│   ├── preferences/
│   │   └── UserSettingsRepository.kt  # DataStore: audio/haptic toggles, sensitivity, TTS
│   └── repository/
│       └── WorkoutRepository.kt
├── sensor/
│   ├── SensorSample.kt          # Timestamped accel + gyro vector
│   ├── LowPassFilter.kt         # Signal smoothing
│   ├── ExerciseMotionProfile.kt # Presets (Push-ups, Curls, Squats, Press, Custom)
│   ├── RepDetectorEngine.kt     # Pure Kotlin peak-valley hysteresis state machine (unit-testable)
│   ├── CalibrationRecorder.kt   # 3-rep calibration to auto-tune thresholds & dominant axis
│   └── WatchSensorManager.kt    # Android SensorEventListener wrapper emitting Flow<SensorSample>
├── feedback/
│   ├── FeedbackEvent.kt         # Sealed class of all workout cue events
│   ├── HapticFeedbackManager.kt # Distinct VibrationEffect waveforms
│   ├── AudioFeedbackManager.kt  # SoundPool chimes + TextToSpeech speaker output
│   └── FeedbackCoordinator.kt   # Orchestrates haptics + audio according to user preferences
├── service/
│   ├── WorkoutEngine.kt         # Central state machine (Active Set, Rest, Transitions)
│   └── WorkoutForegroundService.kt # OngoingActivity + WakeLock lifecycle management
└── ui/
    ├── theme/                   # High-contrast dark AMOLED Wear OS theme
    ├── navigation/              # SwipeDismissableNavHost routes
    ├── screens/
    │   ├── HomeScreen.kt        # Routine list + Quick Start
    │   ├── RoutineEditorScreen.kt # Edit exercises & individual per-set rep/rest targets
    │   ├── CalibrationScreen.kt # Optional 3-rep sensor calibration flow
    │   ├── ActiveWorkoutScreen.kt # Live rep counter, progress ring, +/- override, pause
    │   ├── RestTimerScreen.kt   # Rest countdown, next set preview, +15s / Skip
    │   ├── SummaryScreen.kt     # Post-workout stats & history save
    │   └── SettingsScreen.kt    # Haptics, speaker volume, TTS, sensor sensitivity
    └── components/              # Bezel-friendly pickers, circular progress arcs, chips
```

---

## 4. Sensor-Based Rep Counting Design (`RepDetectorEngine`)

Designing `RepDetectorEngine` in **pure Kotlin** (zero Android framework imports) allows Antigravity to write automated unit tests using synthetic sine waves and real recorded CSV sensor traces before testing on the watch.

### 4.1 Signal Pipeline

1. **Sampling Rate:** Register `Sensor.TYPE_LINEAR_ACCELERATION` (gravity already removed by the watch's sensor fusion) and `Sensor.TYPE_GYROSCOPE` at `SENSOR_DELAY_GAME` (~50 Hz, 20 ms interval). This gives crisp motion resolution without excessive battery drain.
2. **Smoothing (Low-Pass Filter):** Apply an exponential moving average (`alpha = 0.25f`) on each axis (`ax, ay, az` and `gx, gy, gz`) to strip high-frequency wrist tremor and gym noise.
3. **Feature Projection:** Combine linear acceleration magnitude and angular velocity along the exercise's active axis (or overall 3D norm for general exercises):
   - **Rotational exercises** (Bicep Curls, Hammer Curls, Lateral Raises, Tricep Extensions): Primarily driven by gyroscope pitch/roll integral + linear acceleration.
   - **Linear exercises** (Push-ups, Bench Press, Overhead Press, Squats, Pull-ups): Primarily driven by `TYPE_LINEAR_ACCELERATION` along the dominant motion axis.
4. **Hysteresis Peak-Valley State Machine:**
   - `WAITING_FOR_START`: Signal crosses `upperThreshold` -> transitions to `IN_REP_ASCENT`.
   - `IN_REP_ASCENT`: Tracks peak value; once signal drops below `peak - hysteresisDelta` -> transitions to `IN_REP_DESCENT`.
   - `IN_REP_DESCENT`: Signal returns below `lowerThreshold` and elapsed time since last rep is `>= minRepDurationMs` (default `700 ms`) -> **increment rep**, emit `RepCounted`, reset to `WAITING_FOR_START`.
5. **Ghost-Rep Rejection:**
   - Enforce a **cooldown window** (`minRepDurationMs`, configurable `500 ms`–`1200 ms`) so quick wrist flicks or checking the watch face cannot double-count.
   - Ignore brief spikes shorter than `150 ms` (e.g., clanking dumbbells together).
6. **3-Rep Quick Calibration Mode (High-Value Feature):**
   - Before a custom exercise, the user taps **Calibrate** and performs 3 normal reps.
   - `CalibrationRecorder` detects the dominant axis, measures peak-to-peak amplitude, sets `upperThreshold` to ~60% of the observed peak, and calculates a personalized `minRepDurationMs` (~50% of their average rep speed).
   - Calibration parameters are saved per exercise in Room.

---

## 5. Variable Reps Per Set Data Model

To cleanly support pyramid sets, reverse pyramids, drop sets, or custom rep schemes (e.g., `15 -> 12 -> 10 -> 8`), each exercise owns an ordered list of `SetPlan` items rather than a single flat `reps` integer.

| Entity | Key Fields | Notes |
| :--- | :--- | :--- |
| `WorkoutTemplate` | `id`, `name`, `createdAt`, `lastUsedAt` | e.g., "Push Day", "Home Bodyweight" |
| `ExerciseBlock` | `id`, `templateId`, `orderIndex`, `name`, `motionProfile`, `customThreshold`, `customMinRepMs` | Linked to a workout template |
| `SetPlan` | `id`, `exerciseBlockId`, `setNumber`, `targetReps`, `restAfterSeconds` | Allows Set 1 = 15 reps / 60s rest, Set 2 = 12 reps / 90s rest, etc. |
| `WorkoutSession` | `id`, `templateName`, `startedAt`, `endedAt`, `totalRepsCompleted` | Historical record |
| `LoggedSet` | `id`, `sessionId`, `exerciseName`, `setNumber`, `targetReps`, `actualReps`, `durationSeconds` | Tracks planned vs. actual reps |

### Quick-Edit UX on the Watch

- When creating or editing an exercise, show a scrollable list of sets (`Set 1: 15 reps • 60s`, `Set 2: 12 reps • 60s`).
- Tapping any set opens a rotary-bezel number picker to adjust that specific set's rep target and rest duration.
- Include a **Quick Scheme Preset** button (`Straight Sets`, `Pyramid 15-12-10-8`, `Drop 12-10-8`) to save tapping on a small watch screen.

---

## 6. Haptic & Speaker Feedback Matrix

All cues route through `FeedbackCoordinator`, which checks user settings (Haptics Enabled, Speaker Tones Enabled, Voice TTS Enabled, Volume) and triggers vibration + audio in parallel with zero UI-thread blocking.

| Workout Event | Trigger Condition | Haptic Pattern (`VibrationEffect`) | Watch Speaker Audio (`SoundPool` + Optional TTS) |
| :--- | :--- | :--- | :--- |
| **Rep Counted** | `currentRep` increments (normal rep) | Short crisp tick (`40 ms`, amplitude `160`) | Soft high-pitched pip (or TTS number if "Count Every Rep" enabled) |
| **Halfway Completed** | `currentRep == targetReps / 2` (when `targetReps >= 6`) | Double tap (`60 ms` on, `60 ms` off, `60 ms` on, amplitude `220`) | Distinct dual-tone chime + TTS *"Halfway"* |
| **Final 3 Reps** | `targetReps - currentRep in 1..3` | Slightly stronger tick (`55 ms`, amplitude `210`) | Rising pitch pip + optional TTS *"3 left"*, *"2 left"*, *"Last one"* |
| **Set Completed** | `currentRep == targetReps` | Celebration triple pulse (`120 ms`, `70 ms` off, `120 ms`, `70 ms` off, `220 ms`, max amplitude `255`) | Success fanfare chime + TTS *"Set complete. Rest 60 seconds"* |
| **Rest 10s Warning** | `restRemaining == 10` | Gentle single buzz (`80 ms`, amplitude `150`) | Soft warning tone + TTS *"10 seconds"* |
| **Rest 3-2-1 Countdown** | `restRemaining in 1..3` | Crisp tick each second (`50 ms`, amplitude `200`) | 3 short countdown beeps |
| **Rest Complete / Go** | `restRemaining == 0` | Strong double pulse (`200 ms`, `80 ms` off, `200 ms`, amplitude `255`) | Sharp start whistle/chime + TTS *"Next set, 12 reps. Go!"* |
| **Workout Complete** | Final set of final exercise finishes | Long victory pattern | Completion chord + TTS *"Workout complete"* |

### Audio Implementation Notes for Galaxy Watch 4 Classic

- Use `AudioAttributes.USAGE_ASSISTANCE_SONIFICATION` and `CONTENT_TYPE_SONIFICATION` for `SoundPool` cues so they play crisply through the watch speaker without hijacking music playback (use `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` when TTS speaks so Spotify/YouTube Music ducks briefly instead of stopping).
- Bundle lightweight `.wav` or `.ogg` chime assets in `res/raw/` (or generate clean PCM sine-wave chimes programmatically via `AudioTrack`) so cues have zero latency compared to initializing TTS on every rep.

---

## 7. Workout State Machine & Screen Flow

```text
HOME (Routine Picker)
  ├──► ROUTINE EDITOR (Add/Edit Exercises & Per-Set Rep Schemes)
  ├──► SETTINGS (Haptics, Speaker, TTS, Sensitivity)
  └──► START WORKOUT
         ├──► [Optional] CALIBRATION (Perform 3 reps)
         ├──► ACTIVE SET (Sensors live, Giant Rep Counter, Progress Ring)
         │      ├── Manual Override: -1 / +1 rep buttons, Pause, End Set Early
         │      └── Auto-triggers when currentRep == targetReps
         ├──► REST TIMER (Countdown Arc, Next Set Preview: "Set 2 • 12 reps")
         │      ├── Controls: +15s, -15s, Skip Rest
         │      └── Auto-transitions to next ACTIVE SET (or "Tap to Begin" if configured)
         └──► WORKOUT SUMMARY (Total reps, time, saved to Room)
```

### Galaxy Watch 4 Classic Ergonomics

- **Physical Rotating Bezel Support:** Wire rotary scroll events on every list and number picker so the user can adjust rep counts, scroll routines, or tweak rest timers without smudging the screen with sweaty fingers.
- **High-Contrast OLED UI:** Pure `#000000` background to maximize battery life on AMOLED, large bold tabular numerals (`fontFeatureSettings = "tnum"`) for the rep counter so it is readable at a glance mid-set.
- **Ambient / Always-On Support:** Keep the Foreground Service and `SensorManager` running with a partial `WakeLock` during active sets so turning the wrist away does not drop reps.

---

## 8. Phased Implementation Plan for Antigravity (Gemini 4 Hydrogen)

Execute these phases sequentially in Antigravity. Verify each phase compiles and passes tests before moving to the next.

### Phase 1: Project Scaffold & Wear OS Shell
- **Goal:** Create a clean Gradle Kotlin DSL Wear OS project (`minSdk = 30`, `targetSdk = 35`) with Compose for Wear OS, Room, DataStore, and Navigation wired up.
- **Key Deliverables:**
  - `build.gradle.kts` (root & `app`), `libs.versions.toml`, `AndroidManifest.xml` (standalone flag + permissions).
  - High-contrast dark Wear OS theme and `SwipeDismissableNavHost` skeleton.
  - Seeded default routines (e.g., *Upper Body Pyramid: 15-12-10-8*, *Quick Bodyweight: Push-ups & Squats*) so the app is immediately testable on first launch.
- **Verification Gate:** `.\gradlew.bat assembleDebug` succeeds cleanly with zero errors.

### Phase 2: Data Layer & Variable-Rep Routine Editor
- **Goal:** Implement Room entities, DAOs, repository, and the on-watch UI for viewing and editing routines with custom reps per set.
- **Key Deliverables:**
  - `WorkoutTemplate`, `ExerciseBlock`, `SetPlan`, `WorkoutSession`, `LoggedSet`.
  - `HomeScreen` and `RoutineEditorScreen` with bezel-scrollable lists, add/delete set actions, per-set rep & rest pickers, and quick pyramid presets.
- **Verification Gate:** Unit tests for `WorkoutDao` / repository CRUD + `.\gradlew.bat assembleDebug`.

### Phase 3: Sensor Pipeline & `RepDetectorEngine`
- **Goal:** Build the pure-Kotlin rep detection algorithm, exercise motion profiles, and `WatchSensorManager`.
- **Key Deliverables:**
  - `LowPassFilter.kt`, `ExerciseMotionProfile.kt`, `RepDetectorEngine.kt`, `CalibrationRecorder.kt`, `WatchSensorManager.kt`.
  - JUnit tests feeding synthetic sinusoidal rep signals (10 reps, 15 reps, noisy jitter, fast wrist flicks) into `RepDetectorEngine` to verify exact rep counts and ghost-rep rejection.
- **Verification Gate:** `.\gradlew.bat testDebugUnitTest` passes 100%.

### Phase 4: Haptic & Watch Speaker Feedback Engine
- **Goal:** Build `HapticFeedbackManager`, `AudioFeedbackManager`, and `FeedbackCoordinator` covering every milestone in the Feedback Matrix.
- **Key Deliverables:**
  - Programmatic chime generator (or `res/raw/` tones) + `SoundPool` + `TextToSpeech` with audio focus ducking.
  - Distinct `VibrationEffect` patterns for rep, halfway, final 3, set complete, rest countdown, and rest complete.
  - `SettingsScreen` with live "Test Haptic" and "Test Speaker" buttons.
- **Verification Gate:** `.\gradlew.bat assembleDebug` succeeds; verify audio/haptic calls are safely guarded for devices without specific vibrator amplitudes.

### Phase 5: Foreground Service, Workout Engine & Active UI
- **Goal:** Connect the sensor stream, `WorkoutEngine` state machine, `WorkoutForegroundService`, and active workout screens.
- **Key Deliverables:**
  - `WorkoutForegroundService` with `OngoingActivity` notification and partial `WakeLock` (released immediately when workout ends or is cancelled).
  - `ActiveWorkoutScreen` (giant rep readout, circular progress bar, set badge `Set 1/4`, live motion activity dot, `-1`/`+1` manual override, pause/skip).
  - `RestTimerScreen` (circular countdown, next set rep preview, `+15s` / `Skip`).
  - `SummaryScreen` (logs `WorkoutSession` and `LoggedSet` rows to Room).
- **Verification Gate:** Full end-to-end build (`.\gradlew.bat assembleDebug`) and unit tests covering state transitions (Set 1 of 15 reps -> Halfway at 7/8 -> Complete -> Rest -> Set 2 of 12 reps -> Workout Complete).

### Phase 6: On-Watch Field Tuning & Polish
- **Goal:** Sideload onto the Galaxy Watch 4 Classic, test real exercises, and refine thresholds.
- **Key Deliverables:**
  - Add an optional **Sensor Debug Overlay** toggle in Settings showing live filtered acceleration/gyro values and peak threshold line (makes tuning on the actual watch fast and visual).
  - Tune default `ExerciseMotionProfile` thresholds for Push-ups, Bicep Curls, Squats, Shoulder Press, and Lateral Raises based on real watch data.
  - Build a signed release APK (`.\gradlew.bat assembleRelease`) with R8 minification enabled for daily gym use.

---

## 9. Antigravity Agent Guardrails & Prompting Notes

When handing this plan to **Antigravity (Gemini 4 Hydrogen)**, include these explicit rules in your workspace instructions or initial prompt:

1. **Wear OS Compose Only:** Do not import standard phone `androidx.compose.material3` components for layout containers; use `androidx.wear.compose.material3` / `androidx.wear.compose.foundation` (`ScalingLazyColumn` or `TransformingLazyColumn`, `TimeText`, `ScreenScaffold`, `SwipeDismissableNavHost`).
2. **Windows Terminal Compatibility:** Run Gradle using `.\gradlew.bat` (Command Prompt or unsandboxed terminal if Windows PowerShell hits drive/sandbox errors).
3. **Strict WakeLock & Sensor Cleanup:** Always unregister `SensorEventListener` and release `WakeLock` in `onDestroy()` and whenever the workout transitions to `RESTING`, `PAUSED`, or `WORKOUT_COMPLETE` to protect watch battery life.
4. **No Fake Sensor Mocks in Production:** Keep a toggleable `SimulatedSensorSource` strictly for debug builds/previews so you can test the UI without moving, while ensuring release builds always bind to hardware `SensorManager`.
5. **Iterative Verification:** After completing each phase, run `.\gradlew.bat testDebugUnitTest assembleDebug` and fix any compilation or lint issues before starting the next phase.
