"""
Process Qiqi sprite sheets (2x2 royal blue background) and app icon into clean
256x256 RGBA transparent PNGs for Android res/drawable-nodpi and mipmap-* folders.
"""

from collections import deque
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
RAW_DIR = ROOT / "assets_raw"
RES_DIR = ROOT / "app" / "src" / "main" / "res"
DRAWABLE_DIR = RES_DIR / "drawable-nodpi"

OUT_SIZE = 256


def remove_royal_blue_bg(pil_img: Image.Image) -> Image.Image:
    """Chroma-key royal blue (#0055FF) background from edges via BFS + spill suppression."""
    rgba = pil_img.convert("RGBA")
    arr = np.array(rgba, dtype=np.float32)
    h, w, _ = arr.shape

    # Sample corners to get exact background color
    pad = max(4, min(h, w) // 40)
    corners = np.concatenate([
        arr[:pad, :pad, :3].reshape(-1, 3),
        arr[:pad, -pad:, :3].reshape(-1, 3),
        arr[-pad:, :pad, :3].reshape(-1, 3),
        arr[-pad:, -pad:, :3].reshape(-1, 3),
    ], axis=0)
    bg_rgb = np.median(corners, axis=0)

    rgb = arr[:, :, :3]
    r, g, b = rgb[:, :, 0], rgb[:, :, 1], rgb[:, :, 2]

    # Distance to median background + blue dominance check
    dist = np.linalg.norm(rgb - bg_rgb[None, None, :], axis=2)
    blue_excess = b - np.maximum(r, g)

    # Candidate background mask: close to bg color OR strongly saturated blue
    is_bg_candidate = (dist < 68.0) | ((blue_excess > 65.0) & (b > 130.0))

    # Flood-fill (BFS) from all 4 image borders so interior pixels are never erased
    visited = np.zeros((h, w), dtype=bool)
    q = deque()

    for x in range(w):
        for y in (0, h - 1):
            if is_bg_candidate[y, x] and not visited[y, x]:
                visited[y, x] = True
                q.append((y, x))
    for y in range(h):
        for x in (0, w - 1):
            if is_bg_candidate[y, x] and not visited[y, x]:
                visited[y, x] = True
                q.append((y, x))

    while q:
        cy, cx = q.popleft()
        for ny, nx in ((cy - 1, cx), (cy + 1, cx), (cy, cx - 1), (cy, cx + 1)):
            if 0 <= ny < h and 0 <= nx < w and not visited[ny, nx]:
                if is_bg_candidate[ny, nx]:
                    visited[ny, nx] = True
                    q.append((ny, nx))

    alpha = np.where(visited, 0.0, 255.0)

    # Soft edge feathering & blue spill suppression on 1-2px boundary adjacent to background
    bg_dilated = visited.copy()
    for _ in range(2):
        up = np.pad(bg_dilated[:-1, :], ((1, 0), (0, 0)), constant_values=False)
        dn = np.pad(bg_dilated[1:, :], ((0, 1), (0, 0)), constant_values=False)
        lf = np.pad(bg_dilated[:, :-1], ((0, 0), (1, 0)), constant_values=False)
        rt = np.pad(bg_dilated[:, 1:], ((0, 0), (0, 1)), constant_values=False)
        bg_dilated = bg_dilated | up | dn | lf | rt

    border_band = bg_dilated & (~visited)
    # Suppress blue halo on anti-aliased edge pixels
    spill = border_band & (blue_excess > 12.0)
    max_rg = np.maximum(r, g)
    arr[:, :, 2] = np.where(spill, np.minimum(b, max_rg + 8.0), b)

    # Partial transparency for edge pixels that are still noticeably close to blue bg
    soft_factor = np.clip((dist - 42.0) / 55.0, 0.15, 1.0)
    alpha = np.where(border_band & (blue_excess > 25.0), 255.0 * soft_factor, alpha)

    # Remove tiny isolated specks outside main foreground connected component
    fg_mask = alpha > 20.0
    comp_visited = np.zeros((h, w), dtype=bool)
    best_comp = []
    for sy in range(0, h, 2):
        for sx in range(0, w, 2):
            if fg_mask[sy, sx] and not comp_visited[sy, sx]:
                comp = []
                cq = deque([(sy, sx)])
                comp_visited[sy, sx] = True
                while cq:
                    cy, cx = cq.popleft()
                    comp.append((cy, cx))
                    for ny, nx in ((cy - 1, cx), (cy + 1, cx), (cy, cx - 1), (cy, cx + 1)):
                        if 0 <= ny < h and 0 <= nx < w and fg_mask[ny, nx] and not comp_visited[ny, nx]:
                            comp_visited[ny, nx] = True
                            cq.append((ny, nx))
                if len(comp) > len(best_comp):
                    best_comp = comp

    if best_comp:
        keep_mask = np.zeros((h, w), dtype=bool)
        ys, xs = zip(*best_comp)
        keep_mask[np.array(ys), np.array(xs)] = True
        alpha = np.where(keep_mask, alpha, 0.0)

    out = arr.copy()
    out[:, :, 3] = np.clip(alpha, 0, 255)
    return Image.fromarray(out.astype(np.uint8), mode="RGBA")


def trim_and_place(sprite: Image.Image, align_mode: str = "bottom_center", target_span: int = 220) -> Image.Image:
    """Crop tight alpha bounds and place cleanly into a 256x256 canvas."""
    bbox = sprite.getbbox()
    if bbox is None:
        raise ValueError("Sprite is completely transparent!")

    cropped = sprite.crop(bbox)
    cw, ch = cropped.size
    scale = target_span / float(max(cw, ch))
    nw = max(1, int(round(cw * scale)))
    nh = max(1, int(round(ch * scale)))
    resized = cropped.resize((nw, nh), Image.Resampling.LANCZOS)

    canvas = Image.new("RGBA", (OUT_SIZE, OUT_SIZE), (0, 0, 0, 0))
    if align_mode == "right_wall":
        px = OUT_SIZE - 8 - nw
        py = (OUT_SIZE - nh) // 2
    elif align_mode == "center":
        px = (OUT_SIZE - nw) // 2
        py = (OUT_SIZE - nh) // 2
    else:
        # bottom_center: feet planted consistently at y = 244
        px = (OUT_SIZE - nw) // 2
        py = 244 - nh

    canvas.paste(resized, (px, py), resized)
    return canvas


def build_checkerboard_preview(sprites: dict[str, Image.Image], out_path: Path) -> None:
    cols = 4
    rows = 2
    cell = OUT_SIZE
    preview = Image.new("RGBA", (cols * cell, rows * cell), (255, 255, 255, 255))
    draw = ImageDraw.Draw(preview)

    tile = 16
    for y in range(0, rows * cell, tile):
        for x in range(0, cols * cell, tile):
            c = (238, 238, 238, 255) if ((x // tile + y // tile) % 2 == 0) else (206, 206, 206, 255)
            draw.rectangle([x, y, x + tile - 1, y + tile - 1], fill=c)

    order = [
        "qiqi_idle_1", "qiqi_idle_2", "qiqi_walk_1", "qiqi_walk_2",
        "qiqi_happy", "qiqi_sleep", "qiqi_drag", "qiqi_climb",
    ]
    for idx, name in enumerate(order):
        gx = (idx % cols) * cell
        gy = (idx // cols) * cell
        img = sprites[name]
        preview.alpha_composite(img, (gx, gy))
        draw.text((gx + 8, gy + 8), name, fill=(40, 20, 10, 255))

    preview.save(out_path)


def process_icons() -> None:
    icon_src = RAW_DIR / "app_icon.png"
    if not icon_src.exists():
        raise FileNotFoundError(f"Missing {icon_src}")

    base = Image.open(icon_src).convert("RGBA")

    # Save avatar for MainActivity
    avatar = base.resize((256, 256), Image.Resampling.LANCZOS)
    avatar.save(DRAWABLE_DIR / "qiqi_avatar.png")

    densities = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }
    for folder, size in densities.items():
        mdir = RES_DIR / folder
        mdir.mkdir(parents=True, exist_ok=True)
        sq = base.resize((size, size), Image.Resampling.LANCZOS)
        sq.save(mdir / "ic_launcher.png")

        # Create circular round icon
        mask = Image.new("L", (size, size), 0)
        mdraw = ImageDraw.Draw(mask)
        mdraw.ellipse([0, 0, size - 1, size - 1], fill=255)
        rnd = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        rnd.paste(sq, (0, 0), mask)
        rnd.save(mdir / "ic_launcher_round.png")


def main() -> None:
    DRAWABLE_DIR.mkdir(parents=True, exist_ok=True)

    sheet1 = Image.open(RAW_DIR / "sheet1.png").convert("RGBA")
    sheet2 = Image.open(RAW_DIR / "sheet2.png").convert("RGBA")

    def slice_2x2(sheet: Image.Image) -> list[Image.Image]:
        w, h = sheet.size
        hw, hh = w // 2, h // 2
        return [
            sheet.crop((0, 0, hw, hh)),
            sheet.crop((hw, 0, w, hh)),
            sheet.crop((0, hh, hw, h)),
            sheet.crop((hw, hh, w, h)),
        ]

    s1 = slice_2x2(sheet1)
    s2 = slice_2x2(sheet2)

    specs = [
        ("qiqi_idle_1", s1[0], "bottom_center", 214),
        ("qiqi_idle_2", s1[1], "bottom_center", 214),
        ("qiqi_walk_1", s1[2], "bottom_center", 216),
        ("qiqi_walk_2", s1[3], "bottom_center", 216),
        ("qiqi_happy", s2[0], "bottom_center", 222),
        ("qiqi_sleep", s2[1], "bottom_center", 224),
        ("qiqi_drag", s2[2], "center", 224),
        ("qiqi_climb", s2[3], "right_wall", 224),
    ]

    results: dict[str, Image.Image] = {}
    for name, cell_img, align_mode, span in specs:
        clean = remove_royal_blue_bg(cell_img)
        placed = trim_and_place(clean, align_mode=align_mode, target_span=span)
        placed.save(DRAWABLE_DIR / f"{name}.png")
        results[name] = placed
        print(f"Saved {name}.png")

    build_checkerboard_preview(results, RAW_DIR / "processed_check.png")
    print("Saved processed_check.png")

    if (RAW_DIR / "app_icon.png").exists():
        process_icons()
        print("Processed app icons")


if __name__ == "__main__":
    main()
