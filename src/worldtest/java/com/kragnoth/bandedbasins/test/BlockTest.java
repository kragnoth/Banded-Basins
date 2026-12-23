package com.kragnoth.bandedbasins.test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;

/** Checks the mod's own blocks: tools, drops, what plants stand on, and that nothing the generator placed floats. */
final class BlockTest {
    private static final String MOD = "banded_basins";
    private static final TagKey<Biome> WASTE = TagKey.create(Registries.BIOME, id("is_waste"));
    private static int failed;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD, path);
    }

    private static void check(boolean ok, String what) {
        if (ok) return;
        failed++;
        System.out.println("WORLDTEST FAIL " + what);
    }

    private static List<Block> ours() {
        return BuiltInRegistries.BLOCK.stream().filter(b -> BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals(MOD)).toList();
    }

    private static String name(Block b) {
        return BuiltInRegistries.BLOCK.getKey(b).getPath();
    }

    static void run(ServerLevel level) {
        BlockPos at = new BlockPos(8, 250, 8);
        level.getChunk(at);
        List<Block> soils = new ArrayList<>(), plants = new ArrayList<>();
        for (Block b : ours()) {
            BlockState s = b.defaultBlockState();
            String n = name(b);
            boolean soil = n.endsWith("soil") || n.endsWith("mud"), wood = n.endsWith("_log") || n.endsWith("_wood");
            if (soil) soils.add(b); else if (!wood) plants.add(b);
            check(b.asItem() != Items.AIR, n + " has no item");
            check(s.is(BlockTags.MINEABLE_WITH_SHOVEL) == soil, n + " shovel tag");
            check(s.is(BlockTags.MINEABLE_WITH_AXE) == wood, n + " axe tag");
            check(s.is(BlockTags.LOGS_THAT_BURN) == wood, n + " log tag");
            check(s.isFlammable(level, at, Direction.UP) != soil, n + " flammability");
            // Shears take grass and twigs; everything else drops itself to an empty hand.
            boolean flower = n.startsWith("withered");
            ItemStack tool = soil || wood || flower ? ItemStack.EMPTY : new ItemStack(Items.SHEARS);
            var drops = Block.getDrops(s, level, at, null, null, tool);
            check(drops.size() == 1 && drops.getFirst().is(b.asItem()) && drops.getFirst().getCount() == 1, n + " drops " + drops);
            if (!soil && !wood && !flower) {
                int sticks = 0;
                for (int i = 0; i < 200; i++) for (ItemStack d : Block.getDrops(s, level, at, null, null, ItemStack.EMPTY)) {
                    if (d.isEmpty()) continue;
                    check(d.is(Items.STICK), n + " by hand drops " + d);
                    sticks += d.getCount();
                }
                check(sticks > 0, n + " never drops sticks");
            }
        }
        check(soils.size() == 4 && plants.size() == 7 && ours().size() == 19, "block count " + ours().size());
        List<Block> grounds = new ArrayList<>(soils);
        grounds.addAll(List.of(Blocks.COARSE_DIRT, Blocks.DIRT, Blocks.SAND, Blocks.RED_SAND, Blocks.TERRACOTTA, Blocks.PACKED_MUD));
        plants.add(Blocks.DEAD_BUSH);
        for (Block plant : plants) {
            for (Block ground : grounds) {
                BlockState s = plant.defaultBlockState();
                level.setBlock(at, ground.defaultBlockState(), 3);
                check(s.canSurvive(level, at.above()), name(plant) + " cannot stand on " + name(ground));
                if (plant instanceof DoublePlantBlock) DoublePlantBlock.placeAt(level, s, at.above(), 3);
                else level.setBlock(at.above(), s, 3);
                check(level.getBlockState(at.above()).is(plant), name(plant) + " did not stay on " + name(ground));
                level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                check(level.isEmptyBlock(at.above()) && level.isEmptyBlock(at.above(2)), name(plant) + " floats after its ground is gone");
            }
            if (!name(plant).equals("dead_twigs")) {
                level.setBlock(at, Blocks.STONE.defaultBlockState(), 3);
                check(!plant.defaultBlockState().canSurvive(level, at.above()), name(plant) + " stands on stone");
            }
        }
        // Twigs hold on to all six sides, and only while the block is there.
        Block twigs = BuiltInRegistries.BLOCK.stream().filter(b -> name(b).equals("dead_twigs")).findFirst().orElseThrow();
        level.setBlock(at, Blocks.STONE.defaultBlockState(), 3);
        for (Direction d : Direction.values()) level.setBlock(at.relative(d), twigs.defaultBlockState().setValue(BlockStateProperties.FACING, d), 3);
        for (Direction d : Direction.values()) check(level.getBlockState(at.relative(d)).is(twigs), "twigs fall off side " + d);
        level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        for (Direction d : Direction.values()) check(level.isEmptyBlock(at.relative(d)), "twigs float at side " + d);
        System.out.println("WORLDTEST blocks " + ours().size() + " failures " + failed);
    }

    private static ChunkPos centre() {
        String at = System.getProperty("basins.at");
        return at.equals("auto") ? new ChunkPos(0, 0) : new ChunkPos(Integer.parseInt(at.split(",")[0]) >> 4, Integer.parseInt(at.split(",")[1]) >> 4);
    }

    static boolean hasPond(ServerLevel level, ChunkPos c) {
        for (int i = 0; i < 256; i += 3) {
            BlockPos p = new BlockPos(c.getMinBlockX() + (i & 15), 62, c.getMinBlockZ() + (i >> 4));
            if (level.getBlockState(p).is(Blocks.WATER) && level.getBiome(p).is(WASTE)) return true;
        }
        return false;
    }

    /** Looks at every plant and dead tree the generator placed. */
    static void growth(ServerLevel level) {
        int size = Integer.getInteger("basins.chunks"), before = failed;
        ChunkPos mid = centre();
        Map<String, Integer> found = new TreeMap<>();
        Set<BlockPos> wood = new HashSet<>();
        int waste = 0, wet = 0;
        for (int c = 0; c < size * size; c++) {
            var chunk = level.getChunk(mid.x - size / 2 + c % size, mid.z - size / 2 + c / size);
            for (int i = 0; i < 256; i++) {
                int x = chunk.getPos().getMinBlockX() + (i & 15), z = chunk.getPos().getMinBlockZ() + (i >> 4);
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                if (level.getBiome(new BlockPos(x, top, z)).is(WASTE)) { waste++; if (!chunk.getBlockState(new BlockPos(x, top, z)).getFluidState().isEmpty()) wet++; }
                for (int y = 50; y <= top; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState s = chunk.getBlockState(p);
                    if (!BuiltInRegistries.BLOCK.getKey(s.getBlock()).getNamespace().equals(MOD)) continue;
                    String n = name(s.getBlock());
                    found.merge(n, 1, Integer::sum);
                    if (n.endsWith("_log") || n.endsWith("_wood")) wood.add(p);
                    else if (!n.endsWith("soil") && !n.endsWith("mud") && !byPortal(level, p)) {
                        check(s.canSurvive(level, p), n + " cannot survive at " + p.toShortString() + ", state " + s + ", on " + level.getBlockState(p.below()) + ", under " + level.getBlockState(p.above()));
                        if (s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) && s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER)
                            check(level.getBlockState(p.above()).is(s.getBlock()), n + " has no top at " + p.toShortString());
                    }
                }
            }
        }
        // Every group of touching logs must rest on the ground somewhere.
        int trees = 0;
        Set<BlockPos> left = new HashSet<>(wood);
        while (!left.isEmpty()) {
            BlockPos first = left.iterator().next();
            left.remove(first);
            var queue = new ArrayDeque<>(List.of(first));
            boolean rests = false, edge = false;
            while (!queue.isEmpty()) {
                BlockPos p = queue.poll();
                edge |= (p.getX() >> 4) <= mid.x - size / 2 || (p.getZ() >> 4) <= mid.z - size / 2 || (p.getX() >> 4) >= mid.x - size / 2 + size - 1 || (p.getZ() >> 4) >= mid.z - size / 2 + size - 1;
                BlockState under = level.getBlockState(p.below());
                rests |= !wood.contains(p.below()) && under.isFaceSturdy(level, p.below(), Direction.UP);
                for (Direction d : Direction.values()) if (left.remove(p.relative(d))) queue.add(p.relative(d));
            }
            trees++;
            check(rests || edge, "tree floats at " + first.toShortString());
        }
        System.out.println("WORLDTEST growth " + found);
        System.out.println("WORLDTEST waste columns " + waste + " under water " + wet + ", trees " + trees + ", failures " + (failed - before));
    }

    /** The game's own ruined portals spread netherrack under whatever grows there, tall grass included. */
    private static boolean byPortal(ServerLevel level, BlockPos p) {
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-3, -4, -3), p.offset(3, 1, 3))) {
            if (level.getBlockState(q).is(net.minecraft.world.level.block.Blocks.NETHERRACK)) return true;
        }
        return false;
    }

    private BlockTest() {}
}
