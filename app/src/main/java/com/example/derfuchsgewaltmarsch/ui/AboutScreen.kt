package com.example.derfuchsgewaltmarsch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgewaltmarsch.core.models.LegalDocumentId
import com.example.derfuchsgewaltmarsch.core.models.TerrainType
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onOpenLegal: (LegalDocumentId) -> Unit = {},
    onBack: () -> Unit,
) {
    val scrollState = rememberScrollState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppHeaderTitle("About & Field Guide") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Text("←", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Hero Overview Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "DER FUCHS GEWALTMARSCH",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "A purpose-built rucking tracker for Android phones and Wear OS watches. Unlike standard running apps that ignore pack weight and terrain resistance, Der Fuchs models load-bearing biomechanics, uphill elevation gain, surface drag, optional external BLE heart-rate telemetry, interactive multi-metric progression trends, bidirectional Health Connect body-composition sync, Satellite/Topographic speed heatmaps, and portable offline backups.",
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            // Section 1: User Guide & How to Operate
            AboutSectionCard(title = "1. USER GUIDE — HOW TO OPERATE") {
                SubSectionHeading("Recording a Ruck on Phone")
                BulletLine("Tap the floating ▶ Record a Ruck on Phone button at the bottom of the Main Screen (or History view).")
                BulletLine("Configure Pack Weight using the 4 custom presets or 1 lb / 1 kg steps, set Target Pace (±15s), and pick your Terrain Surface. Your last-used defaults are remembered automatically. If your selected pack weight exceeds 1/3 of your profile body weight, a Heavy Pack Warning reminds you on both Phone and Watch that loads over 1/3 body weight are not recommended before letting you lower the weight or start anyway.")
                BulletLine("External BLE HR Monitor (Optional): Tap Scan BLE HR Monitor to pair any standard Bluetooth Low Energy chest strap or armband (Heart Rate Service 0x180D / 0x2A37). When unpaired, all HR-dependent stats (BPM, Keytel HR Energy, HR graph, and VO2 Max) stay hidden and phone recording runs on GPS, barometer/altitude, and Pandolf load physics.")
                BulletLine("Tap the floating ▶ Start Phone Ruck button. During GPS warmup ('Chasing GPS Lock'), wait for a crisp satellite lock or tap ▶ Start Now Anyway.")
                BulletLine("Active Controls & Live Power Meter: A live 5-zone Pandolf Power Meter card (Horsepower hp in Imperial or Watts W in Metric/Standard, terrain indicator, and strictly HR-gated ♥ BPM badge) sits directly below the hero timer & distance card, while Pause / Resume, Stop & Save (with confirmation), and 🔒 Pocket Lock float cleanly at the bottom of the screen as all metric cards scroll smoothly above them.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Pocket Lock Mode (OLED Black Screen & Manual Brightness)")
                BulletLine("Tap 🔒 Pocket Lock during an active phone ruck to switch to a pure-black OLED screen that prevents accidental pocket touches while keeping GPS active — slip the phone into your pocket without pressing the Power button.")
                BulletLine("Fixed Manual Brightness: Pocket Lock starts at high brightness (95%) and disables the phone's ambient-light auto-brightness so the unlock bar stays clearly visible even when moving straight from a dark pocket into bright daylight.")
                BulletLine("Adjusting Brightness Safely: The brightness slider starts locked so pocket movement cannot dim your screen. Hold the Brightness Lock button for 1.5 seconds to unlock the slider, drag to your preferred brightness (5%–100%), then hold the Brightness Lock button for 1.5 seconds again to re-lock it.")
                BulletLine("Exiting Pocket Lock: Press and hold the bottom Unlock bar for 1.5 seconds until haptic confirmation fires. Normal system/adaptive brightness restores automatically on unlock.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Interactive Live Map, Full-Screen Half-Compass & Fox Halo (Phone & Watch)")
                BulletLine("Full-Screen Map & Embedded North Arrow (Phone): Embedded (non-full-screen) maps display a compact rotating bright-green North arrow badge below ⛶ Full so you always see North as the map rotates. Tap ⛶ Full in the top-left corner of the live recording map or any saved workout map to expand edge-to-edge with 1-finger panning, pinch-to-zoom, and 2-finger rotation. Tap ✕ Exit or press Android Back to return immediately.")
                BulletLine("Live Half-Compass & Scale HUD (Phone Full-Screen): During an active phone ruck, a semicircular Half-Compass rises along the bottom displaying your bearing along the curved perimeter (with always-green N and North arrow even in Red Night Vision), a one-tap MAG | TRUE North toggle (applying live GPS magnetic declination), and arched live ruck telemetry inside the dome — featuring a dead-center 5-zone speedometer Power gauge (live Pandolf metabolic power in Horsepower hp for Imperial or Watts W for Metric/Standard) beneath Avg pace, symmetric Cur pace / Elevation and Energy / Cadence side wings, plus strictly HR-gated ♥ BPM directly below Power when synced. Along the far bottom, the Speed Heatmap key doubles as a dynamic cartographic Scale Bar that resizes in real time as you zoom.")
                BulletLine("Heading-Up Rotation & Compass-Map Sync (Phone & Watch): When Locked to the rucker, the navigation map stays strictly centered and automatically rotates heading-up to match your live compass direction (aligned with True or Magnetic North, falling back to North-up if no compass heading is available), and the outer compass ring glows slight green. Manual pan and rotation are locked out while Locked (pinch-to-zoom remains centered on your icon) — double-tap anywhere on the map to Unlock first. While Unlocked, you can freely pan, zoom, and rotate while the compass locks to the map's bearing (in True or Magnetic North) and the outer compass ring turns slight red; double-tap again to snap back centered on the rucker. The map always faces the exact True or Magnetic value shown on the compass graphic.")
                BulletLine("Fox / Rucker Halo Status: A Green halo means the map is Locked (heading-up & compass-coordinated; pan/rotate guarded); a Red halo means the map is Unlocked for free exploration (compass locked to map bearing).")
                BulletLine("Gesture Navigation: On scrolled card views and the Watch map, use 2 fingers to pan, pinch-to-zoom, and twist-rotate (after double-tapping to unlock in live mode) so single-finger swipes keep scrolling/paging smoothly. Inside the Phone Full-Screen Map, single-finger panning, pinch-to-zoom, and 2-finger rotation work naturally once unlocked.")
                BulletLine("Map Style & Heatmap: Switch between Satellite and Topographic views directly on the map overlay. Route lines render as a continuous thermal speed heatmap (blue = slow climbs, cyan/green = steady tempo, amber = brisk pace, red-orange = fastest surges).")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Watch Glanceable Power HUD, Controls & Perimeter Compass")
                BulletLine("Screen 1 — Glanceable Power HUD (Active Ruck): Opens first whenever a ruck starts, placing the most essential metrics in large high-contrast type beneath an animated 5-zone Top-Arc Power Meter along the top bezel (or a top Half-Rounded-Rectangle Power Arch on Apple Watch) showing live Pandolf metabolic power in Horsepower (hp) or Watts (W), Hero Elapsed Time, Distance & Current Pace, Avg Pace, and strictly HR-gated ♥ BPM. Pause/Resume and STOP controls live exclusively on Screen 1 while rucking to keep the other screens uncluttered and safe from accidental taps.")
                BulletLine("Double-Tap Ruck Time for Local Clock (10s): Double-tap the elapsed ruck time on Screen 1 or Screen 2 to peek at the current local time for 10 seconds before it automatically switches back to elapsed ruck time (double-tap again to return immediately).")
                BulletLine("Active Watch Compass (Screens 2 & 3): The rotating outer bezel around the Full Telemetry Data HUD and Live Map displays live heading degrees, a fixed 12 o'clock lubber pointer, and enlarged upright N / E / S / W cardinal letters (with N largest). Both the N letter and North arrow stay bright green in every theme — including Red Night Vision — for instant orientation. On the Live Map, the outer ring tints slight green when locked heading-up to your compass and slight red when unlocked to match the map direction, with a one-tap TRUE / MAG switch beside SAT | TOPO.")
                BulletLine("Physical Watch Buttons (standard Home/Back/Wallet behavior stays intact outside workouts): tap the center/Quick button to start a ruck; during a ruck, short-press the lower button to Pause/Resume and long-press (0.65s) to Stop & Save.")
                BulletLine("Swipe vertically on the active watch screen to move across all 3 live pages: Screen 1 (Glanceable Power HUD + Pause/STOP), Screen 2 (Full Telemetry Data HUD + Perimeter Compass), and Screen 3 (Full-Screen Live Map — double-tap anywhere on the map to lock/unlock camera follow).")
                BulletLine("Tap the Fox + Settings Cog icon on the watch start page to edit profiles, height/weight biometrics, units, auto-pause, night mode, and map style. Finished watch workouts and profile changes sync automatically to your phone via the Wear Data Layer (or tap ⌚ Sync Rucks from Watch on the Main Screen).")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Progression Analytics & Interactive 3×4 Metric Matrix")
                BulletLine("Available on both the Main Screen and Workout Data View. Switch between Weekly (7d), Monthly (30d), Yearly (365d), and All-Time windows using the 4-way selector.")
                BulletLine("All active workout metrics (Distance, Elev Gain, Energy, Avg MET, Pack Load, Avg HR, Steps, Cadence, and strictly HR-gated VO2 Max) and body-composition metrics (Weight, Body Fat %, Muscle %) are plotted together as continuous color-coded lines scaled 0–100% against each metric's period peak.")
                BulletLine("Inspect a Single Ruck: Tap or drag horizontally across the Relative Metrics graph to snap the vertical cursor to any ruck. Matching points highlight on every visible curve and the compact 3×4 button matrix below (with Steps, Cadence, and VO2 Max in Row 3) switches from period totals/averages to that individual ruck's exact numbers (showing paired weigh-ins within ±48h, No HR for non-HR rucks, or -- when unavailable). Tap the same ruck again or tap Period Sum ✕ to return to period summaries.")
                BulletLine("Toggle Curves: Tap any button in the 3×4 metric matrix to show or hide its line on the graph.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Health Connect, Overlap-Free Steps & Resting HR")
                BulletLine("Open Settings (⚙️) → Health Connect to grant read/write permissions for workouts, GPS routes, steps/cadence, vitals, and body metrics.")
                BulletLine("Import Stats & RHR pulls Height, Weight, Body Fat %, Lean Body Mass (converted to Muscle Mass %), and Resting Heart Rate from Health Connect, updates your active profile biometrics, and syncs them automatically to your Wear OS watch.")
                BulletLine("Send Rucks & Automatic Overlap Union (Samsung Health Compatible): Exports complete sessions — ExerciseSession (Hiking off-road / Walking paved), GPS ExerciseRoute, ExerciseLaps (splits), Distance, ElevationGained, Speed, Pandolf Power (Watts), cleanly split Total & Active Calories (so resting BMR is never double-counted), overlap-free Steps & StepsCadence, plus strictly HR-gated HeartRate and VO2 Max. When a ruck includes pauses, trailing dead pause time is trimmed and every interval/series record is sliced cleanly across active segments only (with active/paused totals noted in the session summary and no conflicting PAUSE segment metadata) so both Health Connect and Samsung Health import paused rucks reliably. When Phone and Watch record overlapping rucks simultaneously, Der Fuchs automatically exports a single deduplicated union (keeping the better Average GPS FOM track — or most valid GPS samples on legacy logs — stitching real Watch HR/steps, and deleting absorbed duplicate IDs) while keeping both original workouts separate in your local history.")
                BulletLine("Approval Guardrails & Sync Badges: Every real workout card (History & Workout Details) displays a clickable Health Connect badge (✓ HC, ✓ HC ⊕ merged, ⚠ HC Conflict, ⏸ HC Short, or ○ Not Sent). Unusually short rucks (< 2 min or < 100 m) and overlapping rucks with conflicting Pack Weight (> 0.25 kg diff) or Terrain are held back until you review, rectify Pack Weight/Terrain, and approve sending.")
                BulletLine("Overlap-Free Steps & Cadence: Before writing Steps or StepsCadence, Der Fuchs checks existing Health Connect step/cadence records across your workout window (e.g., Samsung Health or Wear OS pedometer) and subtracts every occupied interval so steps and cadence are never double-counted.")
                BulletLine("Use Log Body Stats in Settings to record manual Weight, Height, Body Fat %, and Muscle Mass % check-ins at any time, with an option to write them back to Health Connect.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Workout Data View, Maps & Fox Time Scrubber")
                BulletLine("Tap 📊 Workout Data View on the Main Screen to open your history. Workouts that have been merged (either automatically on Health Connect export or manually via ⊕ Merge with Another) appear as stacked cards with an ⊕ N Merged ▾ badge so you can distinguish them at a glance from unmerged flat cards. Tap any stacked card to expand all workouts in that merged group (with GPS FOM / HR / Union role tags), tap any individual card to open its full analysis, or long-hold to delete or merge.")
                BulletLine("Toggle between Satellite and Topographic maps directly on the map overlay. The Map tile, Elevation Profile, Cadence Profile, and (when recorded) Heart Rate Profile all carry compact in-tile headers and share the same continuous thermal speed heatmap so all four fit together on one screen.")
                BulletLine("Drag the floating Route Time Scrubber at the bottom or press ▶ Play to move the Fox marker simultaneously along the map track, Elevation, Cadence, and Heart Rate charts while inspecting instantaneous Pace, Distance, Elevation, Cadence, and HR.")
                BulletLine("Sliding Timeframe Box: Drag the left or right grip handles on the timeframe bar directly below the time slider to trim into any portion of a ruck, or drag the center of the box to slide that exact timeframe along the workout. External color-matched scales flank the bar — a cumulative Distance Progress Bar with labeled milestones in your selected units (e.g., 1mi, 2mi / 1km, 2km) along the top and an elapsed Time Scale with labeled reference ticks (e.g., 10m, 20m, 30m) along the bottom — so labels stay unobstructed even while dragging handles. The bar itself displays the active timeframe and ground distance (e.g., 12:00–28:00 • 0.87 mi), zooms the Elevation, Cadence, and Heart Rate profiles into that window, and highlights the active route segment in full speed-heatmap color over a dimmed ghosted full route on the map. Tap the static ↺ reset button on the right (highlighted whenever cropped) or double-tap the bar to snap back to the full workout.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Profiles, Gender, Birth Date, Resting HR, Corrected MET & Full Backup")
                BulletLine("Open Settings (⚙️) to create named profiles with custom units, optional Gender (Not Set, Male, Female, Other), height/weight biometrics, an optional Birth Date (type YYYY-MM-DD or tap 📅 Pick), optional Resting Heart Rate (auto-synced from Health Connect or entered manually), optional Corrected MET calibration, and 4 pack weight presets synced across phone & watch.")
                BulletLine("Optional Gender, Birth Date, and Resting HR automatically calibrate Tanaka HRmax, Karvonen Heart Rate Reserve (%HRR) training zones, gender-aware Keytel HR energy, Recovery Time, and sex- & age-stratified VO2 Max feedback on both new and past HR workouts (defaults to age 30 / 60 bpm RHR / general adult norms if left blank).")
                BulletLine("Enabling Use Corrected MET replaces the fixed 3.5 mL/kg/min 1-MET assumption with your individualized Resting Metabolic Rate (RMR) derived from gender, age, height, weight, and latest body composition across all live and post-workout MET, Pandolf, Progression, and VO2 Max calculations.")
                BulletLine("Choose System, Light, Dark, or Red Night Vision mode for low-light field visibility.")
                BulletLine("Load or clear the built-in 1.5-year sample dataset (38 mixed HR and phone-only rucks — including 3 overlapping Phone+Watch test pairs right at the front covering an already-merged stack, a clean unmerged overlap, and a pack/terrain conflict pair — plus 35 trending Weight, Body Fat %, and Muscle Mass % check-ins) from the Main Screen or Settings to explore analytics safely without affecting real logs.")
                BulletLine("Use Export All CSV, Save Backup (.json), or Share / Restore in Settings to save spreadsheet summaries or complete lossless backups directly into Downloads/DerFuchsGewaltmarsch/.")
            }

            // Section 2: Calorie Calculation Models
            AboutSectionCard(title = "2. CALORIE (KCAL) CALCULATION MODELS") {
                Text(
                    text = "This tool computes energy expenditure using two distinct scientific models because loaded marching stresses both biomechanics (load + terrain) and cardiovascular physiology (heart rate). You can compare both whenever HR data is available.",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(10.dp))

                SubSectionHeading("A. Pandolf Biomechanical Equation (Primary Model)")
                Text(
                    text = "Developed by the U.S. Army Research Institute of Environmental Medicine (USARIEM) specifically for load carriage. Always available — works with or without a heart-rate monitor.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FormulaBox(
                    "M (W) = 1.5·W + 2.0·(W + L)·(L / W)²\n" +
                        "        + η·(W + L)·(1.5·V² + 0.35·V·G)\n" +
                        "kcal  = (M × Δt_sec) / 4184",
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Where W = body weight (kg), L = pack weight (kg), V = speed (m/s), G = uphill grade (%, clamped ≥ 0), and η = Soule-Goldman terrain coefficient. Standing cost (V ≈ 0) still includes load-bearing posture penalty (L/W)².",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(modifier = Modifier.height(10.dp))
                SubSectionHeading("Terrain Drag Coefficients (η)")
                Spacer(modifier = Modifier.height(4.dp))
                TerrainCoefficientsTable()

                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                SubSectionHeading("B. Keytel Heart-Rate Equation (HR Energy)")
                Text(
                    text = "Estimates physiological energy expenditure directly from heart rate. Only active on Wear OS or when the phone is connected & synced to an external BLE HR monitor (requires HR > 40 bpm).",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FormulaBox(
                    "Male (kJ/min):\n" +
                        "  -55.0969 + 0.6309·HR + 0.1988·W + 0.2017·Age\n" +
                        "Female (kJ/min):\n" +
                        "  -20.4022 + 0.4472·HR - 0.1263·W + 0.0740·Age\n" +
                        "kcal/min = max(0, kJ/min / 4.184)",
                )

                Spacer(modifier = Modifier.height(10.dp))
                SubSectionHeading("Why Pandolf & Keytel Differ")
                BulletLine("Heat, humidity, dehydration, caffeine, or late-march cardiac drift elevate HR, making Keytel read higher than Pandolf.")
                BulletLine("Steep descents (where Pandolf clamps grade G ≥ 0) or eccentric braking under heavy loads can raise HR effort relative to Pandolf.")
                BulletLine("Well-conditioned ruckers with lower submaximal HR may see Pandolf slightly higher than Keytel because mechanical work stays fixed for a given mass, speed, and climb.")
                BulletLine("Without an HR monitor on the phone, Keytel HR Energy is strictly disabled (0 kcal) and Pandolf provides the complete energy estimate.")
            }

            // Section 3: Workout & Physiological Calculations
            AboutSectionCard(title = "3. WORKOUT & PHYSIOLOGY CALCULATIONS") {
                SubSectionHeading("METs & Corrected MET (Gender, Age & Body Composition)")
                Text(
                    text = "Standard 1 MET assumes a fixed resting metabolic rate (RMR) of 3.50 mL O2/kg/min (1.0 kcal/kg/hr ≈ 1.1622 W/kg). When Use Corrected MET is enabled for your profile, Der Fuchs applies Byrne et al. (2005) / Kozey et al. (2010) Corrected MET by predicting your personal BMR with Müller et al. (2004) when Body Fat % or Lean/Muscle Mass % is available — or Mifflin-St Jeor (1990) from Gender, Age, Height, and Weight otherwise — and propagates it through Pandolf standing baseline, live & average MET, Progression, and VO2 Max.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FormulaBox(
                    "Standard:  1 MET = 1.00 kcal/kg/hr = 3.50 mL/kg/min = 1.1622 W/kg\n" +
                        "Müller (with BF%/Lean%): REE(MJ) = 0.05192·FFM + 0.04036·FM\n" +
                        "                         + 0.869·Sex − 0.01181·Age + 2.992\n" +
                        "Mifflin-St Jeor (fallback): BMR = 10·W + 6.25·H − 5·Age + s\n" +
                        "                         (s = +5 M, −161 F, −78 neutral)\n" +
                        "RMR_indiv  = BMR / (24 · W)  kcal/kg/hr\n" +
                        "Corr. MET  = M (W) / (W · 1.1622 · RMR_indiv)\n" +
                        "Avg cMET   = Total Pandolf kcal / (W · Hours · RMR_indiv)",
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Pace, Steps, Cadence, Splits, Auto-Pause & Elevation Gain")
                BulletLine("Steps, Cadence & Stride (Phone & Watch): Hardware step counter/detector tracks pause-safe step counts, 15-second rolling cadence gently smoothed with a 3.5 s EMA (and triangular chart smoothing on the Cadence Profile) to tame hardware batch jitter, and average stride length (distance ÷ steps) during active marching without counting paused steps.")
                BulletLine("Current Pace & Speed Smoothing: derived from GPS speed gently smoothed with a 3.5 s EMA to damp 1 Hz GPS jitter while staying responsive (1609.344 / V for min/mi; 1000 / V for min/km). Average Pace = active elapsed time / total distance.")
                BulletLine("Target Pace Alerts: triggers haptic vibration when current pace drifts beyond Target Pace ± 60 seconds (rate-limited to every 30s).")
                BulletLine("Auto-Pause, Auto-Resume & Clean Track Termination (ON by default, configurable in Settings): Auto-pauses if your last 30-second rolling average speed drops below 0.35 m/s (~0.78 mph) or if valid GPS fixes stop for over 45 seconds. Resumes automatically when fresh GPS returns and either your last 5-second rolling average speed is ≥ 0.55 m/s (~1.23 mph) or the last 2 consecutive ticks are ≥ 0.85 m/s (~1.90 mph). Manual Pause always waits until you tap Resume. Whenever paused (manual or auto), GPS distance, elevation gain, step/cadence, calorie, and track recording stops immediately; resuming — even at a different location — begins a new disjoint route segment with 0.0 m straight-line bridge distance and no straight line drawn across the pause on maps or GPX/KML exports.")
                BulletLine("Elevation, Experimental Open-Source DTED/DEM Terrain Slope (Phones Only) & Fast Power Meter: Elevation uses EMA-smoothed barometric pressure 44330 × (1 − (P / 1013.25)^0.1903) with a 2.0 m hysteresis threshold (falling back to smoothed GPS altitude with 4.0 m hysteresis on devices without a barometer), gently calibrating displayed barometric MSL altitude to open-source DEM ground elevation when DEM mode is enabled without disturbing relative climb gain or sensor grade. By default, DEM Terrain Slope is OFF (Experimental) and power uses the distance-windowed barometer/GPS GradeEstimator (~20 m span, 5 s EMA). On Android Phone and iPhone, you can opt in or switch live via Settings → Terrain DEM Slope (DTED) or by tapping the BARO/GPS/DEM badge directly on the active Power Meter card to pre-cache open-source AWS/Mapzen Terrarium RGB elevation tiles (USGS 3DEP 1–10 m & SRTM/DTED-1 30 m) for faster directional slope response (1.2 s EMA, paired with a 1.5 s Power Meter response), smoothly crossfading BARO ↔ DEM handoffs and falling back automatically when offline or crossing bridges/overpasses. Note: DEM mode is not implemented on Wear OS or Apple Watch at this time (watches use barometer/GPS slope estimation). Cumulative Pandolf calories always integrate unbiased tick-by-tick wattage.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Estimated VO2 Max & RHR/Age/Gender-Calibrated Feedback (Requires HR Data)")
                Text(
                    text = "Combines Pandolf load/terrain MET demand (standard or Corrected MET) with submaximal Heart Rate Reserve (%HRR ≈ %VO2R, Swain & Leutholtz / ACSM), Tanaka age-predicted HRmax, and your Resting Heart Rate (Health Connect or manual). When a real Resting HR is set, HR training zones switch automatically to Karvonen %HRR (more accurate than raw %HRmax) and Recovery Time scales by HRR strain. Hidden whenever a workout has no HR data.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FormulaBox(
                    "HRmax       = 208 − 0.7 × Age  (default Age = 30 if Birth Date unset)\n" +
                        "Rest VO2    = 3.5 × RMR_indiv  (3.50 mL/kg/min when standard)\n" +
                        "Working VO2 = Avg MET × Rest VO2\n" +
                        "%HRR        = clamp((AvgHR − RestHR) / (HRmax − RestHR), 0.25..1.0)\n" +
                        "VO2 Max     = Rest VO2 + (Working VO2 − Rest VO2) / %HRR  [20..85]\n" +
                        "Karvonen HRR Zones (with RHR): Z1 <50% • Z2 50–60% • Z3 60–70% • Z4 70–85% • Z5 ≥85% HRR",
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "ACSM/Cooper VO2 Max Norms (Good / Excellent / Superior, mL/kg/min): Male/General: <30: 42/48/55 • 30–39: 41/46/53 • 40–49: 39/44/50 • 50–59: 36/41/47 • 60+: 33/38/44. Female: <30: 36/42/49 • 30–39: 34/40/46 • 40–49: 32/38/44 • 50–59: 30/35/41 • 60+: 27/32/37. Requires ≥60s duration, ≥50m distance, Avg MET > 1.5, and Avg HR > RestHR + 15.",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Body Composition & Relative Progression Scaling")
                Text(
                    text = "Health Connect stores lean mass in kilograms (LeanBodyMassRecord) rather than as a percentage. Der Fuchs merges measurements recorded within 15 minutes into a unified weigh-in and derives Muscle Mass % against same-session or nearest body weight (within 7 days, falling back to profile weight).",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(6.dp))
                FormulaBox(
                    "Muscle Mass %   = clamp((LeanBodyMass_kg / Weight_kg) × 100, 0..100)\n" +
                        "Lean Mass Write = Weight_kg × (MuscleMass_% / 100)\n" +
                        "Relative Y (%)  = clamp(RawValue / PeriodPeakValue, 0..1)",
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "When selecting a single ruck on the Relative Metrics chart, the nearest Weight, Body Fat %, and Muscle Mass % readings within ±48 hours are paired and highlighted alongside that ruck.",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Post-Workout Sweat Loss, Rehydration & Recovery")
                FormulaBox(
                    "Sweat Rate (L/hr) = 0.30 + 0.0008·AvgWatts + 0.005·Pack_kg\n" +
                        "Rehydration Goal  = 1.25 × Sweat Loss (water + electrolytes)\n" +
                        "Recovery (hours)  = clamp(Hours × (1 + L/W) × HR_Ratio^1.8 × 14, 4..72)",
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "When recorded without an HR monitor, Recovery Time automatically substitutes a neutral 0.65 intensity ratio so duration and pack load still drive recovery guidance.",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Section 4: Data Formats, Health Connect & Units
            AboutSectionCard(title = "4. EXPORT FORMATS, HEALTH CONNECT & UNITS") {
                BulletLine("Direct Downloads Folder: GPX, KML, single-workout CSV, Export All CSV, and Full Backups (.json) save directly into Downloads/DerFuchsGewaltmarsch/ with a 1-tap Share button right after saving.")
                BulletLine("Health Connect Sync: Exports ExerciseSession (with GPS ExerciseRoute and ExerciseLaps), active-segment sliced Distance, ElevationGained, Speed, Pandolf Power (Watts), Total & Active Calories (resting RMR separated), overlap-free Steps & StepsCadence, plus strictly HR-gated HeartRate and VO2 Max (formatted cleanly across pauses for Samsung Health compatibility); imports Height, Weight, BodyFat, LeanBodyMass, and RestingHeartRate.")
                BulletLine("GPX / KML: standard GPS route tracks (latitude, longitude, elevation, timestamps) split into separate track segments (<trkseg> in GPX, <MultiGeometry> in KML) across pauses so mapping tools and third-party fitness importers never draw straight bridge lines.")
                BulletLine("CSV: single-workout spreadsheet with metadata header (pack weight, body weight, terrain, VO2 Max) and configurable thinning interval, plus Export All CSV in Settings for a combined spreadsheet of every recorded ruck.")
                BulletLine("Full Backup (.json): lossless versioned archive containing every workout (all samples & splits), all body-composition check-ins, all custom profiles, biometrics, pack presets, night mode, and map preferences.")
                BulletLine("Canonical Conversions: 1 mi = 1609.344 m • 1 kg = 2.20462 lb • 1 m = 3.28084 ft • 1 kcal = 4.184 kJ • 1 fl oz = 29.5735 mL.")
            }

            // Section 5: Power Saver & GPS Tracking Recommendations
            AboutSectionCard(title = "5. POWER SAVER & TRACKING RECOMMENDATIONS") {
                SubSectionHeading("Power Saver Mode Disclaimer")
                Text(
                    text = "For best functionality and reliable, uninterrupted GPS tracking, it is recommended that Power Saver / Battery Saver mode be turned off while recording a ruck on your phone. Android and device manufacturers may throttle or disable GPS hardware when the screen turns off while Power Saver mode is enabled.",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                BulletLine("Battery Usage: Set Der Fuchs to Unrestricted battery usage for best background reliability.")
                BulletLine("Location Access: GPS is only ever requested while an active ruck is warming up, recording, or auto-paused waiting for movement—never when idle or manually paused.")
            }

            // Section 6: Legal Software Agreement, Privacy Policy & Safety Disclaimers
            AboutSectionCard(title = "6. LEGAL AGREEMENT, PRIVACY & SAFETY DISCLAIMERS") {
                BulletLine("Not a Medical Device: Pandolf power/calories, Keytel HR energy, Corrected MET, heart rate zones, VO2 Max, and recovery estimates are informational fitness approximations only.")
                BulletLine("Load-Carriage & Outdoor Safety: Weighted rucking carries inherent musculoskeletal and cardiovascular risks (especially above 1/3 body weight). GPS, digital compass, maps, and DEM terrain tiles are not primary life-safety navigation tools.")
                BulletLine("On-Device Privacy: No accounts, ads, or developer cloud servers. Review the full End-User Software License Agreement (EULA), Privacy Policy, Safety Disclaimer, and Open-Source/Data Attributions below.")
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onOpenLegal(LegalDocumentId.SAFETY_DISCLAIMER) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Safety Disclaimer", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { onOpenLegal(LegalDocumentId.TERMS_OF_USE) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("License (EULA)", fontSize = 11.sp)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onOpenLegal(LegalDocumentId.PRIVACY_POLICY) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Privacy Policy", fontSize = 11.sp)
                    }
                    OutlinedButton(
                        onClick = { onOpenLegal(LegalDocumentId.THIRD_PARTY_ATTRIBUTIONS) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Open Licenses", fontSize = 11.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(96.dp))
        }
    }
}

@Composable
private fun AboutSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun SubSectionHeading(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(4.dp))
}

@Composable
private fun BulletLine(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "• ",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = text,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FormulaBox(formula: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = formula,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TerrainCoefficientsTable() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Surface", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text("Factor (η)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
        TerrainType.entries.forEach { terrain ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = terrain.displayName,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = String.format(Locale.US, "%.1fx", terrain.pandolfFactor),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
