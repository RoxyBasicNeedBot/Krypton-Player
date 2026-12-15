#!/usr/bin/env python3
"""Generate Windows installer, desktop icon, and Microsoft Store MSIX visual assets.

Reads the master `logo.png` (1024x1024 RGBA) and generates:
1. `desktopApp/packaging/icons/krypton.ico` (16..256 multi-resolution Windows icon)
2. `windows-installer/build/assets/krypton-setup-logo.png` (192x192 transparent PNG)
3. `windows-installer/msix/Assets/*.png` (Microsoft Store visual asset pack on #0B0C10 plates)
"""

from __future__ import annotations

import argparse
from pathlib import Path
from PIL import Image, ImageDraw

OBSIDIAN_BG = (11, 12, 16, 255)  # #0B0C10 Mochi Obsidian
ICO_SIZES = [(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)]


def _render_plated_asset(
    logo: Image.Image,
    canvas_size: tuple[int, int],
    icon_ratio: float,
    *,
    plated: bool = True,
    ambient_glow: bool = False,
) -> Image.Image:
    """Composite `logo` centered onto a transparent or #0B0C10 Mochi Obsidian plate."""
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

    min_dim = min(width, height)
    target_dim = max(1, round(min_dim * icon_ratio))
    resized_logo = logo.resize((target_dim, target_dim), Image.Resampling.LANCZOS)

    offset_x = (width - target_dim) // 2
    offset_y = (height - target_dim) // 2
    canvas.alpha_composite(resized_logo, dest=(offset_x, offset_y))
    return canvas


def generate_assets(repo_root: Path, logo_path: Path | None = None) -> list[Path]:
    """Generate all Windows icon, installer, and MSIX Store visual assets."""
    master_logo_path = logo_path or (repo_root / "logo.png")
    if not master_logo_path.is_file():
        raise FileNotFoundError(f"Master logo not found: {master_logo_path}")

    with Image.open(master_logo_path) as raw:
        logo = raw.convert("RGBA")

    generated: list[Path] = []

    # 1. Multi-resolution krypton.ico (16..256)
    ico_path = repo_root / "desktopApp" / "packaging" / "icons" / "krypton.ico"
    ico_path.parent.mkdir(parents=True, exist_ok=True)
    ico_base = logo.resize((256, 256), Image.Resampling.LANCZOS)
    ico_base.save(ico_path, format="ICO", sizes=ICO_SIZES)
    generated.append(ico_path)

    # 2. Setup bootstrapper logo (192x192 transparent RGBA PNG)
    setup_logo_path = (
        repo_root / "windows-installer" / "build" / "assets" / "krypton-setup-logo.png"
    )
    setup_logo_path.parent.mkdir(parents=True, exist_ok=True)
    setup_logo = logo.resize((192, 192), Image.Resampling.LANCZOS)
    setup_logo.save(setup_logo_path, format="PNG", optimize=True)
    generated.append(setup_logo_path)

    # 3. Microsoft Store MSIX asset pack under windows-installer/msix/Assets/
    msix_assets_dir = repo_root / "windows-installer" / "msix" / "Assets"
    msix_assets_dir.mkdir(parents=True, exist_ok=True)

    asset_specs: list[tuple[str, tuple[int, int], float, bool, bool]] = [
        ("StoreLogo.png", (50, 50), 0.80, True, False),
        ("Square44x44Logo.png", (44, 44), 0.82, True, False),
        ("Square44x44Logo.targetsize-48.png", (48, 48), 0.82, True, False),
        ("Square44x44Logo.altform-unplated_targetsize-48.png", (48, 48), 0.94, False, False),
        ("Square71x71Logo.png", (71, 71), 0.74, True, False),
        ("Square150x150Logo.png", (150, 150), 0.68, True, False),
        ("Wide310x150Logo.png", (310, 150), 0.68, True, True),
        ("Square310x310Logo.png", (310, 310), 0.60, True, True),
        ("SplashScreen.png", (620, 300), 0.56, True, True),
        ("FileIcon.png", (150, 150), 0.72, True, False),
    ]

    for filename, size, ratio, plated, glow in asset_specs:
        out_path = msix_assets_dir / filename
        rendered = _render_plated_asset(
            logo,
            size,
            ratio,
            plated=plated,
            ambient_glow=glow,
        )
        rendered.save(out_path, format="PNG", optimize=True)
        generated.append(out_path)

    return generated


def main(argv: list[str] | None = None) -> int:
    default_root = Path(__file__).resolve().parents[2]
    parser = argparse.ArgumentParser(description="Generate Krypton Player Windows visual assets.")
    parser.add_argument(
        "--repo-root",
        type=Path,
        default=default_root,
        help="Repository root directory (defaults to two levels above scripts/)",
    )
    parser.add_argument(
        "--logo",
        type=Path,
        default=None,
        help="Optional override path to 1024x1024 RGBA logo.png",
    )
    args = parser.parse_args(argv)

    outputs = generate_assets(args.repo_root.resolve(), args.logo.resolve() if args.logo else None)
    for item in outputs:
        print(f"Generated: {item}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
