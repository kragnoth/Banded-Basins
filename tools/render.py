#!/usr/bin/env python3
"""Draws the world test's output: a wide biome/height map, a top-down view and an oblique view."""
import json, sys
from pathlib import Path
import numpy as np
from PIL import Image

RUN = Path(__file__).resolve().parent.parent / "run-worldtest/out"
OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else RUN
OUT.mkdir(parents=True, exist_ok=True)
BIOME = {"rime_dunes": (236, 238, 248), "frost_steppe": (196, 216, 208), "frozen_basin": (170, 176, 192), "frozen_fen": (120, 150, 158), "rime_highlands": (216, 196, 202),
         "frozen_river": (160, 200, 240), "frozen_shallows": (130, 170, 214), "frozen_deep": (90, 126, 176),
         "rust_basin": (160, 62, 44), "scarlet_fen": (122, 28, 38), "rust_highlands": (122, 44, 32), "rust_river": (150, 80, 92),
         "blighted_waste": (120, 128, 60), "umber_fen": (96, 92, 52), "tan_basin": (196, 156, 100), "ember_flats": (214, 110, 30), "cream_dunes": (232, 222, 178), "sage_steppe": (140, 139, 98), "banded_highlands": (140, 66, 48),
         "basin_river": (60, 120, 220), "basin_shallows": (50, 90, 170), "basin_deep": (30, 60, 130)}
BLOCK = {"snow": (240, 246, 248), "snow_block": (246, 251, 251), "ice": (150, 186, 250), "packed_ice": (141, 180, 250), "granite": (149, 103, 86), "gravel": (131, 127, 126), "spruce_leaves": (62, 88, 62), "spruce_log": (58, 37, 16),
         "cracked_waste_soil": (160, 139, 107), "crusted_waste_soil": (198, 187, 162), "waste_soil": (137, 115, 84), "blighted_mud": (66, 60, 39),
         "dried_grass": (188, 164, 98), "dead_grass": (132, 116, 92), "tall_dead_grass": (142, 124, 88), "withered_poppy": (112, 66, 50), "withered_cornflower": (108, 104, 116),
         "withered_daisy": (170, 154, 120), "dead_twigs": (116, 103, 86), "dead_oak_log": (112, 104, 92), "dead_spruce_log": (92, 86, 78), "dead_acacia_log": (120, 114, 106),
         "dead_birch_log": (200, 196, 186), "dead_oak_wood": (112, 104, 92), "dead_spruce_wood": (92, 86, 78), "dead_acacia_wood": (120, 114, 106), "dead_birch_wood": (200, 196, 186),
         "mud": (60, 57, 61), "podzol": (92, 63, 24), "muddy_mangrove_roots": (70, 59, 45), "oak_leaves": (90, 105, 50), "oak_log": (109, 85, 50), "tall_grass": (150, 138, 80), "large_fern": (100, 120, 60), "sweet_berry_bush": (70, 100, 50), "brown_mushroom": (150, 110, 80), "brown_mushroom_block": (149, 111, 81), "red_mushroom_block": (200, 46, 45), "mushroom_stem": (203, 196, 185), "lily_pad": (40, 110, 40), "packed_mud": (142, 106, 79), "rooted_dirt": (144, 103, 76), "dripstone_block": (134, 107, 92), "coarse_dirt": (119, 85, 59), "red_sand": (190, 102, 33), "sand": (219, 207, 163), "terracotta": (152, 94, 67),
         "orange_terracotta": (161, 83, 37), "yellow_terracotta": (186, 133, 35), "brown_terracotta": (77, 51, 35), "red_terracotta": (143, 61, 46),
         "white_terracotta": (209, 178, 161), "light_gray_terracotta": (135, 106, 97), "water": (50, 100, 200), "acacia_leaves": (95, 115, 50),
         "acacia_log": (103, 96, 86), "short_grass": (185, 175, 105), "dead_bush": (130, 95, 50), "allium": (160, 110, 200), "cactus": (85, 127, 43), "cactus_flower": (225, 120, 160), "bush": (120, 135, 70), "firefly_bush": (110, 130, 65), "bubble_column": (70, 125, 215),
         "sugar_cane": (120, 170, 80), "sandstone": (216, 203, 155), "red_sandstone": (186, 99, 29), "stone": (125, 125, 125), "andesite": (136, 136, 136),
         "tuff": (108, 109, 102), "cobbled_deepslate": (77, 77, 80), "iron_ore": (136, 129, 122), "copper_ore": (124, 125, 120), "coal_ore": (105, 105, 105),
         "deepslate_coal_ore": (74, 74, 76), "deepslate_copper_ore": (92, 93, 89), "deepslate_iron_ore": (106, 99, 94),
         "gold_ore": (145, 133, 106), "gravel": (131, 127, 126), "clay": (160, 166, 179),
         "lava": (255, 120, 20), "magma_block": (150, 65, 30), "basalt": (74, 73, 78), "smooth_basalt": (72, 72, 78), "blackstone": (42, 36, 41),
         "grass_block": (134, 133, 94), "dirt": (134, 96, 67), "granite": (149, 103, 85), "diorite": (188, 188, 188), "seagrass": (45, 105, 150), "tall_seagrass": (45, 105, 150)}


def overview():
    lines = (RUN / "overview.csv").read_text().split()
    n, step, span = map(int, lines[0].split(","))
    h = np.array([int(l.split(",")[0]) for l in lines[1:]]).reshape(n, n)
    names = [l.split(",")[1].split(":")[1] for l in lines[1:]]
    rgb = np.array([BIOME.get(b, (255, 0, 255)) for b in names], float).reshape(n, n, 3)
    kinds, counts = np.unique(names, return_counts=True)
    print({k: f"{c / len(names):.0%}" for k, c in zip(kinds, counts)}, "height", h.min(), h.max())
    shade = np.clip(1 + (h - np.roll(h, 1, 0) + h - np.roll(h, 1, 1)) * 0.012, 0.5, 1.4)
    Image.fromarray(np.clip(rgb * shade[..., None], 0, 255).astype("uint8")).resize((n * 3, n * 3), 0).save(OUT / "overview.png")


def suggest():
    """Points where highlands, a river and flats meet: good places to look at."""
    lines = (RUN / "overview.csv").read_text().split()
    n, step, span = map(int, lines[0].split(","))
    b = np.array([l.split(":")[1] for l in lines[1:]]).reshape(n, n)
    best = []
    for z in range(10, n - 10, 5):
        for x in range(10, n - 10, 5):
            w = b[z - 10:z + 10, x - 10:x + 10]
            s = {k: (w == k).mean() for k in np.unique(w)}
            v = min(s.get("banded_highlands", 0) * 1.0, 0.35) + min(s.get("basin_river", 0) * 2, 0.2) + min(s.get("tan_basin", 0), 0.3) + min(s.get("ember_flats", 0), 0.2) + min(s.get("cream_dunes", 0), 0.15) + min(s.get("sage_steppe", 0), 0.25)
            best.append((round(v, 2), x * step - span // 2, z * step - span // 2))
    print("look at:", sorted(best)[::-1][:4])


def tint(top, cells, names):
    """Grass, leaves and water take their colour from the biome they are in, as in the game."""
    folder = Path(__file__).resolve().parent.parent / "src/main/resources/data/banded_basins/worldgen/biome"
    kinds = {"grass_color": (("grass_block", "short_grass", "tall_grass", "large_fern", "sugar_cane"), 0.75),
             "foliage_color": (("oak_leaves", "acacia_leaves"), 0.8), "water_color": (("water",), 0.85)}
    for i, name in enumerate(names):
        path = folder / f"{name}.json"
        if not path.exists(): continue
        effects = json.loads(path.read_text())["effects"]
        for key, (blocks, strength) in kinds.items():
            c = effects[key]
            if isinstance(c, str): c = int(c[1:], 16)
            here = (cells[..., 1] == i) & np.isin(cells[..., 2], [k for k, b in enumerate(names) if b in blocks])
            top[here] = np.array([c >> 16, c >> 8 & 255, c & 255]) * strength


def area():
    path = RUN / "area.csv"
    with path.open() as fh:
        n, x0, z0 = map(int, fh.readline().split(","))
        names = [s.split(":")[1] for s in fh.readline().strip().split(",")]
        cells = np.loadtxt(fh, delimiter=",", usecols=range(28), dtype=np.int32).reshape(n, n, 28)
    pal = np.array([BLOCK.get(s, (255, 0, 255)) for s in names], float)
    unknown = {names[i] for i in np.unique(cells[..., 2:]) if names[i] not in BLOCK}
    tan = np.isin(cells[..., 1], [i for i, s in enumerate(names) if s == "tan_basin"])
    leaves = np.isin(cells[..., 2], [i for i, s in enumerate(names) if s == "acacia_leaves"])
    if tan.any(): print(f"tan basin under leaves: {leaves[tan].mean():.0%}")
    print("area", n, x0, z0, "uncoloured blocks:", sorted(unknown))
    air = names.index("air") if "air" in names else -1
    h = cells[..., 0]
    top = pal[cells[..., 2]]
    tint(top, cells, names)
    shade = np.clip(1 + (h - np.roll(h, 1, 0) + h - np.roll(h, 1, 1)) * 0.06, 0.55, 1.35)[..., None]
    shade[0], shade[:, 0] = 1, 1
    Image.fromarray(np.clip(top * shade, 0, 255).astype("uint8")).resize((n * 2, n * 2), 0).save(OUT / "top.png")
    # Oblique: every column drawn back to front, with its real side blocks.
    S, Z = 3, 2
    lo = max(40, int(h.min()) - 2)
    H = (int(h.max()) - lo + 4) * S + n * Z
    img = np.full((H, n * S, 3), (150, 195, 240), "uint8")
    for z in range(n):
        base = H - (n - z) * Z
        for x in range(n):
            y = h[z, x]
            t = base - (y - lo) * S
            img[t - Z:t, x * S:x * S + S] = np.clip(top[z, x] * shade[z, x], 0, 255)
            drop = min(25, y - lo, max(1, y - (h[z + 1, x] if z + 1 < n else lo)))
            for k in range(drop):
                if cells[z, x, 2 + k] == air: continue
                img[t + k * S:t + k * S + S, x * S:x * S + S] = pal[cells[z, x, 2 + k]] * 0.8
    Image.fromarray(img).save(OUT / "oblique.png")


if (RUN / "overview.csv").exists():
    overview()
    suggest()
if (RUN / "area.csv").exists():
    area()
