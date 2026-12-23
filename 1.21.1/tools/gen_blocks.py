#!/usr/bin/env python3
"""Draws the wasteland textures and writes every file its blocks need. gen_worldgen.py calls this; it needs no other packages.

Soils and plants are drawn here from scratch. Dead wood is not drawn at all: the game recolours its own bark textures when it
starts (a "paletted_permutations" entry in the block atlas), so no Minecraft image is stored in this project."""
import json, math, random, struct, zlib

ID = "banded_basins"
WOODS = ("oak", "spruce", "acacia", "birch")
SOILS = {"cracked_waste_soil": "Cracked Wasteland Soil", "crusted_waste_soil": "Crusted Wasteland Soil",
         "waste_soil": "Wasteland Soil", "blighted_mud": "Blighted Mud"}
PLANTS = {"dried_grass": "Dried Grass", "dead_grass": "Dead Grass", "withered_poppy": "Withered Poppy",
          "withered_cornflower": "Withered Cornflower", "withered_daisy": "Withered Daisy"}
FLOWERS = [p for p in PLANTS if p.startswith("withered")]
SUFFIX = "banded_basins_dead"

# Every colour in the bark and end-grain textures of the four woods. Colours not listed (resource packs) stay as they are.
BARK = """
2e1608 2e1c0a 311e0b 36342a 382b18 3b2713 443321 45413a 4b473e 4c3d26 4d3317 504b40 504c44 514f47 553a1f 575249 585349
5a4424 5b554d 5f4a2b 605e54 614b2e 696259 70522e 745a36 7a5a34 7b7368 7e6237 82613a 886539 8d8477 8f4c2a 917142 967441
987849 99502b 999682 9f844d a05630 a59467 ad5d32 ae9f76 af8f55 b8945f b8a875 ba6337 bebeae c26d3f c29d62 c8b77a d7c185
d7cb8d d8d8ce ded3d5 ebebe7 eef1ea f0eeeb ffffff
""".split()


# --- Pictures ------------------------------------------------------------------------------------------------
def png(path, w, h, pixels):
    path.parent.mkdir(parents=True, exist_ok=True)
    def chunk(kind, body): return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body))
    rows = b"".join(b"\0" + b"".join(bytes(pixels.get((x, y), (0, 0, 0, 0))) for x in range(w)) for y in range(h))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 6, 0, 0, 0))
                     + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b""))


def rgb(c, light=0): return tuple(max(0, min(255, round(v + light))) for v in c) + (255,)


def smooth(rng, cells):
    """Soft noise from 0 to 1 that repeats every 16 pixels."""
    grid = [[rng.random() for _ in range(cells)] for _ in range(cells)]
    def at(x, y):
        u, v = x * cells / 16, y * cells / 16
        i, j, a, b = int(u), int(v), u % 1, v % 1
        g = lambda p, q: grid[q % cells][p % cells]
        return (g(i, j) * (1 - a) + g(i + 1, j) * a) * (1 - b) + (g(i, j + 1) * (1 - a) + g(i + 1, j + 1) * a) * b
    return at


VARIANTS = {"cracked_waste_soil": 7, "crusted_waste_soil": 4, "waste_soil": 4, "blighted_mud": 8}  # pictures of each

# Dark to light. Few, flat colours laid in short dashes: that is what makes a soil sit well beside Minecraft's own.
DRY = [(147, 120, 91), (158, 131, 100), (168, 142, 110), (178, 153, 121), (189, 165, 133)]
EARTH = [(97, 73, 53), (114, 88, 63), (130, 102, 74), (145, 116, 85), (160, 131, 98), (176, 149, 116)]
SALT = [(188, 172, 145), (199, 185, 160), (210, 198, 175), (221, 212, 192)]
WET = [(43, 38, 33), (51, 45, 38), (59, 53, 43), (67, 61, 48), (77, 70, 54)]
SLIME = [(50, 50, 33), (58, 60, 37), (67, 71, 42)]
CRACK, CRACK_LIP = (92, 70, 52), (122, 97, 73)


def grain(rng, drift=0.12):
    """Values from 0 to 1 in dashes one or two pixels long, repeating every 16 pixels."""
    soft = smooth(rng, 4); v = {}
    for y in range(16):
        x = start = rng.randrange(16)
        while x < start + 16:
            run = min(rng.choice((1, 1, 1, 1, 2)), start + 16 - x)
            value = rng.random() * (1 - drift) + soft(x % 16, y) * drift
            for i in range(run): v[(x + i) % 16, y] = value
            x += run
    return v


def shade_of(ramp, value): return ramp[max(0, min(len(ramp) - 1, int(value * len(ramp))))] + (255,)


def cracked(variant):
    """Dried plates with thin dark gaps. A crack leaves through the middle of every side, so any picture, turned any way,
    runs on into the next block; what the cracks do in between differs each time."""
    rng = random.Random(700 + variant)
    n, e, s_, w = (7.5, -1), (16, 7.5), (7.5, 16), (-1, 7.5)
    near = lambda x, y, r=1.5: (x + rng.uniform(-r, r), y + rng.uniform(-r, r))
    if variant <= 3:      # two forks joined by a crack
        p, q = near(10.5, 4.5), near(5, 10.5)
        lines = [(n, p), (e, p), (p, q), (s_, q), (w, q)]
    elif variant <= 5:    # a loose plate in the middle
        r = 3.2 if variant == 4 else 4.6
        ring = [near(7.5, 7.5 - r, 1), near(7.5 + r, 7.5, 1), near(7.5, 7.5 + r, 1), near(7.5 - r, 7.5, 1)]
        lines = list(zip((n, e, s_, w), ring)) + [(ring[i], ring[(i + 1) % 4]) for i in range(4)]
    else:                 # one long crack with two branches
        p, q = near(6, 5), near(9.5, 10)
        lines = [(n, p), (p, q), (q, s_), (w, p), (e, q)]
    gap = set()
    def crack(a, b, into, bend):
        """Halves the line again and again, pushing the middle aside a little less each time."""
        (x0, y0), (x1, y1) = a, b
        long = math.hypot(x1 - x0, y1 - y0)
        if long < 1: into.add((round(x0), round(y0))); into.add((round(x1), round(y1))); return
        off = rng.uniform(-bend, bend) * long
        mid = ((x0 + x1) / 2 - (y1 - y0) / long * off, (y0 + y1) / 2 + (x1 - x0) / long * off)
        crack(a, mid, into, bend); crack(mid, b, into, bend)
    for a, b in lines: crack(a, b, gap, 0.22)
    hair = set()
    for _ in range(4):
        x, y = rng.choice(sorted(p for p in gap if 2 < p[0] < 13 and 2 < p[1] < 13)); t = rng.uniform(0, math.tau)
        crack((x, y), (min(14, max(1, x + 6 * math.cos(t))), min(14, max(1, y + 6 * math.sin(t)))), hair, 0.25)
    v = grain(rng); out = {}
    for y in range(16):
        for x in range(16):
            # Here and there a crack has silted up, which keeps it from looking like an outline.
            if (x, y) in gap: c = CRACK_LIP if rng.random() < 0.22 else CRACK
            elif (x, y) in hair: c = CRACK_LIP
            else: c = shade_of(DRY, v[x, y] * 0.8 + (0.28 if (x, y - 1) in gap else 0.02 if (x, y + 1) in gap else 0.12))
            out[x, y] = c[:3] + (255,)
    return out


def crusted(variant):
    """Salt dried onto the ground: thick in the middle of its patches, breaking up into the earth around them."""
    rng = random.Random(210 + variant); v, edge = grain(rng), grain(rng, 0); soft = smooth(rng, 5); out = {}
    for y in range(16):
        for x in range(16):
            inside = min(1, (min(x, y, 15 - x, 15 - y) + 1) / 4)
            salt = 0.5 + (soft(x, y) - 0.5) * 1.1 * inside + (edge[x, y] - 0.5) * 0.75
            out[x, y] = shade_of(SALT, v[x, y] * 0.65 + (salt - 0.45) * 0.7) if salt > 0.45 else shade_of(DRY, 0.25 + v[x, y] * 0.75)
    return out


def soil(variant):
    rng = random.Random(330 + variant); v = grain(rng)
    out = {p: shade_of(EARTH, 0.5 + (v[p] - 0.5) * 0.95) for p in v}
    for _ in range(3): out[rng.randrange(16), rng.randrange(16)] = (151, 143, 132, 255)
    return out


def mud(variant):
    """Flat wet mud: soft dark and light blotches with no lines in them, or it looks ploughed. The slime is a dull stain in the
    mud rather than bright specks, which look like seedlings."""
    rng = random.Random(450 + variant); fine, a, b = grain(rng, 0), smooth(rng, 4), smooth(rng, 5); out = {}
    stains = [(rng.uniform(5, 10), rng.uniform(5, 10), rng.uniform(2.5, 4.5)) for _ in range((0, 1, 0, 1, 0, 1, 0, 0)[variant - 1])]
    for y in range(16):
        for x in range(16):
            # Blotches fade towards the sides, where they would be cut off by the next block.
            inside = min(1, (min(x, y, 15 - x, 15 - y) + 1) / 4)
            wet = 0.5 + (a(x, y) * 0.6 + b(x, y) * 0.4 - 0.5) * 1.1 * inside + (fine[x, y] - 0.5) * 0.42
            stain = max((1 - math.hypot(x - sx, y - sy) / r for sx, sy, r in stains), default=-1) + (fine[y, x] - 0.5) * 0.9
            out[x, y] = shade_of(SLIME if stain > 0.3 else WET, wet)
    return out


def blades(seed, count, tones, low, high, bend, floor=15):
    """Grass: each blade grows from the ground, leaning further the higher it gets."""
    rng, out = random.Random(seed), {}
    for i in range(count):
        x0, tall, lean = 1.5 + 13 * (i + rng.random() * 0.8) / count, rng.randint(low, high), rng.uniform(-bend, bend)
        tone = rng.choice(tones)
        for k in range(tall):
            t = k / tall
            x, y = round(x0 + lean * t * t), floor - k
            if 0 <= x < 16 and 0 <= y: out[x, y] = rgb(tone, -26 + 34 * t + rng.uniform(-5, 5))
    return out


STRAW = [(206, 184, 116), (188, 162, 96), (170, 142, 82)]
GREY = [(138, 122, 98), (120, 104, 82), (152, 138, 112)]


def tall():
    whole = {}
    rng = random.Random(77)
    for i in range(9):
        x0, high, lean, tone = 2 + 12 * (i + rng.random() * 0.8) / 9, rng.randint(18, 30), rng.uniform(-4, 4), rng.choice(GREY + STRAW[1:])
        for k in range(high):
            t = k / high; x = round(x0 + lean * t * t)
            if 0 <= x < 16: whole[x, 31 - k] = rgb(tone, -24 + 30 * t + rng.uniform(-5, 5))
        # A dry seed head on some of them.
        if i % 3 == 0:
            x, y = round(x0 + lean), 31 - high
            for dx, dy in ((0, 0), (0, 1), (1, 1), (0, 2), (-1, 2)):
                if 0 <= x + dx < 16 and 0 <= y + dy: whole[x + dx, y + dy] = rgb((126, 98, 62), rng.uniform(-8, 8))
    return ({(x, y): c for (x, y), c in whole.items() if y < 16}, {(x, y - 16): c for (x, y), c in whole.items() if y >= 16})


# Hand-placed: s stem, d dark stem, l dead leaf, then petals p/q and centre c.
ART = {
    "withered_poppy": ("""
................
................
................
................
......ss........
.....s..s.......
.....s...pp.....
.....s..ppqp....
....s...pqcp....
....s....qp.....
....s.l...q.....
....sll.........
....sl..........
.ll.d...........
..lld...........
....d...........""", {"p": (112, 56, 45), "q": (84, 42, 36), "c": (46, 36, 30)}),
    "withered_cornflower": ("""
................
................
................
................
....p.p.........
...pqpq.........
....qcp.........
.....s...p......
.....s..pq......
......s.s.......
......ss........
..ll..s.........
...ll.s.........
.....ld.l.......
......dl........
......d.........""", {"p": (112, 112, 128), "q": (86, 84, 102), "c": (66, 58, 62)}),
    "withered_daisy": ("""
................
................
........sss.....
.......s...s....
......s....s....
......s...pcp...
......s...ccp...
......s..pqcq...
......s...p.p...
.....s......p...
.....s..........
...l.s..........
...lls.l........
.....dll........
.....d..........
.....d..........""", {"p": (186, 172, 138), "q": (152, 136, 104), "c": (78, 60, 42)}),
}


def flower(name):
    art, petals = ART[name]; rng = random.Random(name); out = {}
    tones = {"s": (124, 106, 70), "d": (98, 82, 54), "l": (142, 120, 78), **petals}
    for y, row in enumerate(art.strip("\n").split("\n")):
        for x, ch in enumerate(row):
            if ch != ".": out[x, y] = rgb(tones[ch], rng.uniform(-7, 7))
    return out


def twigs():
    """Bare forked sticks growing from the middle of the lower edge."""
    rng, out = random.Random(12), {}
    def grow(x, y, angle, length, depth):
        for _ in range(length):
            if 0 <= round(x) < 16 and 0 <= round(y) < 16: out.setdefault((round(x), round(y)), rgb((116, 103, 86), rng.uniform(-14, 12) + depth * 7))
            x += math.sin(angle); y -= math.cos(angle)
        if depth < 3:
            for turn in (-0.55, 0.5): grow(x, y, angle + turn + rng.uniform(-0.2, 0.2), max(2, length - 1), depth + 1)
    grow(7.5, 15, 0.05, 5, 0)
    grow(8, 13, 0.75, 3, 1)
    return out


def dried(c):
    """A living bark colour after years in the sun: most of the colour gone, greyer and a little paler."""
    r, g, b = (int(c[i:i + 2], 16) for i in (0, 2, 4))
    grey = 0.3 * r + 0.59 * g + 0.11 * b
    # Dark bark bleaches and white bark dulls.
    lift = 40 + grey * 0.72
    return rgb([lift + (v - grey) * 0.22 + t for v, t in zip((r, g, b), (5, 0, -8))])


# --- Files ---------------------------------------------------------------------------------------------------
def write_all(res, modern):
    """modern: Minecraft 1.21.4 and later, which describe items in an extra file."""
    def out(path, obj):
        p = res / path; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(obj, indent=2) + "\n")
    def asset(path, obj): out(f"assets/{ID}/{path}.json", obj)
    def picture(name, px): png(res / f"assets/{ID}/textures/block/{name}.png", 16, 16, px)
    def model(name, parent, cut=False, **tex):
        m = {"parent": f"minecraft:block/{parent}", "textures": tex}
        # Later versions work out see-through blocks from the picture itself.
        if cut and not modern: m["render_type"] = "minecraft:cutout"
        asset(f"models/block/{name}", m)
    def item(name, model_): asset(f"models/item/{name}", model_); modern and asset(f"items/{name}", {"model": {"type": "minecraft:model", "model": f"{ID}:item/{name}"}})
    def flat(name, texture): item(name, {"parent": "minecraft:item/generated", "textures": {"layer0": f"{ID}:block/{texture}"}})
    def solid(name): item(name, {"parent": f"{ID}:block/{name}"})
    def loot(name, *children, conditions=()):
        pool = {"rolls": 1.0, "bonus_rolls": 0.0, "entries": [children[0] if len(children) == 1 else {"type": "minecraft:alternatives", "children": list(children)}]}
        if conditions: pool["conditions"] = list(conditions)
        out(f"data/{ID}/loot_table/blocks/{name}.json", {"type": "minecraft:block", "pools": [pool], "random_sequence": f"{ID}:blocks/{name}"})
    def drop(name, *conditions):
        e = {"type": "minecraft:item", "name": name if ":" in name else f"{ID}:{name}"}
        if conditions: e["conditions"] = list(conditions)
        return e
    shears = {"condition": "minecraft:match_tool", "predicate": {"items": "minecraft:shears"}}
    safe = {"condition": "minecraft:survives_explosion"}
    def sticks(most): return {"type": "minecraft:item", "name": "minecraft:stick", "functions": [
        {"function": "minecraft:set_count", "add": False, "count": {"type": "minecraft:uniform", "min": 0.0, "max": float(most)}}, {"function": "minecraft:explosion_decay"}]}
    tex = lambda n: f"{ID}:block/{n}"

    names = {}
    # Soils
    draw = {"cracked_waste_soil": cracked, "crusted_waste_soil": crusted, "waste_soil": soil, "blighted_mud": mud}
    for s, title in SOILS.items():
        each = range(1, VARIANTS[s] + 1)
        for i in each: picture(f"{s}_{i}", draw[s](i)); model(f"{s}_{i}", "cube_all", all=tex(f"{s}_{i}"))
        asset(f"blockstates/{s}", {"variants": {"": [{"model": tex(f"{s}_{i}"), **({"y": a} if a else {})} for i in each for a in (0, 90, 180, 270)]}})
        item(s, {"parent": tex(f"{s}_1")})
        loot(s, drop(s), conditions=[safe]); names[s] = title
    # Plants
    picture("dried_grass", blades(5, 10, STRAW, 6, 13, 4)); picture("dead_grass", blades(9, 8, GREY, 4, 10, 6))
    for p, title in PLANTS.items():
        if p in ART: picture(p, flower(p))
        model(p, "cross", True, cross=tex(p)); flat(p, p); names[p] = title
        asset(f"blockstates/{p}", {"variants": {"": {"model": tex(p)}}})
        if p in FLOWERS: loot(p, drop(p), conditions=[safe])
        else: loot(p, drop(p, shears), sticks(1))
    top, bottom = tall()
    for half, px in (("top", top), ("bottom", bottom)):
        picture(f"tall_dead_grass_{half}", px); model(f"tall_dead_grass_{half}", "cross", True, cross=tex(f"tall_dead_grass_{half}"))
    asset("blockstates/tall_dead_grass", {"variants": {"half=lower": {"model": tex("tall_dead_grass_bottom")}, "half=upper": {"model": tex("tall_dead_grass_top")}}})
    flat("tall_dead_grass", "tall_dead_grass_top"); names["tall_dead_grass"] = "Tall Dead Grass"
    loot("tall_dead_grass", drop("tall_dead_grass", shears), sticks(2),
         conditions=[{"condition": "minecraft:block_state_property", "block": f"{ID}:tall_dead_grass", "properties": {"half": "lower"}}])
    picture("dead_twigs", twigs()); model("dead_twigs", "cross", True, cross=tex("dead_twigs")); flat("dead_twigs", "dead_twigs"); names["dead_twigs"] = "Dead Twigs"
    turn = {"up": {}, "down": {"x": 180}, "north": {"x": 90}, "south": {"x": 90, "y": 180}, "east": {"x": 90, "y": 90}, "west": {"x": 90, "y": 270}}
    asset("blockstates/dead_twigs", {"variants": {f"facing={d}": {"model": tex("dead_twigs"), **r} for d, r in turn.items()}})
    loot("dead_twigs", drop("dead_twigs", shears), sticks(1))
    # Dead wood: the game's own bark, dried out as it loads.
    png(res / f"assets/{ID}/textures/palette/living_bark.png", len(BARK), 1, {(i, 0): rgb([int(c[k:k + 2], 16) for k in (0, 2, 4)]) for i, c in enumerate(BARK)})
    png(res / f"assets/{ID}/textures/palette/dead_bark.png", len(BARK), 1, {(i, 0): dried(c) for i, c in enumerate(BARK)})
    out("assets/minecraft/atlases/blocks.json", {"sources": [{"type": "minecraft:paletted_permutations",
        "textures": [f"minecraft:block/{w}_log{end}" for w in WOODS for end in ("", "_top")],
        "palette_key": f"{ID}:palette/living_bark", "permutations": {SUFFIX: f"{ID}:palette/dead_bark"}}]})
    for w in WOODS:
        side, end, log, wood = f"minecraft:block/{w}_log_{SUFFIX}", f"minecraft:block/{w}_log_top_{SUFFIX}", f"dead_{w}_log", f"dead_{w}_wood"
        model(log, "cube_column", side=side, end=end); model(f"{log}_horizontal", "cube_column_horizontal", side=side, end=end)
        model(wood, "cube_column", side=side, end=side)
        for n, lying in ((log, f"{log}_horizontal"), (wood, wood)):
            asset(f"blockstates/{n}", {"variants": {"axis=x": {"model": tex(lying), "x": 90, "y": 90}, "axis=y": {"model": tex(n)}, "axis=z": {"model": tex(lying), "x": 90}}})
            solid(n); loot(n, drop(n), conditions=[safe])
        names[log], names[wood] = (f"Dead {w.title()} {k}" for k in ("Log", "Wood"))
        ing = (lambda i: i) if modern else (lambda i: {"item": i})
        out(f"data/{ID}/recipe/{wood}.json", {"type": "minecraft:crafting_shaped", "category": "building", "group": "bark", "pattern": ["##", "##"],
            "key": {"#": ing(f"{ID}:{log}")}, "result": {"id": f"{ID}:{wood}", "count": 3}})
        # Half as many planks as living wood gives.
        for n in (log, wood):
            out(f"data/{ID}/recipe/{w}_planks_from_{n}.json", {"type": "minecraft:crafting_shapeless", "category": "building", "group": "planks",
                "ingredients": [ing(f"{ID}:{n}")], "result": {"id": f"minecraft:{w}_planks", "count": 2}})
    # Tags
    def tag(path, *values):
        ns, rest = path.split(":"); out(f"data/{ns}/tags/{rest}.json", {"values": list(values)})
    soils, wood = [f"{ID}:{s}" for s in SOILS], [f"{ID}:dead_{w}_{k}" for w in WOODS for k in ("log", "wood")]
    tag("minecraft:block/mineable/shovel", *soils)
    tag("minecraft:block/mineable/axe", *wood)
    tag("minecraft:block/logs_that_burn", *wood); tag("minecraft:item/logs_that_burn", *wood)
    tag(f"{ID}:block/waste_soils", *soils); tag(f"{ID}:item/waste_soils", *soils)
    tag(f"{ID}:block/supports_waste_plants", f"#{ID}:waste_soils", "#minecraft:dirt", "#minecraft:sand", "#minecraft:terracotta", "minecraft:packed_mud",
        "minecraft:grass_block", "minecraft:podzol", "minecraft:mud")
    tag("minecraft:block/" + ("supports_dry_vegetation" if modern else "dead_bush_may_place_on"), "minecraft:packed_mud", f"#{ID}:waste_soils")
    lang = {f"block.{ID}.{k}": v for k, v in names.items()}
    lang[f"itemGroup.{ID}"] = "Banded Basins"
    return lang
