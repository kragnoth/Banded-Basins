package com.kragnoth.bandedbasins.test;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Unit;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

/** Generates terrain in a headless test server, writes what came out to files, and quits. */
@Mod("banded_basins_test")
public final class WorldTest {
    private static final int STEP = 64, SPAN = 24576;

    public WorldTest(IEventBus modBus) {
        modBus.addListener((RegisterGameTestsEvent e) -> e.register(WorldTest.class));
        NeoForge.EVENT_BUS.addListener(WorldTest::useSeed);
        NeoForge.EVENT_BUS.addListener(WorldTest::run);
    }

    /** The test server refuses to start without a test; this one is never reached. */
    @GameTestGenerator
    public static Collection<TestFunction> tests() {
        return List.of(new TestFunction("world", "world", "minecraft:empty", 100, 0, true, h -> h.succeed()));
    }

    private static void useSeed(ServerAboutToStartEvent e) {
        try {
            Field f = PrimaryLevelData.class.getDeclaredField("worldOptions");
            f.setAccessible(true);
            f.set(e.getServer().getWorldData(), new WorldOptions(Long.getLong("basins.seed"), true, false));
        } catch (ReflectiveOperationException x) {
            throw new IllegalStateException(x);
        }
    }

    private static void run(ServerStartingEvent e) {
        int code = 0;
        try {
            Path out = Path.of("out");
            Files.createDirectories(out);
            ServerLevel level = e.getServer().overworld();
            BlockTest.run(level);
            int plots = Integer.getInteger("basins.survey", 0);
            String views = System.getProperty("basins.views", "");
            if (plots > 0 || !views.isEmpty()) {
                Survey.spawns(level, 100);
                if (plots > 0) Survey.run(level, out, plots);
                if (!views.isEmpty()) Survey.views(level, out, views);
                System.out.println("WORLDTEST done");
                System.out.flush();
                Runtime.getRuntime().halt(0);
            }
            if (System.getenv("NO_OVERVIEW") == null) overview(level, out);
            area(level, out);
            BlockTest.growth(level);
            underground(level);
            liquids(level);
            System.out.println("WORLDTEST done");
        } catch (Throwable t) {
            t.printStackTrace();
            code = 1;
        }
        System.out.flush();
        Runtime.getRuntime().halt(code);
    }

    /** Wide, coarse map from the noise alone. */
    private static void overview(ServerLevel level, Path out) throws Exception {
        long t = System.nanoTime();
        var gen = level.getChunkSource().getGenerator();
        var random = level.getChunkSource().randomState();
        int n = SPAN / STEP;
        int[] heights = new int[n * n];
        String[] biomes = new String[n * n];
        java.util.stream.IntStream.range(0, n * n).parallel().forEach(i -> {
            int x = i % n * STEP - SPAN / 2, z = i / n * STEP - SPAN / 2;
            heights[i] = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, random);
            biomes[i] = gen.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(heights[i]), QuartPos.fromBlock(z), random.sampler())
                .unwrapKey().orElseThrow().location().toString();
        });
        try (PrintWriter w = new PrintWriter(out.resolve("overview.csv").toFile())) {
            w.println(n + "," + STEP + "," + SPAN);
            for (int i = 0; i < n * n; i++) w.println(heights[i] + "," + biomes[i]);
        }
        neighbours(biomes, n);
        System.out.println("WORLDTEST overview ms " + (System.nanoTime() - t) / 1000000);
    }

    /** Share of each biome, and proof that frozen and red land never come close: the climate between them has to be temperate. */
    private static void neighbours(String[] biomes, int n) {
        var share = new java.util.TreeMap<String, Integer>();
        int close = 0, reach = 256 / STEP;
        for (int i = 0; i < n * n; i++) {
            share.merge(biomes[i], 1, Integer::sum);
            if (!cold(biomes[i])) continue;
            for (int dx = -reach; dx <= reach; dx++) for (int dz = -reach; dz <= reach; dz++) {
                int x = i % n + dx, z = i / n + dz;
                if (x >= 0 && z >= 0 && x < n && z < n && hot(biomes[z * n + x])) close++;
            }
        }
        share.forEach((b, c) -> System.out.printf("WORLDTEST share %s %.1f%%%n", b, c * 100.0 / (n * n)));
        System.out.println(close == 0 ? "WORLDTEST climates kept apart" : "WORLDTEST FAIL frozen within 256 blocks of red, " + close + " times");
    }

    private static boolean cold(String b) { return b.contains("rime_") || b.contains("frost_") || b.contains("frozen_"); }

    private static boolean hot(String b) { return b.contains("rust_") || b.contains("scarlet_") || b.contains("ember_") || b.contains("blighted_"); }

    /** A square of finished chunks: top block, height, biome, and every surface structure start. */
    private static void area(ServerLevel level, Path out) throws Exception {
        int size = Integer.getInteger("basins.chunks");
        if (size == 0) return;
        String at = System.getProperty("basins.at");
        int cx = 0, cz = 0;
        if (!at.equals("auto")) {
            cx = Integer.parseInt(at.split(",")[0]) >> 4;
            cz = Integer.parseInt(at.split(",")[1]) >> 4;
        }
        long t = System.nanoTime();
        level.getChunkSource().addRegionTicket(TicketType.START, new ChunkPos(cx, cz), Math.min(size / 2 + 1, 32), Unit.INSTANCE);
        Map<String, Integer> names = new LinkedHashMap<>();
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int n = size * 16;
        int x0 = (cx - size / 2) * 16, z0 = (cz - size / 2) * 16;
        int[][] cells = new int[n * n][];
        // The four blocks below the top one, so cliff faces show their real strata when rendered.
        for (int c = 0; c < size * size; c++) {
            var chunk = level.getChunk((x0 >> 4) + c % size, (z0 >> 4) + c / size);
            chunk.getAllStarts().forEach((s, start) -> {
                if (start.isValid()) System.out.println("WORLDTEST structure " + structures.getKey(s) + " " + start.getChunkPos().getWorldPosition().toShortString());
            });
            for (int i = 0; i < 256; i++) {
                int x = chunk.getPos().getMinBlockX() + (i & 15), z = chunk.getPos().getMinBlockZ() + (i >> 4);
                int y = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                int[] row = new int[28];
                row[0] = y;
                row[1] = id(names, level.getBiome(p.set(x, y, z)).unwrapKey().orElseThrow().location().toString());
                for (int k = 0; k < 26; k++) row[k + 2] = id(names, BuiltInRegistries.BLOCK.getKey(chunk.getBlockState(p.set(x, y - k, z)).getBlock()).toString());
                cells[(z - z0) * n + x - x0] = row;
            }
        }
        try (PrintWriter w = new PrintWriter(out.resolve("area.csv").toFile())) {
            w.println(n + "," + x0 + "," + z0);
            w.println(String.join(",", names.keySet()));
            StringBuilder b = new StringBuilder();
            for (int[] row : cells) {
                b.setLength(0);
                for (int v : row) b.append(v).append(',');
                w.println(b);
            }
        }
        System.out.println("WORLDTEST area ms " + (System.nanoTime() - t) / 1000000);
    }

    /** Counts open space under the ground, which should only be inside structures, and how much ore there is and where. */
    private static void underground(ServerLevel level) {
        int size = Integer.getInteger("basins.chunks");
        String at = System.getProperty("basins.at");
        int cx = at.equals("auto") ? 0 : Integer.parseInt(at.split(",")[0]) >> 4, cz = at.equals("auto") ? 0 : Integer.parseInt(at.split(",")[1]) >> 4;
        int open = 0, inside = 0, boulders = 0, slices = 0;
        Map<String, int[]> ores = new java.util.TreeMap<>();
        java.util.Set<BlockPos> where = new java.util.LinkedHashSet<>();
        for (int c = 0; c < size * size; c++) {
            var chunk = level.getChunk(cx - size / 2 + c % size, cz - size / 2 + c / size);
            // Geodes are hollow too, and sealed.
            boolean structure = !chunk.getAllReferences().isEmpty() || chunk.getSections().length > 0 && java.util.Arrays.stream(chunk.getSections()).anyMatch(s -> s.maybeHas(b -> b.is(net.minecraft.world.level.block.Blocks.AMETHYST_BLOCK)));
            int shallow = 0;
            long sx = 0, sz = 0;
            for (int i = 0; i < 256; i++) {
                int x = chunk.getPos().getMinBlockX() + (i & 15), z = chunk.getPos().getMinBlockZ() + (i >> 4);
                int top = chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
                // On frozen water the ground is the bed below, not the ice.
                if (chunk.getBlockState(new BlockPos(x, top, z)).is(net.minecraft.world.level.block.Blocks.ICE)) {
                    do top--; while (!chunk.getBlockState(new BlockPos(x, top, z)).getFluidState().isEmpty());
                }
                for (int y = level.getMinBuildHeight(); y <= top; y++) {
                    var s = chunk.getBlockState(new BlockPos(x, y, z));
                    if (s.isAir() || !s.getFluidState().isEmpty()) {
                        if (y > top - 4 || y >= 60) continue; // Higher up it is only the air under trees.
                        if (structure) inside++;
                        else { open++; if (where.size() < 6) where.add(new BlockPos(x, y, z)); }
                    } else {
                        String name = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
                        if (!name.endsWith("_ore")) continue;
                        boolean high = y > top - 14 && y > 58;
                        ores.computeIfAbsent(name.replace("deepslate_", ""), k -> new int[2])[high ? 0 : 1]++;
                        if (high) { shallow++; sx += x; sz += z; }
                    }
                }
            }
            if (shallow > 25) boulders++;
            if (shallow > 25 && slices++ < 4) slice(level, (int) (sx / shallow), (int) (sz / shallow));
        }
        System.out.println("WORLDTEST open space underground " + open + " " + where + ", in chunks with structures or geodes " + inside + ", chunks with rich surface rock " + boulders);
        ores.forEach((k, v) -> System.out.println("WORLDTEST ore " + k + " near surface " + v[0] + " deep " + v[1]));
    }

    /** Prints a cut through one rock: ore as its first letter in capitals, other blocks as their first letter. */
    private static void slice(ServerLevel level, int x, int z) {
        int g = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x + 12, z);
        System.out.println("WORLDTEST rock at " + x + " " + z + " in " + level.getBiome(new BlockPos(x, g, z)).unwrapKey().orElseThrow());
        for (int y = g + 14; y >= g - 7; y--) {
            StringBuilder line = new StringBuilder("WORLDTEST | ");
            for (int dx = -12; dx <= 12; dx++) {
                var s = level.getBlockState(new BlockPos(x + dx, y, z));
                String name = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
                line.append(s.isAir() ? '.' : name.endsWith("_ore") ? Character.toUpperCase(name.charAt(0)) : name.charAt(0));
            }
            System.out.println(line);
        }
    }

    /** Lists falls and craters, then runs the game's own liquid rules around them. Any change means something was not stable. */
    private static void liquids(ServerLevel level) {
        int size = Integer.getInteger("basins.chunks");
        if (size < 4) return;
        String at = System.getProperty("basins.at");
        int cx = at.equals("auto") ? 0 : Integer.parseInt(at.split(",")[0]) >> 4, cz = at.equals("auto") ? 0 : Integer.parseInt(at.split(",")[1]) >> 4;
        java.util.Set<Long> spots = new java.util.LinkedHashSet<>();
        int falls = 0, craters = 0, ponds = 0;
        for (int c = 0; c < size * size; c++) {
            var chunk = level.getChunk(cx - size / 2 + c % size, cz - size / 2 + c / size);
            int longest = 0, magma = 0;
            BlockPos fall = null, hot = null;
            for (int i = 0; i < 256; i++) {
                int x = chunk.getPos().getMinBlockX() + (i & 15), z = chunk.getPos().getMinBlockZ() + (i >> 4), run = 0;
                for (int y = 130; y > 58; y--) {
                    BlockPos p = new BlockPos(x, y, z);
                    var s = chunk.getBlockState(p);
                    if (s.is(net.minecraft.world.level.block.Blocks.WATER) && s.getValue(net.minecraft.world.level.block.LiquidBlock.LEVEL) == 8) run++;
                    else run = 0;
                    if (run > longest) { longest = run; fall = p; }
                    if (s.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)) { magma++; hot = p; }
                }
            }
            if (BlockTest.hasPond(level, chunk.getPos())) { ponds++; spots.add(chunk.getPos().toLong()); }
            if (longest > 8) { falls++; spots.add(chunk.getPos().toLong()); System.out.println("WORLDTEST fall " + fall.toShortString() + " drop " + longest); }
            if (magma > 25) { craters++; spots.add(chunk.getPos().toLong()); System.out.println("WORLDTEST crater " + hot.toShortString() + " magma " + magma); }
        }
        int[] changed = new int[6];
        java.util.Set<BlockPos> samples = new java.util.LinkedHashSet<>();
        for (int pass = 0; pass < changed.length; pass++) {
            java.util.Set<Long> area = new java.util.LinkedHashSet<>();
            for (long l : spots) for (int i = 0; i < 9; i++) area.add(new ChunkPos(ChunkPos.getX(l) + i % 3 - 1, ChunkPos.getZ(l) + i / 3 - 1).toLong());
            for (long l : area) {
                var chunk = level.getChunk(ChunkPos.getX(l), ChunkPos.getZ(l));
                for (BlockPos p : BlockPos.betweenClosed(chunk.getPos().getMinBlockX(), 56, chunk.getPos().getMinBlockZ(), chunk.getPos().getMaxBlockX(), 130, chunk.getPos().getMaxBlockZ())) {
                    var fluid = level.getFluidState(p);
                    // Cave water settles by itself in any world; only water and lava open to the sky can be ours.
                    if (fluid.isEmpty() || !openWater(level, p)) continue;
                    var before = new java.util.ArrayList<net.minecraft.world.level.block.state.BlockState>();
                    BlockPos q = p.immutable();
                    before.add(level.getBlockState(q));
                    for (var d : net.minecraft.core.Direction.values()) before.add(level.getBlockState(q.relative(d)));
                    fluid.tick(level, q);
                    int k = 0;
                    boolean same = before.get(k++) == level.getBlockState(q);
                    for (var d : net.minecraft.core.Direction.values()) {
                        var was = before.get(k++);
                        var now = level.getBlockState(q.relative(d));
                        if (was != now && pass == 0 && samples.size() < 12) System.out.println("WORLDTEST moved: " + before.getFirst() + " " + q.toShortString() + " " + d + ": " + was + " -> " + now);
                        same &= was == now;
                    }
                    if (!same) { changed[pass]++; if (samples.size() < 12) samples.add(q); }
                }
            }
        }
        // Prove the check can fail: a loose block of water in mid-air must count as a change.
        BlockPos loose = new BlockPos(cx * 16 + 8, 200, cz * 16 + 8);
        level.setBlock(loose, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
        level.getFluidState(loose).tick(level, loose);
        if (level.getFluidState(loose.below()).isEmpty()) throw new IllegalStateException("the liquid check does not notice leaks");
        System.out.println("WORLDTEST falls-chunks " + falls + " crater-chunks " + craters + " pond-chunks " + ponds + " liquid changes per pass " + java.util.Arrays.toString(changed) + " at " + samples);
    }

    /** Nothing but liquid between here and the sky. */
    private static boolean openWater(ServerLevel level, BlockPos p) {
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ());
        for (int y = p.getY(); y < top; y++) if (level.getFluidState(new BlockPos(p.getX(), y, p.getZ())).isEmpty()) return false;
        return true;
    }

    private static int id(Map<String, Integer> names, String name) {
        return names.computeIfAbsent(name, k -> names.size());
    }
}
