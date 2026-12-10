package com.example.derfuchsgevaltmarsch.ui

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
import com.example.derfuchsgevaltmarsch.core.models.TerrainType
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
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
                        text = "DER FUCHS GEVALTMARSCH",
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

            // Section 1: How to Operate
            AboutSectionCard(title = "1. HOW TO OPERATE") {
                SubSectionHeading("Recording a Ruck on Phone")
                BulletLine("Tap ▶ Record a Ruck on Phone on the Main Screen.")
                BulletLine("Select Pack Weight using the 4 custom presets or fine-tune in 1 lb / 1 kg steps, set Target Pace (±15s), and choose the Terrain Surface.")
                BulletLine("External BLE HR Monitor (Optional): Tap Scan BLE HR Monitor to pair any standard Bluetooth Low Energy heart-rate strap or armband (Heart Rate Service 0x180D / 0x2A37). If no external monitor is connected & synced, all HR-dependent features (BPM, Keytel HR Energy, HR graph, and VO2 Max) stay hidden and phone recording runs purely on GPS, barometer/altitude, and Pandolf load physics.")
                BulletLine("Tap ▶ Start Phone Ruck. During the march you can switch between Satellite and Topographic maps, Pause/Resume, or Stop & Save (with confirmation).")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Recording on Wear OS Watch")
                BulletLine("Tap the Fox + Settings Cog icon on the watch start page to edit profiles, height/weight biometrics, units, night mode, and map style.")
                BulletLine("Physical Watch Buttons (Samsung standard Home/Back/Wallet behavior stays intact outside workouts): tap the center/Quick button to start a ruck; during a ruck, short-press the lower button to Pause/Resume and long-press (0.65s) to Stop & Save.")
                BulletLine("Finished watch workouts and profile edits sync automatically with the phone app via the Wear Data Layer.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Progression Analytics & Interactive Relative Metrics Graph")
                BulletLine("Available on both the Main Screen and Workout Data View. Switch between Weekly (7d), Monthly (30d), Yearly (365d), and All-Time windows using the 4-way selector.")
                BulletLine("All active workout metrics (Distance, Elev Gain, Energy, Avg MET, Pack Load, Avg HR) and body-composition metrics (Weight, Body Fat %, Muscle %) are plotted together as continuous color-coded lines scaled 0–100% against each metric's period peak.")
                BulletLine("Inspect a Single Ruck: Tap or drag horizontally across the Relative Metrics graph to snap the vertical cursor to any ruck. Matching points highlight on every visible curve and the 3×3 button matrix below switches from period totals/averages to that individual ruck's exact numbers (showing paired weigh-ins within ±48h, No HR for non-HR rucks, or -- when unavailable). Tap the same ruck again or tap Period Sum ✕ to return to period summaries.")
                BulletLine("Toggle Curves: Tap any button in the 3×3 metric matrix to show or hide its line on the graph.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Health Connect & Body Composition Tracking")
                BulletLine("Open Settings (⚙️) → Health Connect to grant read/write permissions for workouts and body metrics.")
                BulletLine("Import Body Stats pulls Height, Weight, Body Fat %, and Lean Body Mass (converted to Muscle Mass %) from Health Connect, updates your active profile biometrics, and syncs them to your Wear OS watch.")
                BulletLine("Send Rucks exports recorded workouts (exercise session, distance, elevation gained, active calories, and heart rate only when recorded) using deterministic IDs so re-syncing never creates duplicates. Enable Auto-Send Completed Rucks for automatic exports after every march.")
                BulletLine("Use Log Body Stats in Settings to record manual Weight, Height, Body Fat %, and Muscle Mass % check-ins at any time, with an option to write them back to Health Connect.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Workout Data View, Maps & Fox Time Scrubber")
                BulletLine("Tap 📊 Workout Data View on the Main Screen to open your history and select any workout for full analysis.")
                BulletLine("Toggle between Satellite and Topographic maps directly on the map overlay. Track segments, the Elevation Profile, and the Heart Rate Profile all share the same thermal speed heatmap (blue = slower climbs, cyan/green = steady tempo, amber = brisk pace, red-orange = fastest surges).")
                BulletLine("Drag the Route Time Scrubber or press ▶ Play to move the Fox marker simultaneously along the map track, elevation profile, and (when recorded) heart-rate chart while viewing live Speed, Distance, Elevation, and HR.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Profiles, Gender, Birth Date, Corrected MET & Full Backup")
                BulletLine("Open Settings (⚙️) to create named profiles with custom units, optional Gender (Not Set, Male, Female, Other), height/weight biometrics, an optional Birth Date (type YYYY-MM-DD or tap 📅 Pick), optional Corrected MET calibration, and 4 pack weight presets synced across phone & watch.")
                BulletLine("Optional Gender & Birth Date automatically calibrate Tanaka HRmax, Heart Rate training zones, gender-aware Keytel HR energy, Recovery Time, and sex- & age-stratified VO2 Max feedback on both new and past HR workouts (defaults to age 30 / general adult norms if left blank).")
                BulletLine("Enabling Use Corrected MET replaces the fixed 3.5 mL/kg/min 1-MET assumption with your individualized Resting Metabolic Rate (RMR) derived from gender, age, height, weight, and latest body composition across all live and post-workout MET, Pandolf, Progression, and VO2 Max calculations.")
                BulletLine("Choose System, Light, Dark, or Red Night Vision mode for low-light field visibility.")
                BulletLine("Load or clear the built-in 1.5-year sample dataset (35 mixed HR and phone-only non-HR rucks plus 35 trending Weight, Body Fat %, and Muscle Mass % check-ins) from the Main Screen or Settings to explore analytics safely without affecting real logs.")
                BulletLine("Use Save Backup (.json) or Share / Transfer in Settings to back up all workouts, GPS tracks, body-composition history, profiles, gender, birth date, Corrected MET settings, and preferences into one file.")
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

                SubSectionHeading("Pace, Splits, Auto-Pause & Elevation Gain")
                BulletLine("Current Pace: derived from instantaneous GPS speed (1609.344 / V for min/mi; 1000 / V for min/km). Average Pace = active elapsed time / total distance.")
                BulletLine("Target Pace Alerts: triggers haptic vibration when current pace drifts beyond Target Pace ± 60 seconds (rate-limited to every 30s).")
                BulletLine("Auto-Pause & Auto-Resume (ON by default, configurable in Settings): when enabled, a ruck is only auto-paused if location data stops or rucking speed drops below ~0.8 mph (0.35 m/s) for over 45 seconds, and resumes automatically once you begin rucking again.")
                BulletLine("Elevation: uses EMA-smoothed barometric pressure 44330 × (1 − (P / 1013.25)^0.1903) with a 2.0 m hysteresis threshold; phones without a barometer fall back to smoothed GPS altitude with a 4.0 m hysteresis threshold and source-switch re-baselining.")

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                SubSectionHeading("Estimated VO2 Max & Age/Gender-Calibrated Feedback (Requires HR Data)")
                Text(
                    text = "Combines Pandolf load/terrain MET demand (standard or Corrected MET) with submaximal Heart Rate Reserve (%HRR ≈ %VO2R, Swain & Leutholtz / ACSM) and Tanaka age-predicted HRmax. Optional Gender and Birth Date personalize HRmax, HR zones, Keytel HR kcal, and ACSM/Cooper VO2 Max tier thresholds. Hidden whenever a workout has no HR data.",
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
                        "HR Zones    = Z1 <60% • Z2 60–70% • Z3 70–80% • Z4 80–90% • Z5 ≥90% HRmax",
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
                BulletLine("Health Connect Sync: Exports ExerciseSession, Distance, ElevationGained, ActiveCaloriesBurned, and conditional HeartRate records (omitted when no HR monitor was used); imports and writes Height, Weight, BodyFat, and LeanBodyMass records.")
                BulletLine("GPX / KML: standard GPS route tracks (latitude, longitude, elevation, timestamps) for mapping tools and third-party fitness importers.")
                BulletLine("CSV: single-workout spreadsheet with metadata header (pack weight, body weight, terrain, VO2 Max) and configurable thinning interval.")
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

            Spacer(modifier = Modifier.height(8.dp))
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
