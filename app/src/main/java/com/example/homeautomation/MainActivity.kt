package com.example.homeautomation

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.runtime.*
import com.example.homeautomation.model.House
import com.example.homeautomation.model.Room
import com.example.homeautomation.model.User
import com.example.homeautomation.model.Floor
import com.example.homeautomation.mqtt.CommandPublisher
import com.example.homeautomation.mqtt.MqttHelper
import com.example.homeautomation.screens.*
import com.example.homeautomation.ui.theme.HomeAutomationTheme
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.launch
import java.util.*

/**
 * The main activity and entry point of the Home Automation application.
 *
 * This activity handles:
 * - Application initialization (Splash screen, MQTT connection).
 * - High-level navigation flow using a state-driven approach.
 * - Global session and configuration management.
 * - Centralized communication with the backend service via [MqttHelper].
 */
class MainActivity : ComponentActivity() {

    // Instance of the MQTT orchestration helper.
    private lateinit var mqtt: MqttHelper

    /**
     * A live map tracking the current status of all devices across the house.
     * Keys: MQTT topic strings (lowercased/trimmed).
     * Values: Current status payload (e.g., "ON", "OFF").
     */
    private val deviceStatuses = mutableStateMapOf<String, String>()
    private val gson = Gson()

    /**
     * Initializes the activity, sets up MQTT, and defines the UI layout.
     *
     * @param savedInstanceState If the activity is being re-initialized after
     *     previously being shut down then this Bundle contains the data it most
     *     recently supplied in onSaveInstanceState(Bundle).
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        // Session storage for persistent user login.
        val sharedPref = getSharedPreferences("user_session", Context.MODE_PRIVATE)

        // Initialize and connect the MQTT helper.
        mqtt = MqttHelper(this)
        mqtt.setCallback { topic, payload ->
            // Ensure UI updates occur on the main thread.
            runOnUiThread {
                // Topic keys are normalized to lowercase to prevent mismatching.
                deviceStatuses[topic.lowercase().trim()] = payload
            }
        }
        mqtt.connect()

        // Helper for publishing state change commands.
        val publisher = CommandPublisher(mqtt)

        setContent {
            HomeAutomationTheme {
                // --- Core Application State ---
                var currentScreen by remember { mutableStateOf("loading") }
                var isFetching by remember { mutableStateOf(false) }
                var currentUser by remember { mutableStateOf<User?>(null) }
                var userHouses by remember { mutableStateOf<List<House>>(emptyList()) }
                var selectedHouse by remember { mutableStateOf<House?>(null) }
                var selectedFloor by remember { mutableStateOf<Floor?>(null) }
                var selectedRoom by remember { mutableStateOf<Room?>(null) }

                val scope = rememberCoroutineScope()

                /**
                 * Fetches the user's home configuration from the remote backend.
                 *
                 * @param userId The unique identifier of the user.
                 */
                fun fetchConfig(userId: String) {
                    isFetching = true
                    scope.launch {
                        try {
                            // Request the full configuration JSON from the backend proxy.
                            val response = mqtt.request("get_config", mapOf("username" to userId))
                            if (response != null) {
                                // Parse the response and update the local state.
                                val resMap: Map<String, Any> = gson.fromJson(response, object : TypeToken<Map<String, Any>>() {}.type)
                                val dataJson = gson.toJson(resMap["data"])
                                val listType = object : TypeToken<List<House>>() {}.type
                                userHouses = gson.fromJson(dataJson, listType) ?: emptyList()
                                
                                currentUser = User(userId, userId.replaceFirstChar { it.uppercase() }, userHouses)
                                
                                // Re-synchronize selected element references to ensure they point to the latest data objects.
                                selectedHouse = selectedHouse?.let { current ->
                                    userHouses.find { it.id == current.id }
                                }
                                selectedFloor = selectedFloor?.let { currentFloor ->
                                    selectedHouse?.floors?.find { it.id == currentFloor.id }
                                }
                                selectedRoom = selectedRoom?.let { currentRoom ->
                                    selectedFloor?.rooms?.find { it.id == currentRoom.id }
                                }
                                
                                // Handle navigation transitions after data is loaded.
                                if (currentScreen == "loading" || currentScreen == "login") {
                                    currentScreen = "house_selection"
                                }
                            } else {
                                // Fallback to login if fetching fails or times out.
                                if (currentScreen == "loading") currentScreen = "login"
                            }
                        } catch (e: Exception) {
                            if (currentScreen == "loading") currentScreen = "login"
                        } finally {
                            isFetching = false
                        }
                    }
                }

                /**
                 * Requests the deletion of a hierarchical element (House, Floor, Room, or Device).
                 *
                 * @param params A map of identifiers (e.g., house_id, floor_id) specifying the element to delete.
                 */
                fun deleteItem(params: Map<String, String>) {
                    scope.launch {
                        try {
                            val response = mqtt.request("delete_element", params)
                            if (response != null) {
                                currentUser?.id?.let { fetchConfig(it) }
                                Toast.makeText(this@MainActivity, "Deleted successfully", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(this@MainActivity, "Delete failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                /**
                 * Requests the renaming of a hierarchical element.
                 *
                 * @param params A map containing the element identifiers and the 'new_name' string.
                 */
                fun renameItem(params: Map<String, String>) {
                    scope.launch {
                        try {
                            val response = mqtt.request("rename_element", params)
                            if (response != null) {
                                currentUser?.id?.let { fetchConfig(it) }
                                Toast.makeText(this@MainActivity, "Renamed successfully", Toast.LENGTH_SHORT).show()
                            }
                        } catch (e: Exception) {
                            Toast.makeText(this@MainActivity, "Rename failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                }

                // Global loading overlay
                if (isFetching && currentScreen != "loading") {
                    LoadingScreen(onFinished = {})
                } else {
                    // Main navigation logic
                    when (currentScreen) {
                        "loading" -> LoadingScreen(
                            onFinished = {
                                // Check for saved session on startup for auto-login.
                                val savedUserId = sharedPref.getString("user_id", null)?.lowercase()
                                if (savedUserId != null) {
                                    fetchConfig(savedUserId)
                                } else {
                                    currentScreen = "login"
                                }
                            }
                        )

                        "login" -> LoginScreen(
                            mqtt = mqtt,
                            onLoginSuccess = { user ->
                                // Save user ID for auto-login session.
                                sharedPref.edit().putString("user_id", user.id).apply()
                                fetchConfig(user.id)
                            }
                        )

                        "house_selection" -> currentUser?.let { user ->
                            HouseSelectionScreen(
                                user = user.copy(houses = userHouses),
                                onHouseSelected = { house ->
                                    selectedHouse = house
                                    // Subscribe to all updates related to the selected house.
                                    mqtt.subscribe("users/${user.id.lowercase()}/houses/${house.id.lowercase()}/#")
                                    currentScreen = "room"
                                },
                                onAddHouse = { name, country, state, city ->
                                    val uniqueId = name.lowercase().replace(" ", "_") + "_" + UUID.randomUUID().toString().take(4)
                                    scope.launch {
                                        mqtt.request("add_element", mapOf(
                                            "username" to user.id,
                                            "house_id" to uniqueId,
                                            "house_name" to name,
                                            "country" to country,
                                            "state" to state,
                                            "city" to city
                                        ))
                                        fetchConfig(user.id)
                                    }
                                },
                                onDeleteHouse = { house ->
                                    deleteItem(mapOf("username" to user.id, "house_id" to house.id))
                                },
                                onRenameHouse = { house, newName ->
                                    renameItem(mapOf("username" to user.id, "house_id" to house.id, "new_name" to newName))
                                }
                            )
                        }

                        "room" -> selectedHouse?.let { house ->
                            RoomScreen(
                                user = currentUser!!,
                                house = house,
                                mqtt = mqtt,
                                onRoomSelected = { floor, room ->
                                    selectedFloor = floor
                                    selectedRoom = room
                                    currentScreen = "device"
                                },
                                onMenuClick = { currentScreen = "house_selection" },
                                onLogout = {
                                    sharedPref.edit().clear().apply()
                                    currentUser = null
                                    currentScreen = "login"
                                },
                                onBack = { currentScreen = "house_selection" },
                                onAddFloor = { name ->
                                    val uniqueId = name.lowercase().replace(" ", "_") + "_" + UUID.randomUUID().toString().take(4)
                                    scope.launch {
                                        mqtt.request("add_element", mapOf(
                                            "username" to currentUser!!.id,
                                            "house_id" to house.id,
                                            "house_name" to house.name,
                                            "floor_id" to uniqueId,
                                            "floor_name" to name
                                        ))
                                        fetchConfig(currentUser!!.id)
                                    }
                                },
                                onAddRoom = { floor, name ->
                                    val uniqueId = name.lowercase().replace(" ", "_") + "_" + UUID.randomUUID().toString().take(4)
                                    scope.launch {
                                        mqtt.request("add_element", mapOf(
                                            "username" to currentUser!!.id,
                                            "house_id" to house.id,
                                            "house_name" to house.name,
                                            "floor_id" to floor.id,
                                            "floor_name" to floor.name,
                                            "room_id" to uniqueId,
                                            "room_name" to name
                                        ))
                                        fetchConfig(currentUser!!.id)
                                    }
                                },
                                onDeleteFloor = { floor ->
                                    deleteItem(mapOf("username" to currentUser!!.id, "house_id" to house.id, "floor_id" to floor.id))
                                },
                                onDeleteRoom = { floor, room ->
                                    deleteItem(mapOf("username" to currentUser!!.id, "house_id" to house.id, "floor_id" to floor.id, "room_id" to room.id))
                                },
                                onRenameFloor = { floor, newName ->
                                    renameItem(mapOf("username" to currentUser!!.id, "house_id" to house.id, "floor_id" to floor.id, "new_name" to newName))
                                },
                                onRenameRoom = { floor, room, newName ->
                                    renameItem(mapOf("username" to currentUser!!.id, "house_id" to house.id, "floor_id" to floor.id, "room_id" to room.id, "new_name" to newName))
                                }
                            )
                        }

                        "device" -> selectedRoom?.let { room ->
                            val userId = (currentUser?.id ?: "user1").lowercase()
                            val houseId = (selectedHouse?.id ?: "house1").lowercase()
                            val floorId = (selectedFloor?.id ?: "floor1").lowercase()
                            val roomId = room.id.lowercase()
                            val topicPrefix = "users/$userId/houses/$houseId/floors/$floorId/rooms/$roomId/devices"

                            DeviceControlScreen(
                                room = room,
                                deviceStatuses = deviceStatuses,
                                topicPrefix = "$topicPrefix/",
                                onStateChanged = { device, isOn ->
                                    val dType = device.type.lowercase()
                                    val dId = device.id.lowercase()
                                    val topic = "$topicPrefix/$dType/$dId/control"
                                    val payload = if (isOn) "ON" else "OFF"
                                    
                                    // Update local state and publish command.
                                    deviceStatuses[topic] = payload
                                    publisher.send(topic, isOn)
                                    
                                    // Persistent update via MQTT proxy.
                                    scope.launch {
                                        mqtt.request("update_status", mapOf(
                                            "username" to userId,
                                            "house_id" to houseId,
                                            "floor_id" to floorId,
                                            "room_id" to roomId,
                                            "device_id" to dId,
                                            "status" to payload
                                        ))
                                    }
                                },
                                onBack = { currentScreen = "room" },
                                onAddDevice = { name, type ->
                                    val uniqueId = name.lowercase().replace(" ", "_") + "_" + UUID.randomUUID().toString().take(4)
                                    scope.launch {
                                        mqtt.request("add_element", mapOf(
                                            "username" to userId,
                                            "house_id" to houseId,
                                            "house_name" to selectedHouse!!.name,
                                            "floor_id" to floorId,
                                            "floor_name" to selectedFloor!!.name,
                                            "room_id" to roomId,
                                            "room_name" to room.name,
                                            "device_id" to uniqueId,
                                            "device_name" to name,
                                            "device_type" to type
                                        ))
                                        fetchConfig(userId)
                                    }
                                },
                                onDeleteDevice = { device ->
                                    deleteItem(mapOf(
                                        "username" to userId,
                                        "house_id" to houseId,
                                        "floor_id" to floorId,
                                        "room_id" to room.id,
                                        "device_id" to device.id
                                    ))
                                },
                                onRenameDevice = { device, newName ->
                                    renameItem(mapOf(
                                        "username" to userId,
                                        "house_id" to houseId,
                                        "floor_id" to floorId,
                                        "room_id" to room.id,
                                        "device_id" to device.id,
                                        "new_name" to newName
                                    ))
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * Called when the activity is being destroyed.
     * Ensures that the MQTT connection is cleanly closed to release network resources.
     */
    override fun onDestroy() {
        super.onDestroy()
        if (::mqtt.isInitialized) {
            mqtt.disconnect()
        }
    }
}
