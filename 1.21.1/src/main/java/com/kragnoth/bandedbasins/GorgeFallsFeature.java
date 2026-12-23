package com.kragnoth.bandedbasins;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * A waterfall into a river gorge. Gorge walls slope, so this cuts a slot from the river back into the wall,
 * drops water down the sheer end of it, and feeds that from a short stream on top.
 * Works in one of the four compass directions: s counts blocks from the lip toward the river, t across.
 */
public class GorgeFallsFeature extends Feature<GorgeFallsFeature.Config> {
    public record Config(int minDrop, RockPalette palette) implements FeatureConfiguration {
        static final Codec<Config> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.POSITIVE_INT.fieldOf("min_drop").forGetter(Config::minDrop),
            RockPalette.CODEC.fieldOf("palette").forGetter(Config::palette)
        ).apply(i, Config::new));
    }

    private static final int REACH = 22, MAX_SLOT = 32, MIN_STREAM = 5, MAX_STREAM = 18, MAX_CUT = 12, DRY = -999;
    private static final BlockState WATER = Blocks.WATER.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState();

    public GorgeFallsFeature() {
        super(Config.CODEC);
    }

    private record Site(int x, int z, Direction out, int slot, int lip, double score) {}

    @Override
    public boolean place(FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        BlockPos o = Rocks.chunkCentre(context.origin());
        int sea = level.getSeaLevel() - 1;
        int[][] ground = new int[REACH * 2 + 1][REACH * 2 + 1];
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                int g = Rocks.ground(level, o.getX() + dx, o.getZ() + dz);
                // Low ground with no water at river level is a dry pocket, not river: leave such places alone.
                if (g < sea && level.getFluidState(new BlockPos(o.getX() + dx, sea, o.getZ() + dz)).isEmpty()) g = DRY;
                ground[dx + REACH][dz + REACH] = g;
            }
        }
        Site best = null;
        for (int x = -16; x <= 16; x += 2) {
            for (int z = -16; z <= 16; z += 2) {
                if (ground[x + REACH][z + REACH] - sea < context.config().minDrop) continue;
                for (Direction out : Direction.Plane.HORIZONTAL) {
                    Site site = look(ground, x, z, out, sea, context.config().minDrop);
                    if (site != null && (best == null || site.score > best.score)) best = site;
                }
            }
        }
        if (best == null || Rocks.nearStructure(level, o, REACH) || Rocks.disturbed(level, o, REACH)) return false;
        build(level, random, o, ground, best, sea, context.config().palette);
        Rocks.tidy(level, o, REACH);
        return true;
    }

    private static int at(int[][] ground, Site a, int s, int t) {
        return at(ground, a.x, a.z, a.out, s, t);
    }

    /** Ground height, or a very low number outside the area. */
    private static int at(int[][] ground, int x, int z, Direction out, int s, int t) {
        int gx = x + out.getStepX() * s - out.getStepZ() * t + REACH, gz = z + out.getStepZ() * s + out.getStepX() * t + REACH;
        return gx < 0 || gz < 0 || gx > REACH * 2 || gz > REACH * 2 ? DRY : ground[gx][gz];
    }

    private static boolean river(int ground, int sea) {
        return ground != DRY && ground < sea;
    }

    private static Site look(int[][] ground, int x, int z, Direction out, int sea, int minDrop) {
        int lip = Integer.MAX_VALUE;
        for (int s = 0; s >= -MIN_STREAM; s--) {
            for (int t = -3; t <= 3; t++) {
                int g = at(ground, x, z, out, s, t);
                if (g > at(ground, x, z, out, 0, 0) + MAX_CUT - 2) return null;
                lip = Math.min(lip, g);
            }
        }
        if (lip - sea < minDrop) return null;
        for (int s = 1; s <= MAX_SLOT; s++) {
            int g = at(ground, x, z, out, s, 0);
            if (g == DRY || g > lip + 8) return null;
            // The river proper, with room beside it, so the slot opens into real water.
            if (g <= sea - 3 && river(at(ground, x, z, out, s, 3), sea) && river(at(ground, x, z, out, s, -3), sea)) {
                return s < 4 ? null : new Site(x, z, out, s, lip, lip - sea - s * 0.6);
            }
        }
        return null;
    }

    private static void build(WorldGenLevel level, RandomSource random, BlockPos o, int[][] ground, Site a, int sea, RockPalette palette) {
        long seed = random.nextLong();
        int half = a.lip - sea > 24 && random.nextBoolean() ? 2 : 1;
        Direction side = a.out.getClockWise();
        BlockPos lip = new BlockPos(o.getX() + a.x, 0, o.getZ() + a.z);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        // The slot: pool at river level, walls leaning back in steps.
        for (int s = 1; s <= a.slot; s++) {
            for (int t = -14; t <= 14; t++) {
                int g = at(ground, a, s, t);
                if (g == DRY) continue;
                double rough = Rocks.unit(Rocks.mix(seed, s >> 1, 0, t, 1)) * 1.3;
                double foot = half + 1.6 + s * 0.09 + rough;
                for (int y = Math.max(g, sea); y > sea; y--) {
                    double wide = foot + Math.floorDiv(y - sea, 5) * (0.55 + s * 0.05);
                    if (Math.abs(t) <= wide && y <= g) set(level, p, lip, a.out, side, s, t, y, AIR);
                }
                if (Math.abs(t) > foot || g < sea - 2) continue;
                for (int y = sea - 2; y <= sea; y++) set(level, p, lip, a.out, side, s, t, y, WATER);
                set(level, p, lip, a.out, side, s, t, sea - 3, palette.pick("bed", Rocks.mix(seed, s, 1, t, 2)));
            }
        }

        // The stream on top runs back until the ground drops away, rises too far, or the area ends.
        int length = 0, bend = 0;
        int[] bends = new int[MAX_STREAM + 2];
        for (int back = 0; back <= MAX_STREAM; back++) {
            if (back > 3 && back % 3 == 0) bend += random.nextInt(3) - 1;
            boolean ok = true;
            for (int t = -half - 2; t <= half + 2 && ok; t++) {
                int g = at(ground, a, -back - 1, bend + t), here = at(ground, a, -back, bend + t);
                ok = g >= a.lip && here >= a.lip && here <= a.lip + MAX_CUT;
            }
            if (!ok) break;
            bends[back] = bend;
            length = back + 1;
        }
        for (int back = 0; back < length; back++) {
            int wide = back > length - 3 && length > 4 ? Math.max(0, half - 1) : half;
            for (int t = -half - 4; t <= half + 4; t++) {
                int g = at(ground, a, -back, bends[back] + t);
                for (int y = a.lip + 1; y <= g; y++) {
                    if (Math.abs(t) <= wide + (y - a.lip + 1) / 2) set(level, p, lip, a.out, side, -back, bends[back] + t, y, AIR);
                }
                if (Math.abs(t) > wide) continue;
                set(level, p, lip, a.out, side, -back, bends[back] + t, a.lip, WATER);
                set(level, p, lip, a.out, side, -back, bends[back] + t, a.lip - 1, palette.pick("bed", Rocks.mix(seed, back, 2, t, 3)));
            }
        }

        // The fall itself, in the state the game would settle on.
        for (int t = -half; t <= half; t++) {
            if (length == 0) break;
            set(level, p, lip, a.out, side, 1, t, a.lip, WATER.setValue(LiquidBlock.LEVEL, 1));
            for (int y = a.lip - 1; y > sea; y--) set(level, p, lip, a.out, side, 1, t, y, WATER.setValue(LiquidBlock.LEVEL, 8));
        }
        seal(level, lip, a, side, half, sea, length, bends, palette, seed);
    }

    /** Plugs caves that would drain the pool or the stream. */
    private static void seal(WorldGenLevel level, BlockPos lip, Site a, Direction side, int half, int sea, int length, int[] bends, RockPalette palette, long seed) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int s = 0; s <= a.slot; s++) {
            for (int t = -10; t <= 10; t++) {
                for (int y = sea - 3; y <= sea; y++) plug(level, p, lip, a, side, s, t, y, palette, seed);
            }
        }
        for (int back = 0; back <= length && length > 0; back++) {
            int bend = bends[Math.min(back, length - 1)];
            for (int t = -half - 2; t <= half + 2; t++) {
                for (int y = a.lip - 1; y <= a.lip; y++) plug(level, p, lip, a, side, -back, bend + t, y, palette, seed);
            }
        }
        // The wall behind the falling water.
        for (int t = -half - 1; t <= half + 1; t++) {
            for (int y = sea + 1; y < a.lip; y++) plug(level, p, lip, a, side, 0, t, y, palette, seed);
        }
    }

    private static void plug(WorldGenLevel level, BlockPos.MutableBlockPos p, BlockPos lip, Site a, Direction side, int s, int t, int y, RockPalette palette, long seed) {
        // Water stops at REACH; one block more is all it needs, and all that may be changed from this chunk.
        if (Math.abs(a.x + a.out.getStepX() * s + side.getStepX() * t) > REACH + 1 || Math.abs(a.z + a.out.getStepZ() * s + side.getStepZ() * t) > REACH + 1) return;
        p.set(lip.getX() + a.out.getStepX() * s + side.getStepX() * t, y, lip.getZ() + a.out.getStepZ() * s + side.getStepZ() * t);
        if (level.getBlockState(p).isAir()) level.setBlock(p, palette.pick("wall", Rocks.mix(seed, 0, y, 0, 4)), 2);
    }

    private static void set(WorldGenLevel level, BlockPos.MutableBlockPos p, BlockPos lip, Direction out, Direction side, int s, int t, int y, BlockState state) {
        level.setBlock(p.set(lip.getX() + out.getStepX() * s + side.getStepX() * t, y, lip.getZ() + out.getStepZ() * s + side.getStepZ() * t), state, 2);
    }
}
