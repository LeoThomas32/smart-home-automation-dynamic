"""
Humidity Sensor Simulator.

This module simulates a humidity sensor by generating random humidity values
and publishing them to an MQTT broker at regular intervals.
"""

import random
import time
from typing import NoReturn
import paho.mqtt.client as mqtt

# MQTT configuration
BROKER: str = "broker.hivemq.com"
PORT: int = 1883
TOPIC: str = "home/sensor/humidity"
PUBLISH_INTERVAL: int = 5  # seconds


def run_sensor() -> NoReturn:
    """
    Connects to the MQTT broker and starts publishing random humidity data.
    """
    # Initialize MQTT client
    client = mqtt.Client()
    
    try:
        # Establish connection to the broker
        client.connect(BROKER, PORT, 60)
        client.loop_start()
        print(f"Connected to MQTT broker at {BROKER}")
        print(f"Publishing humidity data to '{TOPIC}' every {PUBLISH_INTERVAL} seconds...")

        while True:
            # Generate a random humidity value between 40% and 90%
            humidity: int = random.randint(40, 90)

            # Publish the value to the specified topic
            client.publish(TOPIC, str(humidity))
            print(f"[{time.strftime('%H:%M:%S')}] Published humidity: {humidity}%")

            # Wait for the next interval
            time.sleep(PUBLISH_INTERVAL)

    except KeyboardInterrupt:
        print("\nSensor simulation stopped by user.")
    except Exception as e:
        print(f"\nAn error occurred: {e}")
    finally:
        client.loop_stop()
        client.disconnect()


if __name__ == "__main__":
    run_sensor()
