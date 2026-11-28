"""
Device Manager Service for the Home Automation system.

This module acts as the backend authority, handling user authentication,
hierarchical data management (Houses, Floors, Rooms, Devices),
and persistent status updates. Communication is handled primarily via
MQTT request-response patterns.
"""

import csv
import os
import json
import logging
import re
import requests
import paho.mqtt.client as mqtt
from threading import Lock
from typing import Dict, List, Any, Optional, Tuple

# --- Global Configuration ---

# Configure centralized logging.
logging.basicConfig(level=logging.INFO, format="%(asctime)s — %(levelname)s — %(message)s")
logger = logging.getLogger("DeviceManager")

# MQTT Connection settings.
BROKER = "broker.hivemq.com"
PORT = 1883
REQUEST_TOPIC = "home/service/request"
RESPONSE_TOPIC_PREFIX = "home/service/response/"

# Persistent Storage files.
USERS_FILE = 'users.csv'
STRUCTURE_FILE = 'home_structure.csv'

# CSV Column definitions.
FIELDNAMES = [
    'username', 'house_id', 'house_name', 'country', 'state', 'city',
    'floor_id', 'floor_name', 'room_id', 'room_name',
    'device_id', 'device_name', 'device_type', 'status'
]

# Thread safety lock for CSV operations.
file_lock = Lock()

# --- Utility Functions ---

def is_valid_username(username: str) -> bool:
    """
    Validates a username against allowed character rules (alphanumeric only).

    Args:
        username: The string to validate.

    Returns:
        True if the username is valid, False otherwise.
    """
    return bool(re.match("^[a-zA-Z0-9]+$", username))

def read_csv(file_path: str) -> List[Dict[str, str]]:
    """
    Safely reads a CSV file into a list of dictionaries.

    Args:
        file_path: Path to the target CSV file.

    Returns:
        A list of row dictionaries. Returns an empty list if file doesn't exist.

    Raises:
        Exception: If reading fails for reasons other than file non-existence.
    """
    with file_lock:
        if not os.path.exists(file_path):
            return []
        try:
            with open(file_path, mode='r', newline='', encoding='utf-8') as f:
                data = list(csv.DictReader(f))
                # Diagnostic check for corrupted or empty-but-large files.
                if not data and os.path.getsize(file_path) > 40:
                     logger.warning(f"Read empty data from non-empty file {file_path}")
                return data
        except Exception as e:
            logger.error(f"Critical error reading {file_path}: {e}")
            raise

def write_csv(file_path: str, fieldnames: List[str], data: List[Dict[str, str]]) -> None:
    """
    Atomically writes a list of data rows to a CSV file.

    Args:
        file_path: Path to the destination CSV file.
        fieldnames: Header row list.
        data: List of dictionaries to write.
    """
    with file_lock:
        try:
            with open(file_path, mode='w', newline='', encoding='utf-8') as f:
                writer = csv.DictWriter(f, fieldnames=fieldnames)
                writer.writeheader()
                writer.writerows(data)
        except Exception as e:
            logger.error(f"Critical error writing to {file_path}: {e}")

def build_user_config(user_rows: List[Dict[str, str]]) -> List[Dict[str, Any]]:
    """
    Converts flat CSV rows into a nested JSON-compatible hierarchy.

    Structure: House -> Floor -> Room -> Device.

    Args:
        user_rows: Subset of CSV rows belonging to a single user.

    Returns:
        A list of House objects with nested children.
    """
    houses_dict = {}
    for row in user_rows:
        h_id = row['house_id'].lower()
        if h_id not in houses_dict:
            houses_dict[h_id] = {
                "id": h_id, "name": row['house_name'], "country": row.get('country', ''),
                "state": row.get('state', ''), "city": row.get('city', ''), "floors_dict": {}
            }

        f_id = row['floor_id'].lower()
        if not f_id: continue
        if f_id not in houses_dict[h_id]["floors_dict"]:
            houses_dict[h_id]["floors_dict"][f_id] = {
                "id": f_id, "name": row['floor_name'], "rooms_dict": {}
            }

        r_id = row['room_id'].lower()
        if not r_id: continue
        if r_id not in houses_dict[h_id]["floors_dict"][f_id]["rooms_dict"]:
            # Assign semantic icons based on room ID keywords.
            icon = "🏠"
            if "bedroom" in r_id: icon = "🛏️"
            elif "living" in r_id: icon = "🛋️"
            elif "kitchen" in r_id: icon = "🍳"
            elif "bath" in r_id: icon = "🚿"
            houses_dict[h_id]["floors_dict"][f_id]["rooms_dict"][r_id] = {
                "id": r_id, "name": row['room_name'], "icon": icon, "devices": []
            }

        d_id = row['device_id'].lower()
        if not d_id: continue

        # Assign icons based on device types.
        d_icon = "🔌"
        d_type = row['device_type'].lower()
        if d_type == "light": d_icon = "💡"
        elif d_type == "fan": d_icon = "🌬️"
        elif d_type == "ac": d_icon = "❄️"
        elif d_type == "tv": d_icon = "📺"

        houses_dict[h_id]["floors_dict"][f_id]["rooms_dict"][r_id]["devices"].append({
            "id": d_id, "name": row['device_name'], "type": d_type, "icon": d_icon, "status": row['status']
        })

    # Convert internal helper dicts back to ordered lists.
    result = []
    for h in houses_dict.values():
        h["floors"] = []
        for f in h["floors_dict"].values():
            f["rooms"] = list(f["rooms_dict"].values())
            del f["rooms_dict"]
            h["floors"].append(f)
        del h["floors_dict"]
        result.append(h)
    return result

# --- Core Business Logic Handlers ---

def handle_login(data: Dict[str, Any]) -> Dict[str, Any]:
    """
    Processes a user login attempt.

    Args:
        data: Dictionary containing 'username' and 'password'.

    Returns:
        A dictionary with 'success' status and 'username' or error 'message'.
    """
    username = data.get('username', '').lower()
    password = data.get('password')
    users = read_csv(USERS_FILE)
    user = next((u for u in users if u['username'].lower() == username and u['password'] == password), None)
    if user:
        return {"success": True, "username": username}
    return {"success": False, "message": "Invalid credentials"}


def handle_register(data: Dict[str, Any]) -> Dict[str, Any]:
    """
    Processes a new user registration.

    Args:
        data: Dictionary containing 'username' and 'password'.

    Returns:
        A dictionary with 'success' status.
    """
    username = data.get('username', '').lower()
    password = data.get('password')
    if not is_valid_username(username):
        return {"success": False, "message": "Invalid username format"}
    users = read_csv(USERS_FILE)
    if any(u['username'].lower() == username for u in users):
        return {"success": False, "message": "Username already exists"}
    users.append({"username": username, "password": password})
    write_csv(USERS_FILE, ['username', 'password'], users)
    return {"success": True}

def handle_get_config(data: Dict[str, Any]) -> List[Dict[str, Any]]:
    """
    Retrieves the hierarchical home configuration for a specific user.

    Args:
        data: Dictionary containing 'username'.

    Returns:
        A list of House objects with nested floors, rooms, and devices.
    """
    username = data.get('username', '').lower()
    structure = read_csv(STRUCTURE_FILE)
    user_rows = [row for row in structure if row['username'].lower() == username]
    return build_user_config(user_rows)


def handle_get_all_configs(data: Dict[str, Any]) -> List[Dict[str, Any]]:
    """
    Retrieves all user configurations from the system. Primarily used by the Simulator.

    Args:
        data: Dictionary containing the request context.

    Returns:
        A list of dictionaries containing usernames and their respective house structures.
    """
    users = read_csv(USERS_FILE)
    structure = read_csv(STRUCTURE_FILE)
    all_data = []
    for user_row in users:
        username = user_row['username'].lower()
        user_rows = [row for row in structure if row['username'].lower() == username]
        all_data.append({"username": username, "houses": build_user_config(user_rows)})
    return all_data

def handle_add_element(data: Dict[str, Any]) -> Dict[str, Any]:
    """
    Persists a new hierarchical element (House, Floor, Room, or Device) to the storage.

    Args:
        data: Dictionary containing the element details.

    Returns:
        A dictionary indicating success.
    """
    new_row = {field: data.get(field, "") for field in FIELDNAMES}
    new_row['username'] = new_row['username'].lower()
    # Default device status is OFF if a device_id is present.
    new_row['status'] = data.get('status', 'OFF') if new_row['device_id'] else ""
    structure = read_csv(STRUCTURE_FILE)
    structure.append(new_row)
    write_csv(STRUCTURE_FILE, FIELDNAMES, structure)
    return {"success": True}


def handle_update_status(data: Dict[str, Any]) -> Dict[str, Any]:
    """
    Updates the status of an existing device in the persistent storage.

    Args:
        data: Dictionary identifying the device and the new status.

    Returns:
        A dictionary indicating success or failure.
    """
    username = data.get('username', '').lower()
    try:
        structure = read_csv(STRUCTURE_FILE)
    except Exception:
        return {"success": False, "message": "Storage read error"}

    found = False
    # Use lowercase for robust matching.
    t_h = data.get('house_id', '').lower()
    t_f = data.get('floor_id', '').lower()
    t_r = data.get('room_id', '').lower()
    t_d = data.get('device_id', '').lower()

    for row in structure:
        if (row['username'].lower() == username and
            row['house_id'].lower() == t_h and
            row['floor_id'].lower() == t_f and
            row['room_id'].lower() == t_r and
            row['device_id'].lower() == t_d):
            row['status'] = data.get('status', 'OFF')
            found = True
            break

    if found:
        write_csv(STRUCTURE_FILE, FIELDNAMES, structure)
        return {"success": True}
    return {"success": False, "message": "Device not found"}


def handle_delete_element(data: Dict[str, Any]) -> Dict[str, Any]:
    """
    Deletes an element and all its cascaded children from the hierarchy.

    Args:
        data: Dictionary identifying the root element to delete.

    Returns:
        A dictionary indicating success.
    """
    username = data.get('username', '').lower()
    h_id = data.get('house_id', '').lower()
    f_id = data.get('floor_id', '').lower()
    r_id = data.get('room_id', '').lower()
    d_id = data.get('device_id', '').lower()

    structure = read_csv(STRUCTURE_FILE)
    new_structure = [row for row in structure if not (
        row['username'].lower() == username and
        (not h_id or row['house_id'].lower() == h_id) and
        (not f_id or row['floor_id'].lower() == f_id) and
        (not r_id or row['room_id'].lower() == r_id) and
        (not d_id or row['device_id'].lower() == d_id)
    )]
    write_csv(STRUCTURE_FILE, FIELDNAMES, new_structure)
    return {"success": True}


def handle_rename_element(data: Dict[str, Any]) -> Dict[str, Any]:
    """
    Renames a specific element across all applicable rows in the CSV.

    Args:
        data: Dictionary identifying the element and providing the 'new_name'.

    Returns:
        A dictionary indicating success or failure.
    """
    username = data.get('username', '').lower()
    h_id = data.get('house_id', '').lower()
    f_id = data.get('floor_id', '').lower()
    r_id = data.get('room_id', '').lower()
    d_id = data.get('device_id', '').lower()
    new_name = data.get('new_name')

    if not new_name:
        return {"success": False, "message": "Missing name"}

    structure = read_csv(STRUCTURE_FILE)
    updated_count = 0
    for row in structure:
        if row['username'].lower() == username:
            # Device Match
            if d_id and row['device_id'].lower() == d_id and row['room_id'].lower() == r_id and row['floor_id'].lower() == f_id and row['house_id'].lower() == h_id:
                row['device_name'] = new_name
                updated_count += 1
            # Room Match
            elif r_id and not d_id and row['room_id'].lower() == r_id and row['floor_id'].lower() == f_id and row['house_id'].lower() == h_id:
                row['room_name'] = new_name
                updated_count += 1
            # Floor Match
            elif f_id and not r_id and not d_id and row['floor_id'].lower() == f_id and row['house_id'].lower() == h_id:
                row['floor_name'] = new_name
                updated_count += 1
            # House Match
            elif h_id and not f_id and not r_id and not d_id and row['house_id'].lower() == h_id:
                row['house_name'] = new_name
                updated_count += 1

    if updated_count > 0:
        write_csv(STRUCTURE_FILE, FIELDNAMES, structure)
        return {"success": True}
    return {"success": False, "message": "Element not found"}

def handle_weather_proxy(data: Dict[str, Any]) -> Dict[str, Any]:
    """
    Acts as a proxy for the mobile app to fetch weather data from external APIs.
    Helps bypass CORS or client-side networking restrictions.

    Args:
        data: Dictionary containing the 'url' to fetch.

    Returns:
        The JSON response from the external API or an error dictionary.
    """
    url: Optional[str] = data.get('url')
    if not url:
        return {"error": "No URL provided"}
    try:
        resp = requests.get(url, timeout=5)
        return resp.json()
    except Exception as e:
        return {"error": str(e)}

# --- MQTT Communication Callbacks ---

def on_mqtt_connect(client: mqtt.Client, userdata: Any, flags: Dict[str, int], rc: int) -> None:
    """
    Callback for when the client receives a CONNACK response from the broker.

    Args:
        client: The client instance for this callback.
        userdata: The private user data as set in Client() or user_data_set().
        flags: Response flags sent by the broker.
        rc: The connection result.
    """
    logger.info(f"Connected to MQTT Broker (Result: {rc})")
    client.subscribe(REQUEST_TOPIC)

def on_mqtt_message(client: mqtt.Client, userdata: Any, msg: mqtt.MQTTMessage) -> None:
    """
    Callback for when a PUBLISH message is received from the broker.
    Dispatches the request to the appropriate handler and publishes the result.

    Args:
        client: The client instance for this callback.
        userdata: The private user data.
        msg: An instance of MQTTMessage.
    """
    try:
        # Decode and parse the incoming JSON payload.
        payload = json.loads(msg.payload.decode())
        action = payload.get("action")
        client_id = payload.get("client_id")

        if not action or not client_id:
            logger.warning("Dropped invalid MQTT request (missing action/client_id)")
            return

        logger.info(f"Processing '{action}' for client '{client_id}'")

        result: Dict[str, Any] = {"success": False, "message": "Unknown action"}

        # Request dispatcher.
        if action == "login":
            result = handle_login(payload)
        elif action == "register":
            result = handle_register(payload)
        elif action == "get_config":
            result = {"success": True, "data": handle_get_config(payload)}
        elif action == "get_all_configs":
            result = {"success": True, "data": handle_get_all_configs(payload)}
        elif action == "add_element":
            result = handle_add_element(payload)
        elif action == "update_status":
            result = handle_update_status(payload)
        elif action == "delete_element":
            result = handle_delete_element(payload)
        elif action == "rename_element":
            result = handle_rename_element(payload)
        elif action == "weather":
            result = handle_weather_proxy(payload)

        # Wrap response with original request_id if applicable for async correlation.
        response_payload = result
        if "request_id" in payload:
            response_payload["request_id"] = payload["request_id"]

        # Publish response to instance-specific topic.
        response_topic = f"{RESPONSE_TOPIC_PREFIX}{client_id}"
        client.publish(response_topic, json.dumps(response_payload))

    except Exception as e:
        logger.error(f"Fatal error in MQTT message handler: {e}")

def main() -> None:
    """
    Service entry point. Initializes the MQTT client and starts the main loop.
    """
    try:
        # Compatibility handling for Paho MQTT 2.x versions.
        try:
            client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION1, client_id="DeviceManagerService")
        except AttributeError:
            client = mqtt.Client(client_id="DeviceManagerService")

        client.on_connect = on_mqtt_connect
        client.on_message = on_mqtt_message

        logger.info(f"Starting Device Manager Service at {BROKER}...")
        client.connect(BROKER, PORT, 60)
        client.loop_forever()
    except Exception as e:
        logger.critical(f"FATAL SERVICE CRASH: {e}")
        # Keep window open for diagnostic visibility.
        import time
        time.sleep(10)

if __name__ == "__main__":
    main()
