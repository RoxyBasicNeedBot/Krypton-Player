# main.py
#
# Copyright 2026 Diego Povliuk
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU General Public License as published by
# the Free Software Foundation, either version 3 of the License, or
# (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.
#
# SPDX-License-Identifier: GPL-3.0-or-later

import logging
import os
import sys
from gettext import gettext as _
from typing import cast

import gi

gi.require_version("Adw", "1")
gi.require_version("Gdk", "4.0")
gi.require_version("Gio", "2.0")
gi.require_version("GObject", "2.0")
gi.require_version("GLib", "2.0")
gi.require_version("Gtk", "4.0")
gi.require_version("GdkX11", "4.0")
gi.require_version("GdkWayland", "4.0")
gi.require_version("Pango", "1.0")

from gi.repository import Adw, Gio, GLib, Gtk

from .appearance import install_appearance_manager
from .crash_reporting import (
    detect_packaging_runtime,
    flush_crash_reporting,
    init_crash_reporting,
)
from .mpris import MPRIS
from .preferences import Preferences, settings
from .save_session import is_same_playlist
from .window import KryptonWindow

logger = logging.getLogger(__name__)

os.environ["GSK_RENDERER"] = "gl"

# Set the icon shown in gnome sound settings
os.environ["PIPEWIRE_PROPS"] = '{application.icon-name="io.github.roxybasicneedbot.Krypton-Player"}'


class KryptonApplication(Adw.Application):
    """The main application singleton class."""

    def __init__(self):
        flags = Gio.ApplicationFlags.HANDLES_OPEN
        if detect_packaging_runtime() == "snap":
            # Strict Snap confinement denies custom D-Bus well-known name ownership
            # without a store-reviewed dbus slot; non-unique preserves app_id & icon.
            flags |= Gio.ApplicationFlags.NON_UNIQUE
        super().__init__(
            application_id="io.github.roxybasicneedbot.Krypton-Player",
            flags=flags,
            resource_base_path="/io/github/roxybasicneedbot/Krypton-Player",
        )

        self.mpris = MPRIS(self)

        self.can_restore_session = True

        self.add_main_option(
            "new-window",
            ord("n"),
            GLib.OptionFlags.NONE,
            GLib.OptionArg.NONE,
            "Open a new window",
            None,
        )

        self.connect("shutdown", self._on_shutdown)

    def do_startup(self):
        Adw.Application.do_startup(self)
        install_appearance_manager(settings, get_windows_fn=getattr(self, "get_windows", None))

        self._create_action("new-window", lambda *a: self.activate(), ["<primary>n"])
        self._create_action("quit", lambda *a: self.quit(), ["<primary>q"])
        self._create_action("about", self._on_about_action)
        self._create_action(
            "preferences", self._on_preferences_action, ["<primary>comma"]
        )

    def do_activate(self):
        should_auto_resize = self.can_restore_session

        win = KryptonWindow(application=self)

        if should_auto_resize and settings.get_boolean("save-session"):
            # realize or present from save_session.py
            return

        win.realize()
        win.set_win_size_and_present()

    def do_open(self, files, n_files, hint):
        self.can_restore_session = False
        win: KryptonWindow = cast(KryptonWindow, self.props.active_window)
        is_first_win = not win
        open_new = settings.get_boolean("open-new-windows") or is_first_win

        if open_new:
            win = KryptonWindow(application=self)
            win.start_page.set_visible(False)

            win.realize()

        if not open_new:
            win.present()
            if is_same_playlist(win.mpv.playlist):
                win.mpv.write_watch_later_config()
            win.mpv.stop()

        for gfile in files:
            if path := gfile.get_path():
                if os.path.exists(path):
                    win._browse_mode = False
                    win.mpv.loadfile(path, "append-play")
                    continue
            elif path := gfile.get_uri():
                win._browse_mode = False
                win.mpv.loadfile(path, "append-play")
                continue

            win.set_win_size_and_present()
            win.show_toast(_("File Error") + f": {path}")

        if not is_first_win:
            # Pause previous opened windows
            for window in self.get_windows():
                w = cast(KryptonWindow, window)
                w.mpv.command_async("set", "pause", w != win)

        win.hide_ui_timeout()

    def do_handle_local_options(self, options: GLib.VariantDict):
        # Copied from showtime: https://gitlab.gnome.org/GNOME/showtime/-/blob/25066ad0ca1c20bd8b9f6f776f5be75b31277039/showtime/main.py#L211-224
        """Handle local command line arguments."""
        flags = self.get_flags()
        try:
            self.register()  # This is so props.is_remote works
        except GLib.Error as exc:
            if flags & Gio.ApplicationFlags.NON_UNIQUE:
                raise
            logger.warning(
                "Unique D-Bus registration denied (%s); continuing in non-unique mode",
                exc.message,
            )
            self.set_flags(flags | Gio.ApplicationFlags.NON_UNIQUE)
            self.register()

        if self.props.is_remote:
            if options.contains("new-window"):
                return -1

            print(
                "Krypton Player is running, to open a new window, run with --new-window."
            )
            return 0

        return -1

    def _on_preferences_action(self, *args):
        """Callback for the app.preferences action."""
        preferences = Preferences(self.props.active_window)
        preferences.present(self.props.active_window)

    def _on_about_action(self, *args):
        """Callback for the app.about action."""
        APP_VERSION = sys.modules["__main__"].VERSION
        about = Adw.AboutDialog(
            application_name=_("Krypton Player"),
            application_icon="io.github.roxybasicneedbot.Krypton-Player",
            developer_name="RoxyBasicNeedBot",
            version=APP_VERSION,
            copyright="© 2026 RoxyBasicNeedBot",
            website="https://github.com/RoxyBasicNeedBot/Krypton-Player",
            issue_url="https://github.com/RoxyBasicNeedBot/Krypton-Player/issues",
            license_type=Gtk.License.GPL_3_0,
        )
        try:
            # Translators: Replace "translator-credits" with your name/username, and optionally an email or URL.
            about.set_translator_credits(_("translator-credits"))
        except NameError:
            pass

        about.add_acknowledgement_section(
            None,
            [
                "Cine https://github.com/diegopvlk/Cine",
                "Screenbox https://github.com/huynhsontung/Screenbox",
                "MPV https://mpv.io/",
                "python-mpv https://pypi.org/project/python-mpv/",
                "Celluloid https://celluloid-player.github.io/",
                "Showtime https://apps.gnome.org/Showtime/",
                "Workbench https://apps.gnome.org/Workbench/",
            ],
        )

        about.add_link(
            _("GitHub Repository"),
            "https://github.com/RoxyBasicNeedBot/Krypton-Player",
        )

        about.add_link(
            _("Telegram Community"),
            "https://t.me/KryptonPlayer",
        )

        about.present(self.props.active_window)

    def _create_action(self, name, callback, shortcuts=None):
        """Add an application action."""
        action = Gio.SimpleAction.new(name, None)
        action.connect("activate", callback)
        self.add_action(action)
        if shortcuts:
            self.set_accels_for_action(f"app.{name}", shortcuts)

    def _on_shutdown(self, *args):
        for win in self.get_windows():
            win.close()
        flush_crash_reporting(timeout=5.0)


def main(version):
    """The application's entry point."""
    init_crash_reporting(
        version,
        is_enabled_fn=lambda: settings.get_boolean("crash-reporting-enabled"),
    )
    app = KryptonApplication()
    return app.run(sys.argv)
