package com.jaym.friday.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jaym.friday.core.BanterLevel
import com.jaym.friday.core.FridayVoice
import com.jaym.friday.service.FridayCoreService

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var selectedVoice by remember { mutableStateOf(FridayVoice.entries.first()) }
            var banterLevel by remember { mutableStateOf(BanterLevel.entries.first()) }
            var statusText by remember { mutableStateOf("Ready (service test next)") }

            MaterialTheme {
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
                                label = { Text(voice.name) }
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
                                try {
                                    val serviceIntent = Intent(
                                        this@SettingsActivity,
                                        FridayCoreService::class.java
                                    ).apply {
                                        putExtra("voice", selectedVoice.name)
                                        putExtra("banter", banterLevel.name)
                                    }
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        startForegroundService(serviceIntent)
                                    } else {
                                        startService(serviceIntent)
                                    }
                                    statusText = "Service started: ${selectedVoice.name} / ${banterLevel.name}"
                                } catch (e: Exception) {
                                    statusText = "Service error: ${e.message}"
                                }
                            }
                        }) {
                            Text("Check Overlay & Prep FRIDAY")
                        }
                        Text(statusText)
                    }
                }
            }
        }
    }
}
