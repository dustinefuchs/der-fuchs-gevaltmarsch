# Project & Developer Preferences — Der Fuchs Gevaltmarsch

This file captures the developer's standing UX, architecture, and workflow preferences so every new chat session follows them consistently from day one.

## 0. Living Preferences Rule (Active Learning)
- **Actively update this file:** Whenever the developer expresses a new standing preference, UX pattern, visual rule, threshold, or workflow habit (or corrects an existing one) during development, proactively update `AGENTS.md` to record or refine it — without waiting to be asked — and briefly mention what was added or updated.
- **Keep it concise & durable:** Record reusable rules and decisions (not one-off bug notes or temporary debugging steps) so the file stays focused, scannable, and easy to reuse across future chats and projects.

## 1. Workflow, Testing & Git Preferences
- **Test before committing:** Never auto-commit or push to GitHub. Always verify changes locally first with Gradle unit tests and debug builds (`:core:testDebugUnitTest :app:testDebugUnitTest :wear:testDebugUnitTest :app:assembleDebug :wear:assembleDebug`), then let the developer test on their physical phone and Wear OS watch.
- **Commit & Push reminders:** At natural, tested milestones, remind the developer it is a good time to **Commit (`⌘ K`)** and **Push (`⌘ ⇧ K`)** in Android Studio.
- **Plain-English tooling guidance:** Keep explanations of Git/GitHub/CI workflows concise, practical, and jargon-free.
- **Documentation parity:** Whenever user-facing controls, gestures, thresholds, or formulas change, update the in-app User Guide in `app/src/main/java/com/example/derfuchsgevaltmarsch/ui/AboutScreen.kt` to stay in sync.

## 2. Field-Tested Ergonomics & Controls
- **Floating bottom primary actions:** Keep primary action buttons (e.g., *Record a Ruck*, *Start*, *Pause/Resume*, *Stop & Save*, *Pocket Lock*) floating at the bottom of screens, and always add generous bottom scroll clearance so scrollable cards and metrics are never obscured behind floating controls.
- **Anti-accidental-touch guards:** Field lock screens (such as Pocket Lock and its brightness slider lock) must use deliberate **1.5-second press-and-hold** actions with visual fill progress and haptic confirmation so pocket movement cannot accidentally trigger or change settings.
- **Easy in/out full-screen flows:** Full-screen overlays (such as Full-Screen Map) should have an obvious one-tap entry button (`⛶ Full`), an obvious exit button (`✕ Exit`), and full Android `BackHandler` support, while preserving scroll position on exit.
- **Visual mockups before major UI changes:** For significant new UI layouts or HUD redesigns, render an interactive Compose preview mockup (`studio_show_in_memory_compose_preview`) for developer sign-off before editing production files.
- **Map interaction model:**
  - **Strict camera lock & double-tap toggle (Phone & Watch):** **Double-tap anywhere on the map** is the ONLY way to toggle Camera Lock (Follow Rucker) — avoid tiny separate lock buttons. While Locked, manual pan and manual map rotation MUST be disabled (only pinch-to-zoom centered on the Fox and double-tap to unlock are permitted); users must double-tap to unlock before moving or rotating the map manually. Re-locking always snaps centered on the Fox facing live compass heading (falling back to North-up `0°` if no live compass heading is available).
  - **Fox marker halo & zero-flicker overlay:** Bright **Green (`#00E676`)** when camera Follow is locked; **Red (`#FF3B30`)** when unlocked for free exploration. On MapLibre Phone maps, render the Fox icon as a native GPU-translated Compose overlay (`Image` + `graphicsLayer`) rather than a MapLibre GL GeoJSON `SymbolLayer` so it never flickers or disappears during continuous camera rotation or panning.
  - **Heading-up rotation & compass-map sync (Phone & Watch):** When locked to the rucker, rotate the navigation map heading-up to live compass bearing in accordance with **True / Magnetic North** and tint the compass outer ring **slight green** (coordinated with compass). When unlocked, lock the compass graphic to the map's current direction (converted to True or Magnetic North via local declination) and tint the compass outer ring **slight red** (coordinated with map). The map must always face the exact True or Magnetic value shown on the compass graphic.
  - **Gestures:** Use 2-finger pan/pinch-to-zoom/twist-rotate on embedded scrolled card maps and Watch maps (when unlocked) so single-finger swipes scroll/page smoothly; enable natural 1-finger pan + pinch-to-zoom + 2-finger rotate inside Phone Full-Screen Map (when unlocked).
  - **Live Phone Full-Screen HUD layout:** Place the dynamic gesture hint card (`2× tap unlock • Pinch zoom` when locked; `2× tap lock • Pan, rotate & pinch` when unlocked) directly below the top-right `Satellite | Topo` toggle; display a bottom semicircular **Half-Compass Dome** (enlarged apex bearing pill tucked snugly right above the compass apex, interactive `MAG | TRUE` North switch at top of data, hero `TIME` & `DIST` with larger bold headers underneath, filling out the semicircle cleanly); and anchor a **multifunctional Speed Heatmap Key + dynamic Map Scale Bar** along the far bottom. Non-full-screen phone maps include a compact rotating bright-green **North arrow badge** under `⛶ Full`.
  - **Single active MapLibre `MapView` & viewport continuity:** When opening a full-screen map overlay, replace the embedded map with a same-height placeholder `Box` so only one GL `MapView` surface is active at a time, and always preserve the map's exact center point, zoom level, and bearing (`MapCameraSnapshot`) when transitioning into or out of full-screen mode (in both locked and unlocked states, and never flashing the world extent).

## 3. Low-Light, Red Night Vision & Display Rules
- **Red Night Vision everywhere:** Every new screen, overlay, chart, or HUD must check `LocalNightMode.current == NightModePreference.RED_NIGHT_VISION` and adapt backgrounds, borders, text, and accents appropriately.
- **Compass North exception:** On the Wear OS perimeter compass and watch map North badge, keep **`N` (largest of the 4 cardinal letters)** and the **North arrow** bright green (`#00E676`) in **all** themes — including Red Night Vision — for instant tactical orientation.
- **Pocket Lock brightness:** Pocket Lock starts at high manual brightness (`95%`), explicitly disables ambient auto-brightness (so the unlock bar stays visible moving from a dark pocket into bright sunlight), and lets the user adjust brightness (`5%–100%`) only after holding the brightness lock button for 1.5 seconds.

## 4. Telemetry, Physics & Data Integrity
- **Strict HR gating:** Never fabricate or show Heart Rate metrics (live BPM, Keytel HR Energy, HR profile chart, VO2 Max, or HR badges in full-screen HUDs) unless real HR data is actively synced (Wear OS watch or connected external BLE HR monitor on phone) or recorded in the workout.
- **Energy & MET science:** Pandolf load-carriage biomechanics is always the primary energy model; Keytel HR energy is secondary and strictly gated on real HR; optional Corrected MET (Müller when body composition is available, Mifflin-St Jeor fallback) propagates consistently across live and historical metrics.
- **Auto-Pause / Auto-Resume thresholds:**
  - Auto-pause: last **30s rolling average speed `< 0.35 m/s`** or **`> 45s`** with no valid GPS fixes.
  - Normal auto-resume: last **5s rolling average speed `>= 0.55 m/s`**.
  - Instant strong auto-resume: last **2 consecutive ticks `>= 0.85 m/s`**.
  - Manual pause always stays paused until explicitly resumed by the user.

## 5. Multi-Module Architecture Notes
- Modules: `:core` (shared Kotlin models, physics/MET/split/VO2 calculations, auto-pause, exports), `:app` (Android Phone Jetpack Compose UI, foreground tracking service, MapLibre maps, Health Connect), `:wear` (Wear OS Jetpack Compose UI, perimeter compass, Watch Data Layer sync).
- Keep phone and watch settings/biometrics/units synchronized through `:core` models and the Wear Data Layer.
