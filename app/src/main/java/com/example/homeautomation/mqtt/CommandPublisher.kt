package com.example.homeautomation.mqtt

/**
 * Helper class responsible for publishing control commands to specific MQTT topics.
 *
 * This class abstracts the payload generation for simple ON/OFF device controls.
 *
 * @property mqtt The [MqttHelper] instance used to execute the underlying MQTT publish operations.
 */
class CommandPublisher(
    private val mqtt: MqttHelper
) {

    /**
     * Publishes a binary state command (ON or OFF) to a specific MQTT topic.
     *
     * @param topic The full MQTT topic string where the command should be published.
     * @param enabled If true, the "ON" payload is sent; otherwise, "OFF" is sent.
     */
    fun send(topic: String, enabled: Boolean) {
        val payload = if (enabled) "ON" else "OFF"
        mqtt.publish(topic, payload)
    }
}
