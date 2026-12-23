package com.kragnoth.bandedbasins;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;

/** Shared by the rock features. */
final class Rocks {
    static long mix(long seed, int x, int y, int z, int salt) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L ^ salt * 0xD6E8FEB86659FD93L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return h ^ h >>> 31;
    }

    static float unit(long hash) {
        return (hash >>> 40) / (float) (1 << 24);
    }

    /** True if a surface structure, such as a village, reaches into the area, so rocks never bury a house. */
    static boolean nearStructure(WorldGenLevel level, BlockPos at, int reach) {
        if (!(level instanceof WorldGenRegion region)) return false;
        var structures = region.getLevel().structureManager().forWorldGenRegion(region);
        for (int x = at.getX() - reach >> 4; x <= at.getX() + reach >> 4; x++) {
            for (int z = at.getZ() - reach >> 4; z <= at.getZ() + reach >> 4; z++) {
                if (!structures.startsForStructure(new ChunkPos(x, z),
                    s -> s.step() == GenerationStep.Decoration.SURFACE_STRUCTURES).isEmpty()) return true;
            }
        }
        return false;
    }

    /** Top solid block before any features. */
    static int ground(WorldGenLevel level, int x, int z) {
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
    }

    /** The middle of the chunk: from here a feature can reach 23 blocks every way. */
    static BlockPos chunkCentre(BlockPos at) {
        return new BlockPos((at.getX() & ~15) + 8, at.getY(), (at.getZ() & ~15) + 8);
    }

    /** True if another feature has already dug into or built on the area. Looks at every column, as a trunk is one block wide. */
    static boolean disturbed(WorldGenLevel level, BlockPos at, int reach) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                int x = at.getX() + dx, z = at.getZ() + dz, y = ground(level, x, z);
                if (!level.getBlockState(p.set(x, y, z)).blocksMotion() || level.getBlockState(p.set(x, y + 1, z)).blocksMotion()) return true;
            }
        }
        return false;
    }

    /** Clears plants that a neighbouring chunk had already grown on ground this feature has since dug up or covered. */
    static void tidy(WorldGenLevel level, BlockPos at, int reach) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = at.getX() - reach; x <= at.getX() + reach; x++) {
            for (int z = at.getZ() - reach; z <= at.getZ() + reach; z++) {
                int y = ground(level, x, z);
                // From the ground up, so the top half of a tall plant goes after the bottom half.
                for (int up = 1; up <= 5; up++) {
                    BlockState state = level.getBlockState(p.set(x, y + up, z));
                    if (!state.isAir() && state.getFluidState().isEmpty() && !state.canSurvive(level, p)) {
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }
        }
    }

    private Rocks() {}
}
