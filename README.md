# Banded Basins

Minecraft 26.1.2, NeoForge 26.1.2 (Java 25). The 1.21.1 version is on the `main` branch. Adds a world type called **Basins**: tan basins, ember flats, cream dunes, sage steppe, a brown marshy fen,
a blighted waste and banded highlands, with winding rivers, gorge waterfalls, ore spires, ore-filled boulders and lava craters.

There are **no caves**: the ground is solid, for digging with machines, and the finds are on the surface. Each boulder holds
mostly one ore, and a little of it shows on the outside. Mineshafts and dungeons are left out; strongholds and trial chambers
are still down there.

The land follows **climate bands**. Temperature decides whether a region is frozen, temperate or red, and wetness decides what grows there, from
dunes to fen. Temperate land always lies between the frozen and the red regions, so snow and red sand never meet. Frozen regions have rime dunes,
frost steppe, an icy basin and fen, white highlands and iced rivers and seas. Red regions have a rust basin, a scarlet fen, rust highlands and
dark red rivers, next to the ember flats and the blighted waste.

No ground is one block to the horizon: each biome lays a few related blocks in patches. Snow thaws in places, so frozen land shows grass, gravel
and sand between the drifts.

**Blighted Waste**, a dead land of cracked soil, green ponds and bare trees, brings its own blocks: four soils, dried and dead grass, withered
flowers, twigs, and dead oak, spruce, acacia and birch. The dead bark is the game's own bark, dried out while the game loads, so no Minecraft
picture is stored here. A resource pack that changes the bark colours will show its own colours instead.

- **Use it:** choose Basins as the world type when creating a world. Existing worlds are not changed.
- **Change it:** edit `tools/gen_worldgen.py` (land) or `tools/gen_blocks.py` (blocks and their pictures), then run `tools/gen_worldgen.py`. It overwrites the generated files.
- **Check it without the game:** `tools/worldtest.sh [chunks] [x,z] [seed]`
- **See what a player finds in each biome:** `tools/survey.sh [plots per biome] [seed]` prints ground, animals, water, trees, ore and slopes. Needs Python with numpy and scipy.
- **Build it:** `./gradlew build`, jar in `build/libs`

`#banded_basins:is_frozen` and `#banded_basins:is_red` mark the two climates. The biome tags `#banded_basins:is_basin`, `#banded_basins:is_fen` and `#banded_basins:is_waste` mark where the separate [village mod](https://github.com/kragnoth/Windcatcher-Villages) may build.
