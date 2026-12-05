---
name: linux-video-player-integration
description: >
  Use this skill whenever configuring Linux desktop permissions, default video player
  registration (`xdg-mime` / `gio mime`), XDG portals, video MIME types, hardware-accelerated
  GStreamer/libmpv playback, and MPRIS2 D-Bus integration for Krypton Player on Linux.
---

# Linux Video Player Integration & Permissions Skill

## 1. Default Video Player & File Associations
To appear in "Open With" menus and become the default Linux video player:
1. Install `<AppID>.desktop` to `~/.local/share/applications/` (native `.tar.xz`) or `/app/share/applications/` (Flatpak).
2. Include `Exec=<binary> %U` and `SingleMainWindow=true` (with single-instance `Gio.ApplicationFlags.HANDLES_OPEN` so opening a video from Nautilus/Dolphin focuses the running window and loads the file immediately).
3. Declare comprehensive MIME types:
   - Video: `video/mp4`, `video/x-matroska`, `video/webm`, `video/x-msvideo`, `video/avi`, `video/quicktime`, `video/x-flv`, `video/mpeg`, `video/mp2t`, `video/ogg`, `video/3gpp`, `video/3gpp2`, `video/x-ms-wmv`, `video/x-ms-asf`, `video/mp2p`, `video/divx`, `video/x-ogm+ogg`, `application/x-matroska`, `application/vnd.rn-realmedia`, `application/vnd.rn-realmedia-vbr`
   - Audio & Playlists: `audio/mpeg`, `audio/flac`, `audio/ogg`, `audio/mp4`, `audio/x-wav`, `audio/webm`, `audio/opus`, `audio/aac`, `audio/x-matroska`, `application/x-mpegurl`, `audio/x-mpegurl`, `application/vnd.apple.mpegurl`, `application/ogg`
   - Stream Schemes: `x-scheme-handler/rtsp`, `x-scheme-handler/mms`
4. Refresh desktop database: `update-desktop-database ~/.local/share/applications`.
5. Register as default handler:
   - Prefer `gio mime <mimetype> <AppID>.desktop` or `xdg-mime default <AppID>.desktop <mimetype>`.
   - Note: Inside a strict Flatpak sandbox, `xdg-mime` cannot overwrite host `mimeapps.list` directly unless launched on the host or via system settings; detect `/.flatpak-info` and provide both direct host integration for `.tar.xz` installs and clear GNOME/KDE Default Applications instructions + `flatpak` check inside sandbox.

## 2. File & Device Permissions
- **Native / `.tar.xz`:** Full access to user folders, mounted drives (`/media`, `/run/media`), and XDG dirs (`xdg-user-dir VIDEOS`, `xdg-user-dir DOWNLOAD`, `xdg-user-dir MUSIC`).
- **Flatpak Sandbox:**
  - Use `Gtk.FileChooserNative` so `xdg-desktop-portal` transparently prompts and grants persistent file descriptors to files outside `~/Videos` (including external USB drives and arbitrary directories).
  - Declare `--filesystem=xdg-videos`, `--filesystem=xdg-download:ro`, `--filesystem=xdg-music:ro`, `--filesystem=xdg-run/gvfsd` (GVFS SMB/SFTP/MTP).
  - Declare `--device=dri` for VA-API / OpenGL / Vulkan hardware decoding.
  - Declare `--socket=wayland`, `--socket=fallback-x11`, `--share=ipc`, `--socket=pulseaudio`, `--share=network`.

## 3. Native Playback & MPRIS2 D-Bus
- Render video natively via GStreamer (`playbin3` / `gtkglsink` / `gtksink` + `equalizer-nbands` + `glcolorbalance`) or `libmpv` behind a transparent UI overlay.
- Expose `org.mpris.MediaPlayer2` and `org.mpris.MediaPlayer2.Player` on session bus name `org.mpris.MediaPlayer2.<AppID>` (or `org.mpris.MediaPlayer2.KryptonPlayer` natively) via `Gio.DBus` so desktop media widgets and hardware Play/Pause/Next/Prev keys work seamlessly.
- Inhibit session idle/screensaver (`Gtk.Application.inhibit`) only while actively playing video.
