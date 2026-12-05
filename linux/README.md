<img style="vertical-align: middle;" src="data/icons/hicolor/scalable/apps/io.github.roxybasicneedbot.Krypton-Player.svg" width="112" height="112" align="left">

### Krypton Player (Linux)

Modern Linux video and music player powered by GTK4, Libadwaita, and libmpv.

<br>

- **GitHub**: https://github.com/RoxyBasicNeedBot/Krypton-Player
- **Issues**: https://github.com/RoxyBasicNeedBot/Krypton-Player/issues
- **Telegram**: https://t.me/KryptonPlayer

### Features

- **Screenbox-Inspired Shell** — Collapsible navigation sidebar, Home recent cards, Folder & Video grid, Music library (Songs / Albums / Artists), Play Queue, and floating Mini-Player
- **MPV-Based Cinema Viewport** — Hardware-accelerated `libmpv` OpenGL rendering with clean auto-hiding OSD controls
- **Audio & Subtitles** — Full track selection, sync offsets, speed presets, A-B loop, and video equalizer/flip controls
- **Desktop Integration** — MPRIS2 media keys, file-manager associations, and XDG Portal support for Flatpak

### Screenshots

<p align="center"><img src="screenshots/window.png" alt="Home and Sidebar"/></p>

<div>
  <details>
    <summary>More Screenshots (Expand):</summary><br>
      <p align="center"><img src="screenshots/options.png" alt="Videos Library"/></p>
      <p align="center"><img src="screenshots/music.png" alt="Music Library and Mini-Player"/></p>
      <p align="center"><img src="screenshots/video.png" alt="Cinema Playback"/></p>
      <p align="center"><img src="screenshots/preferences.png" alt="Settings"/></p>
  </details>
</div>

### Build from Source

```bash
cd linux
meson setup _build --prefix="$HOME/.local"
meson compile -C _build
meson install -C _build
```

### Flathub / Flatpak Manifest

- Local / GNOME Builder manifest: `build-aux/flatpak/io.github.roxybasicneedbot.Krypton-Player.json`
- Flathub submission manifest: `build-aux/flatpak/flathub/io.github.roxybasicneedbot.Krypton-Player.json`

Validate locally with:

```bash
flatpak run --command=flatpak-builder-lint org.flatpak.Builder manifest build-aux/flatpak/flathub/io.github.roxybasicneedbot.Krypton-Player.json
```

### Acknowledgements & License

Licensed under the **GNU General Public License v3.0 (GPL-3.0-or-later)**. Based on upstream work from [Cine](https://github.com/diegopvlk/Cine).
