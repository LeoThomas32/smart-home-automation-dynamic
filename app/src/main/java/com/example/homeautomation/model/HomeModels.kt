package com.example.homeautomation.model

/**
 * Represents a smart device in a room.
 *
 * @property id Unique identifier for the device (e.g., "living_room_light").
 * @property name User-friendly display name of the device (e.g., "Ceiling Light").
 * @property icon Emoji or icon identifier used for the device UI representation.
 * @property type The category of device (e.g., "light", "fan", "ac").
 * @property status Current operational status of the device ("ON" or "OFF"). Defaults to "OFF".
 */
data class Device(
    val id: String,
    val name: String,
    val icon: String,
    val type: String,
    val status: String = "OFF"
)

/**
 * Represents a room within a floor of a house.
 *
 * @property id Unique identifier for the room.
 * @property name Name of the room (e.g., "Living Room").
 * @property icon Emoji or icon identifier for the room UI.
 * @property devices List of [Device] objects present in this room.
 */
data class Room(
    val id: String,
    val name: String,
    val icon: String,
    val devices: List<Device>
)

/**
 * Represents a floor within a house structure.
 *
 * @property id Unique identifier for the floor.
 * @property name Name of the floor (e.g., "Ground Floor", "Basement").
 * @property rooms List of [Room] objects located on this floor.
 */
data class Floor(
    val id: String,
    val name: String,
    val rooms: List<Room>
)

/**
 * Represents a house property owned or managed by a user.
 *
 * @property id Unique identifier for the house.
 * @property name Name given to the house (e.g., "Summer Home").
 * @property country Country where the house is physically located.
 * @property state State or region where the house is located.
 * @property city City or town where the house is located.
 * @property floors List of [Floor] objects that make up the house.
 */
data class House(
    val id: String,
    val name: String,
    val country: String = "",
    val state: String = "",
    val city: String = "",
    val floors: List<Floor>
)

/**
 * Represents a user of the home automation system.
 *
 * @property id Unique identifier for the user, typically their username.
 * @property name Display name of the user for UI greetings.
 * @property houses List of [House] properties associated with this user.
 */
data class User(
    val id: String,
    val name: String,
    val houses: List<House>
)
