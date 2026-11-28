"""
Entry point for the Home Automation Simulator application.

This script coordinates the selection of a user and house to simulate,
initializes the MQTT communication handler, and launches the dashboard UI.
"""

import logging
import tkinter as tk
from tkinter import messagebox, ttk
from typing import Any, Dict, List, Optional, Tuple
import json
import paho.mqtt.client as mqtt
import uuid

from config import BROKER, PORT
from mqtt_handler import MQTTHandler
from ui import DashboardUI

# Configure logging for the simulator.
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s — %(levelname)-8s — %(name)s — %(message)s"
)

logger = logging.getLogger(__name__)


class SelectorWindow:
    """
    Provides a startup window to select which user and house to simulate.
    Fetches available configurations from the backend service via MQTT.
    """

    def __init__(self) -> None:
        """Initializes the selector window and MQTT client."""
        self.user_id = None
        self.house_id = None
        self.full_config = None
        self.all_data = []

        self.root = tk.Tk()
        self.root.title("Simulator Control Center")
        self.root.geometry("400x350")
        self.root.resizable(False, False)
        self.root.configure(bg="#f0f2f5")

        # Unique ID for this selector instance.
        self.client_id = f"Selector_{uuid.uuid4().hex[:6]}"

        # Correct for newer paho-mqtt 2.x
        try:
            self.mqtt_client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION1, client_id=self.client_id)
        except AttributeError:
            self.mqtt_client = mqtt.Client(client_id=self.client_id)

        self.mqtt_client.on_message = self._on_mqtt_message
        self.mqtt_client.connect(BROKER, PORT)
        self.mqtt_client.subscribe(f"home/service/response/{self.client_id}")
        self.mqtt_client.loop_start()

        self._build_ui()
        self._refresh_users()

    def _on_mqtt_message(self, client: mqtt.Client, userdata: Any, msg: mqtt.MQTTMessage) -> None:
        """
        Processes responses from the backend service.

        Args:
            client: The MQTT client instance.
            userdata: Private user data.
            msg: The received message.
        """
        try:
            resp: Dict[str, Any] = json.loads(msg.payload.decode())
            data = resp.get("data", resp)

            if isinstance(data, list):
                self.all_data = data
                logger.info("Received all user configurations via MQTT")

        except Exception as e:
            logger.error(f"Error parsing MQTT response: {e}")

    def _build_ui(self) -> None:
        """Constructs the selector UI layout."""
        header = tk.Frame(self.root, bg="#1a1a2e")
        header.pack(fill=tk.X)

        tk.Label(
            header,
            text="Simulator Selector",
            font=("Helvetica", 15, "bold"),
            bg="#1a1a2e",
            fg="white",
            pady=18
        ).pack()

        body = tk.Frame(self.root, bg="#f0f2f5")
        body.pack(fill=tk.BOTH, expand=True, padx=24, pady=16)

        tk.Label(body, text="Select User to Simulate:", bg="#f0f2f5").pack(fill=tk.X)

        user_frame = tk.Frame(body, bg="#f0f2f5")
        user_frame.pack(fill=tk.X, pady=(4, 15))

        self.user_var = tk.StringVar()

        self.user_cb = ttk.Combobox(
            user_frame,
            textvariable=self.user_var,
            state="readonly"
        )
        self.user_cb.pack(side=tk.LEFT, fill=tk.X, expand=True)
        self.user_cb.bind("<<ComboboxSelected>>", self._on_user_changed)

        tk.Button(
            user_frame,
            text="↻",
            command=self._refresh_users,
            bg="#2980b9",
            fg="white",
            width=3
        ).pack(side=tk.LEFT, padx=(5, 0))

        tk.Label(body, text="Select House:", bg="#f0f2f5").pack(fill=tk.X)

        self.house_var = tk.StringVar()

        self.house_cb = ttk.Combobox(
            body,
            textvariable=self.house_var,
            state="readonly"
        )
        self.house_cb.pack(fill=tk.X, pady=(4, 15))

        tk.Button(
            body,
            text="Start Simulator",
            command=self._on_start,
            bg="#27ae60",
            fg="white",
            font=("Helvetica", 11, "bold"),
            pady=10
        ).pack(fill=tk.X)

    def _refresh_users(self) -> None:
        """Requests a fresh list of user configurations from the backend."""
        self.all_data = []
        self.user_cb["values"] = []
        self.house_cb["values"] = []
        self.user_var.set("")
        self.house_var.set("")

        req = {
            "action": "get_all_configs",
            "client_id": self.client_id
        }

        self.mqtt_client.publish("home/service/request", json.dumps(req))
        logger.info("Requested all configs from backend")

        # Poll for data arrival with a timeout.
        def check_data(attempts=0):
            if self.all_data:
                usernames = [u["username"] for u in self.all_data]
                self.user_cb["values"] = usernames

                if usernames:
                    self.user_cb.current(0)
                    self._on_user_changed(None)

            elif attempts < 30:
                self.root.after(100, lambda: check_data(attempts + 1))
            else:
                logger.warning("No users received from backend within timeout")

        check_data()

    def _on_user_changed(self, event: Any) -> None:
        """
        Updates the house dropdown when a different user is selected.

        Args:
            event: The Tkinter event object.
        """
        selection: str = self.user_var.get()

        user = next(
            (u for u in self.all_data if u["username"] == selection),
            None
        )

        if user:
            houses: List[str] = [h["id"] for h in user.get("houses", [])]
            self.house_cb["values"] = houses

            if houses:
                self.house_cb.current(0)
            else:
                self.house_var.set("")

    def _on_start(self) -> None:
        """Validates selection and closes the window to proceed to simulation."""
        username = self.user_var.get()
        house_id = self.house_var.get()

        if not username or not house_id:
            messagebox.showwarning(
                "Warning",
                "Please select both a user and a house"
            )
            return

        user = next(
            u for u in self.all_data
            if u["username"] == username
        )

        self.user_id = username
        self.full_config = user["houses"]
        self.house_id = house_id

        self.mqtt_client.loop_stop()
        self.mqtt_client.disconnect()
        self.root.destroy()

    def show(self) -> Tuple[Optional[str], Optional[str], Optional[List[Dict[str, Any]]]]:
        """
        Displays the window and returns the user's final selection.

        Returns:
            A tuple containing (user_id, house_id, config).
        """
        self.root.mainloop()
        return self.user_id, self.house_id, self.full_config


def main() -> None:
    """Main execution loop for the simulator application."""
    try:
        while True:
            # 1. User Selection Phase
            selector = SelectorWindow()
            user_id, house_id, config = selector.show()

            if not user_id or not house_id:
                break

            dashboard_ref = [None]

            def on_device_control(device_info, payload):
                """Bridge callback between MQTT and UI."""
                if dashboard_ref[0]:
                    dashboard_ref[0].update_device_status(device_info, payload)

            # 2. Simulation Phase
            mqtt_handler = MQTTHandler(
                BROKER,
                PORT,
                user_id,
                house_id,
                on_device_control=on_device_control
            )

            mqtt_handler.connect()

            dashboard = DashboardUI(
                mqtt_handler,
                user_id,
                house_id,
                config
            )

            dashboard_ref[0] = dashboard
            dashboard.run()

            # Exit if the user closed the window without requesting a restart.
            if not dashboard.should_restart:
                break
    except Exception as e:
        logger.critical(f"SIMULATOR CRASHED: {e}", exc_info=True)
        import time
        time.sleep(15)


if __name__ == "__main__":
    main()
