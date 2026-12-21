package com.example.derfuchsgevaltmarsch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.derfuchsgevaltmarsch.core.models.LegalDocumentId
import com.example.derfuchsgevaltmarsch.core.models.LegalDocuments
import com.example.derfuchsgevaltmarsch.core.models.NightModePreference
import com.example.derfuchsgevaltmarsch.ui.theme.LocalNightMode
import java.text.DateFormat
import java.util.Date

/**
 * First-launch Legal Software Agreement (EULA), Privacy Policy & Safety Disclaimer gate.
 * Users can inspect every full legal document before checking the acknowledgment and continuing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalAgreementGateScreen(
    onAccept: () -> Unit,
) {
    val isRedNight = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    var hasCheckedAgreement by remember { mutableStateOf(false) }
    var inspectingDocument by remember { mutableStateOf<LegalDocumentId?>(null) }

    inspectingDocument?.let { docId ->
        BackHandler { inspectingDocument = null }
        LegalDocumentScreen(
            initialDocument = docId,
            onBack = { inspectingDocument = null },
        )
        return
    }

    val warningContainerColor = if (isRedNight) {
        Color(0xFF2B0707)
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val warningBorderColor = if (isRedNight) {
        Color(0xFFB71C1C)
    } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    }
    val warningTitleColor = if (isRedNight) {
        Color(0xFFFF6B6B)
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppHeaderTitle("Legal Agreement & Safety", fontSize = 18.sp) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = warningContainerColor),
                    border = BorderStroke(1.dp, warningBorderColor),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "IMPORTANT — PLEASE REVIEW BEFORE USE",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = warningTitleColor,
                        )
                        Text(
                            text = "Der Fuchs Gevaltmarsch is a weighted load-carriage fitness telemetry tool — not a medical device and not a primary backcountry navigation instrument. Please review the key safety disclosures and full legal agreements below.",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = warningTitleColor.copy(alpha = 0.92f),
                        )
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "KEY ACKNOWLEDGMENTS (${LegalDocuments.CURRENT_AGREEMENT_LABEL})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        LegalDocuments.keyAcknowledgments.forEach { bullet ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Text(
                                    text = "• ",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = bullet,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "READ FULL DOCUMENTS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        LegalDocumentId.entries.forEach { docId ->
                            OutlinedButton(
                                onClick = { inspectingDocument = docId },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = docId.fullTitle,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "Read →",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { hasCheckedAgreement = !hasCheckedAgreement },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = hasCheckedAgreement,
                            onCheckedChange = { hasCheckedAgreement = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "I have read and agree to the Software License Agreement (EULA), Privacy Policy, and Health, Fitness & Navigation Safety Disclaimer.",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Generous clearance behind the floating primary action bar
                Spacer(modifier = Modifier.height(104.dp))
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Button(
                    onClick = onAccept,
                    enabled = hasCheckedAgreement,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp)
                        .height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                ) {
                    Text(
                        text = if (hasCheckedAgreement) {
                            "Accept & Continue"
                        } else {
                            "Check Box Above to Accept"
                        },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/**
 * Full on-demand Legal, Software License (EULA), Safety Disclaimer, Privacy Policy,
 * and Third-Party Open-Source/Data Attributions viewer accessible anytime from Settings or About.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalDocumentScreen(
    initialDocument: LegalDocumentId = LegalDocumentId.SAFETY_DISCLAIMER,
    acceptedVersion: Int = 0,
    acceptedAtEpochMillis: Long = 0L,
    onBack: () -> Unit,
) {
    val isRedNight = LocalNightMode.current == NightModePreference.RED_NIGHT_VISION
    var selectedDocId by remember(initialDocument) { mutableStateOf(initialDocument) }
    val activeDocument = remember(selectedDocId) { LegalDocuments.documentFor(selectedDocId) }
    val scrollState = rememberScrollState()

    val formattedAcceptedDate = remember(acceptedAtEpochMillis) {
        if (acceptedAtEpochMillis > 0L) {
            DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(acceptedAtEpochMillis))
        } else {
            null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { AppHeaderTitle("Legal & Disclaimers", fontSize = 18.sp) },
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
                .padding(padding),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LegalDocumentId.entries.forEach { docId ->
                    FilterChip(
                        selected = docId == selectedDocId,
                        onClick = { selectedDocId = docId },
                        label = {
                            Text(
                                text = docId.shortTabLabel,
                                fontSize = 12.sp,
                                fontWeight = if (docId == selectedDocId) FontWeight.Bold else FontWeight.Medium,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }

            HorizontalDivider()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = activeDocument.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = activeDocument.subtitle,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val statusLabel = buildString {
                            append("Document ${activeDocument.version}")
                            if (acceptedVersion >= LegalDocuments.CURRENT_AGREEMENT_VERSION) {
                                append(" • Accepted")
                                if (formattedAcceptedDate != null) {
                                    append(" on $formattedAcceptedDate")
                                }
                            }
                        }
                        Text(
                            text = statusLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isRedNight) {
                                Color(0xFFFF7A7A)
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }

                activeDocument.sections.forEach { section ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = section.heading,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = section.body,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(40.dp))
            }
        }
    }
}
