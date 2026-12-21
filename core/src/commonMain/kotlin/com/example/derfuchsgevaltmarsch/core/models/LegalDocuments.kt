package com.example.derfuchsgevaltmarsch.core.models

/**
 * Identifiers for the four in-app legal, safety, privacy, and attribution documents
 * shared identically across Android, Wear OS, iOS, and watchOS.
 */
enum class LegalDocumentId(
    val shortTabLabel: String,
    val fullTitle: String,
) {
    SAFETY_DISCLAIMER(
        shortTabLabel = "Safety",
        fullTitle = "Health, Fitness & Navigation Safety Disclaimer",
    ),
    TERMS_OF_USE(
        shortTabLabel = "License (EULA)",
        fullTitle = "Software License Agreement & Terms of Use",
    ),
    PRIVACY_POLICY(
        shortTabLabel = "Privacy",
        fullTitle = "Privacy Policy & Health Data Notice",
    ),
    THIRD_PARTY_ATTRIBUTIONS(
        shortTabLabel = "Licenses",
        fullTitle = "Open-Source & Data Attributions",
    ),
}

data class LegalSection(
    val heading: String,
    val body: String,
)

data class LegalDocument(
    val id: LegalDocumentId,
    val title: String,
    val subtitle: String,
    val version: String,
    val sections: List<LegalSection>,
)

/**
 * Canonical legal software agreement (EULA), health/load-carriage/navigation safety disclaimer,
 * on-device privacy notice, and third-party open-source/data attributions shared by all platforms.
 */
object LegalDocuments {
    const val CURRENT_AGREEMENT_VERSION: Int = 1
    const val CURRENT_AGREEMENT_LABEL: String = "v1.0"

    /**
     * Concise high-visibility acknowledgments displayed on the first-launch legal gate
     * alongside direct access to the complete legal documents.
     */
    val keyAcknowledgments: List<String> = listOf(
        "Not a Medical Device: Metabolic power (Pandolf), calories, Keytel HR energy, Corrected MET, heart rate zones, VO2 Max, and recovery insights are fitness estimates only — never for medical diagnosis or treatment.",
        "Weighted Rucking Risks: Carrying pack weight increases musculoskeletal and cardiovascular strain, especially above 1/3 of body weight. Consult a qualified physician before strenuous weighted training and assume full responsibility for your load and pace.",
        "Not a Primary Navigation Tool: GPS, digital compass, barometer, map imagery, and DEM terrain slope can drift, lose signal, or be outdated. Always carry independent map, compass, and safety gear outdoors.",
        "Privacy-First On-Device Storage: Workouts, routes, and biometrics remain locally on your device with zero accounts, ads, or developer cloud servers. Optional Health Connect / Apple Health sync and map/DEM tile downloads are under your control.",
        "Software License (AS IS): Licensed for personal, non-commercial use on an \"AS IS\" and \"AS AVAILABLE\" basis without warranty, subject to the Software License Agreement (EULA).",
    )

    val safetyDisclaimer: LegalDocument = LegalDocument(
        id = LegalDocumentId.SAFETY_DISCLAIMER,
        title = "Health, Fitness & Navigation Safety Disclaimer",
        subtitle = "Required safety disclosures for weighted load-carriage training and outdoor GPS telemetry",
        version = CURRENT_AGREEMENT_LABEL,
        sections = listOf(
            LegalSection(
                heading = "1. Not a Medical Device — Fitness Estimates Only",
                body = "Der Fuchs Gevaltmarsch is a general fitness and load-carriage telemetry application. It is NOT a medical device and has not been evaluated, cleared, or approved by the FDA, EMA, or any medical regulatory authority.\n\n" +
                    "All metrics — including Pandolf metabolic power (W / hp) and calories, Keytel heart rate energy, Corrected MET, VO2 Max, heart rate zones, recovery time, and body composition trends — are mathematical estimates based on published exercise-science models and consumer device sensors. Consumer optical wrist sensors and BLE straps can experience dropouts or motion artifacts and must never be used to detect or monitor medical conditions. Consult a physician before beginning weighted rucking or strenuous endurance exercise.",
            ),
            LegalSection(
                heading = "2. Heavy Load-Carriage (Rucking) Risks",
                body = "Carrying external load increases mechanical stress on feet, ankles, knees, hips, lumbar spine, shoulders, and the cardiovascular system. Loads exceeding one-third (1/3) of body weight substantially raise the risk of stress fractures, nerve compression, joint trauma, and heat illness.\n\n" +
                    "Although the app provides a Heavy Pack Safety Warning whenever selected pack weight exceeds 1/3 of your profile body weight, you remain solely responsible for choosing safe loads, footwear, hydration, pacing, and terrain appropriate for your conditioning. Stop immediately if you experience chest pain, dizziness, numbness, or sharp pain.",
            ),
            LegalSection(
                heading = "3. Outdoor Navigation, GPS, Compass & DEM Terrain Limits",
                body = "This app is NOT a primary life-safety or backcountry navigation instrument. Consumer GPS signals degrade under canopy, canyons, urban corridors, tunnels, severe weather, or power-saving modes. Magnetometers are easily disturbed by metal gear, pack frames, electronics, and power lines.\n\n" +
                    "Satellite/topographic maps and open-source Terrarium DEM elevation tiles may be outdated, lower-resolution, missing offline, or inaccurate on bridges, overpasses, switchbacks, and cliffs. Always carry independent navigation and emergency gear (paper map, magnetic compass, headlamp, water, weather layers, and communications) outdoors.",
            ),
            LegalSection(
                heading = "4. Situational Awareness, Red Night Vision & Pocket Lock",
                body = "Keep your eyes up around vehicle traffic, road crossings, drop-offs, and technical terrain. Red Night Vision reduces screen glare to help preserve night vision but lowers color contrast in bright light — always wear reflective gear and lights near roadways at night. Continuous GPS, maps, and screen-on Pocket Lock consume battery; verify battery reserves before long outings.",
            ),
            LegalSection(
                heading = "5. Voluntary Assumption of Risk",
                body = "By using Der Fuchs Gevaltmarsch, you acknowledge that outdoor weighted marching and endurance exercise involve inherent risks of injury, illness, property damage, or death, and you voluntarily assume full responsibility for your training decisions, route selection, and compliance with local trail and road laws.",
            ),
        ),
    )

    val termsOfUse: LegalDocument = LegalDocument(
        id = LegalDocumentId.TERMS_OF_USE,
        title = "Software License Agreement (EULA) & Terms of Use",
        subtitle = "End-User License Agreement governing use on Android, Wear OS, iOS, and watchOS",
        version = CURRENT_AGREEMENT_LABEL,
        sections = listOf(
            LegalSection(
                heading = "1. Acceptance & License Grant",
                body = "By installing or using Der Fuchs Gevaltmarsch (\"Software\"), you agree to this Software License Agreement, the Safety Disclaimer, and the Privacy Policy. Subject to your compliance, the Developer grants you a limited, non-exclusive, non-transferable, non-sublicensable, revocable license to use the Software solely for personal, non-commercial fitness use on supported Android, Wear OS, iOS, or watchOS devices you own or control, in accordance with applicable Google Play or Apple App Store usage rules.",
            ),
            LegalSection(
                heading = "2. Restrictions",
                body = "You may not copy, modify, reverse-engineer, decompile, disassemble, rent, lease, sell, redistribute, or sublicense the Software (except as permitted by applicable law or included open-source licenses), remove copyright/attribution notices, or use the Software in safety-critical, aviation, maritime, military-operations, or emergency-response environments where failure could cause death or severe injury.",
            ),
            LegalSection(
                heading = "3. No Warranty (\"AS IS\" and \"AS AVAILABLE\")",
                body = "TO THE MAXIMUM EXTENT PERMITTED BY APPLICABLE LAW, THE SOFTWARE IS PROVIDED \"AS IS\" AND \"AS AVAILABLE\" WITH ALL FAULTS AND WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING IMPLIED WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE, ACCURACY, OR NON-INFRINGEMENT. We do not guarantee uninterrupted GPS, barometer, heart rate, battery, watch-sync, or health-platform operation. Maintain independent backups of important workout records.",
            ),
            LegalSection(
                heading = "4. Limitation of Liability",
                body = "TO THE MAXIMUM EXTENT PERMITTED BY APPLICABLE LAW, THE DEVELOPER SHALL NOT BE LIABLE FOR ANY PERSONAL INJURY, BODILY HARM, DEATH, LOST DATA, BATTERY DRAIN, NAVIGATION ERROR, OR ANY INDIRECT, INCIDENTAL, SPECIAL, CONSEQUENTIAL, OR EXEMPLARY DAMAGES ARISING OUT OF OR RELATED TO USE OF THE SOFTWARE. Where liability cannot be excluded, total cumulative liability shall not exceed the greater of the amount you paid for the Software in the prior 12 months or fifty U.S. dollars ($50.00 USD).",
            ),
            LegalSection(
                heading = "5. Maintenance, Support & App Store Terms (Apple & Google)",
                body = "This Agreement is strictly between you and the Developer — not Apple Inc. or Google LLC. Neither Apple nor Google has any obligation to furnish maintenance, support, or warranty services for the Software. Developer is solely responsible for product claims, legal/privacy compliance, and third-party IP claims. For Apple App Store downloads, Apple and its subsidiaries are third-party beneficiaries of this Agreement with the right to enforce it against you upon acceptance.",
            ),
            LegalSection(
                heading = "6. Export Compliance & Termination",
                body = "You confirm that you are not located in an embargoed jurisdiction or listed on any prohibited-party list. This license terminates automatically if you breach these terms, upon which you must cease use and delete all copies of the Software.",
            ),
        ),
    )

    val privacyPolicy: LegalDocument = LegalDocument(
        id = LegalDocumentId.PRIVACY_POLICY,
        title = "Privacy Policy & Health Data Notice",
        subtitle = "On-device architecture, Health Connect / Apple Health compliance, and optional tile fetches",
        version = CURRENT_AGREEMENT_LABEL,
        sections = listOf(
            LegalSection(
                heading = "1. On-Device, Zero-Account Privacy",
                body = "Der Fuchs Gevaltmarsch requires no user account, collects no login credentials, contains no advertising or behavioral tracking SDKs, and operates no developer cloud servers. All profiles, biometrics, workouts, GPS tracks, and heart rate samples are stored locally on your device.",
            ),
            LegalSection(
                heading = "2. Sensors & Local Watch Sync",
                body = "Location (GPS) is accessed only while warming up or recording an active ruck. Barometer, compass, pedometer, and optional BLE/watch heart rate sensors are processed locally on-device. When paired with a Wear OS watch or Apple Watch, telemetry and settings transfer directly between your watch and phone using your platform's local watch connectivity channel.",
            ),
            LegalSection(
                heading = "3. Health Connect & Apple HealthKit Limited Use",
                body = "Sync with Android Health Connect and Apple Health (HealthKit) is completely optional and governed by your explicit OS permissions.\n\n" +
                    "• Health Connect (Android): Data received from Health Connect adheres strictly to Google's Health Connect Permissions Policy, including Limited Use requirements. We read biometrics, resting heart rate, health history (for progression charts), and existing step intervals (solely to prevent duplicate step counts), and write completed ruck sessions, routes, distance, elevation, calories, speed, power, overlap-free steps, and strictly HR-gated heart rate / VO2 Max.\n" +
                    "• Apple HealthKit (iOS / watchOS): HealthKit data is used exclusively to display fitness analytics and synchronize rucks. It is never used for advertising, marketing, or data mining, and is never sold or shared with third parties.",
            ),
            LegalSection(
                heading = "4. Optional Map & DEM Elevation Tile Requests",
                body = "When online, map views request visible map tiles (Apple MapKit on iOS/watchOS; raster map tiles on Android/Wear OS) and, when DEM Terrain Slope is enabled in Settings, open-source AWS/Mapzen Terrarium elevation tiles (z/x/y grid indices) cached locally on-device. No personal profile, account ID, or workout data is sent in these requests, though standard HTTPS server logs may temporarily observe your IP address and requested tile coordinates.",
            ),
            LegalSection(
                heading = "5. User Exports, OS Backups & Deletion",
                body = "GPX, KML, CSV, and JSON backup exports are generated locally only when you initiate them. Depending on your device settings, Android Auto Backup or Apple iCloud Backup may include app storage. You may delete individual rucks, revoke OS permissions, or uninstall the app at any time to permanently remove all local data.",
            ),
        ),
    )

    val thirdPartyAttributions: LegalDocument = LegalDocument(
        id = LegalDocumentId.THIRD_PARTY_ATTRIBUTIONS,
        title = "Open-Source & Data Attributions",
        subtitle = "Third-party libraries, open elevation datasets, and scientific references",
        version = CURRENT_AGREEMENT_LABEL,
        sections = listOf(
            LegalSection(
                heading = "1. Open Elevation & Mapping Data",
                body = "• AWS / Mapzen Terrain Tiles (Terrarium DEM): Public open-data elevation tiles hosted on the Registry of Open Data on AWS, incorporating public datasets from USGS 3DEP, NASA SRTM, GMTED2010, and NOAA ETOPO1.\n" +
                    "• Apple MapKit (iOS & watchOS): Map imagery and vector cartography provided by Apple Inc.\n" +
                    "• MapLibre Native (Android): Licensed under the BSD-2-Clause License.",
            ),
            LegalSection(
                heading = "2. Open-Source Software Libraries",
                body = "• Kotlin, Kotlin Multiplatform, kotlinx.serialization, kotlinx-datetime, Kotlin Coroutines — Apache License 2.0.\n" +
                    "• Android Jetpack (Compose, Material 3, Room, Health Connect Client, Activity, Navigation, Wear Compose) — Apache License 2.0.\n" +
                    "• Google Gson — Apache License 2.0.",
            ),
            LegalSection(
                heading = "3. Exercise Science & Biomechanics References",
                body = "• Pandolf, K. B., Givoni, B., & Goldman, R. F. (1977). Predicting energy expenditure with loads while standing or walking very slowly. Journal of Applied Physiology, 43(4), 577–581.\n" +
                    "• Keytel, L. R., et al. (2005). Prediction of energy expenditure from heart rate monitoring during submaximal exercise. Journal of Sports Sciences, 23(3), 289–297.\n" +
                    "• Müller, M. J., et al. (2004). World Health Organization equations have shortcomings for predicting resting energy expenditure. European Journal of Clinical Nutrition.\n" +
                    "• Mifflin, M. D., et al. (1990). A new predictive equation for resting energy expenditure in healthy individuals. American Journal of Clinical Nutrition.",
            ),
        ),
    )

    val allDocuments: List<LegalDocument> = listOf(
        safetyDisclaimer,
        termsOfUse,
        privacyPolicy,
        thirdPartyAttributions,
    )

    fun documentFor(id: LegalDocumentId): LegalDocument = when (id) {
        LegalDocumentId.SAFETY_DISCLAIMER -> safetyDisclaimer
        LegalDocumentId.TERMS_OF_USE -> termsOfUse
        LegalDocumentId.PRIVACY_POLICY -> privacyPolicy
        LegalDocumentId.THIRD_PARTY_ATTRIBUTIONS -> thirdPartyAttributions
    }
}
