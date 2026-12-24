#!/usr/bin/env python3
"""Writes every JSON file of the Basins world type. Run from anywhere; edit the numbers here, not the JSON."""
import json, shutil
from pathlib import Path
import gen_blocks

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src/main/resources"
TEST = ROOT / "src/worldtest/resources"
ID = "banded_basins"
SEA = 63
MODERN = not any(l.startswith("minecraft_version=1.21.1") for l in (ROOT / "gradle.properties").read_text().split())


def write(base, path, data):
    p = base / path
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps(data, indent=2) + "\n")


def data(kind, name, obj):
    write(RES, f"data/{ID}/{kind}/{name}.json", obj)


# --- Noise: the shape of everything comes from these six maps -----------------------------------------------
# firstOctave -10 means features about 2^10 = 1024 blocks across. Later amplitudes add finer detail.
NOISES = {
    "temperature": (-12, [1.0, 0.35, 0.12]),     # frozen <-> temperate <-> hot; broad, so each climate is a region of its own
    "wetness": (-12, [1.0, 0.4, 0.1]),           # dunes <-> steppe <-> basin <-> fen
    "land": (-11, [1.0, 0.8, 0.5, 0.25]),        # ocean <-> land
    "ring": (-10, [1.0, 0.8, 0.45, 0.25, 0.12]), # highland belts follow its zero line, which closes into rings
    "mass": (-9, [1.0, 0.7, 0.3]),               # widens belts into massifs, or breaks them into gaps
    "river": (-9, [1.0, 0.8, 0.5, 0.2]),         # rivers run where this crosses zero
    "ground": (-7, [1.0, 0.8, 0.3]),             # gentle swells; rounding turns them into one-block ledges
    "crumble": (-5, [1.0, 0.7]),                 # rough faces, highlands only
    "channel": (-6, [1.0, 0.5]),                 # shallow channels wind through the fen where this crosses zero
    "pool": (-6, [1.0, 0.6]),                    # green ponds lie in its high spots, in the waste only
    "patch": (-6, [1.0, 0.6, 0.2]),              # colour patches
    "soil": (-5, [1.0, 0.9, 0.5]),               # patches of ground some 15 blocks across, with ragged edges
    "scuff": (-4, [1.0, 0.8, 0.4]),              # smaller patches inside those, so they never form rings
}

# --- Thresholds shared by terrain and biomes, so colour borders sit exactly on terrain borders ---------------
OCEAN = -0.38
COAST = -0.30
CLIFF = 0.16
RIVER = 0.045
# Climate. Temperature changes smoothly, so frozen and hot land always have temperate land between them.
COLD, HOT = -0.17, 0.17
# The game sees temperature this much stronger. Biomes stay where they are, but starting a player in frozen or red land costs it more than a longer way.
HEAT = 3.0
# Wetness, dry to wet: dunes below DUNE, steppe up to STEPPE, basin up to FEN, then fen.
DUNE, STEPPE, FEN = -0.22, -0.02, 0.26
# The shore of a pond, from the outside in: pale crust, bare earth, coarse dirt, then mud down to the water.
SHORE = (0.10, 0.19, 0.28, 0.39)


def f(kind, **kw): return {"type": f"minecraft:{kind}", **kw}
def add(a, b): return f("add", argument1=a, argument2=b)
def mul(a, b): return f("mul", argument1=a, argument2=b)
def flat(a): return f("flat_cache", argument=f("cache_2d", argument=a))
def noise(name, xz=1.0, y=0.0): return f("noise", noise=f"{ID}:{name}", xz_scale=xz, y_scale=y)
def ref(name): return f"{ID}:{name}"
def spline(coord, *pts):
    return f("spline", spline={"coordinate": coord, "points": [{"location": l, "value": v, "derivative": 0.0} for l, v in pts]})


def density():
    for name in ("temperature", "wetness", "land", "river"):
        data("worldgen/density_function", name, flat(noise(name)))
    # Highest along the ring line and falling away on both sides, so cliffs wrap around flat basins.
    data("worldgen/density_function", "uplift", flat(add(add(0.36, mul(-2.2, f("abs", argument=noise("ring")))), mul(0.6, noise("mass")))))
    data("worldgen/density_function", "river_distance", flat(f("abs", argument=ref("river"))))
    # How much of the highland height applies: none beside rivers (gorges) or at the coast.
    data("worldgen/density_function", "highland", flat(mul(
        mul(spline(ref("uplift"), (CLIFF, 0.0), (CLIFF + 0.018, 28.0), (0.32, 34.0), (0.34, 56.0), (0.50, 62.0), (0.525, 80.0), (0.75, 100.0)),
            spline(ref("river_distance"), (0.05, 0.0), (0.12, 1.0))),
        spline(ref("land"), (COAST + 0.03, 0.0), (COAST + 0.10, 1.0)))))
    # 1 inside a fen, 0 outside, with a slope between. There the ground sinks to just above the water and channels cut it.
    data("worldgen/density_function", "fen", flat(spline(ref("wetness"), (FEN - 0.05, 0.0), (FEN, 1.0))))
    # The same for the waste, but with separate ponds in place of channels.
    data("worldgen/density_function", "waste", flat(mul(spline(ref("temperature"), (HOT, 0.0), (HOT + 0.05, 1.0)),
                                                        spline(ref("wetness"), (DUNE - 0.05, 1.0), (DUNE, 0.0)))))
    ponds = add(add(65.7, mul(1.5, noise("ground"))), spline(noise("pool"), (SHORE[0], 0.0), (SHORE[3], -2.4), (0.6, -6.5)))
    low = add(add(63.9, mul(1.5, noise("ground"))), spline(f("abs", argument=noise("channel")), (0.0, -3.4), (0.05, -2.6), (0.12, 0.0)))
    dry = add(69.0, mul(4.0, noise("ground")))
    height = add(add(add(add(dry, mul(ref("fen"), add(low, mul(-1.0, dry)))), mul(ref("waste"), add(ponds, mul(-1.0, dry)))),
                     spline(ref("river_distance"), (0.0, -14.0), (0.025, -11.0), (0.055, 0.0))),
                 add(spline(ref("land"), (-0.9, -38.0), (OCEAN - 0.08, -24.0), (COAST, 0.0)), ref("highland")))
    data("worldgen/density_function", "height", flat(height))


def router():
    y = f("y_clamped_gradient", from_y=-64, to_y=320, from_value=-64.0, to_value=320.0)
    above = mul(0.125, add(ref("height"), mul(-1.0, y)))
    rough = mul(spline(ref("highland"), (0.0, 0.0), (25.0, 0.9)), noise("crumble", 1.0, 0.6))
    solid = add(above, rough)
    # No caves on purpose: the ground is solid, for digging with machines. Rewards sit on the surface instead.
    zero = 0.0
    return {
        "barrier": zero, "fluid_level_floodedness": zero, "fluid_level_spread": zero, "lava": zero,
        "temperature": mul(HEAT, ref("temperature")), "vegetation": ref("wetness"), "continents": ref("land"),
        "erosion": ref("uplift"), "ridges": ref("river"),
        "depth": mul(0.0625, above),
        # Where the ground roughly is: surface rules and the water table use it.
        "preliminary_surface_level": f("find_top_surface", density=add(-0.390625, above), cell_height=8, lower_bound=-64, upper_bound=320.0),
        "final_density": f("squeeze", argument=f("interpolated", argument=solid)),
        "vein_toggle": zero, "vein_ridged": zero, "vein_gap": zero,
    }


# --- Surface -------------------------------------------------------------------------------------------------
def mc(name): return name if ":" in name else f"minecraft:{name}"
def block(name, **props):
    s = {"Name": mc(name)}
    if props: s["Properties"] = props
    return f("block", result_state=s)
def seq(*rules): return f("sequence", sequence=list(rules))
def when(cond, rule): return f("condition", if_true=cond, then_run=rule)
def biome(*names): return f("biome", biome_is=[n if ":" in n else f"{ID}:{n}" for n in names])
def floor(offset=0, deep=False): return f("stone_depth", offset=offset, add_surface_depth=deep, secondary_depth_range=0, surface_type="floor")
def above_y(y): return f("y_above", anchor={"absolute": y}, surface_depth_multiplier=0, add_stone_depth=False)
def pool(a): return f("noise_threshold", noise=f"{ID}:pool", min_threshold=a, max_threshold=9.0)
def patch(a, b): return f("noise_threshold", noise=f"{ID}:patch", min_threshold=a, max_threshold=b)
def soil(a, b): return f("noise_threshold", noise=f"{ID}:soil", min_threshold=a, max_threshold=b)
def scuff(a, b): return f("noise_threshold", noise=f"{ID}:scuff", min_threshold=a, max_threshold=b)
DRY = f("water", offset=0, surface_depth_multiplier=0, add_stone_depth=False)
# One row per climate, one column per wetness: dunes, steppe, basin, fen, highlands.
FROZEN = ("rime_dunes", "frost_steppe", "frozen_basin", "frozen_fen", "rime_highlands")
TEMPERATE = ("cream_dunes", "sage_steppe", "tan_basin", "umber_fen", "banded_highlands")
RED = ("blighted_waste", "ember_flats", "rust_basin", "scarlet_fen", "rust_highlands")
OURS = TEMPERATE + RED + FROZEN
FENS = ("umber_fen", "scarlet_fen", "frozen_fen")
# Our own water biomes: the vanilla ones bring caves, canyons and dungeons with them.
RIVERS = ("basin_river", "rust_river", "frozen_river")
SHALLOWS, DEEP = ("basin_shallows", "frozen_shallows"), ("basin_deep", "frozen_deep")
WATER = RIVERS + SHALLOWS + DEEP
COLD_ONES = FROZEN + ("frozen_river", "frozen_shallows", "frozen_deep")


def on_terraces(rule):
    """Only on the three flat steps of the highlands (see "highland"), so nothing sticks to the cliffs between them."""
    under = lambda y: f("not", invert=above_y(y))
    return seq(when(above_y(148), rule), when(above_y(124), when(under(134), rule)), when(above_y(96), when(under(106), rule)))


def surface():
    # No ground is one block to the horizon: each biome lays three to five related blocks in patches, with smaller ones inside.
    # About a third of the land lies above 0.15 in any of these noises, a fifth above 0.25 and a tenth above 0.4.
    top = seq(
        when(biome("tan_basin"), seq(
            # Straw-coloured grass, and bare earth between.
            when(soil(0.0, 9.0), seq(when(scuff(0.3, 9.0), block("packed_mud")), when(scuff(-9.0, -0.1), block("rooted_dirt")), block("coarse_dirt"))),
            when(scuff(0.42, 9.0), block("coarse_dirt")), block("grass_block", snowy="false"))),
        when(biome("ember_flats"), seq(
            when(soil(0.2, 9.0), block("terracotta")), when(soil(-9.0, -0.2), block("orange_terracotta")),
            when(scuff(0.38, 9.0), block("coarse_dirt")), block("red_sand"))),
        when(biome("cream_dunes"), seq(
            # Bare rock where the wind has taken the sand, and a little dune grass in the hollows.
            when(soil(-9.0, -0.25), block("sandstone")),
            when(soil(0.27, 9.0), seq(when(scuff(0.1, 9.0), block("coarse_dirt")), block("grass_block", snowy="false"))), block("sand"))),
        # Sand and bare earth show through the grass.
        when(biome("sage_steppe"), seq(when(soil(0.22, 9.0), block("sand")), when(scuff(0.25, 9.0), block("coarse_dirt")), block("grass_block", snowy="false"))),
        when(biome("banded_highlands"), seq(
            when(f("steep"), f("bandlands")),
            on_terraces(when(soil(0.2, 9.0), block("coarse_dirt"))),
            # Large plain patches on the terraces; everywhere else the stripes show through.
            when(patch(0.45, 9.0), block("yellow_terracotta")),
            when(patch(-9.0, -0.45), block("brown_terracotta")),
            when(patch(-0.05, 0.4), block("terracotta")),
            f("bandlands"))),
        when(biome("rust_highlands"), seq(
            when(f("steep"), f("bandlands")),
            when(patch(0.5, 9.0), block("red_sand")), when(patch(-9.0, -0.4), block("granite")),
            when(patch(-0.1, 0.35), block("red_terracotta")), f("bandlands"))),
        when(biome("rime_highlands"), seq(
            when(f("steep"), f("bandlands")),
            # High up nothing thaws, and only ice stays free of snow.
            on_terraces(when(soil(-9.0, -0.24), block("packed_ice"))), when(patch(-9.0, -0.2), block("gravel")),
            when(soil(0.2, 9.0), f("bandlands")), block("snow_block"))),
        when(biome("rust_basin"), seq(
            when(soil(0.22, 9.0), block("coarse_dirt")), when(soil(-9.0, -0.33), block("granite")),
            when(scuff(-9.0, 0.0), block("red_terracotta")), block("terracotta"))),
        # The snow on top thaws in patches (see make_biome), so what lies under it is seen too. Drifts of snow blocks stay lying there.
        when(biome("rime_dunes"), seq(when(scuff(0.42, 9.0), block("packed_ice")), when(soil(0.1, 9.0), block("sand")), when(soil(-9.0, -0.36), block("gravel")), block("snow_block"))),
        when(biome("frost_steppe"), seq(
            when(soil(0.18, 9.0), block("snow_block")), when(soil(-9.0, -0.33), block("gravel")),
            when(scuff(0.25, 9.0), block("coarse_dirt")), block("grass_block", snowy="false"))),
        when(biome("frozen_basin"), seq(
            when(soil(0.15, 9.0), block("snow_block")),
            when(soil(-9.0, -0.12), seq(when(scuff(0.25, 9.0), block("gravel")), when(scuff(-9.0, -0.2), block("rooted_dirt")), block("coarse_dirt"))),
            block("grass_block", snowy="false"))),
        when(biome("frozen_fen"), when(soil(0.25, 9.0), block("snow_block"))),
        when(biome(*FENS), seq(
            # Mud in winding strips, leaf litter and bare earth in patches.
            when(patch(-0.12, 0.0), block("mud")), when(soil(0.24, 9.0), block("podzol", snowy="false")),
            when(soil(-9.0, -0.3), block("coarse_dirt")),
            block("grass_block", snowy="false"))),
        when(biome("blighted_waste"), seq(
            when(f("not", invert=above_y(SEA + 1)), block(ref("blighted_mud"))),
            when(pool(SHORE[3]), block(ref("blighted_mud"))), when(pool(SHORE[2]), seq(when(scuff(0.12, 9.0), block(ref("blighted_mud"))), block("coarse_dirt"))),
            # The bands reach into each other in tongues, so no ring shows round a pond.
            when(pool(SHORE[1]), seq(when(scuff(0.16, 9.0), block("coarse_dirt")), block(ref("waste_soil")))),
            when(pool(SHORE[0]), seq(when(scuff(0.16, 9.0), block(ref("waste_soil"))), block(ref("crusted_waste_soil")))),
            when(patch(0.38, 9.0), block(ref("crusted_waste_soil"))), when(patch(-9.0, -0.55), block("coarse_dirt")),
            when(patch(-0.55, -0.38), block(ref("waste_soil"))), block(ref("cracked_waste_soil")))),
        when(biome(*RIVERS), seq(when(patch(0.3, 9.0), block("granite")), when(patch(-0.1, 0.3), block("gravel")),
                                           when(patch(-0.35, -0.1), block("coarse_dirt")), block("granite"))),
        block("sand"))
    wet = seq(when(biome(*FENS), seq(when(patch(0.3, 9.0), block("muddy_mangrove_roots", axis="y")),
                                           when(patch(-9.0, -0.4), block("clay")), block("mud"))),
              when(biome("blighted_waste"), seq(when(patch(0.5, 9.0), block("clay")), block(ref("blighted_mud")))),
              when(biome(*RIVERS), seq(when(patch(0.3, 9.0), block("clay")), block("gravel"))), block("sand"))
    under = seq(
        when(biome("tan_basin", "frozen_basin", "sage_steppe", "frost_steppe", *FENS), block("dirt")),
        when(biome("rust_basin"), block("terracotta")),
        when(biome("ember_flats"), block("red_sandstone")),
        when(biome("blighted_waste"), block(ref("waste_soil"))),
        when(biome("banded_highlands", "rust_highlands", "rime_highlands"), f("bandlands")),
        block("sandstone"))
    return seq(
        when(f("vertical_gradient", random_name="minecraft:bedrock_floor", true_at_and_below={"above_bottom": 0}, false_at_and_above={"above_bottom": 5}), block("bedrock")),
        when(f("above_preliminary_surface"), seq(
            when(floor(), seq(when(DRY, top), wet)),
            when(floor(1, True), under))),
        # Striped rock runs far down, so every cliff, gorge and cut shows it.
        when(above_y(24), when(biome(*OURS, *RIVERS), f("bandlands"))),
        when(f("vertical_gradient", random_name="minecraft:deepslate", true_at_and_below={"absolute": 0}, false_at_and_above={"absolute": 8}), block("deepslate", axis="y")))


# --- Biomes --------------------------------------------------------------------------------------------------
ORES = [f"minecraft:{n}" for n in """ore_dirt ore_gravel ore_granite_upper ore_granite_lower ore_diorite_upper ore_diorite_lower
ore_andesite_upper ore_andesite_lower ore_tuff ore_coal_upper ore_coal_lower ore_iron_upper ore_iron_middle ore_iron_small ore_gold
ore_gold_lower ore_redstone ore_redstone_lower ore_diamond ore_diamond_medium ore_diamond_large ore_diamond_buried ore_lapis
ore_lapis_buried ore_copper""".split()]


def colour(rgb): return f"#{rgb:06x}"


def named(n): return n if ":" in n else f"{ID}:{n}"


def make_biome(name, temperature, sky, grass, rocks, plants, animals, ores_extra=(), drowned=0, swimmers=(), fish=(), rain=False, water=0x3E8FC2, water_fog=0x0A2A3D, fog=0xD9C7A8, foliage=0x6F7F35, monsters=None, cold=False, thaw=False, haze=False):
    # Cold land is snowed over, and its open water frozen, as the very last step.
    rain = rain or cold
    def spawn(kind, weight, lo_, hi): return {"type": f"minecraft:{kind}", "weight": weight, "minCount": lo_, "maxCount": hi}
    data("worldgen/biome", name, {
        "has_precipitation": rain, "temperature": temperature,
        # The game's own frozen oceans use this too: snow and ice stay away from wide patches, so the ground shows.
        **({"temperature_modifier": "frozen"} if thaw else {}), "downfall": 0.8 if rain else 0.0,
        "attributes": {
            "minecraft:visual/fog_color": colour(fog), "minecraft:visual/sky_color": colour(sky),
            "minecraft:visual/water_fog_color": colour(water_fog), "minecraft:gameplay/snow_golem_melts": not cold,
            # Dust in the air, and a haze that closes in at about 300 blocks.
            **({"minecraft:visual/ambient_particles": [{"particle": {"type": "minecraft:white_ash"}, "probability": 0.004}],
                **{f"minecraft:visual/{k}_end_distance": {"modifier": "multiply", "argument": 0.3} for k in ("fog", "sky_fog", "cloud_fog")}} if haze else {})},
        "effects": {"water_color": colour(water), "grass_color": colour(grass), "foliage_color": colour(foliage)},
        "carvers": [],
        "features": [[], [], [named(r) for r in rocks], [], [], [],
                     ORES + list(ores_extra), [], [], [named(p) for p in plants], ["minecraft:freeze_top_layer"] if cold else []],
        "spawn_costs": {},
        "spawners": {
            "monster": [spawn(*a) for a in monsters] if monsters else [spawn("spider", 100, 4, 4), spawn("zombie", 40, 4, 4), spawn("husk", 60, 4, 4), spawn("skeleton", 100, 4, 4),
                        spawn("creeper", 100, 4, 4), spawn("slime", 100, 4, 4), spawn("enderman", 10, 1, 4), spawn("witch", 5, 1, 1)] + ([spawn("drowned", drowned, 1, 1)] if drowned else []),
            "creature": [spawn(*a) for a in animals],
            "ambient": [], "axolotls": [], "underground_water_creature": [],
            "water_creature": [spawn(*a) for a in swimmers], "water_ambient": [spawn(*a) for a in fish], "misc": []}})


def biomes():
    # Plant and rock names are listed in one fixed order everywhere, or the game reports a feature order cycle.
    make_biome("tan_basin", 1.6, 0x79B4F2, 0xDDBB80, ["boulder_dome"], ["basin_trees", "basin_shrubs", "pale_grass", "basin_flowers", "dead_bush", "waterside_cane"],
               [("sheep", 10, 2, 4), ("cow", 8, 2, 4), ("chicken", 8, 2, 4), ("pig", 5, 2, 3), ("armadillo", 6, 2, 3), ("goat", 3, 1, 3), ("rabbit", 6, 2, 3)])
    make_biome("ember_flats", 2.0, 0x7CB2F0, 0xC0A060, ["spire_cluster", "boulder_dome"], ["dead_bush", "waterside_cane", "cactus"],
               [("armadillo", 6, 1, 2), ("rabbit", 4, 2, 3)])
    make_biome("cream_dunes", 2.0, 0x8ABDF5, 0xE8D8A0, ["lava_crater", "boulder_dome"], ["pale_grass", "dead_bush", "waterside_cane", "cactus"],
               [("rabbit", 4, 2, 3)])
    make_biome("sage_steppe", 1.4, 0x86B8EE, 0x8C8B62, ["boulder_dome"], ["steppe_shrubs", "steppe_grass", "dead_bush", "waterside_cane", "cactus"],
               [("rabbit", 8, 2, 3), ("sheep", 6, 2, 4), ("cow", 4, 2, 4), ("horse", 3, 2, 5)])
    make_biome("banded_highlands", 1.8, 0x79B0EE, 0xB0A860, ["gorge_falls"], ["highland_shrubs", "dead_bush"],
               [("goat", 6, 1, 3), ("armadillo", 3, 1, 2)], ["minecraft:ore_gold_extra"])
    make_biome("umber_fen", 0.9, 0x8FB2D8, 0x8C7F4C, ["boulder_dome"],
               ["fen_trees", "fen_giants", "fen_grass", "fen_tall_grass", "fen_ferns", "fen_berries", "fen_mushrooms", "fen_bushes",
                "fen_reeds", "minecraft:patch_waterlily", "minecraft:seagrass_river"],
               [("frog", 10, 2, 5), ("rabbit", 4, 2, 3), ("pig", 5, 2, 4), ("chicken", 5, 2, 4)], ["minecraft:disk_clay"], drowned=20, rain=True, water=0x5F7566)
    make_biome("blighted_waste", 1.6, 0xA3A08A, 0x9C8A58, ["boulder_dome"],
               ["waste_spruce_stand", "waste_mixed_stand", "waste_acacia_stand", "dried_grass", "dead_grass", "tall_dead_grass", "withered_flowers", "fallen_twigs", "dead_bush"], [("rabbit", 1, 1, 2)], haze=True,
               water=0x66752E, water_fog=0x2A300E, fog=0xB3A98A, foliage=0x8A7648,
               monsters=[("husk", 90, 2, 4), ("skeleton", 50, 1, 2), ("spider", 50, 1, 2), ("creeper", 40, 1, 2), ("enderman", 5, 1, 1), ("witch", 5, 1, 1)])
    beds = ["minecraft:disk_sand", "minecraft:disk_clay", "minecraft:disk_gravel"]
    geode = ["minecraft:amethyst_geode"]
    # The red side
    make_biome("rust_basin", 1.9, 0xE0A884, 0xB98A4A, ["boulder_dome"], ["rust_trees", "rust_shrubs", "pale_grass", "dead_bush", "waterside_cane"],
               [("armadillo", 8, 2, 3), ("rabbit", 5, 2, 3)], water=0x74301F, water_fog=0x280E08, fog=0xE2B492, foliage=0x8F5A2C)
    make_biome("scarlet_fen", 1.2, 0xD8A08C, 0x9A4434, ["boulder_dome"],
               ["fen_trees", "fen_giants", "fen_grass", "fen_tall_grass", "fen_ferns", "fen_berries", "fen_mushrooms", "fen_bushes",
                "fen_reeds", "minecraft:patch_waterlily", "minecraft:seagrass_river"],
               [("frog", 10, 2, 5), ("rabbit", 4, 2, 3)], ["minecraft:disk_clay"], drowned=20, rain=True, water=0x54202E, water_fog=0x1E080E, fog=0xD9AA98, foliage=0xA5301F)
    make_biome("rust_highlands", 1.9, 0xDE9F78, 0xB07A48, ["gorge_falls"], ["highland_shrubs", "dead_bush"],
               [("goat", 5, 1, 3), ("armadillo", 4, 1, 2)], ["minecraft:ore_gold_extra"], water=0x74301F, water_fog=0x280E08, fog=0xE2B492, foliage=0x8F5A2C)
    make_biome("rust_river", 1.9, 0xE0A884, 0xB98A4A, geode, ["waterside_cane", "minecraft:seagrass_river"], [], beds,
               drowned=100, swimmers=[("squid", 2, 1, 4)], fish=[("salmon", 5, 1, 5)], water=0x74301F, water_fog=0x280E08, fog=0xE2B492)
    # The frozen side
    ice = dict(cold=True, water=0x3D57D6, water_fog=0x0B1440, fog=0xC9D8E6, foliage=0x5F7F62,
               monsters=[("stray", 90, 2, 4), ("skeleton", 20, 1, 2), ("zombie", 60, 2, 4), ("spider", 60, 2, 3), ("creeper", 80, 2, 3), ("enderman", 10, 1, 2), ("witch", 5, 1, 1)])
    make_biome("rime_dunes", 0.0, 0xB8D4F5, 0x9DB59A, ["boulder_dome", "ice_spikes"], [], [("rabbit", 6, 2, 3)], thaw=True, **ice)
    make_biome("frost_steppe", 0.0, 0xAFCBEA, 0x8FA57F, ["boulder_dome"], ["steppe_spruces", "steppe_grass", "fen_berries"],
               [("rabbit", 6, 2, 3), ("sheep", 6, 2, 4), ("fox", 4, 1, 3)], thaw=True, **ice)
    make_biome("frozen_basin", 0.0, 0xA9C8EC, 0x8FA57F, ["boulder_dome"], ["basin_spruces", "pale_grass"],
               [("goat", 4, 1, 3), ("rabbit", 6, 2, 3), ("wolf", 3, 2, 4)], thaw=True, **ice)
    make_biome("frozen_fen", 0.0, 0xA8BCCB, 0x7F8F6A, ["boulder_dome"], ["fen_spruces", "fen_snags", "fen_grass", "fen_ferns", "fen_mushrooms"],
               [("rabbit", 5, 2, 3), ("fox", 4, 1, 3)], ["minecraft:disk_clay"], thaw=True, **{**ice, "water": 0x4A6A78, "water_fog": 0x14242A})
    make_biome("rime_highlands", 0.0, 0xA9C8EC, 0x8FA57F, [], ["highland_spruces"], [("goat", 8, 1, 3)], ["minecraft:ore_gold_extra"], thaw=True, **ice)
    cold_water = {k: v for k, v in ice.items() if k != "monsters"}
    make_biome("frozen_river", 0.0, 0xA9C8EC, 0x8FA57F, geode, ["minecraft:seagrass_river"], [], beds,
               drowned=100, swimmers=[("squid", 2, 1, 4)], fish=[("salmon", 5, 1, 5)], **cold_water)
    for name in ("frozen_shallows", "frozen_deep"):
        make_biome(name, 0.0, 0xA9C8EC, 0x8FA57F, geode, ["minecraft:seagrass_cold", "minecraft:kelp_cold"], [("polar_bear", 1, 1, 2)], beds,
                   drowned=5, swimmers=[("squid", 8, 1, 4)], fish=[("cod", 15, 3, 6), ("salmon", 15, 1, 5)], **cold_water)
    make_biome("basin_river", 1.6, 0x79B4F2, 0xC8BC6E, geode, ["waterside_cane", "minecraft:seagrass_river"], [], beds,
               drowned=100, swimmers=[("squid", 2, 1, 4)], fish=[("salmon", 5, 1, 5)])
    sea = [("cod", 10, 3, 6), ("pufferfish", 5, 1, 3), ("tropical_fish", 25, 8, 8)]
    make_biome("basin_shallows", 1.6, 0x79B4F2, 0xC8BC6E, geode, ["minecraft:seagrass_warm", "minecraft:kelp_warm"], [], beds,
               drowned=5, swimmers=[("squid", 10, 1, 2), ("dolphin", 2, 1, 2)], fish=sea)
    make_biome("basin_deep", 1.6, 0x79B4F2, 0xC8BC6E, geode, ["minecraft:seagrass_deep_warm", "minecraft:kelp_warm"], [], beds,
               drowned=5, swimmers=[("squid", 8, 1, 4), ("dolphin", 2, 1, 2)], fish=sea)


def climate():
    ANY = [-2.0, 2.0]
    out = []
    def put(b, t=ANY, h=ANY, c=ANY, e=ANY, w=ANY):
        out.append({"biome": b if ":" in b else f"{ID}:{b}", "parameters": {
            "temperature": t, "humidity": h, "continentalness": c, "erosion": e, "weirdness": w, "depth": ANY, "offset": 0.0}})
    cold, mild, hot = [-2.0, COLD * HEAT], [COLD * HEAT, HOT * HEAT], [HOT * HEAT, 2.0]
    for t, shallows, deep in ((cold, "frozen_shallows", "frozen_deep"), ([COLD * HEAT, 2.0], "basin_shallows", "basin_deep")):
        put(deep, t=t, c=[-2.0, OCEAN - 0.12])
        put(shallows, t=t, c=[OCEAN - 0.12, OCEAN + 0.02])
    land, low, high = [OCEAN + 0.02, 2.0], [-2.0, CLIFF], [CLIFF, 2.0]
    middle = [-RIVER, RIVER]
    put("frozen_river", t=cold, c=land, w=middle)
    put("basin_river", t=mild, c=land, w=middle)
    # Where a river crosses the waste it belongs to the waste, so its water is green there too.
    put("rust_river", t=hot, c=land, e=high, w=middle)
    put("rust_river", t=hot, h=[DUNE, 2.0], c=land, e=low, w=middle)
    put("blighted_waste", t=hot, h=[-2.0, DUNE], c=land, e=low)
    bands = [-2.0, DUNE], [DUNE, STEPPE], [STEPPE, FEN], [FEN, 2.0]
    for bank in ([-2.0, -RIVER], [RIVER, 2.0]):
        for t, row in ((cold, FROZEN), (mild, TEMPERATE), (hot, RED)):
            put(row[4], t=t, c=land, e=high, w=bank)
            for h, name in zip(bands, row):
                if name != "blighted_waste": put(name, t=t, h=h, c=land, e=low, w=bank)
    return out


# --- Rocks and plants ----------------------------------------------------------------------------------------
def entries(**weights):
    return [{"state": {"Name": f"minecraft:{k}"}, "weight": v} for k, v in weights.items()]
def simple(name, **props):
    s = {"Name": mc(name)}
    if props: s["Properties"] = props
    return f("simple_state_provider", state=s)
def placed(name, feature, *mods): data("worldgen/placed_feature", name, {"feature": feature, "placement": list(mods)})
def rare(n): return f("rarity_filter", chance=n)
def count(n): return f("count", count=n)
SQUARE, BIOME = f("in_square"), f("biome")
def on(h): return f("heightmap", heightmap=h)
def spread(n): return f("random_offset", xz_spread=f("uniform", min_inclusive=-n, max_inclusive=n), y_spread=0)
def scatter(xz, y):
    """Offsets that favour the middle, as the old random patches did."""
    def around(n): return f("trapezoid", min=-n, max=n, plateau=0)
    return f("random_offset", xz_spread=around(xz), y_spread=around(y))
def span(a, b): return f("uniform", min_inclusive=a, max_inclusive=b)
def dry_ground(*blocks):
    return f("block_predicate_filter", predicate=f("matching_blocks", offset=[0, -1, 0], blocks=[mc(b) for b in blocks]))


AIR = f("matching_block_tag", tag="minecraft:air")


def tuft(name, state, on_blocks, tries, reach, *mods):
    """A patch of single plants, each only where it can live. mods say where patches go."""
    data("worldgen/configured_feature", name, f("simple_block", config={"to_place": state}))
    placed(name, ref(name), *mods, count(tries), scatter(reach, 2), f("block_predicate_filter", predicate=f("all_of", predicates=[
        AIR, f("matching_blocks", offset=[0, -1, 0], blocks=[mc(b) for b in on_blocks])])))


def survives(block):
    return f("would_survive", state={"Name": f"minecraft:{block}", "Properties": {"age": "0"}})


def tree(name, trunk, foliage, leaves, soil, log="acacia_log"):
    leaf = {"distance": "7", "persistent": "false", "waterlogged": "false"}
    data("worldgen/configured_feature", name, f("tree", config={
        "decorators": [], "ignore_vines": True,
        # Only replaces ground that cannot hold a tree by itself.
        "below_trunk_provider": f("rule_based_state_provider", rules=[{
            "if_true": f("not", predicate=f("matching_block_tag", tag="minecraft:cannot_replace_below_tree_trunk")), "then": simple(soil)}]),
        "trunk_provider": simple(log, axis="y"), "trunk_placer": trunk,
        "foliage_provider": simple(leaves, **leaf), "foliage_placer": foliage,
        "minimum_size": f("two_layers_feature_size", limit=1, lower_size=0, upper_size=2)}))


WASTE_GROUND = [ref(b) for b in ("cracked_waste_soil", "crusted_waste_soil", "waste_soil")] + ["coarse_dirt"]


def dead_tree(wood, low, high, limbs, reach, bend, fallen):
    def state(n, **p): return {"Name": ref(n), "Properties": p}
    data("worldgen/configured_feature", f"dead_{wood}", {"type": f"{ID}:dead_tree", "config": {
        "log": state(f"dead_{wood}_log", axis="y"), "wood": state(f"dead_{wood}_wood", axis="y"), "twigs": state("dead_twigs", facing="up"),
        "min_height": low, "max_height": high, "limbs": limbs, "reach": reach, "bend": bend, "fallen": fallen}})


def features():
    stone = entries(stone=5, andesite=4, tuff=4, cobbled_deepslate=3)
    data("worldgen/configured_feature", "spire_cluster", {"type": f"{ID}:spire_cluster", "config": {
        "min_height": 18, "max_height": 32,
        "palette": {"stone": stone, "ore": entries(iron_ore=5, copper_ore=5, coal_ore=5, gold_ore=1)}}})
    data("worldgen/configured_feature", "boulder_dome", {"type": f"{ID}:boulder_dome", "config": {"palette": {
        "crust": entries(granite=4, dripstone_block=3, brown_terracotta=2), "stone": stone,
        # One is picked per boulder, so a find is worth marking on the map.
        "ore": entries(iron_ore=5, copper_ore=5, coal_ore=4, gold_ore=2, redstone_ore=2, lapis_ore=1)}}})
    placed("spire_cluster", ref("spire_cluster"), rare(20), SQUARE, on("OCEAN_FLOOR_WG"), BIOME)
    placed("boulder_dome", ref("boulder_dome"), rare(18), SQUARE, on("OCEAN_FLOOR_WG"), BIOME)

    data("worldgen/configured_feature", "lava_crater", {"type": f"{ID}:lava_crater", "config": {"palette": {
        "scorched": entries(basalt=4, blackstone=4, tuff=2, smooth_basalt=2), "hot": entries(magma_block=6, basalt=2, blackstone=1)}}})
    data("worldgen/configured_feature", "gorge_falls", {"type": f"{ID}:gorge_falls", "config": {
        "min_drop": 14, "palette": {"bed": entries(gravel=3, granite=3, coarse_dirt=1), "wall": entries(terracotta=2, brown_terracotta=1)}}})
    # Both work from the middle of their chunk and give up on spots that do not suit them, so these are upper limits.
    placed("lava_crater", ref("lava_crater"), rare(130), on("OCEAN_FLOOR_WG"), BIOME)
    placed("gorge_falls", ref("gorge_falls"), rare(8), SQUARE, on("OCEAN_FLOOR_WG"), BIOME)

    tree("basin_tree", f("forking_trunk_placer", base_height=4, height_rand_a=2, height_rand_b=1),
         f("acacia_foliage_placer", radius=2, offset=0), "acacia_leaves", "coarse_dirt")
    tree("shrub", f("straight_trunk_placer", base_height=1, height_rand_a=0, height_rand_b=0),
         f("bush_foliage_placer", radius=2, offset=1, height=2), "acacia_leaves", "coarse_dirt")
    for name, base in (("fen_tree", 4), ("fen_tree_tall", 7)):
        tree(name, f("forking_trunk_placer", base_height=base, height_rand_a=2, height_rand_b=1),
             f("acacia_foliage_placer", radius=2, offset=0), "oak_leaves", "dirt", "oak_log")
    data("worldgen/configured_feature", "fen_trees", f("random_selector", config={
        "features": [{"chance": 0.3, "feature": {"feature": ref("fen_tree_tall"), "placement": []}}],
        "default": {"feature": ref("fen_tree"), "placement": []}}))
    data("worldgen/configured_feature", "fen_giants", f("random_selector", config={
        "features": [{"chance": 0.4, "feature": {"feature": "minecraft:huge_red_mushroom", "placement": []}}],
        "default": {"feature": "minecraft:huge_brown_mushroom", "placement": []}}))
    fen = ("grass_block", "podzol", "coarse_dirt")
    placed("fen_trees", ref("fen_trees"), rare(3), SQUARE, count(span(2, 5)), spread(7), on("OCEAN_FLOOR"), dry_ground(*fen), BIOME)
    placed("fen_giants", ref("fen_giants"), rare(9), SQUARE, count(span(1, 3)), spread(6), on("OCEAN_FLOOR"), dry_ground("grass_block", "podzol"), BIOME)
    basin = ("grass_block", "coarse_dirt", "rooted_dirt", "packed_mud")
    # One clump every few chunks, then several trees close together: bare ground stays the norm.
    placed("basin_trees", ref("basin_tree"), rare(7), SQUARE, count(span(5, 10)), spread(7), on("OCEAN_FLOOR"), dry_ground(*basin), BIOME)
    placed("basin_shrubs", ref("shrub"), rare(5), SQUARE, count(span(2, 5)), spread(6), on("OCEAN_FLOOR"), dry_ground(*basin), BIOME)
    placed("steppe_shrubs", ref("shrub"), rare(2), SQUARE, count(span(1, 4)), spread(7), on("OCEAN_FLOOR"), dry_ground("grass_block", "coarse_dirt"), BIOME)
    placed("highland_shrubs", ref("shrub"), rare(3), SQUARE, count(span(1, 4)), spread(6), on("OCEAN_FLOOR"),
           dry_ground("coarse_dirt", "terracotta", "brown_terracotta", "yellow_terracotta", "red_terracotta"), BIOME)

    surface = (SQUARE, on("WORLD_SURFACE_WG"), BIOME)
    tuft("pale_grass", simple("short_grass"), ["grass_block", "coarse_dirt"], 64, 6, count(3), *surface)
    tuft("steppe_grass", simple("short_grass"), ["grass_block"], 40, 7, count(2), *surface)
    tuft("basin_flowers", simple("allium"), ["grass_block", "coarse_dirt"], 20, 4, rare(3), *surface)
    tuft("dead_bush", simple("dead_bush"), ["packed_mud", "coarse_dirt", "rooted_dirt", "grass_block", "red_sand", "sand", "terracotta", "orange_terracotta", "red_terracotta", "brown_terracotta", "yellow_terracotta", *WASTE_GROUND[:3]], 6, 7, *surface)
    beside_water = f("any_of", predicates=[f("matching_fluids", offset=o, fluids=["minecraft:water", "minecraft:flowing_water"])
                                           for o in ([1, -1, 0], [-1, -1, 0], [0, -1, 1], [0, -1, -1])])
    placed("waterside_cane", "minecraft:sugar_cane", rare(3), SQUARE, on("MOTION_BLOCKING"), BIOME, count(20), scatter(4, 0),
           f("block_predicate_filter", predicate=f("all_of", predicates=[AIR, survives("sugar_cane"), beside_water])))
    placed("cactus", "minecraft:cactus", rare(3), SQUARE, on("MOTION_BLOCKING"), BIOME, count(10), scatter(7, 3),
           f("block_predicate_filter", predicate=f("all_of", predicates=[AIR, survives("cactus")])))
    tuft("fen_grass", simple("short_grass"), ["grass_block", "podzol", "coarse_dirt", "mud"], 40, 7, count(3), *surface)
    tuft("fen_tall_grass", simple("tall_grass", half="lower"), ["grass_block", "podzol", "coarse_dirt"], 40, 6, count(2), *surface)
    tuft("fen_ferns", simple("large_fern", half="lower"), ["grass_block", "podzol"], 16, 5, rare(2), *surface)
    tuft("fen_berries", simple("sweet_berry_bush", age="3"), ["grass_block", "podzol"], 8, 4, rare(7), *surface)
    tuft("fen_mushrooms", simple("brown_mushroom"), ["podzol"], 20, 6, rare(2), *surface)
    tuft("fen_bushes", simple("dead_bush"), ["coarse_dirt", "mud", "podzol"], 10, 6, rare(1), *surface)
    placed("fen_reeds", "minecraft:sugar_cane", count(5), SQUARE, on("MOTION_BLOCKING"), BIOME, count(20), scatter(4, 1),
           f("block_predicate_filter", predicate=f("all_of", predicates=[AIR, survives("sugar_cane"), beside_water])))

    # Few and far between, in loose stands.
    dead_tree("oak", 4, 7, 4, 3, 0.4, 0.2)
    dead_tree("spruce", 7, 12, 5, 1, 0.0, 0.25)
    dead_tree("acacia", 4, 7, 3, 3, 0.9, 0.1)
    dead_tree("birch", 5, 8, 3, 2, 0.1, 0.3)
    # Each kind of land grows its own mix, told apart by a slow noise. Oak and birch fill the gap, so spruce and acacia never meet.
    def when(level, below, above): return {"type": "minecraft:noise_threshold_count", "noise_level": level, "below_noise": below, "above_noise": above}
    for name, mix, where in (("spruce", (("spruce", 0.6), ("birch", 0.5)), [when(-0.25, 1, 0)]),
                             ("mixed", (("birch", 0.5),), [when(-0.25, 0, 1), when(0.25, 1, 0)]),
                             ("acacia", (("acacia", 0.6),), [when(0.25, 0, 1)])):
        data("worldgen/configured_feature", f"waste_{name}_stand", f("random_selector", config={
            "features": [{"chance": c, "feature": {"feature": ref(f"dead_{w}"), "placement": []}} for w, c in mix],
            "default": {"feature": ref("dead_oak"), "placement": []}}))
        placed(f"waste_{name}_stand", ref(f"waste_{name}_stand"), rare(3), *where, SQUARE, count(span(1, 4)), spread(7), on("OCEAN_FLOOR"), dry_ground(*WASTE_GROUND), BIOME)
    tuft("dried_grass", simple(ref("dried_grass")), WASTE_GROUND, 40, 6, when(0.0, 1, 3), *surface)
    tuft("dead_grass", simple(ref("dead_grass")), WASTE_GROUND + [ref("blighted_mud")], 24, 7, when(0.0, 2, 1), *surface)
    tuft("tall_dead_grass", simple(ref("tall_dead_grass"), half="lower"), ["coarse_dirt", ref("blighted_mud")], 22, 3, rare(2), *surface)
    tuft("withered_flowers", f("weighted_state_provider", entries=[{"data": {"Name": ref(f"withered_{n}")}, "weight": w} for n, w in (("poppy", 2), ("cornflower", 2), ("daisy", 3))]), WASTE_GROUND, 10, 4, rare(2), *surface)
    tuft("fallen_twigs", simple(ref("dead_twigs"), facing="up"), WASTE_GROUND, 8, 5, rare(3), *surface)


    # Red side
    red = ("terracotta", "red_terracotta", "coarse_dirt", "granite")
    placed("rust_trees", ref("basin_tree"), rare(8), SQUARE, count(span(4, 8)), spread(7), on("OCEAN_FLOOR"), dry_ground(*red), BIOME)
    placed("rust_shrubs", ref("shrub"), rare(4), SQUARE, count(span(2, 5)), spread(6), on("OCEAN_FLOOR"), dry_ground(*red), BIOME)

    # Frozen side: the game's own spruces, in loose stands
    def stand(name, often, most, *ground):
        placed(name, "minecraft:spruce", rare(often), SQUARE, count(span(2, most)), spread(7), on("OCEAN_FLOOR"), dry_ground(*ground), BIOME)
    stand("steppe_spruces", 6, 4, "grass_block", "snow_block")
    stand("basin_spruces", 6, 7, "grass_block", "coarse_dirt", "rooted_dirt", "snow_block")
    stand("fen_spruces", 3, 6, "grass_block", "podzol", "coarse_dirt")
    stand("highland_spruces", 5, 4, "snow_block", "gravel")
    placed("fen_snags", ref("dead_spruce"), rare(4), SQUARE, count(span(1, 3)), spread(7), on("OCEAN_FLOOR"), dry_ground("grass_block", "podzol", "coarse_dirt"), BIOME)
    placed("ice_spikes", "minecraft:ice_spike", rare(6), SQUARE, on("OCEAN_FLOOR_WG"), BIOME)


def tag(ns, path, values):
    write(RES, f"data/{ns}/tags/{path}.json", {"values": values})


def main():
    for d in (RES / "data", RES / "assets", TEST / "data"):
        shutil.rmtree(d, ignore_errors=True)
    lang = gen_blocks.write_all(RES, MODERN)
    for name, (first, amps) in NOISES.items():
        data("worldgen/noise", name, {"firstOctave": first, "amplitudes": amps})
    density()
    # A player starts in the middle of a Tan Basin, on either side of a river: wood, water, animals and even ground.
    spawn = [{"temperature": [-0.05 * HEAT, 0.05 * HEAT], "humidity": [0.06, 0.18], "continentalness": [0.0, 2.0], "erosion": [-2.0, 0.05],
              "weirdness": bank, "depth": 0.0, "offset": 0.0} for bank in ([-2.0, -0.12], [0.12, 2.0])]
    data("worldgen/noise_settings", "basins", {
        "sea_level": SEA, "disable_mob_generation": False, "aquifers_enabled": False, "ore_veins_enabled": False, "legacy_random_source": False,
        "default_block": {"Name": "minecraft:stone"}, "default_fluid": {"Name": "minecraft:water", "Properties": {"level": "0"}},
        "noise": {"min_y": -64, "height": 384, "size_horizontal": 1, "size_vertical": 2},
        "noise_router": router(), "spawn_target": spawn, "surface_rule": surface()})
    biomes()
    features()
    overworld = {"type": "minecraft:overworld", "generator": {"type": "minecraft:noise", "settings": f"{ID}:basins",
                 "biome_source": {"type": "minecraft:multi_noise", "biomes": climate()}}}
    preset = {"dimensions": {
        "minecraft:overworld": overworld,
        "minecraft:the_nether": {"type": "minecraft:the_nether", "generator": {"type": "minecraft:noise", "settings": "minecraft:nether",
                                 "biome_source": {"type": "minecraft:multi_noise", "preset": "minecraft:nether"}}},
        "minecraft:the_end": {"type": "minecraft:the_end", "generator": {"type": "minecraft:noise", "settings": "minecraft:end",
                              "biome_source": {"type": "minecraft:the_end"}}}}}
    data("worldgen/world_preset", "basins", preset)
    tag("minecraft", "worldgen/world_preset/normal", [f"{ID}:basins"])
    ours = [f"{ID}:{b}" for b in OURS]
    def ids(names): return [f"{ID}:{b}" for b in names]
    water, seas, frozen, dry = ids(WATER), ids(SHALLOWS + DEEP), ids(COLD_ONES), [b for b in OURS if b not in FENS + FROZEN]
    tag(ID, "worldgen/biome/is_basin", [f"{ID}:tan_basin"])
    tag(ID, "worldgen/biome/is_ours", ours)
    tag("minecraft", "worldgen/biome/is_overworld", ours + water)
    for s in ("stronghold", "trial_chambers", "ruined_portal_desert"):
        tag("minecraft", f"worldgen/biome/has_structure/{s}", ours + water if s != "ruined_portal_desert" else ids(dry))
    # Named one by one: joining the vanilla river and ocean groups would bring mineshafts back.
    for s in ("shipwreck", "ruined_portal_ocean"):
        tag("minecraft", f"worldgen/biome/has_structure/{s}", seas)
    tag("minecraft", "worldgen/biome/has_structure/ocean_ruin_warm", [b for b in seas if b not in frozen])
    tag("minecraft", "worldgen/biome/has_structure/ocean_ruin_cold", [b for b in seas if b in frozen])
    tag(ID, "worldgen/biome/is_frozen", ids(FROZEN))
    tag(ID, "worldgen/biome/is_red", ids(RED))
    for t in ("spawns_snow_foxes", "spawns_white_rabbits", "spawns_cold_variant_frogs"):
        tag("minecraft", f"worldgen/biome/{t}", frozen)
    # Vanilla only lets these animals stand on grass, sand or snow. None of its own rabbit or goat lands has the blocks added here.
    tag("minecraft", "block/rabbits_spawnable_on", ["minecraft:red_sand", "#minecraft:badlands_terracotta", f"#{ID}:waste_soils"])
    tag("minecraft", "block/goats_spawnable_on", ["#minecraft:badlands_terracotta"])
    tag("minecraft", "worldgen/biome/polar_bears_spawn_on_alternate_blocks", [b for b in seas if b in frozen])
    tag(ID, "worldgen/biome/is_waste", [f"{ID}:blighted_waste"])
    tag(ID, "worldgen/biome/is_fen", [f"{ID}:umber_fen"])
    tag("minecraft", "worldgen/biome/has_structure/ruined_portal_swamp", ids(FENS[:2]))
    tag("minecraft", "worldgen/biome/has_structure/swamp_hut", ids(FENS[:2]))
    tag("minecraft", "worldgen/biome/allows_surface_slime_spawns", ids(FENS[:2]))
    tag("minecraft", "worldgen/biome/has_structure/ocean_monument", ids(DEEP))
    tag("minecraft", "worldgen/biome/required_ocean_monument_surrounding", water)
    tag("minecraft", "worldgen/biome/water_on_map_outlines", water)
    for t in ("reduce_water_ambient_spawns", "more_frequent_drowned_spawns"):
        tag("minecraft", f"worldgen/biome/{t}", ids(RIVERS))
    tag("c", "worldgen/biome/is_river", ids(RIVERS))
    tag("c", "worldgen/biome/is_ocean", seas)
    tag("minecraft", "worldgen/biome/spawns_warm_variant_farm_animals", [b for b in ours + water if b not in frozen])
    tag("minecraft", "worldgen/biome/spawns_cold_variant_farm_animals", frozen)
    write(RES, f"assets/{ID}/lang/en_us.json", {
        "generator.banded_basins.basins": "Basins", **lang,
        **{f"biome.{ID}.{b}": b.replace("_", " ").title() for b in OURS + WATER}})
    # The headless test server always loads the "flat" preset, so the test swaps ours in under that name.
    write(TEST, "data/minecraft/worldgen/world_preset/flat.json", preset)


main()
