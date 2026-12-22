# Banded Basins

Minecraft 26.1.2, NeoForge 26.1.2 (Java 25). The 1.21.1 version is on the `main` branch. Adds a world type called **Basins**: tan basins, ember flats, cream dunes, sage steppe
and banded highlands, with winding rivers, gorge waterfalls, ore spires, boulders and lava craters.

- **Use it:** choose Basins as the world type when creating a world. Existing worlds are not changed.
- **Change it:** edit `tools/gen_worldgen.py` and run it. It overwrites the generated JSON.
- **Check it without the game:** `tools/worldtest.sh [chunks] [x,z] [seed]`
- **Build it:** `./gradlew build`, jar in `build/libs`

The biome tag `#banded_basins:is_basin` marks where the separate [village mod](https://github.com/kragnoth/Windcatcher-Villages) may build.
