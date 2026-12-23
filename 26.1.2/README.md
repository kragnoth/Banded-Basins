# Banded Basins

Minecraft 26.1.2, NeoForge 26.1.2 (Java 25). The 1.21.1 version is on the `main` branch. Adds a world type called **Basins**: tan basins, ember flats, cream dunes, sage steppe, a brown marshy fen,
a blighted waste and banded highlands, with winding rivers, gorge waterfalls, ore spires, ore-filled boulders and lava craters.

There are **no caves**: the ground is solid, for digging with machines, and the finds are on the surface. Each boulder holds
mostly one ore, and a little of it shows on the outside. Mineshafts and dungeons are left out; strongholds and trial chambers
are still down there.

**Blighted Waste**, a dead land of cracked soil, green ponds and bare trees, brings its own blocks: four soils, dried and dead grass, withered
flowers, twigs, and dead oak, spruce, acacia and birch. The dead bark is the game's own bark, dried out while the game loads, so no Minecraft
picture is stored here. A resource pack that changes the bark colours will show its own colours instead.

- **Use it:** choose Basins as the world type when creating a world. Existing worlds are not changed.
- **Change it:** edit `tools/gen_worldgen.py` (land) or `tools/gen_blocks.py` (blocks and their pictures), then run `tools/gen_worldgen.py`. It overwrites the generated files.
- **Check it without the game:** `tools/worldtest.sh [chunks] [x,z] [seed]`
- **Build it:** `./gradlew build`, jar in `build/libs`

The biome tags `#banded_basins:is_basin`, `#banded_basins:is_fen` and `#banded_basins:is_waste` mark where the separate [village mod](https://github.com/kragnoth/Windcatcher-Villages) may build.
