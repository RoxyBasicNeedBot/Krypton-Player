#!/usr/bin/env python3
"""Generate Windows multi-resolution BMP+PNG .ico, installer logo, and HiDPI MSIX visual assets.

Reads the master `logo.png` (1024x1024 RGBA) and generates:
1. `windows-rs/assets/icons/krypton.ico` (16..128 uncompressed 32-bit BGRA DIB/BMP + 256 PNG)
2. `windows-installer/msix/Assets/*.png` (scale-100/150/200 + targetsize-{16,24,32,48,256} + lightunplated)
"""

from __future__ import annotations

import argparse
import io
import struct
from pathlib import Path
from PIL import Image, ImageDraw

OBSIDIAN_BG = (11, 12, 16, 255)  # #0B0C10 Mochi Obsidian
ICO_BMP_SIZES = [16, 24, 32, 48, 64, 128]
ICO_PNG_SIZES = [256]


def _encode_dib_entry(rgba_img: Image.Image) -> bytes:
    """Encode a square RGBA image into a 32-bit BGRA bottom-up BITMAPINFOHEADER + XOR/AND mask for ICO."""
    w, h = rgba_img.size
    rgba_bytes = rgba_img.convert("RGBA").tobytes("raw", "BGRA")
    stride = w * 4
    # Flip rows bottom-up for BITMAPINFOHEADER
    xor_rows = b"".join(rgba_bytes[y * stride : (y + 1) * stride] for y in range(h - 1, -1, -1))
    # 1bpp AND mask padded to 32-bit DWORD boundaries per row (zeros since 32bpp alpha controls transparency)
    and_row_bytes = ((w + 31) // 32) * 4
    and_mask = b"\x00" * (and_row_bytes * h)
    # biHeight is doubled (XOR + AND) per Windows ICO specification
    bih = struct.pack(
        "<IIIHHIIIIII",
        40,         # biSize
        w,          # biWidth
        h * 2,      # biHeight
        1,          # biPlanes
        32,         # biBitCount
        0,          # biCompression = BI_RGB
        len(xor_rows) + len(and_mask),
        0,
        0,
        0,
        0,
    )
    return bih + xor_rows + and_mask


def write_hybrid_ico(logo: Image.Image, out_path: Path) -> None:
    """Write Windows hybrid ICO directly from 1024x1024 master (BMP/DIB <=128px, PNG for 256px)."""
    entries: list[tuple[int, int, bytes]] = []
    for dim in ICO_BMP_SIZES:
        resized = logo.resize((dim, dim), Image.Resampling.LANCZOS)
        entries.append((dim, dim, _encode_dib_entry(resized)))
    for dim in ICO_PNG_SIZES:
        resized = logo.resize((dim, dim), Image.Resampling.LANCZOS)
        buf = io.BytesIO()
        resized.save(buf, format="PNG", optimize=True)
        entries.append((dim, dim, buf.getvalue()))

    count = len(entries)
    header = struct.pack("<HHH", 0, 1, count)
    offset = 6 + count * 16
    dir_bytes = bytearray()
    payload_bytes = bytearray()
    for w, h, blob in entries:
        bw = 0 if w >= 256 else w
        bh = 0 if h >= 256 else h
        dir_bytes.extend(struct.pack("<BBBBHHII", bw, bh, 0, 0, 1, 32, len(blob), offset))
        payload_bytes.extend(blob)
        offset += len(blob)

    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_bytes(header + bytes(dir_bytes) + bytes(payload_bytes))


def _render_plated_asset(
    logo: Image.Image,
    canvas_size: tuple[int, int],
    icon_ratio: float,
    *,
    plated: bool = True,
    ambient_glow: bool = False,
    dark_scrim_for_light: bool = False,
) -> Image.Image:
    width, height = canvas_size
    bg_color = OBSIDIAN_BG if plated else (0, 0, 0, 0)
    canvas = Image.new("RGBA", (width, height), bg_color)

    if plated and ambient_glow:
        glow = Image.new("RGBA", (width, height), (0, 0, 0, 0))
        draw = ImageDraw.Draw(glow)
        cx, cy = width // 2, height // 2
        max_r = int(min(width, height) * 0.65)
        for step in range(max_r, 0, -2):
            t = 1.0 - (step / max_r)
            alpha = int(28 * (t * t))
            draw.ellipse(
                (cx - step, cy - step, cx + step, cy + step),
                fill=(44, 52, 74, alpha),
            )
        canvas = Image.alpha_composite(canvas, glow)
    elif dark_scrim_for_light and not plated:
        # Subtle obsidian disk behind white scalloped border so light-theme taskbars show high contrast
        pad = max(1, round(min(width, height) * 0.04))
        backing = Image.new("RGBA", (width, height), (0, 0, 0, 0))
        draw = ImageDraw.Draw(backing)
        draw.rounded_rectangle(
            (pad, pad, width - pad - 1, height - pad - 1),
            radius=max(3, round(min(width, height) * 0.24)),
            fill=(14, 15, 22, 235),
        )
        canvas = Image.alpha_composite(canvas, backing)

    min_dim = min(width, height)
    target_dim = max(1, round(min_dim * icon_ratio))
    resized_logo = logo.resize((target_dim, target_dim), Image.Resampling.LANCZOS)
    offset_x = (width - target_dim) // 2
    offset_y = (height - target_dim) // 2
    canvas.alpha_composite(resized_logo, dest=(offset_x, offset_y))
    return canvas


def generate_assets(repo_root: Path, logo_path: Path | None = None) -> list[Path]:
    """Generate Windows ICO and HiDPI Microsoft Store MSIX assets."""
    master_logo_path = logo_path or (repo_root / "logo.png")
    if not master_logo_path.is_file():
        raise FileNotFoundError(f"Master logo not found: {master_logo_path}")

    with Image.open(master_logo_path) as raw:
        logo = raw.convert("RGBA")

    generated: list[Path] = []

    # 1. Hybrid multi-resolution ICO for Rust app + Rust setup
    rust_ico = repo_root / "windows-rs" / "assets" / "icons" / "krypton.ico"
    write_hybrid_ico(logo, rust_ico)
    generated.append(rust_ico)

    rust_logo = repo_root / "windows-rs" / "assets" / "icons" / "logo.png"
    rust_logo.parent.mkdir(parents=True, exist_ok=True)
    if master_logo_path.resolve() != rust_logo.resolve():
        logo.resize((512, 512), Image.Resampling.LANCZOS).save(rust_logo, format="PNG", optimize=True)
        generated.append(rust_logo)

    # 2. MSIX Store visual asset pack (scale-100/150/200 + taskbar targetsize + lightunplated)
    msix_assets_dir = repo_root / "windows-installer" / "msix" / "Assets"
    msix_assets_dir.mkdir(parents=True, exist_ok=True)
    for old_png in msix_assets_dir.glob("*.png"):
        old_png.unlink()

    scaled_specs = [
        ("StoreLogo", (50, 50), 0.80, True, False),
        ("Square44x44Logo", (44, 44), 0.82, True, False),
        ("Square71x71Logo", (71, 71), 0.74, True, False),
        ("Square150x150Logo", (150, 150), 0.68, True, False),
        ("Wide310x150Logo", (310, 150), 0.68, True, True),
        ("Square310x310Logo", (310, 310), 0.60, True, True),
        ("SplashScreen", (620, 300), 0.56, True, True),
        ("FileIcon", (150, 150), 0.72, True, False),
    ]
    for base_name, (bw, bh), ratio, plated, glow in scaled_specs:
        for scale_pct in (100, 150, 200):
            sw = round(bw * scale_pct / 100.0)
            sh = round(bh * scale_pct / 100.0)
            out_name = f"{base_name}.scale-{scale_pct}.png"
            rendered = _render_plated_asset(logo, (sw, sh), ratio, plated=plated, ambient_glow=glow)
            out_path = msix_assets_dir / out_name
            rendered.save(out_path, format="PNG", optimize=True)
            generated.append(out_path)
            if scale_pct == 100:
                plain_path = msix_assets_dir / f"{base_name}.png"
                rendered.save(plain_path, format="PNG", optimize=True)
                generated.append(plain_path)

    for ts in (16, 24, 32, 48, 256):
        specs_ts = [
            (f"Square44x44Logo.targetsize-{ts}.png", True, False, 0.82),
            (f"Square44x44Logo.altform-unplated_targetsize-{ts}.png", False, False, 0.94),
            (f"Square44x44Logo.altform-lightunplated_targetsize-{ts}.png", False, True, 0.86),
        ]
        for fname, plated, light_scrim, ratio in specs_ts:
            out_path = msix_assets_dir / fname
            rendered = _render_plated_asset(
                logo,
                (ts, ts),
                ratio,
                plated=plated,
                ambient_glow=False,
                dark_scrim_for_light=light_scrim,
            )
            rendered.save(out_path, format="PNG", optimize=True)
            generated.append(out_path)

    return generated


def main(argv: list[str] | None = None) -> int:
    default_root = Path(__file__).resolve().parents[2]
    parser = argparse.ArgumentParser(description="Generate Krypton Player Windows visual assets.")
    parser.add_argument("--repo-root", type=Path, default=default_root)
    parser.add_argument("--logo", type=Path, default=None)
    args = parser.parse_args(argv)
    paths = generate_assets(args.repo_root.resolve(), args.logo.resolve() if args.logo else None)
    print(f"Generated {len(paths)} Windows visual asset(s) under {args.repo_root}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
