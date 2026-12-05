---
name: flathub-packaging
description: >
  Use this skill whenever building, configuring, validating, or troubleshooting Flatpak
  and Flathub packages for Linux desktop applications (especially video players like Krypton
  Player). Covers App ID naming (`io.github.*`), `org.freedesktop.Platform` 25.08 / `org.gnome.Platform`
  runtimes, `codecs-extra`, offline Flathub builds, `.tar.xz` source archives, `.desktop` and
  AppStream `.metainfo.xml` validation, and `flatpak-builder-lint`.
---

# Flathub & Flatpak Packaging Skill

## 1. Application ID Rules
- Must use reverse-DNS syntax (`tld.domain.AppName`), never ending with `.desktop`.
- For GitHub-hosted projects without a custom domain, Flathub allows `io.github.<github-user-or-org>.<AppName>` matching the exact repository path (e.g., `io.github.roxybasicneedbot.Krypton-Player` for `https://github.com/RoxyBasicNeedBot/Krypton-Player`).
- Manifest filename, `.desktop` filename, `.metainfo.xml` filename, `<id>`, `<launchable>`, and icon filename MUST match the App ID verbatim.

## 2. Runtime & Multimedia Codecs (25.08+ / GNOME 48-49)
- In `org.freedesktop.Platform` **25.08+** (and `org.gnome.Platform` **48/49** based on it), `org.freedesktop.Platform.ffmpeg-full` is **deprecated** and replaced by the auto-downloaded `org.freedesktop.Platform.codecs-extra` runtime extension.
- Do not add obsolete `ffmpeg-full` extension boilerplate for 25.08+ manifests.
- Hardware video decoding (VA-API / NVDEC) uses `--device=dri` and host GPU extensions (`org.freedesktop.Platform.VAAPI.Intel`, `org.freedesktop.Platform.VAAPI.nvidia`, Mesa).

## 3. Strict Offline Flathub Build Rules
- Flathub build servers run **without internet access**.
- Every source, archive, and dependency MUST be declared in the manifest with `url` and exact `sha256` checksum.
- No unapproved precompiled binaries inside the PR.
- For package ecosystems, use official `flatpak-builder-tools` generators:
  - Node/React: `flatpak-node-generator` -> `node-sources.json`
  - Rust/Cargo: `flatpak-cargo-generator.py` -> `cargo-sources.json`
  - Python: `flatpak-pip-generator` -> `python3-deps.json`
  - Gradle/Maven/KMP: offline Gradle/Maven cache repo + `--offline`
- For `.tar.xz` source releases in the manifest:
  ```yaml
  sources:
    - type: archive
      url: https://github.com/RoxyBasicNeedBot/Krypton-Player/releases/download/vX.Y.Z/KryptonPlayer-source-vX.Y.Z.tar.xz
      sha256: <exact-sha256>
  ```

## 4. Video Player `finish-args` (Least Privilege)
- Display & GPU accel:
  - `--socket=wayland`
  - `--socket=fallback-x11`
  - `--share=ipc`
  - `--device=dri`
- Audio:
  - `--socket=pulseaudio` (bridges cleanly to PipeWire & PulseAudio)
- Network (TMDB/IMDb/Lyrics/Subtitles/Cloud):
  - `--share=network`
- File access (avoid `--filesystem=host` to pass `flatpak-builder-lint` & Flathub review):
  - `--filesystem=xdg-videos`
  - `--filesystem=xdg-download:ro`
  - `--filesystem=xdg-music:ro`
  - `--filesystem=xdg-run/gvfsd`
  - Rely on `xdg-desktop-portal` (`Gtk.FileChooserNative` / Portal) for arbitrary directories & external drives.
- Media keys & desktop player controls:
  - `--own-name=org.mpris.MediaPlayer2.<AppID>`

## 5. Required Metadata & Validation
- `.desktop`: `/app/share/applications/<AppID>.desktop`
  - `Exec=<binary> %U`
  - `Icon=<AppID>`
  - `Categories=AudioVideo;Audio;Video;Player;GTK;`
  - `MimeType=video/mp4;video/x-matroska;...`
- `.metainfo.xml`: `/app/share/metainfo/<AppID>.metainfo.xml`
  - `<metadata_license>CC0-1.0</metadata_license>`
  - `<project_license>GPL-3.0-or-later</project_license>`
  - `<launchable type="desktop-id"><AppID>.desktop</launchable>`
  - `<provides><binary><binary></provides>`
  - `<mimetypes>` matching `.desktop`
  - `<screenshots>` showing clean app window only (no extra marketing text outside frame; <= 1000x700 or 2000x1400 HiDPI)
  - `<content_rating type="oars-1.1"/>`
- Icons: scalable SVG in `/app/share/icons/hicolor/scalable/apps/<AppID>.svg` and/or PNGs (`128x128`, `256x256`, `512x512`) without baked drop shadows.
- Validation commands:
  - `desktop-file-validate <AppID>.desktop`
  - `appstreamcli validate --no-net <AppID>.metainfo.xml`
  - `flatpak run --command=flathub-build org.flatpak.Builder --install --force-clean build-dir <manifest>`
  - `flatpak run --command=flatpak-builder-lint org.flatpak.Builder manifest <manifest>`
  - `flatpak run --command=flatpak-builder-lint org.flatpak.Builder repo repo`
