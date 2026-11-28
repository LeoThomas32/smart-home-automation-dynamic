package com.example.homeautomation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.homeautomation.model.House
import com.example.homeautomation.model.User
import com.example.homeautomation.ui.theme.Accent
import com.example.homeautomation.ui.theme.Surface
import com.example.homeautomation.ui.theme.TextSoft

/**
 * Screen for choosing which house property the user wants to control.
 *
 * This is typically the first screen shown after a successful login. It displays all
 * houses associated with the user account and provides administrative tools to manage
 * these properties (add, rename, delete).
 *
 * @param user The [User] object containing the list of available houses.
 * @param onHouseSelected Callback triggered when the user taps on a house card.
 * @param onAddHouse Action to create a new house record with location details.
 * @param onDeleteHouse Action to remove a house and all its underlying structure.
 * @param onRenameHouse Action to change the display name of an existing house.
 */
@Composable
fun HouseSelectionScreen(
    user: User,
    onHouseSelected: (House) -> Unit,
    onAddHouse: (String, String, String, String) -> Unit,
    onDeleteHouse: (House) -> Unit,
    onRenameHouse: (House, String) -> Unit
) {
    // UI control states for dialogs.
    var showAddDialog by remember { mutableStateOf(false) }
    var houseToDelete by remember { mutableStateOf<House?>(null) }
    var houseToRename by remember { mutableStateOf<House?>(null) }
    
    // Transient form input states.
    var newHouseName by remember { mutableStateOf("") }
    var newCountry by remember { mutableStateOf("") }
    var newState by remember { mutableStateOf("") }
    var newCity by remember { mutableStateOf("") }
    var renameValue by remember { mutableStateOf("") }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = Accent,
                contentColor = Color.White,
                shape = CircleShape
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add House")
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(24.dp)
        ) {
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = "Hello ${user.name}",
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Select a house to control",
                color = TextSoft,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(32.dp))

            // Scrollable list of user's houses.
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(user.houses) { house ->
                    HouseCard(
                        house = house, 
                        onClick = { onHouseSelected(house) },
                        onDelete = { houseToDelete = house },
                        onRename = { 
                            houseToRename = house
                            renameValue = house.name
                        }
                    )
                }
            }
        }
    }

    // --- Interaction Dialogs ---

    // 1. Add House Dialog: Handles input for creating a new house.
    if (showAddDialog) {
        // Validation: Restricts input to alphanumeric characters and spaces.
        val containsSpecialSymbols = remember(newHouseName) {
            newHouseName.isNotEmpty() && !newHouseName.all { it.isLetterOrDigit() || it.isWhitespace() }
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add New House", color = Color.White) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newHouseName,
                        onValueChange = { newHouseName = it },
                        label = { Text("House Name") },
                        modifier = Modifier.fillMaxWidth(),
                        isError = containsSpecialSymbols,
                        supportingText = {
                            if (containsSpecialSymbols) {
                                Text("Only letters, numbers, and spaces allowed", color = Color.Red)
                            }
                        }
                    )
                    OutlinedTextField(
                        value = newCountry,
                        onValueChange = { newCountry = it },
                        label = { Text("Country") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newState,
                        onValueChange = { newState = it },
                        label = { Text("State") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newCity,
                        onValueChange = { newCity = it },
                        label = { Text("City") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                // Duplicate check: Ensures house names are unique for the user (case-insensitive).
                val isDuplicate = remember(newHouseName, user.houses) {
                    user.houses.any { it.name.equals(newHouseName.trim(), ignoreCase = true) }
                }

                Button(
                    onClick = {
                        if (newHouseName.isNotEmpty() && !containsSpecialSymbols && !isDuplicate) {
                            onAddHouse(newHouseName.trim(), newCountry.trim(), newState.trim(), newCity.trim())
                            // Reset form fields.
                            newHouseName = ""; newCountry = ""; newState = ""; newCity = ""
                            showAddDialog = false
                        }
                    },
                    enabled = newHouseName.isNotEmpty() && !containsSpecialSymbols && !isDuplicate
                ) {
                    Text(if (isDuplicate) "Duplicate Name" else "Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Cancel") }
            },
            containerColor = Surface
        )
    }

    // 2. Delete Confirmation Dialog: Safety check before removal.
    if (houseToDelete != null) {
        AlertDialog(
            onDismissRequest = { houseToDelete = null },
            title = { Text("Delete House", color = Color.White) },
            text = { Text("Are you sure you want to delete '${houseToDelete!!.name}'?", color = Color.White) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteHouse(houseToDelete!!)
                        houseToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Red)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { houseToDelete = null }) { Text("Cancel") }
            },
            containerColor = Surface
        )
    }

    // 3. Rename House Dialog: Allows updating an existing name with validation.
    if (houseToRename != null) {
        val containsSpecialSymbols = remember(renameValue) {
            renameValue.isNotEmpty() && !renameValue.all { it.isLetterOrDigit() || it.isWhitespace() }
        }
        val isDuplicate = remember(renameValue, user.houses) {
            user.houses.any { it.id != houseToRename!!.id && it.name.equals(renameValue.trim(), ignoreCase = true) }
        }

        AlertDialog(
            onDismissRequest = { houseToRename = null },
            title = { Text("Rename House", color = Color.White) },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it },
                    label = { Text("New Name") },
                    modifier = Modifier.fillMaxWidth(),
                    isError = containsSpecialSymbols,
                    supportingText = {
                        if (containsSpecialSymbols) {
                            Text("Only letters, numbers, and spaces allowed", color = Color.Red)
                        }
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (renameValue.isNotEmpty() && !containsSpecialSymbols && !isDuplicate) {
                            onRenameHouse(houseToRename!!, renameValue.trim())
                            houseToRename = null
                        }
                    },
                    enabled = renameValue.isNotEmpty() && !containsSpecialSymbols && !isDuplicate
                ) {
                    Text(if (isDuplicate) "Duplicate" else "Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { houseToRename = null }) { Text("Cancel") }
            },
            containerColor = Surface
        )
    }
}

/**
 * Visual card representing a single house in the selection grid/list.
 * Features an overflow menu for administrative actions.
 *
 * @param house The house data model to render.
 * @param onClick Callback for card selection.
 * @param onDelete Callback for requested deletion via menu.
 * @param onRename Callback for requested renaming via menu.
 */
@Composable
fun HouseCard(house: House, onClick: () -> Unit, onDelete: () -> Unit, onRename: () -> Unit) {
    Surface(
        color = Surface,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                // Stylized icon container.
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🏠", fontSize = 28.sp)
                }
                Spacer(modifier = Modifier.width(16.dp))
                // Text labels.
                Column {
                    Text(
                        text = house.name,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${house.floors.sumOf { it.rooms.size }} Rooms",
                        color = TextSoft,
                        fontSize = 14.sp
                    )
                }
            }

            // --- Options Overflow Menu (⋮) ---
            var menuExpanded by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        Icons.Default.MoreVert,
                        contentDescription = "Options",
                        tint = TextSoft
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier.background(Surface)
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename", color = Color.White) },
                        onClick = {
                            menuExpanded = false
                            onRename()
                        },
                        leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = Accent) }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = Color.Red) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        },
                        leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = Color.Red) }
                    )
                }
            }
        }
    }
}
