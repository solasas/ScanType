# Barcode Keyboard

Android app that scans barcodes and types them on a laptop as a Bluetooth HID keyboard.
Read `docs/SPEC.md` before planning work. Work through `docs/PROMPTS.md` one stage at a time.

## Status
The existing code is a prototype that has never been compiled or run. Treat it as a
reference, not as proven behaviour.

## Hard constraints
- No server, accounts, analytics or cloud calls. The merged manifest must not contain INTERNET.
- Nothing is installed on the laptop.
- Kotlin only, minSdk 28 (BluetoothHidDevice requires it).
- Barcode decoding uses the bundled ML Kit model, never the Play Services download.

## Architecture (target)
- `hid/`: HID descriptor, key mapping, connection state. Key mapping is pure Kotlin.
- `scan/`: camera, decoding, duplicate filtering. Duplicate filtering is pure Kotlin.
- `data/`: Room history, DataStore settings.
- `ui/`: Compose screens and ViewModels exposing StateFlow.
- Views never touch Bluetooth directly. Android APIs sit behind interfaces so logic is testable.

## Commands
- Build: `./gradlew assembleDebug`
- Unit tests: `./gradlew testDebugUnitTest`
- Lint: `./gradlew lintDebug`
- Install on phone: `./gradlew installDebug`

(The Gradle wrapper is created in stage 1. On Windows use `gradlew.bat`.)

## Working rules
- Run build, unit tests and lint before saying a task is done, and report real results.
- Emulators cannot verify Bluetooth HID. Never claim it works without a result from a
  physical phone; give the user exact steps to try and ask what happened.
- Never drop a character or a scan silently. Show the user why it was not sent.
- Do not log scanned values in release builds.
- Never commit keystores, passwords or `local.properties`.
- Make one focused commit per completed change. Ask before adding a dependency.
