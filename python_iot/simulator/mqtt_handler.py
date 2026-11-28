"""
MQTT Communication Module for the Simulator.

This module encapsulates the MQTT client logic, including connection lifecycle,
parsing hierarchical topic structures, and handling incoming control broadcasts.
"""

import logging
import json
from typing import Dict, List, Any, Optional, Callable
import paho.mqtt.client as mqtt

logger = logging.getLogger(__name__)

class MQTTHandler:
    """
    Manages the lifecycle of an MQTT connection for a simulated house.
    """

    def __init__(self, broker: str, port: int, user_id: str, house_id: str,
                 on_device_control: Optional[Callable[[Dict, str], None]] = None):
        """
        Initializes the MQTT handler.

        Args:
            broker: The address of the MQTT broker.
            port: The connection port.
            user_id: The ID of the user being simulated.
            house_id: The ID of the house being simulated.
            on_device_control: Callback invoked when a command is received for a device.
        """
        self.broker = broker
        self.port = port
        self.user_id = user_id.lower()
        self.house_id = house_id.lower()
        self.on_device_control = on_device_control

        # State tracking for UI synchronization.
        self.last_known_states: Dict[str, str] = {}
        # External callback for general service responses (e.g., config changes).
        self.on_config_received: Optional[Callable[[List[Dict]], None]] = None

        # Build unique client ID for the broker.
        self.instance_client_id = f"home_auto_{self.user_id}_{self.house_id}"

        # Initialize the Paho client with version compatibility checks.
        try:
            self.client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION1, client_id=self.instance_client_id)
        except AttributeError:
            self.client = mqtt.Client(client_id=self.instance_client_id)

        self.client.on_connect = self._on_connect
        self.client.on_message = self._on_message

    def connect(self) -> None:
        """
        Attempts to connect to the broker and starts the async network loop.
        """
        try:
            self.client.connect(self.broker, self.port, keepalive=60)
            self.client.loop_start()
        except Exception as e:
            logger.error(f"MQTT Connection failed: {e}")

    def disconnect(self) -> None:
        """
        Cleanly disconnects from the broker and stops the loop.
        """
        self.client.loop_stop()
        self.client.disconnect()

    def _on_connect(self, client: mqtt.Client, userdata: Any, flags: Dict[str, int], rc: int) -> None:
        """
        Internal callback for successful connection events.

        Args:
            client: The client instance.
            userdata: Private user data.
            flags: Response flags from the broker.
            rc: Connection result code.
        """
        if rc == 0:
            logger.info(f"Connected to Broker as {self.instance_client_id}")
            self._subscribe_all()
        else:
            logger.error(f"Failed to connect to broker (RC: {rc})")

    def _on_message(self, client: mqtt.Client, userdata: Any, msg: mqtt.MQTTMessage) -> None:
        """
        Internal message dispatcher.

        Handles:
        1. Service responses (e.g., configuration updates from backend).
        2. Device control broadcasts (commands from the app).

        Args:
            client: The client instance.
            userdata: Private user data.
            msg: The received message.
        """
        try:
            payload_raw: str = msg.payload.decode().strip()
            topic: str = msg.topic

            # 1. Handle Response Topic messages.
            if topic.startswith("home/service/response/"):
                try:
                    data = json.loads(payload_raw)
                    # If the response contains fresh config data, notify the UI.
                    if "data" in data and isinstance(data["data"], list):
                        if self.on_config_received:
                            self.on_config_received(data["data"])
                    return
                except Exception as e:
                    logger.error(f"Failed to parse service response: {e}")
                    return

            # 2. Handle Device Broadcast messages.
            device_info = self._parse_topic(topic)
            if device_info:
                # Security/Logic Filter: Ignore messages not belonging to this instance.
                if device_info['user_id'] != self.user_id or device_info['house_id'] != self.house_id:
                    return

                # Build internal state key.
                d_key = f"{device_info['floor_id']}_{device_info['room_id']}_{device_info['device_type']}_{device_info['device_id']}"
                status = payload_raw.upper()

                self.last_known_states[d_key] = status
                if self.on_device_control:
                    self.on_device_control(device_info, status)

        except Exception as e:
            logger.error(f"Unexpected error in message handler for topic {msg.topic}: {e}")

    def _subscribe_all(self) -> None:
        """
        Subscribes to instance-specific and house-wide broadcast topics.
        """
        # Main house broadcast topic (wildcard).
        broadcast_topic: str = f"users/{self.user_id}/houses/{self.house_id}/#"
        self.client.subscribe(broadcast_topic, qos=1)

        # Private response topic for this simulator instance.
        response_topic: str = f"home/service/response/{self.instance_client_id}"
        self.client.subscribe(response_topic, qos=1)

        logger.info(f"Subscription active for: {broadcast_topic}")

    def publish_device_status(self, floor_id: str, room_id: str, device_type: str,
                              device_id: str, status: str) -> None:
        """
        Broadcasts a device status change to the entire MQTT network.

        Args:
            floor_id: ID of the floor.
            room_id: ID of the room.
            device_type: e.g., 'light', 'fan'.
            device_id: Unique ID of the device.
            status: New status ('ON' or 'OFF').
        """
        topic: str = (f"users/{self.user_id}/houses/{self.house_id}/floors/{floor_id.lower()}/"
                      f"rooms/{room_id.lower()}/devices/{device_type.lower()}/{device_id.lower()}/control")
        self.client.publish(topic, status.upper(), qos=1, retain=True)

    def _parse_topic(self, topic: str) -> Optional[Dict[str, str]]:
        """
        Parses a standard hierarchical topic into its component IDs.
        Expected format: users/{user}/houses/{house}/floors/{floor}/rooms/{room}/devices/{type}/{id}/control
        """
        parts = topic.split("/")
        if len(parts) < 11:
            return None
        return {
            "user_id": parts[1].lower(),
            "house_id": parts[3].lower(),
            "floor_id": parts[5].lower(),
            "room_id": parts[7].lower(),
            "device_type": parts[9].lower(),
            "device_id": parts[10].lower()
        }
