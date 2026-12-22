# Banded Basins

Minecraft 26.1.2, NeoForge 26.1.2 (Java 25). The 1.21.1 version is on the `main` branch. Adds a world type called **Basins**: tan basins, ember flats, cream dunes, sage steppe, a brown marshy fen
and banded highlands, with winding rivers, gorge waterfalls, ore spires, ore-filled boulders and lava craters.

There are **no caves**: the ground is solid, for digging with machines, and the finds are on the surface. Each boulder holds
mostly one ore, and a little of it shows on the outside. Mineshafts and dungeons are left out; strongholds and trial chambers
are still down there.

- **Use it:** choose Basins as the world type when creating a world. Existing worlds are not changed.
- **Change it:** edit `tools/gen_worldgen.py` and run it. It overwrites the generated JSON.
- **Check it without the game:** `tools/worldtest.sh [chunks] [x,z] [seed]`
- **Build it:** `./gradlew build`, jar in `build/libs`

The biome tags `#banded_basins:is_basin` and `#banded_basins:is_fen` mark where the separate [village mod](https://github.com/kragnoth/Windcatcher-Villages) may build.
