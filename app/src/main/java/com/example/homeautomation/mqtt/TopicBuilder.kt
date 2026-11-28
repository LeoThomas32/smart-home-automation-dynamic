package com.example.homeautomation.mqtt

/**
 * Utility object for constructing MQTT topics according to the project's standard hierarchy.
 *
 * Ensures consistency across the application when generating topics for different hierarchical levels.
 */
object TopicBuilder {

    /**
     * Constructs a control topic for a specific device instance.
     *
     * The generated hierarchy follows this structure:
     * `users/{user}/houses/{house}/floors/{floor}/rooms/{room}/devices/{type}/{id}/control`
     *
     * @param user The unique ID of the user owning the house.
     * @param house The unique ID of the target house.
     * @param floor The unique ID of the floor where the room is located.
     * @param room The unique ID of the room where the device is located.
     * @param device The type/category of the device (e.g., "light", "fan").
     * @param id The unique instance ID of the specific device.
     * @return A fully qualified MQTT topic string for controlling the device.
     */
    fun controlTopic(
        user: String,
        house: String,
        floor: String,
        room: String,
        device: String,
        id: String
    ): String {
        return "users/$user/houses/$house/floors/$floor/rooms/$room/devices/$device/$id/control"
    }
}
