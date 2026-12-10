package com.example.derfuchsgevaltmarsch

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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgevaltmarsch.core.models.SettingsProfileStorage
import com.example.derfuchsgevaltmarsch.ui.AppHeaderTitle
import com.example.derfuchsgevaltmarsch.ui.theme.DerFuchsGevaltmarschTheme

/**
 * Displays the Health Connect privacy & data usage rationale when launched by the Android
 * Health Connect permission sheet or Privacy Controls.
 */
class PermissionsRationaleActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val nightMode = SettingsProfileStorage(applicationContext).loadInitialState().nightMode

        setContent {
            DerFuchsGevaltmarschTheme(nightMode = nightMode) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                AppHeaderTitle(
                                    title = "Health Connect Privacy & Permissions",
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
                                    text = "• Height & Weight — automatically keeps your active rucking profile biometrics up to date for accurate Pandolf and Keytel calorie equations.\n" +
                                        "• Body Fat % & Lean Body Mass (Muscle Mass %) — plotted on your Weekly, Monthly, Yearly, and All-Time Progression graphs alongside ruck performance metrics.",
                                    fontSize = 13.sp,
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
                                    text = "• Ruck Exercise Sessions, Distance, Elevation Gained, and Active Calories Burned.\n" +
                                        "• Heart Rate samples (only for workouts recorded with a watch or paired external BLE HR monitor).\n" +
                                        "• Optional Body Measurements (Height, Weight, Body Fat %, Lean Body Mass) when you choose to log and send stats to Health Connect.",
                                    fontSize = 13.sp,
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
                                    text = "ON-DEVICE PRIVACY",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Der Fuchs Gevaltmarsch stores all workouts and body composition records locally on your device. No health data is transmitted to external cloud servers or third-party analytics.",
                                    fontSize = 13.sp,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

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
