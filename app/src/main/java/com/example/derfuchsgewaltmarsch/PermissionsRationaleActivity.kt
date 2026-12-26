package com.example.derfuchsgewaltmarsch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgewaltmarsch.core.models.LegalDocumentId
import com.example.derfuchsgewaltmarsch.core.models.SettingsProfileStorage
import com.example.derfuchsgewaltmarsch.ui.AppHeaderTitle
import com.example.derfuchsgewaltmarsch.ui.LegalDocumentScreen
import com.example.derfuchsgewaltmarsch.ui.theme.DerFuchsGewaltmarschTheme

/**
 * Displays the Health Connect privacy & data usage rationale when launched by the Android
 * Health Connect permission sheet or Privacy Controls, with direct access to the full
 * Privacy Policy, Software License (EULA), and Safety Disclaimer.
 */
class PermissionsRationaleActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val profileState = SettingsProfileStorage(applicationContext).loadInitialState()

        setContent {
            DerFuchsGewaltmarschTheme(nightMode = profileState.nightMode) {
                var showFullLegal by remember { mutableStateOf(false) }

                if (showFullLegal) {
                    LegalDocumentScreen(
                        initialDocument = LegalDocumentId.PRIVACY_POLICY,
                        acceptedVersion = profileState.legalAgreementAcceptedVersion,
                        acceptedAtEpochMillis = profileState.legalAgreementAcceptedAtEpochMillis,
                        onBack = { showFullLegal = false },
                    )
                } else {
                    Scaffold(
                        topBar = {
                            TopAppBar(
                                title = {
                                    AppHeaderTitle(
                                        title = "Health Connect Privacy",
                                        fontSize = 18.sp,
                                    )
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                ),
                            )
                        },
                    ) { padding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "DATA WE READ FROM HEALTH CONNECT",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "• Height & Weight — keeps your active rucking profile biometrics up to date for accurate Pandolf and Keytel equations.\n" +
                                            "• Body Fat % & Lean Body Mass (Muscle Mass %) — enables Müller Corrected MET and plots body-composition trends on your Progression graphs.\n" +
                                            "• Resting Heart Rate — calibrates Karvonen %HRR zones, VO2 Max estimation, and post-workout recovery insights.\n" +
                                            "• Steps (Read) — checks existing step intervals before writing ruck steps so we never double-count or overlap watch/phone pedometers.\n" +
                                            "• Health Data History — allows multi-month and yearly progression graphs to display historical body stats and resting heart rate.",
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                            }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "DATA WE WRITE TO HEALTH CONNECT",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "• Ruck Exercise Sessions with GPS Exercise Routes and active-timestamp Exercise Laps.\n" +
                                            "• Active-segment Distance, Elevation Gained, Speed, Pandolf Power (Watts), and RMR-split Total & Active Calories Burned.\n" +
                                            "• Overlap-free Steps & Steps Cadence (never overlapping existing Health Connect step records).\n" +
                                            "• Heart Rate & VO2 Max — strictly gated and written only when real watch or external BLE HR data was recorded.\n" +
                                            "• Optional Body Measurements (Height, Weight, Body Fat %, Lean Body Mass) when manually logged and sent by you.",
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                            }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "ON-DEVICE PRIVACY & LIMITED USE COMPLIANCE",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "Der Fuchs Gewaltmarsch stores all workouts and body composition records locally on your device. No health data is transmitted to external developer servers, sold, or used for advertising. Information received from Health Connect adheres strictly to the Health Connect Permissions Policy, including Limited Use requirements.",
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = { showFullLegal = true },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("View Full Privacy Policy, EULA & Disclaimers")
                            }

                            Spacer(modifier = Modifier.height(4.dp))

                            Button(
                                onClick = { finish() },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("Close")
                            }
                        }
                    }
                }
            }
        }
    }
}
