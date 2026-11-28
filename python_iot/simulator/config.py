"""
Configuration constants for the Home Automation Simulator.

This module defines global settings such as MQTT broker details,
device simulation parameters, and logging formats.
"""

from typing import List

# MQTT Broker Connection Details
BROKER: str = "broker.hivemq.com"
PORT: int = 1883

# Device Simulation Behavior
# Lists categories of devices that support binary status toggling (ON/OFF).
TOGGLEABLE_DEVICES: List[str] = [
    "fan", "light", "ac", "tv", "heater", "fridge", "induction_cooker"
]

# Frequency for automated status heartbeats or simulated sensor updates (in milliseconds).
STATUS_UPDATE_INTERVAL: int = 3000

# Logging System Configuration
LOG_LEVEL: str = "INFO"
LOG_FORMAT: str = "%(asctime)s — %(levelname)-8s — %(name)s — %(message)s"
