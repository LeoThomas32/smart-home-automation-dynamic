package com.example.homeautomation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.homeautomation.model.Device
import com.example.homeautomation.model.Room
import com.example.homeautomation.ui.theme.Accent
import com.example.homeautomation.ui.theme.Accent2
import com.example.homeautomation.ui.theme.Surface
import com.example.homeautomation.ui.theme.TextSoft

/**
 * Screen providing granular control for all smart devices located within a specific room.
 *
 * It features a grid of [DeviceCard]s, each representing a single device. The screen
 * allows users to toggle device states (ON/OFF), add new devices, rename existing ones,
 * or remove them entirely.
 *
 * @param room The [Room] data model containing the list of devices to display.
 * @param deviceStatuses A live-updated map of device statuses keyed by MQTT topic.
 * @param topicPrefix The base string for MQTT topics related to this room's devices.
 * @param onStateChanged Callback triggered when a device is toggled.
 * @param onBack Callback to navigate back to the previous screen.
 * @param onAddDevice Callback to create a new device instance.
 * @param onDeleteDevice Callback to permanently remove a device.
 * @param onRenameDevice Callback to modify a device's display name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceControlScreen(
    room: Room,
    deviceStatuses: Map<String, String>,
    topicPrefix: String,
    onStateChanged: (Device, Boolean) -> Unit,
    onBack: () -> Unit,
    onAddDevice: (String, String) -> Unit,
    onDeleteDevice: (Device) -> Unit,
    onRenameDevice: (Device, String) -> Unit
) {
    // UI control states for dialog visibility.
    var showAddDialog by remember { mutableStateOf(false) }
    var deviceToDelete by remember { mutableStateOf<Device?>(null) }
    var deviceToRename by remember { mutableStateOf<Device?>(null) }
    
    // Transient form input state buffers.
    var renameValue by remember { mutableStateOf("") }
    var newDeviceName by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("light") }
    
    // Supported device categories for new device creation.
    val deviceTypes = listOf("light", "fan", "ac", "tv", "heater", "fridge", "induction_cooker")

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(room.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onBack,
                containerColor = Accent,
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier.size(64.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(32.dp))
            }
        },
        floatingActionButtonPosition = FabPosition.Center
    ) { padding ->
        if (room.devices.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("No devices found in this room.", color = TextSoft)
            }
        } else {
            // Main Content: 2-column grid of device cards.
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(room.devices) { device ->
                    // Resolve status: Priority given to the live MQTT map, then falls back to device model state.
                    val dType = device.type.lowercase().trim()
                    val dId = device.id.lowercase().trim()
                    val topic = "${topicPrefix}${dType}/${dId}/control"
                    val status = deviceStatuses[topic] ?: device.status
                    
                    val isOn = when (status?.lowercase()?.trim() ?: "off") {
                        "true", "1", "on" -> true
                        else -> false
                    }

                    DeviceCard(
                        device = device,
                        isOn = isOn,
                        onToggle = { isChecked -> onStateChanged(device, isChecked) },
                        onDelete = { deviceToDelete = device },
                        onRename = { deviceToRename = device; renameValue = device.name }
                    )
                }
            }
        }
    }

    // --- Interaction Dialogs ---

    // 1. Add Device Dialog: Collects name and type for a new smart device.
    if (showAddDialog) {
        var expanded by remember { mutableStateOf(false) }
        val invalidName = remember(newDeviceName) { newDeviceName.isNotEmpty() && !newDeviceName.all { it.isLetterOrDigit() || it.isWhitespace() } }
        val isDuplicate = remember(newDeviceName, room.devices) { room.devices.any { it.name.equals(newDeviceName.trim(), ignoreCase = true) } }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add New Device", color = Color.White) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newDeviceName,
                        onValueChange = { newDeviceName = it },
                        label = { Text("Device Name") },
                        modifier = Modifier.fillMaxWidth(),
                        isError = invalidName,
                        supportingText = { if (invalidName) Text("Only letters, numbers, and spaces allowed", color = Color.Red) }
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    // Device Type Selection Dropdown.
                    Box {
                        OutlinedTextField(
                            value = selectedType.replaceFirstChar { it.uppercase() },
                            onValueChange = { },
                            readOnly = true,
                            label = { Text("Device Type") },
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = { IconButton(onClick = { expanded = true }) { Icon(Icons.Default.Add, contentDescription = "Select Type") } }
                        )
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.background(Surface)) {
                            deviceTypes.forEach { type ->
                                DropdownMenuItem(
                                    text = { Text(type.replaceFirstChar { it.uppercase() }, color = Color.White) },
                                    onClick = { selectedType = type; expanded = false }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newDeviceName.isNotEmpty() && !invalidName && !isDuplicate) {
                            onAddDevice(newDeviceName.trim(), selectedType)
                            newDeviceName = ""; showAddDialog = false
                        }
                    },
                    enabled = newDeviceName.isNotEmpty() && !invalidName && !isDuplicate
                ) { Text(if (isDuplicate) "Duplicate" else "Add") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } },
            containerColor = Surface
        )
    }

    // 2. Delete Confirmation Dialog: Safety check for device removal.
    if (deviceToDelete != null) {
        AlertDialog(
            onDismissRequest = { deviceToDelete = null },
            title = { Text("Delete Device", color = Color.White) },
            text = { Text("Are you sure you want to delete '${deviceToDelete!!.name}'?", color = Color.White) },
            confirmButton = {
                Button(onClick = { onDeleteDevice(deviceToDelete!!); deviceToDelete = null }, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deviceToDelete = null }) { Text("Cancel") } },
            containerColor = Surface
        )
    }

    // 3. Rename Device Dialog: Allows updating an existing device's name.
    if (deviceToRename != null) {
        val invalidName = remember(renameValue) { renameValue.isNotEmpty() && !renameValue.all { it.isLetterOrDigit() || it.isWhitespace() } }
        val isDuplicate = remember(renameValue, room.devices) { room.devices.any { it.id != deviceToRename!!.id && it.name.equals(renameValue.trim(), ignoreCase = true) } }

        AlertDialog(
            onDismissRequest = { deviceToRename = null },
            title = { Text("Rename Device", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    label = { Text("New Name") },
                    modifier = Modifier.fillMaxWidth(),
                    isError = invalidName,
                    supportingText = { if (invalidName) Text("Only letters, numbers, and spaces allowed", color = Color.Red) }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameValue.isNotEmpty() && !invalidName && !isDuplicate) {
                            onRenameDevice(deviceToRename!!, renameValue.trim())
                            deviceToRename = null
                        }
                    },
                    enabled = renameValue.isNotEmpty() && !invalidName && !isDuplicate
                ) { Text(if (isDuplicate) "Duplicate" else "Rename") }
            },
            dismissButton = { TextButton(onClick = { deviceToRename = null }) { Text("Cancel") } },
            containerColor = Surface
        )
    }
}

/**
 * Visual card representing a single device.
 * Displays an icon, name, and a real-time toggle switch.
 * 
 * @param device The device data model.
 * @param isOn The current power state (Boolean).
 * @param onToggle Invoked when the user flips the toggle switch.
 * @param onDelete Invoked via the overflow menu to request deletion.
 * @param onRename Invoked via the overflow menu to request renaming.
 */
@Composable
fun DeviceCard(device: Device, isOn: Boolean, onToggle: (Boolean) -> Unit, onDelete: () -> Unit, onRename: () -> Unit) {
    Surface(
        color = Surface,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.aspectRatio(0.85f)
    ) {
        Column(modifier = Modifier.padding(16.dp).fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
            // Header: Visual Icon and Options Menu (⋮).
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.05f)), contentAlignment = Alignment.Center) {
                    Text(device.icon, fontSize = 24.sp)
                }
                
                var menuExpanded by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = TextSoft, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, modifier = Modifier.background(Surface)) {
                        DropdownMenuItem(
                            text = { Text("Rename", color = Color.White) },
                            onClick = { menuExpanded = false; onRename() },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = "Rename", tint = Accent) }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = Color.Red) },
                            onClick = { menuExpanded = false; onDelete() },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color.Red) }
                        )
                    }
                }
            }

            // Footer: Descriptive label and toggle control.
            Column {
                Text(text = device.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(text = if (isOn) "On" else "Off", color = TextSoft, fontSize = 14.sp)
                    Switch(
                        checked = isOn,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White, checkedTrackColor = Accent,
                            uncheckedThumbColor = Color.White, uncheckedTrackColor = Accent2,
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
            }
        }
    }
}
