# Project Specification: Spanish Unlock-Gate SRS (Android + Python ETL)

## 1. Project Overview
Build a personal Android spaced-repetition system (SRS) that intercepts phone unlocks (`ACTION_USER_PRESENT`) and presents a hard-gated micro-review of **N = 1** (configurable) Spanish flashcard before granting access to the device. 

The dataset is a local `.apkg` export containing **12,069 text-only Front/Back cards**. Legacy scheduling history is discarded; all cards start fresh. The long-term goal is to shift from passive text reading to **Mexican Spanish (`es-MX`) listening comprehension and speaking/shadowing**, starting with a rock-solid, low-friction text MVP.

---

## 2. Repository & Workspace Structure
Organize the repository into two decoupled subprojects:
1. `/etl` — Offline Python pipeline to parse, clean, deduplicate, rank, and export the `.apkg` file into a pre-seeded SQLite database (`spanish_srs.db`).
2. `/android` — Native Android app (Kotlin, Jetpack Compose, Room, Material 3) implementing the unlock-gate foreground service, overlay review UI, and local SRS scheduler.

---

## 3. Technical Requirements & Architecture

### A. Offline Data Pipeline (`/etl`)
* **Input:** `Spanish.apkg` located in `/etl/raw/`.
* **Extraction:** Unzip the `.apkg` archive, locate `collection.anki2` or `collection.anki21`, and query the `notes` table (`flds` column delimited by `\x1f`).
* **Cleaning & Normalization:**
  * Strip HTML tags (`<br>`, `<div>`, `<b>`, etc.) and normalize whitespace.
  * Inspect and verify field order (`Spanish` vs. `English`) and output a summary report (total cards, single words vs. multi-word phrases/sentences, duplicates).
  * Tag each card with `card_type` (`word` vs. `phrase` vs. `sentence`) based on token count.
* **Backlog Triage / Ordering:**
  * Assign an `initial_rank` so the app introduces digestible, high-utility cards first (e.g., sort shortest-to-longest or by Spanish word frequency) rather than dumping 12,069 cards into the active queue at once.
* **Output Artifact:** Export a clean SQLite database (`spanish_srs.db`) copied directly into `/android/app/src/main/assets/databases/spanish_srs.db`.

### B. Android Application (`/android`)
* **Tech Stack:** Kotlin, Jetpack Compose, Room Persistence Library (pre-populated from asset DB), Coroutines/Flow, Material 3.
* **Unlock Gate Service:**
  * Foreground `Service` (with minimal persistent notification) registering a dynamic `BroadcastReceiver` for `Intent.ACTION_USER_PRESENT`.
  * Request and verify `SYSTEM_ALERT_WINDOW` ("Display over other apps") permission on onboarding so the review screen reliably launches over the lock/home transition.
  * Launch a full-screen review `Activity` (`launchMode="singleInstance"`, `excludeFromRecents="true"`) that blocks Back/Home dismissal until the review quota is met.
* **Anti-Fatigue & Safety Guardrails (Configurable in Settings):**
  * `cards_per_unlock`: Default `1` (range `1–5`).
  * `cooldown_minutes`: Default `5` (do not re-trigger if the phone was unlocked less than 5 minutes ago).
  * `daily_gate_cap`: Default `25` (stop gating once daily target is met; allow voluntary practice in-app).
  * `new_cards_per_day`: Default `15` (drip-feed from the 12,069-card ranked backlog).
  * **Emergency Bypass:** Include a discrete `Snooze Gate (15 min)` button on the lock overlay for urgent phone access (calls, transit tickets, 2FA codes) that logs a snooze and temporarily suspends the gate.
* **SRS Algorithm:**
  * Implement **FSRS** (Free Spaced Repetition Scheduler) or a clean **SM-2** variant in Kotlin.
  * Grading actions: `Again` (re-queues within current/next session), `Hard`, `Good`, `Easy`.

---

## 4. Phased Execution Plan

### Phase 1: MVP (Current Scope — Build & Verify First)
1. **Task 1 (ETL):** Write `/etl/parse_apkg.py` to inspect `Spanish.apkg`, strip HTML, print 10 sample rows to verify Spanish/English field alignment, and generate `spanish_srs.db`.
2. **Task 2 (Android Core & DB):** Scaffold the Android app, configure Room to load `spanish_srs.db` from assets, and implement the SRS scheduler + repository layer with unit tests.
3. **Task 3 (Unlock Gate & Review UI):** Implement the `UnlockMonitorService`, `ACTION_USER_PRESENT` receiver, Compose review card UI (Prompt -> Reveal -> Grade), Settings screen, and `Snooze Gate (15 min)` escape hatch.
4. **Task 4 (Verification):** Verify on an Android emulator/device that locking and unlocking triggers the overlay reliably, respects the cooldown timer, and updates Room review timestamps.

### Phase 2: Listening & Speaking Upgrade (Future Scope — Do Not Implement Yet)
* **Audio-First Listening Mode:** Batch-generate `es-MX` neural TTS `.mp3` clips (with randomized playback speeds `0.9x–1.15x`) so unlock prompts play audio *without* showing Spanish text until after recall.
* **Speaking / Shadowing Gate:** Integrate Android `SpeechRecognizer` (`es-MX`) or Whisper API to require spoken repetition of sentence cards (validated via normalized Levenshtein similarity threshold) to clear the unlock gate.

### Phase 3: Contextual Enrichment & Sync (Future Scope — Do Not Implement Yet)
* Use an LLM batch script to generate natural colloquial Mexican Spanish example sentences and audio cloze prompts for isolated single-word cards.
* Add lightweight backend sync for retention analytics and adding new phrases from desktop.

---

## 5. Instructions for Agent Execution
* Start by generating an **Implementation Plan** artifact covering **Phase 1 only**.
* Before generating `spanish_srs.db`, run the inspection step on `Spanish.apkg` and show sample parsed records to confirm which column contains Spanish vs. English.
* Keep the Android UI clean, dark-mode friendly, and fast-loading (target <150ms cold overlay render on unlock).