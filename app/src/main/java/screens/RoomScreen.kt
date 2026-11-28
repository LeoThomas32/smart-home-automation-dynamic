package com.example.homeautomation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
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
import com.example.homeautomation.model.Floor
import com.example.homeautomation.model.House
import com.example.homeautomation.model.Room
import com.example.homeautomation.model.User
import com.example.homeautomation.mqtt.MqttHelper
import com.example.homeautomation.ui.theme.Accent
import com.example.homeautomation.ui.theme.Surface
import com.example.homeautomation.ui.theme.TextSoft
import com.google.gson.Gson

/**
 * Screen displaying the structural hierarchy of a house, specifically its floors and rooms.
 *
 * This screen serves as the primary navigation hub after selecting a house. It allows users
 * to see an overview of their home, check local weather, and drill down into specific rooms.
 * It also provides tools for managing the house's structure (adding/renaming/deleting rooms and floors).
 *
 * @param user The current authenticated [User] context.
 * @param house The [House] object currently being viewed.
 * @param mqtt An [MqttHelper] instance for making proxied API requests.
 * @param onRoomSelected Navigation callback triggered when a user clicks on a room card.
 * @param onMenuClick Callback for opening the side menu or navigation drawer.
 * @param onLogout Callback for terminating the user session.
 * @param onBack Navigation callback to return to house selection.
 * @param onAddFloor Action to create a new floor in the current house.
 * @param onAddRoom Action to create a new room on a specific floor.
 * @param onDeleteFloor Action to remove a floor and its associated rooms.
 * @param onDeleteRoom Action to remove a specific room.
 * @param onRenameFloor Action to change the display name of a floor.
 * @param onRenameRoom Action to change the display name of a room.
 */
@Composable
fun RoomScreen(
    user: User,
    house: House,
    mqtt: MqttHelper,
    onRoomSelected: (Floor, Room) -> Unit,
    onMenuClick: () -> Unit,
    onLogout: () -> Unit,
    onBack: () -> Unit,
    onAddFloor: (String) -> Unit,
    onAddRoom: (Floor, String) -> Unit,
    onDeleteFloor: (Floor) -> Unit,
    onDeleteRoom: (Floor, Room) -> Unit,
    onRenameFloor: (Floor, String) -> Unit,
    onRenameRoom: (Floor, Room, String) -> Unit
) {
    // UI control states for management dialogs.
    var showLogoutMenu by remember { mutableStateOf(false) }
    var showAddFloorDialog by remember { mutableStateOf(false) }
    var showAddRoomDialog by remember { mutableStateOf<Floor?>(null) }
    
    // States for target elements during management operations (Deletion/Rename).
    var floorToDelete by remember { mutableStateOf<Floor?>(null) }
    var roomToDelete by remember { mutableStateOf<Pair<Floor, Room>?>(null) }
    var floorToRename by remember { mutableStateOf<Floor?>(null) }
    var roomToRename by remember { mutableStateOf<Pair<Floor, Room>?>(null) }
    
    // Form input state buffers.
    var newName by remember { mutableStateOf("") }
    var renameValue by remember { mutableStateOf("") }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = onBack,
                containerColor = Accent,
                contentColor = Color.White,
                shape = CircleShape,
                modifier = Modifier.size(64.dp)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack, 
                    contentDescription = "Back", 
                    modifier = Modifier.size(32.dp)
                )
            }
        },
        floatingActionButtonPosition = FabPosition.Center
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // --- Top Navigation & Profile Bar ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onMenuClick) {
                    Icon(Icons.Default.Menu, contentDescription = "Menu", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                
                Box {
                    // Profile Icon.
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Gray)
                            .clickable { showLogoutMenu = true }
                    ) {
                        Text(
                            text = if (user.name.isNotEmpty()) user.name.take(1).uppercase() else "U",
                            modifier = Modifier.align(Alignment.Center),
                            color = Color.White
                        )
                    }

                    // Logout dropdown menu.
                    DropdownMenu(
                        expanded = showLogoutMenu,
                        onDismissRequest = { showLogoutMenu = false },
                        modifier = Modifier.background(Surface)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Logout", color = Color.White) },
                            onClick = { showLogoutMenu = false; onLogout() },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, tint = Accent) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // User Greeting.
            Text(text = "Hello ${user.name} 👋", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Welcome to ${house.name}", color = TextSoft, fontSize = 16.sp)
                TextButton(onClick = { showAddFloorDialog = true }) {
                    Text("+ Add Floor", color = Accent)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Regional weather lookup component.
            WeatherCard(house.city, house.country, mqtt)

            Spacer(modifier = Modifier.height(32.dp))

            // --- Scrollable Grid Content ---
            if (house.floors.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("No floors found. Add a floor to get started.", color = TextSoft)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    house.floors.forEach { floor ->
                        // Dynamic Floor Header.
                        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(text = floor.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    
                                    // Floor management overflow menu.
                                    var floorMenuExpanded by remember { mutableStateOf(false) }
                                    Box {
                                        IconButton(onClick = { floorMenuExpanded = true }) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = TextSoft, modifier = Modifier.size(20.dp))
                                        }
                                        DropdownMenu(
                                            expanded = floorMenuExpanded,
                                            onDismissRequest = { floorMenuExpanded = false },
                                            modifier = Modifier.background(Surface)
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Rename", color = Color.White) },
                                                onClick = {
                                                    floorMenuExpanded = false
                                                    floorToRename = floor; renameValue = floor.name
                                                },
                                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = Accent) }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete", color = Color.Red) },
                                                onClick = {
                                                    floorMenuExpanded = false
                                                    floorToDelete = floor
                                                },
                                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color.Red) }
                                            )
                                        }
                                    }
                                }
                                TextButton(onClick = { showAddRoomDialog = floor }) {
                                    Text("+ Add Room", color = Accent, fontSize = 14.sp)
                                }
                            }
                        }
                        
                        // Room cards for this floor.
                        items(floor.rooms) { room ->
                            RoomCard(
                                room = room, 
                                floorName = null, 
                                onClick = { onRoomSelected(floor, room) },
                                onDelete = { roomToDelete = Pair(floor, room) },
                                onRename = {
                                    roomToRename = Pair(floor, room); renameValue = room.name
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // --- Interactive Management Dialogs ---

    // 1. Add Floor Dialog.
    if (showAddFloorDialog) {
        val invalidName = remember(newName) { newName.isNotEmpty() && !newName.all { it.isLetterOrDigit() || it.isWhitespace() } }
        val isDuplicate = remember(newName, house.floors) { house.floors.any { it.name.equals(newName.trim(), ignoreCase = true) } }

        AlertDialog(
            onDismissRequest = { showAddFloorDialog = false },
            title = { Text("Add New Floor", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Floor Name") },
                    isError = invalidName,
                    supportingText = { if (invalidName) Text("Only letters, numbers, and spaces allowed", color = Color.Red) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotEmpty() && !invalidName && !isDuplicate) {
                            onAddFloor(newName.trim()); newName = ""; showAddFloorDialog = false
                        }
                    },
                    enabled = newName.isNotEmpty() && !invalidName && !isDuplicate
                ) { Text(if (isDuplicate) "Duplicate" else "Add") }
            },
            dismissButton = { TextButton(onClick = { showAddFloorDialog = false }) { Text("Cancel") } },
            containerColor = Surface
        )
    }

    // 2. Add Room Dialog.
    if (showAddRoomDialog != null) {
        val targetFloor = showAddRoomDialog!!
        val invalidName = remember(newName) { newName.isNotEmpty() && !newName.all { it.isLetterOrDigit() || it.isWhitespace() } }
        val isDuplicate = remember(newName, targetFloor) { targetFloor.rooms.any { it.name.equals(newName.trim(), ignoreCase = true) } }

        AlertDialog(
            onDismissRequest = { showAddRoomDialog = null },
            title = { Text("Add Room to ${targetFloor.name}", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Room Name") },
                    isError = invalidName,
                    supportingText = { if (invalidName) Text("Only letters, numbers, and spaces allowed", color = Color.Red) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotEmpty() && !invalidName && !isDuplicate) {
                            onAddRoom(targetFloor, newName.trim()); newName = ""; showAddRoomDialog = null
                        }
                    },
                    enabled = newName.isNotEmpty() && !invalidName && !isDuplicate
                ) { Text(if (isDuplicate) "Duplicate" else "Add") }
            },
            dismissButton = { TextButton(onClick = { showAddRoomDialog = null }) { Text("Cancel") } },
            containerColor = Surface
        )
    }

    // 3. Delete Floor Confirmation Dialog.
    if (floorToDelete != null) {
        AlertDialog(
            onDismissRequest = { floorToDelete = null },
            title = { Text("Delete Floor", color = Color.White) },
            text = { Text("Are you sure you want to delete '${floorToDelete!!.name}' and all its rooms?", color = Color.White) },
            confirmButton = {
                Button(onClick = { onDeleteFloor(floorToDelete!!); floorToDelete = null }, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { floorToDelete = null }) { Text("Cancel") } },
            containerColor = Surface
        )
    }

    // 4. Delete Room Confirmation Dialog.
    if (roomToDelete != null) {
        AlertDialog(
            onDismissRequest = { roomToDelete = null },
            title = { Text("Delete Room", color = Color.White) },
            text = { Text("Are you sure you want to delete '${roomToDelete!!.second.name}'?", color = Color.White) },
            confirmButton = {
                Button(onClick = { onDeleteRoom(roomToDelete!!.first, roomToDelete!!.second); roomToDelete = null }, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { roomToDelete = null }) { Text("Cancel") } },
            containerColor = Surface
        )
    }

    // 5. Rename Floor Dialog.
    if (floorToRename != null) {
        val invalidName = remember(renameValue) { renameValue.isNotEmpty() && !renameValue.all { it.isLetterOrDigit() || it.isWhitespace() } }
        val isDuplicate = remember(renameValue, house.floors) { house.floors.any { it.id != floorToRename!!.id && it.name.equals(renameValue.trim(), ignoreCase = true) } }

        AlertDialog(
            onDismissRequest = { floorToRename = null },
            title = { Text("Rename Floor", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    label = { Text("New Name") },
                    isError = invalidName,
                    supportingText = { if (invalidName) Text("Only letters, numbers, and spaces allowed", color = Color.Red) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameValue.isNotEmpty() && !invalidName && !isDuplicate) {
                            onRenameFloor(floorToRename!!, renameValue.trim()); floorToRename = null
                        }
                    },
                    enabled = renameValue.isNotEmpty() && !invalidName && !isDuplicate
                ) { Text(if (isDuplicate) "Duplicate" else "Rename") }
            },
            dismissButton = { TextButton(onClick = { floorToRename = null }) { Text("Cancel") } },
            containerColor = Surface
        )
    }

    // 6. Rename Room Dialog.
    if (roomToRename != null) {
        val invalidName = remember(renameValue) { renameValue.isNotEmpty() && !renameValue.all { it.isLetterOrDigit() || it.isWhitespace() } }
        val isDuplicate = remember(renameValue, roomToRename) { 
            roomToRename!!.first.rooms.any { it.id != roomToRename!!.second.id && it.name.equals(renameValue.trim(), ignoreCase = true) } 
        }

        AlertDialog(
            onDismissRequest = { roomToRename = null },
            title = { Text("Rename Room", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    label = { Text("New Name") },
                    isError = invalidName,
                    supportingText = { if (invalidName) Text("Only letters, numbers, and spaces allowed", color = Color.Red) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameValue.isNotEmpty() && !invalidName && !isDuplicate) {
                            onRenameRoom(roomToRename!!.first, roomToRename!!.second, renameValue.trim()); roomToRename = null
                        }
                    },
                    enabled = renameValue.isNotEmpty() && !invalidName && !isDuplicate
                ) { Text(if (isDuplicate) "Duplicate" else "Rename") }
            },
            dismissButton = { TextButton(onClick = { roomToRename = null }) { Text("Cancel") } },
            containerColor = Surface
        )
    }
}

/**
 * Visual card displaying basic room information within the grid.
 * Provides an overflow menu for management actions.
 * 
 * @param room The room data to render.
 * @param floorName Optional label for the parent floor.
 * @param onClick Triggered on card click for navigation.
 * @param onDelete Triggered via overflow menu for deletion request.
 * @param onRename Triggered via overflow menu for rename request.
 */
@Composable
fun RoomCard(room: Room, floorName: String?, onClick: () -> Unit, onDelete: () -> Unit, onRename: () -> Unit) {
    Box(
        modifier = Modifier
            .aspectRatio(0.9f)
            .clip(RoundedCornerShape(24.dp))
            .background(Surface)
            .clickable { onClick() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Options Menu (⋮) positioned in the top-right corner.
            var menuExpanded by remember { mutableStateOf(false) }
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopEnd) {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = TextSoft, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(Surface)
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename", color = Color.White) },
                        onClick = { menuExpanded = false; onRename() },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = Accent) }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = Color.Red) },
                        onClick = { menuExpanded = false; onDelete() },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color.Red) }
                    )
                }
            }

            // Stylized Room Icon.
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) { Text(room.icon, fontSize = 32.sp) }
            
            Spacer(modifier = Modifier.height(12.dp))
            
            // Labels.
            Text(text = room.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (floorName != null) { Text(text = floorName, color = TextSoft, fontSize = 10.sp) }
            Text(text = "${room.devices.size} Devices", color = TextSoft, fontSize = 12.sp)
        }
    }
}

/**
 * Fetches and displays regional weather data using coordinates retrieved via MQTT proxy.
 * Maps WMO weather codes to user-friendly descriptions and icons.
 * 
 * @param city City name to search.
 * @param country Country code or name.
 * @param mqtt MqttHelper for making proxied service calls.
 */
@Composable
fun WeatherCard(city: String, country: String, mqtt: MqttHelper) {
    var temp by remember { mutableStateOf("--") }
    var description by remember { mutableStateOf("Loading...") }
    var icon by remember { mutableStateOf("⛅") }
    val gson = Gson()

    LaunchedEffect(city) {
        if (city.isEmpty()) return@LaunchedEffect
        try {
            // Step 1: Geocode city name to get lat/lon.
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$city&count=1&language=en&format=json"
            val geoRes = mqtt.request("weather", mapOf("url" to geoUrl))
            if (geoRes != null) {
                val results = gson.fromJson(geoRes, Map::class.java)["results"] as? List<Map<String, Any>>
                if (!results.isNullOrEmpty()) {
                    val lat = results[0]["latitude"]
                    val lon = results[0]["longitude"]
                    
                    // Step 2: Fetch specific weather data.
                    val weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current_weather=true"
                    val weatherRes = mqtt.request("weather", mapOf("url" to weatherUrl))
                    if (weatherRes != null) {
                        val current = gson.fromJson(weatherRes, Map::class.java)["current_weather"] as? Map<String, Any>
                        if (current != null) {
                            temp = "${current["temperature"]?.toString()?.split(".")?.get(0)}°"
                            val code = (current["weathercode"] as? Double)?.toInt() ?: 0
                            
                            // Map codes to visual themes.
                            val (desc, ico) = when(code) {
                                0 -> "Clear sky" to "☀️"; 1, 2, 3 -> "Partly cloudy" to "⛅"; 45, 48 -> "Foggy" to "🌫️"
                                51, 53, 55 -> "Drizzle" to "🌧️"; 61, 63, 65 -> "Rainy" to "🌧️"; 71, 73, 75 -> "Snowy" to "❄️"
                                80, 81, 82 -> "Showers" to "🌦️"; 95, 96, 99 -> "Stormy" to "⛈️"; else -> "Cloudy" to "☁️"
                            }
                            description = desc; icon = ico
                        }
                    }
                }
            }
        } catch (e: Exception) { description = "Offline" }
    }

    Surface(color = Surface, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(icon, fontSize = 40.sp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(text = description, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text(text = if (city.isNotEmpty()) "$city, $country" else "Add city in settings", color = TextSoft, fontSize = 14.sp)
                    }
                }
                Text(text = temp, color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Light)
            }
            Spacer(modifier = Modifier.height(24.dp))
            // Placeholder weather metrics.
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                WeatherStat("27°C", "Sensible"); WeatherStat("4%", "Rain"); WeatherStat("66%", "Humidity"); WeatherStat("16 km/h", "Wind")
            }
        }
    }
}

/**
 * Displays a single labeled weather metric.
 */
@Composable
fun WeatherStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(text = label, color = TextSoft, fontSize = 10.sp)
    }
}
