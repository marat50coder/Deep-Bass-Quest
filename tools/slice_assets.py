"""Cuts the raw art in assets/ into trimmed, per-object sprites for Android res."""

from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "assets"
OUT = ROOT / "app/src/main/res/drawable-nodpi"

ALPHA_CUTOFF = 14
MAX_SIDE = 900

# Art that holds a single object: trim the canvas, keep one sprite.
SINGLE = {
    "fishing_boat_asset": "fishing_boat_asset",
    "main_fisherman_asset": "main_fisherman_asset",
    "fishing_rod_asset": "fishing_rod_asset",
    "pearl_asset": "pearl_asset",
    "starfish_asset": "starfish_asset",
    "seashell_asset": "seashell_asset",
    "gold_bar_asset": "gold_bar_asset",
    "sunken_anchor_asset": "sunken_anchor_asset",
    "ancient_ocean_amulet_asset": "ancient_ocean_amulet_asset",
    "explorer_compass_asset": "explorer_compass_asset",
    "treasure_map_asset": "treasure_map_asset",
    "dragonfly_asset": "dragonfly_asset",
    "legendary_giant_fish_asset": "legendary_giant_fish_asset",
    "legendary_golden_hook_asset": "legendary_golden_hook_asset",
    "ocean_depth_portal_asset": "ocean_depth_portal_asset",
    "underwater_lighthouse_asset": "underwater_lighthouse_asset",
    "captain_treasure_chest_asset": "captain_treasure_chest_asset",
    "Game_Name": "game_name",
}

# Art that holds several objects: split into numbered sprites.
SETS = {
    "common_fish_set_asset": ("common_fish", 4),
    "rare_fish_set_asset": ("rare_fish", 4),
    "deep_sea_fish_set_asset": ("deep_sea_fish", 4),
    "treasure_chest_set_asset": ("treasure_chest", 3),
    "fishing_bait_set_asset": ("fishing_bait", 4),
    "coral_set_asset": ("coral", 4),
    "seaweed_set_asset": ("seaweed", 4),
    "ocean_rock_set_asset": ("ocean_rock", 3),
    "bubble_cluster_set_asset": ("bubble_cluster", 4),
    "ocean_artifact_set_asset": ("ocean_artifact", 3),
    "fishing_equipment_set_asset": ("fishing_equipment", 4),
}


def load(name: str) -> Image.Image:
    return Image.open(SRC / f"{name}.webp").convert("RGBA")


def save(image: Image.Image, name: str) -> None:
    if max(image.size) > MAX_SIDE:
        scale = MAX_SIDE / max(image.size)
        image = image.resize(
            (max(1, round(image.width * scale)), max(1, round(image.height * scale))),
            Image.Resampling.LANCZOS,
        )
    image.save(OUT / f"{name}.webp", quality=93, method=6)
    print(f"  {name}.webp {image.size[0]}x{image.size[1]}")


def trim(image: Image.Image) -> Image.Image:
    mask = np.array(image.getchannel("A")) > ALPHA_CUTOFF
    rows, cols = np.where(mask)
    return image.crop((cols.min(), rows.min(), cols.max() + 1, rows.max() + 1))


def find_objects(image: Image.Image, expected: int) -> list[tuple[int, int, int, int]]:
    """Groups the alpha silhouette into objects, widening the search until the
    parts of one object (fins, bubbles of a cluster) merge into one blob."""
    mask = np.array(image.getchannel("A")) > ALPHA_CUTOFF
    best: list[tuple[int, int, int, int]] = []
    for radius in (6, 10, 16, 24, 34, 48):
        grown = ndimage.binary_dilation(mask, ndimage.generate_binary_structure(2, 2), radius)
        labels, count = ndimage.label(grown)
        boxes = []
        for index, (rows, cols) in enumerate(ndimage.find_objects(labels), start=1):
            piece = mask[rows, cols]
            if piece.sum() < mask.sum() * 0.02:
                continue
            local_rows, local_cols = np.where(piece)
            boxes.append(
                (
                    cols.start + local_cols.min(),
                    rows.start + local_rows.min(),
                    cols.start + local_cols.max() + 1,
                    rows.start + local_rows.max() + 1,
                )
            )
        if not best or abs(len(boxes) - expected) < abs(len(best) - expected):
            best = boxes
        if len(boxes) == expected:
            break
    # Reading order: top row first, then left to right.
    height = image.height
    best.sort(key=lambda box: (round(box[1] / (height * 0.4)), box[0]))
    return best


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    print("single objects:")
    for source, name in SINGLE.items():
        save(trim(load(source)), name)

    print("object sets:")
    for source, (stem, expected) in SETS.items():
        image = load(source)
        boxes = find_objects(image, expected)
        print(f"  {source}: found {len(boxes)} (expected {expected})")
        for index, box in enumerate(boxes, start=1):
            save(image.crop(box), f"{stem}_{index}")


if __name__ == "__main__":
    main()
