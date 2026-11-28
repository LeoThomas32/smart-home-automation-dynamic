"""
Graphical Interface for the Home Automation Simulator.

This module builds a multi-level dashboard using Tkinter. It displays
the hierarchy of floors, rooms, and devices and provides interactive
controls for toggling device states and viewing real-time updates.
"""

import logging
import tkinter as tk
from tkinter import messagebox, ttk
from typing import Dict, List, Any, Optional
import json

logger = logging.getLogger(__name__)

# Visual representation mapping for different device categories.
DEVICE_ICONS: Dict[str, str] = {
    "fan": "🌀", "light": "💡", "ac": "❄️", "tv": "📺",
    "heater": "🔥", "fridge": "🧊", "induction_cooker": "🍳",
}

# Color palette for the UI.
BG_MAIN = "#f0f2f5"
BG_HEADER = "#1a1a2e"
BG_ROOM = "#ffffff"
BG_FLOOR = "#e8ecf0"
BG_FOOTER = "#dde1e7"

COLOR_BADGE_ON = "#27ae60"
COLOR_BADGE_OFF = "#bdc3c7"
COLOR_BTN_ON = "#27ae60"
COLOR_BTN_OFF = "#e74c3c"

COLOR_TEXT_DARK = "#2c3e50"
COLOR_TEXT_SUBTLE = "#2d3748"
COLOR_TEXT_MUTED = "#a0aec0"

class DashboardUI:
    """
    Manages the main simulator dashboard window and its components.
    Provides a real-time visualization of the smart home state.
    """

    def __init__(self, mqtt_handler: Any, user_id: str, house_id: str, houses_config: List[Dict[str, Any]]) -> None:
        """
        Initializes the UI with a specific configuration.

        Args:
            mqtt_handler: Instance of MQTTHandler for network communication.
            user_id: Current user ID.
            house_id: Selected house ID.
            houses_config: Hierarchical list of houses and children.
        """
        self.mqtt_handler = mqtt_handler
        self.user_id = user_id
        self.house_id = house_id
        self.houses_config = houses_config

        # Flags and caches for UI management.
        self.should_restart: bool = False
        self.device_states: Dict[str, str] = {}
        self.device_controls: Dict[str, Dict[str, tk.Widget]] = {}

        # Register callback for remote configuration updates.
        self.mqtt_handler.on_config_received = self._on_config_updated

        self._init_window()
        self._setup_layout()
        self.root.protocol("WM_DELETE_WINDOW", self.on_close)

    def _on_config_updated(self, new_config: List[Dict[str, Any]]) -> None:
        """
        Callback triggered when the backend reports a structural change.

        Args:
            new_config: The updated hierarchical configuration.
        """
        self.houses_config = new_config
        # Dispatch UI rebuild to the main thread.
        self.root.after(0, self._rebuild_ui)

    def _rebuild_ui(self) -> None:
        """
        Clears and re-renders the device grid to reflect structural changes.
        """
        self.device_controls.clear()
        self._render_content(self._scroll_container)
        self._update_summary()

    def _init_window(self) -> None:
        """
        Configures the root Tkinter window properties.
        """
        self.root = tk.Tk()
        self.root.title(f"Home Simulator — {self.user_id.upper()}")
        self.root.geometry("880x700")
        self.root.minsize(720, 500)
        self.root.configure(bg=BG_MAIN)

    def _setup_layout(self) -> None:
        """
        Builds the primary UI sections (Header, Body, Footer).
        """
        self._build_header()
        self._build_scroll_area()
        self._build_footer()

    def _build_header(self) -> None:
        """
        Builds the top navigation and status bar.
        """
        header = tk.Frame(self.root, bg=BG_HEADER)
        header.pack(fill=tk.X)

        # Find current house display name.
        h_data = next((h for h in self.houses_config if h['id'].lower() == self.house_id.lower()), {})
        title: str = h_data.get('name', self.house_id).title()

        tk.Label(header, text=f"🏠  {title}", font=("Helvetica", 18, "bold"),
                 bg=BG_HEADER, fg="white", padx=20, pady=12).pack(side=tk.LEFT)

        info_box = tk.Frame(header, bg=BG_HEADER)
        info_box.pack(side=tk.RIGHT, padx=20, pady=8)

        tk.Label(info_box, text=f"Active User: {self.user_id}", font=("Helvetica", 10),
                 bg=BG_HEADER, fg=COLOR_TEXT_MUTED).pack(anchor="e")

        self.status_led = tk.Label(info_box, text="● Online (MQTT)", font=("Helvetica", 10),
                                   bg=BG_HEADER, fg=COLOR_BADGE_ON)
        self.status_led.pack(anchor="e")

    def _build_scroll_area(self) -> None:
        """
        Builds a scrollable container for the dynamic house content.
        """
        outer = tk.Frame(self.root, bg=BG_MAIN)
        outer.pack(fill=tk.BOTH, expand=True, padx=12, pady=(10, 0))

        canvas = tk.Canvas(outer, bg=BG_MAIN, highlightthickness=0)
        scrollbar = ttk.Scrollbar(outer, orient="vertical", command=canvas.yview)

        self._scroll_container = tk.Frame(canvas, bg=BG_MAIN)
        self._scroll_container.bind("<Configure>", lambda e: canvas.configure(scrollregion=canvas.bbox("all")))

        canvas.create_window((0, 0), window=self._scroll_container, anchor="nw")
        canvas.configure(yscrollcommand=scrollbar.set)

        canvas.pack(side=tk.LEFT, fill=tk.BOTH, expand=True)
        scrollbar.pack(side=tk.RIGHT, fill=tk.Y)

        self._render_content(self._scroll_container)

    def _build_footer(self) -> None:
        """
        Builds the bottom info bar.
        """
        footer = tk.Frame(self.root, bg=BG_FOOTER, pady=10)
        footer.pack(fill=tk.X, padx=12, pady=(6, 12))

        self.summary_text = tk.Label(footer, text="", font=("Helvetica", 10),
                                     bg=BG_FOOTER, fg=COLOR_TEXT_DARK)
        self.summary_text.pack(side=tk.LEFT, padx=12)
        self._update_summary()

    def _render_content(self, parent: tk.Frame) -> None:
        """
        Renders floors and rooms based on the provided configuration.

        Args:
            parent: The Tkinter container to render into.
        """
        for widget in parent.winfo_children():
            widget.destroy()

        h_data = next((h for h in self.houses_config if h['id'].lower() == self.house_id.lower()), {})
        floors = h_data.get("floors", [])

        if not floors:
            tk.Label(parent, text="No structure found for this house.",
                     bg=BG_MAIN, fg="red", pady=30).pack()
            return

        for floor in floors:
            # Floor Title
            f_bar = tk.Frame(parent, bg=BG_FLOOR)
            f_bar.pack(fill=tk.X, pady=(16, 6))
            tk.Label(f_bar, text=f"  📐 {floor['name'].upper()}", font=("Helvetica", 11, "bold"),
                     bg=BG_FLOOR, fg=COLOR_TEXT_DARK, pady=8).pack(side=tk.LEFT)

            # Room Grid
            grid = tk.Frame(parent, bg=BG_MAIN)
            grid.pack(fill=tk.X, pady=(0, 8))
            grid.columnconfigure(0, weight=1)
            grid.columnconfigure(1, weight=1)

            for idx, room in enumerate(floor.get("rooms", [])):
                row, col = divmod(idx, 2)
                self._render_room_card(grid, floor['id'], room, row, col)

    def _render_room_card(self, parent: tk.Frame, floor_id: str, room: Dict[str, Any], row: int, col: int) -> None:
        """
        Renders a single room container within the grid.

        Args:
            parent: The parent grid container.
            floor_id: ID of the parent floor.
            room: Room configuration dictionary.
            row: Grid row index.
            col: Grid column index.
        """
        card = tk.Frame(parent, bg=BG_ROOM, relief=tk.SOLID, bd=1)
        card.grid(row=row, column=col, padx=8, pady=8, sticky="nsew")

        title = tk.Frame(card, bg=COLOR_TEXT_DARK)
        title.pack(fill=tk.X)
        tk.Label(title, text=f"  {room['name']}", font=("Helvetica", 10, "bold"),
                 bg=COLOR_TEXT_DARK, fg="white", pady=8).pack(side=tk.LEFT)

        body = tk.Frame(card, bg=BG_ROOM)
        body.pack(fill=tk.X, padx=12, pady=10)

        for device in room.get("devices", []):
            self._render_device_row(body, floor_id, room['id'], device)

    def _render_device_row(self, parent: tk.Frame, floor_id: str, room_id: str, device: Dict[str, Any]) -> None:
        """
        Renders a toggleable row for a specific device.

        Args:
            parent: The room body container.
            floor_id: ID of the parent floor.
            room_id: ID of the parent room.
            device: Device configuration dictionary.
        """
        f_id, r_id, d_type, d_id = (floor_id.lower(), room_id.lower(),
                                    device['type'].lower(), device['id'].lower())
        key: str = f"{f_id}_{r_id}_{d_type}_{d_id}"

        # Resolve state from MQTT history or initial config.
        state: str = self.mqtt_handler.last_known_states.get(key, device.get('status', 'OFF'))
        self.device_states[key] = state

        row = tk.Frame(parent, bg=BG_ROOM)
        row.pack(fill=tk.X, pady=5)

        icon: str = DEVICE_ICONS.get(d_type, "🔌")
        tk.Label(row, text=f"{icon}  {device['name']}", font=("Helvetica", 10),
                 bg=BG_ROOM, fg=COLOR_TEXT_SUBTLE, width=20, anchor="w").pack(side=tk.LEFT)

        badge = tk.Label(row, text=f" {state} ", font=("Helvetica", 9, "bold"),
                         bg=COLOR_BADGE_ON if state == "ON" else COLOR_BADGE_OFF,
                         fg="white" if state == "ON" else "#7f8c8d", width=6)
        badge.pack(side=tk.LEFT, padx=(0, 10))

        btn = tk.Button(row, text="OFF" if state == "ON" else "ON", font=("Helvetica", 9),
                        bg=COLOR_BTN_OFF if state == "ON" else COLOR_BTN_ON,
                        fg="white", width=4, relief=tk.FLAT,
                        command=lambda k=key, fi=f_id, ri=r_id, dt=d_type, di=d_id:
                        self._handle_toggle(fi, ri, dt, di, k))
        btn.pack(side=tk.LEFT)

        # Store widgets for remote update access.
        self.device_controls[key] = {"badge": badge, "btn": btn}

    def _handle_toggle(self, floor_id: str, room_id: str, device_type: str, device_id: str, key: str) -> None:
        """
        Toggles a device state and propagates changes to the network and backend.

        Args:
            floor_id: ID of the floor.
            room_id: ID of the room.
            device_type: Device category.
            device_id: Unique device ID.
            key: Internal state key.
        """
        current: str = self.device_states.get(key, "OFF")
        target: str = "ON" if current == "OFF" else "OFF"

        self.device_states[key] = target
        self._sync_device_ui(key, target)
        self._update_summary()

        # 1. Broadcast live status (App update).
        self.mqtt_handler.publish_device_status(floor_id, room_id, device_type, device_id, target)

        # 2. Persist in database (Backend update).
        req: Dict[str, Any] = {
            "action": "update_status",
            "client_id": self.mqtt_handler.instance_client_id,
            "username": self.user_id.lower(),
            "house_id": self.house_id.lower(),
            "floor_id": floor_id.lower(),
            "room_id": room_id.lower(),
            "device_id": device_id.lower(),
            "status": target
        }
        self.mqtt_handler.client.publish("home/service/request", json.dumps(req))

    def _sync_device_ui(self, key: str, state: str) -> None:
        """
        Updates colors and text of a device row to reflect its new state.

        Args:
            key: Internal state key.
            state: New status ('ON' or 'OFF').
        """
        if key not in self.device_controls:
            return
        is_on: bool = (state == "ON")
        widgets: Dict[str, tk.Widget] = self.device_controls[key]
        widgets["badge"].config(text=f" {state} ", bg=COLOR_BADGE_ON if is_on else COLOR_BADGE_OFF)
        widgets["btn"].config(text="OFF" if is_on else "ON", bg=COLOR_BTN_OFF if is_on else COLOR_BTN_ON)

    def update_device_status(self, info: Dict[str, str], status: str) -> None:
        """
        External entry point for network-driven status updates.

        Args:
            info: Parsed device info from topic.
            status: New status received via MQTT.
        """
        f_id, r_id, d_type, d_id = (info['floor_id'].lower(), info['room_id'].lower(),
                                    info['device_type'].lower(), info['device_id'].lower())
        key: str = f"{f_id}_{r_id}_{d_type}_{d_id}"
        status = status.upper()

        self.device_states[key] = status
        if key in self.device_controls:
            self.root.after(0, lambda: self._sync_device_ui(key, status))
        else:
            # If the device is unknown, it might be new. Request configuration refresh.
            client_id: str = self.mqtt_handler.instance_client_id
            req: Dict[str, Any] = {"action": "get_config", "username": self.user_id, "client_id": client_id}
            self.mqtt_handler.client.publish("home/service/request", json.dumps(req))

        self.root.after(0, self._update_summary)

    def _update_summary(self) -> None:
        """
        Refreshes the footer summary text with current device counts.
        """
        on_count: int = sum(1 for s in self.device_states.values() if s == "ON")
        self.summary_text.config(text=f"Active Devices: {on_count} / {len(self.device_states)}")

    def run(self) -> None:
        """
        Launches the Tkinter main event loop.
        """
        self.root.mainloop()

    def on_close(self) -> None:
        """
        Cleanup handler for when the window is closed.
        Disconnects MQTT and terminates the application.
        """
        self.mqtt_handler.disconnect()
        self.root.destroy()
