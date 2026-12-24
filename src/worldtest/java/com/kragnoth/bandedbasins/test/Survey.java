package com.kragnoth.bandedbasins.test;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HugeMushroomBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Builds a few plots in every biome and writes down what a player would find there: ground, wood, water, animals, ore. tools/survey.py reads it. */
final class Survey {
    private static final int STEP = 32, HALF = 6144, PLOT = 6;

    /** Mobs that got a chance to spawn at a sampled column, and how many of those columns suited them. */
    private static final Map<String, int[]> SUITS = new TreeMap<>();
    private static final Map<String, Integer> ANIMALS = new TreeMap<>(), FLOATING = new TreeMap<>();
    private static final Map<String, Integer> NAMES = new LinkedHashMap<>();

    static void run(ServerLevel level, Path out, int plots) throws Exception {
        // The test server switches mobs off, and new land would come without its animals.
        level.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS, true, level.getServer());
        // Midnight, or no monster could spawn.
        level.dimensionType().defaultClock().ifPresent(c -> level.clockManager().setTotalTicks(c, 18000));
        level.updateSkyBrightness();
        int n = 2 * HALF / STEP;
        String[] map = map(level, n);
        try (PrintWriter w = new PrintWriter(out.resolve("map.csv").toFile())) {
            w.println(n + "," + STEP + "," + HALF);
            for (String s : map) w.println(s);
        }
        try (PrintWriter w = new PrintWriter(out.resolve("plots.csv").toFile())) {
            BlockPos spawn = pickSpawn(level);
            System.out.println("WORLDTEST spawn " + spawn.toShortString() + " in " + biome(level, spawn) + " on " + name(level.getBlockState(spawn.below())) + ", dry "
                + level.getFluidState(spawn).isEmpty() + ", sky " + level.canSeeSky(spawn));
            plot(level, w, "spawn", ChunkPos.containing(spawn), 16);
            for (var e : sites(map, n, plots).entrySet()) {
                int k = 0;
                for (ChunkPos c : e.getValue()) plot(level, w, e.getKey() + "#" + k++, c, PLOT);
                System.out.println("WORLDTEST plots " + e.getKey() + " " + e.getValue());
            }
        }
        try (PrintWriter w = new PrintWriter(out.resolve("names.csv").toFile())) {
            NAMES.keySet().forEach(w::println);
        }
        SUITS.forEach((k, v) -> System.out.printf("WORLDTEST suits %s %.0f%% of %d%n", k, v[0] * 100.0 / v[1], v[1]));
        System.out.println("WORLDTEST animals " + ANIMALS);
        System.out.println("WORLDTEST cannot survive " + FLOATING);
    }

    private static String[] map(ServerLevel level, int n) {
        String[] map = new String[n * n];
        var source = level.getChunkSource().getGenerator().getBiomeSource();
        var sampler = level.getChunkSource().randomState().sampler();
        java.util.stream.IntStream.range(0, n * n).parallel().forEach(i -> map[i] = source.getNoiseBiome(
            QuartPos.fromBlock(i % n * STEP - HALF), 16, QuartPos.fromBlock(i / n * STEP - HALF), sampler).unwrapKey().orElseThrow().identifier().getPath());
        return map;
    }

    /** The test server always spawns at the middle of the world, so ask the game where a normal one would. */
    private static BlockPos pickSpawn(ServerLevel level) throws Exception {
        for (var m : net.minecraft.server.MinecraftServer.class.getDeclaredMethods()) {
            if (!m.getName().equals("setInitialSpawn")) continue;
            m.setAccessible(true);
            m.invoke(null, level, level.getLevelData(), false, false, net.minecraft.server.level.progress.LoggingLevelLoadListener.forDedicatedServer());
        }
        return level.getRespawnData().pos();
    }

    /** Where the game would start a player in many worlds. Only the climate is asked, so no land has to be built. */
    static void spawns(ServerLevel level, int worlds) {
        var generator = (net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        var noises = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.NOISE);
        var found = new TreeMap<String, Integer>();
        for (long seed = 1; seed <= worlds; seed++) {
            var sampler = net.minecraft.world.level.levelgen.RandomState.create(generator.generatorSettings().value(), noises, seed).sampler();
            BlockPos at = sampler.findSpawnPosition();
            found.merge(generator.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(at.getX()), 16, QuartPos.fromBlock(at.getZ()), sampler)
                .unwrapKey().orElseThrow().identifier().getPath(), 1, Integer::sum);
        }
        System.out.println("WORLDTEST spawns in " + worlds + " worlds " + found);
    }

    /** Every block between y 56 and 184 of one wide plot per biome, to draw it from a player's height. */
    static void views(ServerLevel level, Path out, String wanted) throws Exception {
        int n = 2 * HALF / STEP, size = 10, low = 56, high = 184;
        for (var e : sites(map(level, n), n, 1).entrySet()) {
            if (e.getValue().isEmpty() || !wanted.equals("all") && !List.of(wanted.split(",")).contains(e.getKey())) continue;
            ChunkPos mid = e.getValue().getFirst();
            for (int c = 0; c < size * size; c++) level.getChunk(mid.x() - size / 2 + c % size, mid.z() - size / 2 + c / size);
            var b = java.nio.ByteBuffer.allocate(size * size * 256 * (high - low) * 2);
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            for (int y = low; y < high; y++) for (int z = 0; z < size * 16; z++) for (int x = 0; x < size * 16; x++)
                b.putShort((short) id(name(level.getBlockState(p.set((mid.x() - size / 2) * 16 + x, y, (mid.z() - size / 2) * 16 + z)))));
            java.nio.file.Files.write(out.resolve("view_" + e.getKey() + ".bin"), b.array());
            for (int i = 0; i < 4; i++) level.getChunkSource().tick(() -> true, false);
        }
        java.nio.file.Files.write(out.resolve("view_names.txt"), NAMES.keySet());
    }

    /** The plots nearest to the middle of the world that lie wholly inside one biome, at least 500 blocks apart. */
    private static Map<String, List<ChunkPos>> sites(String[] map, int n, int plots) {
        var sites = new TreeMap<String, List<ChunkPos>>();
        var order = new ArrayList<int[]>();
        for (int z = 2; z < n - 2; z++) for (int x = 2; x < n - 2; x++) order.add(new int[] {x, z});
        order.sort(java.util.Comparator.comparingInt(p -> (p[0] - n / 2) * (p[0] - n / 2) + (p[1] - n / 2) * (p[1] - n / 2)));
        for (int[] p : order) {
            String b = map[p[1] * n + p[0]];
            if (b.endsWith("river") || b.endsWith("shallows") || b.endsWith("deep")) continue;
            var found = sites.computeIfAbsent(b, k -> new ArrayList<>());
            if (found.size() >= plots) continue;
            boolean whole = true;
            for (int i = 0; i < 16 && whole; i++) whole = map[(p[1] - 2 + i / 4) * n + p[0] - 2 + i % 4].equals(b);
            ChunkPos c = new ChunkPos((p[0] * STEP - HALF) >> 4, (p[1] * STEP - HALF) >> 4);
            if (whole && found.stream().allMatch(o -> o.getChessboardDistance(c) > 31)) found.add(c);
        }
        return sites;
    }

    private static void plot(ServerLevel level, PrintWriter w, String title, ChunkPos mid, int size) {
        long t = System.nanoTime();
        for (int c = 0; c < size * size; c++) level.getChunk(mid.x() - size / 2 + c % size, mid.z() - size / 2 + c / size);
        long ms = (System.nanoTime() - t) / 1000000;
        w.println("plot," + title + "," + size * 16 + "," + (mid.x() - size / 2) * 16 + "," + (mid.z() - size / 2) * 16 + "," + ms);
        int x0 = (mid.x() - size / 2) * 16, z0 = (mid.z() - size / 2) * 16;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = z0; z < z0 + size * 16; z++) for (int x = x0; x < x0 + size * 16; x++) {
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, y = top, logs = 0, ore = 0, seen = 0;
            BlockState cover = level.getBlockState(p.set(x, y, z));
            boolean wet = false;
            for (; y > 0; y--) {
                BlockState s = level.getBlockState(p.set(x, y, z));
                if (s.isAir()) continue;
                wet |= !s.getFluidState().isEmpty() || s.is(Blocks.ICE);
                if (s.is(BlockTags.LOGS)) logs++;
                else if (!s.is(BlockTags.LEAVES) && !s.is(Blocks.ICE) && !(s.getBlock() instanceof HugeMushroomBlock) && (s.isCollisionShapeFullBlock(level, p) || s.is(Blocks.MUD))) break;
                if (!s.canSurvive(level, p)) FLOATING.merge(name(s) + " on " + name(level.getBlockState(p.below())), 1, Integer::sum);
            }
            for (int k = y; k > y - 14 && k > 58; k--) {
                if (!name(level.getBlockState(p.set(x, k, z))).endsWith("_ore")) continue;
                ore++;
                for (Direction d : Direction.values()) if (level.isEmptyBlock(p.set(x, k, z).relative(d))) { seen++; break; }
            }
            BlockState ground = level.getBlockState(p.set(x, y, z));
            // What the eye sees of the ground: a layer of snow hides it, plants do not.
            BlockState above = level.getBlockState(p.set(x, y + 1, z));
            BlockState look = above.is(Blocks.SNOW) ? above : ground;
            w.println(y + "," + id(name(ground)) + "," + id(name(look)) + "," + id(name(cover)) + "," + (wet ? 1 : 0) + "," + logs + "," + ore + "," + seen + "," + id(biome(level, p.set(x, y + 1, z))));
            if ((x & 3) == 0 && (z & 3) == 0 && !title.equals("spawn")) suits(level, x, z);
        }
        String b = title.split("#")[0];
        for (var e : level.getEntities().getAll()) {
            ChunkPos at = e.chunkPosition();
            if (e instanceof Mob && Math.abs(at.x() - mid.x()) <= size / 2 && Math.abs(at.z() - mid.z()) <= size / 2) ANIMALS.merge(b + " " + EntityType.getKey(e.getType()).getPath(), 1, Integer::sum);
        }
        // Lets go of the finished plot, or a hundred of them would fill the memory.
        for (int i = 0; i < 4; i++) level.getChunkSource().tick(() -> true, false);
    }

    private static void suits(ServerLevel level, int x, int z) {
        BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
        var biome = level.getBiome(at);
        for (MobCategory kind : new MobCategory[] {MobCategory.CREATURE, MobCategory.MONSTER}) {
            for (var w : biome.value().getMobSettings().getMobs(kind).unwrap()) {
                var s = w.value();
                if (s.type() == EntityType.DROWNED) continue;
                BlockPos p = level.getHeightmapPos(SpawnPlacements.getHeightmapType(s.type()), new BlockPos(x, 0, z));
                int[] n = SUITS.computeIfAbsent(biome(level, at) + " " + EntityType.getKey(s.type()).getPath(), k -> new int[2]);
                n[1]++;
                if (SpawnPlacements.isSpawnPositionOk(s.type(), level, p)
                    && SpawnPlacements.checkSpawnRules(s.type(), level, kind == MobCategory.CREATURE ? EntitySpawnReason.CHUNK_GENERATION : EntitySpawnReason.NATURAL, p, level.getRandom())) n[0]++;
            }
        }
    }

    private static String biome(ServerLevel level, BlockPos p) {
        return level.getBiome(p).unwrapKey().orElseThrow().identifier().getPath();
    }

    private static String name(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }

    private static int id(String name) {
        return NAMES.computeIfAbsent(name, k -> NAMES.size());
    }

    private Survey() {}
}
