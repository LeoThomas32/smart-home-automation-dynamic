package com.example.homeautomation.model

/**
 * Represents the UI state for the sensor monitoring dashboard.
 *
 * @property temperature Current ambient temperature value in Celsius.
 * @property fanOn Boolean flag indicating if the environmental fan is currently active.
 * @property temperatureHistory List of recent temperature samples used for historical data visualization (e.g., graphs).
 */
data class SensorUiState(
    val temperature: Float = 28.5f,
    val fanOn: Boolean = false,
    val temperatureHistory: List<Float> = listOf(
        28.5f,
        29.0f,
        30.2f,
        29.7f,
        31.4f,
        30.8f,
    ),
)
