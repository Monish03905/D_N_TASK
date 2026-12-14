package com.dntasks.locked.ui

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.dntasks.locked.ui.theme.LockedTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LockedTheme {
                LockedAgentScreen()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LockedAgentScreen(vm: AgentViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.captureVoiceCommand()
        }
    }

    if (state.pendingConfirmationPrompt != null) {
        AlertDialog(
            onDismissRequest = { vm.submitConfirmation(false) },
            title = { Text("Safety Confirmation Gate") },
            text = { Text(state.pendingConfirmationPrompt.orEmpty()) },
            confirmButton = {
                Button(onClick = { vm.submitConfirmation(true) }) {
                    Text("Approve")
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.submitConfirmation(false) }) {
                    Text("Deny")
                }
            }
        )
    }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "D_N_TASKS (Locked)",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "iQOO Builders Cup • Monish's Team (CO390U)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Accessibility: ${if (state.accessibilityConnected) "Connected" else "Disabled"}  |  Context: ${state.contextSummary}",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Simulation Mode (No Device Setup Needed)")
                        Switch(checked = state.isSimulationMode, onCheckedChange = vm::setSimulationMode)
                    }
                    if (!state.accessibilityConnected && !state.isSimulationMode) {
                        OutlinedButton(onClick = {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }) {
                            Text("Enable Accessibility Service")
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilterChip(
                    selected = state.simulateLockedPhone,
                    onClick = { vm.setSimulateLocked(!state.simulateLockedPhone) },
                    label = { Text(if (state.simulateLockedPhone) "Phone: Locked" else "Phone: Unlocked") }
                )
                FilterChip(
                    selected = state.simulateDrivingContext,
                    onClick = { vm.setDrivingContext(!state.simulateDrivingContext) },
                    label = { Text(if (state.simulateDrivingContext) "Driving Mode" else "Stationary") }
                )
                FilterChip(
                    selected = state.simulateInPocket,
                    onClick = { vm.setSimulateInPocket(!state.simulateInPocket) },
                    label = { Text(if (state.simulateInPocket) "In Pocket" else "Out of Pocket") }
                )
                FilterChip(
                    selected = state.simulateReplayAttack,
                    onClick = { vm.setSimulateReplayAttack(!state.simulateReplayAttack) },
                    label = { Text(if (state.simulateReplayAttack) "Spoof Audio" else "Owner Voice") }
                )
            }

            OutlinedTextField(
                value = state.commandInput,
                onValueChange = vm::updateCommand,
                label = { Text("Voice / Multi-Step Command") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    enabled = !state.isListeningSpeech
                ) {
                    Text(if (state.isListeningSpeech) "Listening..." else "Speak")
                }
                OutlinedButton(
                    onClick = vm::enrollOwnerVoice,
                    enabled = !state.isListeningSpeech
                ) {
                    Text(if (state.voiceEnrolled) "Re-Enroll" else "Enroll Voice")
                }
                Button(
                    onClick = vm::executeCommand,
                    enabled = !state.isExecuting,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (state.isExecuting) "Executing..." else "Run Agent")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    vm.updateCommand("Unlock my phone, search for Notion on the Play Store, install it, and open my notes")
                }) {
                    Text("Preset: Play Store")
                }
                TextButton(onClick = {
                    vm.updateCommand("Open WhatsApp and send a message to Priya saying I am running 10 minutes late")
                }) {
                    Text("Preset: Msg Guardrail")
                }
            }

            state.lastResultSummary?.let { summary ->
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Execution Trace",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(state.stepLogs) { logLine ->
                    Text(
                        text = logLine,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
