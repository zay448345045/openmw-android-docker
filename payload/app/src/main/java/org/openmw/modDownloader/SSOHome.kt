package org.openmw.modDownloader

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.openmw.R
import org.openmw.modDownloader.ModListManager.allowExtract
import org.openmw.modDownloader.ModListManager.apiKeyNow
import org.openmw.modDownloader.ModListManager.modList
import org.openmw.modDownloader.ModListManager.validate
import org.openmw.utils.GameFilesPreferences.NEXUS_API_KEY
import org.openmw.utils.dataStore

@Composable
fun SSOHome() {
    val context = LocalContext.current
    val modDao = ModDatabase.getDatabase(context).modDao()
    var settings by remember { mutableStateOf(false) }
    var run by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var showPopup by remember { mutableStateOf(false) }
    var apiKey by remember { mutableStateOf("") }
    var hasApiKey by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        launch(Dispatchers.IO) {
            validate()
        }
        context.dataStore.data.map { preferences ->
            preferences[NEXUS_API_KEY] ?: ""
        }.collect { storedApiKey ->
            apiKey = storedApiKey
            apiKeyNow = storedApiKey
            hasApiKey = storedApiKey.isNotEmpty()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .padding(10.dp)
            //.verticalScroll(rememberScrollState())
    ) {
        Row {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Settings",
                modifier = Modifier
                    .size(48.dp)
                    .clickable {
                        run = false
                        settings = !settings
                    }
            )
            Column {
                IconButton(onClick = { showPopup = true }) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = "View All Mods",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }

                if (showPopup) {
                    ModDatabasePopup(
                        modDao = modDao,
                        onDismiss = { showPopup = false }
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            if (settings) {
                AlertDialog(
                    onDismissRequest = { settings = false },
                    confirmButton = {
                        TextButton(onClick = { settings = false }) {
                            Text("OK")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { settings = false }) {
                            Text("Cancel")
                        }
                    },
                    title = {
                        Text("Download Options")
                    },
                    text = {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Switch(
                                    checked = allowExtract,
                                    onCheckedChange = { newValue ->
                                        allowExtract = newValue
                                    }
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (allowExtract) "Allow Archive Extraction?" else "Download Only"
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        modDao.clearAllMods()
                                    }

                                }) {
                                    Text("Wipe Cache")
                                }
                            }
                            if (hasApiKey) {
                                Image(
                                    painter = painterResource(id = R.drawable.approval_delegation_24dp_e8eaed_fill0_wght400_grad0_opsz24),
                                    contentDescription = "Checkmark",
                                    colorFilter = ColorFilter.tint(Color.Green),
                                    modifier = Modifier
                                        .size(36.dp)
                                )
                                Button(
                                    onClick = {
                                        // Remove the API key and set it to an empty string
                                        scope.launch {
                                            context.dataStore.edit { preferences ->
                                                preferences[NEXUS_API_KEY] = ""
                                            }
                                            hasApiKey = false
                                            apiKey = ""
                                        }
                                    }
                                ) {
                                    Text(stringResource(R.string.remove_api_key))
                                }
                            } else {
                                OutlinedTextField(
                                    value = apiKey,
                                    onValueChange = { apiKey = it },
                                    label = { Text(stringResource(R.string.nexus_api_key)) },
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = {
                                        // Save the value to DataStore
                                        scope.launch {
                                            context.dataStore.edit { preferences ->
                                                preferences[NEXUS_API_KEY] = apiKey
                                            }
                                            hasApiKey = apiKey.isNotEmpty()
                                            apiKeyNow = apiKey
                                        }
                                    }
                                ) {
                                    Text(stringResource(R.string.save))
                                }
                            }
                        }
                    }
                )

            }
            availableModLists()
            Spacer(modifier = Modifier.weight(1f))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(64.dp)
            ) {
                    IconButton(
                        onClick = {
                            settings = false
                            run = true
                        },
                        modifier = Modifier
                            .size(100.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Download",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
            }
        }
        RateLimitDisplay()
        ModListScreen()

        if (run) {
            ModFilterAndDisplay()
        }
    }
}

@Composable
fun availableModLists() {
    val options = listOf(
        "i-heart-vanilla",
        "i-heart-vanilla-directors-cut",
        "just-good-morrowind",
        "one-day-morrowind-modernization",
        "graphics-overhaul",
        "expanded-vanilla",
        "total-overhaul",
        "just-beautiful-morrowind",
        "starwind-modded"
    )
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.wrapContentSize()) {
        // Button to open the menu
        Button(onClick = { expanded = true }) {
            Text("Modlist: $modList")
        }

        // Dropdown menu
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        modList = option
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun RateLimitDisplay() {
    var isExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .padding(8.dp)
            .background(
                color = when {
                    NexusInfo.isNearLimit -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                },
                shape = MaterialTheme.shapes.small
            )
            .animateContentSize()
            .clickable { isExpanded = !isExpanded } // Toggle on click
            .padding(8.dp)
    ) {
        if (isExpanded) {
            // Expanded state: Show full content
            // Title with premium badge
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Nexus Mods API Limits",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f)
                )
                if (NexusInfo.isPremium) {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ) {
                        Text("Premium")
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Hourly limit
            RateLimitBar(
                name = "Hourly",
                remaining = NexusInfo.hourlyremaining,
                limit = NexusInfo.hourlylimit,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Resets in: ${NexusInfo.hourlyResetFormatted}",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Daily limit
            RateLimitBar(
                name = "Daily",
                remaining = NexusInfo.dailyremaining,
                limit = NexusInfo.dailylimit,
                color = MaterialTheme.colorScheme.secondary
            )
            Text(
                text = "Resets in: ${NexusInfo.dailyResetFormatted}",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 4.dp)
            )

            // Warning message when near limit
            if (NexusInfo.isNearLimit) {
                Text(
                    text = "Approaching rate limit!",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        } else {
            // Collapsed state: Show only hourly and daily limits in a Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Hourly: ${NexusInfo.hourlyremaining}/${NexusInfo.hourlylimit}",
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    text = "Daily: ${NexusInfo.dailyremaining}/${NexusInfo.dailylimit}",
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun RateLimitBar(name: String, remaining: Int, limit: Int, color: Color) {
    val percentage = remaining.toFloat() / limit

    Column {
        // Label and count
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                text = "$remaining / $limit",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (percentage < 0.2f) FontWeight.Bold else FontWeight.Normal
            )
        }

        // Progress bar
        LinearProgressIndicator(
            progress = { percentage },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .padding(top = 4.dp),
            color = color,
            trackColor = color.copy(alpha = 0.2f)
        )

        // Percentage text
        Text(
            text = "${(percentage * 100).toInt()}% remaining",
            style = MaterialTheme.typography.labelSmall,
            color = color.copy(alpha = 0.8f),
            modifier = Modifier.align(Alignment.End)
        )
    }
}