package com.jaym.friday.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jaym.friday.core.BanterLevel
import com.jaym.friday.core.FridayVoice
import com.jaym.friday.service.FridayCoreService

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var selectedVoice by remember { mutableStateOf(FridayVoice.IRISH_DEFAULT) }
            var banterLevel by remember { mutableStateOf(BanterLevel.WITTY) }

            Surface(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("FRIDAY Controls", style = MaterialTheme.typography.headlineSmall)

                    Text("Voice Preset", style = MaterialTheme.typography.titleMedium)
                    FridayVoice.entries.forEach { voice ->
                        FilterChip(
                            selected = selectedVoice == voice,
                            onClick = { selectedVoice = voice },
                            label = { Text(voice.displayName) }
                        )
                    }

                    Text("Banter Mode", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BanterLevel.entries.forEach { level ->
                            FilterChip(
                                selected = banterLevel == level,
                                onClick = { banterLevel = level },
                                label = { Text(level.name) }
                            )
                        }
                    }

                    Button(onClick = {
                        if (!Settings.canDrawOverlays(this@SettingsActivity)) {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:$packageName")
                                )
                            )
                        } else {
                            startForegroundService(
                                Intent(this@SettingsActivity, FridayCoreService::class.java)
                            )
                        }
                    }) {
                        Text("Enable Overlay & Start FRIDAY")
                    }
                }
            }
        }
    }
}
