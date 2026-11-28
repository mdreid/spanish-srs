# Spanish Unlock-Gate SRS

A local Android spaced-repetition system (SRS) that intercepts phone unlocks (`ACTION_USER_PRESENT`) and presents a fast, hard-gated micro-review of Spanish flashcards (FSRS-5) before granting access to the device.

## Structure
- `/etl` — Offline Python pipeline (`parse_apkg.py`) to parse Anki `.apkg` exports (including zstd-compressed `collection.anki21b`), clean HTML, deduplicate, rank, and emit a Room-compatible SQLite database (`spanish_srs.db`).
- `/android` — Native Android app (Kotlin, Jetpack Compose, Room, DataStore, Material 3) with:
  - Pure-Kotlin **FSRS-5** scheduler with 4:00 AM local study-day rollover
  - Foreground `UnlockMonitorService` + full-screen `ReviewGateActivity` with Back-button lock and discrete **Snooze (15m)** bypass
  - Anti-fatigue guardrails (`cards_per_unlock`, `cooldown_minutes`, `daily_gate_cap`, `new_cards_per_day`)
  - Unified mixed **Today's Queue** (due reviews + daily new cards)
  - In-app **Quick Add** card form and **CSV Card Importer** (`spanish,english,card_type`)

## Setup & Build

### 1. Generate the Seed Database (ETL)
Place your `Spanish.apkg` deck at `etl/raw/Spanish.apkg`, then run:
```bash
python3 etl/parse_apkg.py
python3 -m unittest -v etl/test_parse_apkg.py
```
This exports `spanish_srs.db` and copies it to `android/app/src/main/assets/databases/spanish_srs.db`.

### 2. Build & Test the Android App
```bash
cd android
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
