package com.example.homeautomation.viewmodel

import androidx.lifecycle.ViewModel
import com.example.homeautomation.model.SensorUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ViewModel responsible for managing and exposing the state of environmental sensors.
 *
 * This class handles UI-related data such as temperature and fan status,
 * ensuring that data survives configuration changes.
 */
class SensorViewModel : ViewModel() {

    // Internal mutable state flow for the sensor UI state.
    private val _uiState = MutableStateFlow(SensorUiState())
    
    /**
     * Read-only [StateFlow] of the current [SensorUiState], to be observed by the UI.
     */
    val uiState: StateFlow<SensorUiState> = _uiState.asStateFlow()

    /**
     * Updates the operational state of the fan in the UI.
     *
     * @param isOn True if the fan should be shown as active, false otherwise.
     */
    fun setFanState(isOn: Boolean) {
        _uiState.value = _uiState.value.copy(
            fanOn = isOn,
        )
    }

    /**
     * Updates the current temperature reading and maintains a rolling history for visualization.
     *
     * Only the most recent 10 readings are kept in the history to optimize memory and graph rendering.
     *
     * @param value The new temperature value in Celsius.
     */
    fun updateTemperature(value: Float) {
        // Append the new value and slice the list to keep only the last 10 entries.
        val updatedHistory = (_uiState.value.temperatureHistory + value)
            .takeLast(10)

        _uiState.value = _uiState.value.copy(
            temperature = value,
            temperatureHistory = updatedHistory,
        )
    }
}
