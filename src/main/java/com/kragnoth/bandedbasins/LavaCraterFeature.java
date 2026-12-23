package com.kragnoth.bandedbasins;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/**
 * A wide shallow bowl with a cooling lava floor, a scorched rim and a few burnt trees.
 * Works from the middle of its chunk, which is what lets it be up to 44 blocks wide.
 */
public class LavaCraterFeature extends Feature<LavaCraterFeature.Config> {
    public record Config(RockPalette palette) implements FeatureConfiguration {
        static final Codec<Config> CODEC = RockPalette.CODEC.fieldOf("palette").xmap(Config::new, Config::palette).codec();
    }

    private static final int REACH = 22, RIM = 2, MAX_SLOPE = 5;
    private static final double FLOOR = 0.5, CREST = 0.78;

    public LavaCraterFeature() {
        super(Config.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        RockPalette palette = context.config().palette();
        BlockPos o = Rocks.chunkCentre(context.origin());
        if (Rocks.nearStructure(level, o, REACH) || Rocks.disturbed(level, o, REACH)) return false;

        double rx = 15 + random.nextDouble() * 4.5, rz = rx * (0.65 + random.nextDouble() * 0.35);
        if (random.nextBoolean()) { double t = rx; rx = rz; rz = t; }
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int dx = -REACH; dx <= REACH; dx += 2) {
            for (int dz = -REACH; dz <= REACH; dz += 2) {
                int g = Rocks.ground(level, o.getX() + dx, o.getZ() + dz);
                if (!level.getFluidState(new BlockPos(o.getX() + dx, g + 1, o.getZ() + dz)).isEmpty()) return false;
                low = Math.min(low, g);
                high = Math.max(high, g);
            }
        }
        if (high - low > MAX_SLOPE) return false;

        int base = (low + high) / 2, floor = base - 4 - random.nextInt(3);
        long seed = random.nextLong();
        double p1 = random.nextDouble() * Mth.TWO_PI, p2 = random.nextDouble() * Mth.TWO_PI;
        SimplexNoise noise = new SimplexNoise(random);
        int[][] tops = new int[REACH * 2 + 1][REACH * 2 + 1];
        double[][] far = new double[REACH * 2 + 1][REACH * 2 + 1];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                double angle = Math.atan2(dz, dx);
                double wobble = 1 + 0.07 * Math.sin(3 * angle + p1) + 0.05 * Math.sin(5 * angle + p2);
                double d = Math.sqrt(dx * dx / (rx * rx) + dz * dz / (rz * rz)) / wobble;
                far[dx + REACH][dz + REACH] = d;
                if (d >= 1) continue;
                int x = o.getX() + dx, z = o.getZ() + dz, g = Rocks.ground(level, x, z);
                BlockState soil = level.getBlockState(p.set(x, g, z));
                double want;
                if (d < FLOOR) want = floor;
                else if (d < CREST) want = Mth.lerp(Mth.smoothstep((d - FLOOR) / (CREST - FLOOR)), floor, base + RIM);
                else want = Mth.lerp((d - CREST) / (1 - CREST), base + RIM, g);
                if (d >= FLOOR) want += Rocks.unit(Rocks.mix(seed, dx >> 1, 0, dz >> 1, 1)) - 0.5;
                // Never below the floor, so lava lying in the floor always has solid neighbours.
                int top = Math.max(floor, (int) Math.round(want));
                tops[dx + REACH][dz + REACH] = top;
                for (int y = g; y > top; y--) level.setBlock(p.set(x, y, z), Blocks.AIR.defaultBlockState(), 2);

                double n = noise.getValue(dx * 0.13, dz * 0.13);
                boolean scorched = d < FLOOR || Rocks.unit(Rocks.mix(seed, dx, 0, dz, 2)) + n * 0.3 > (d - FLOOR) / 0.42;
                BlockState under = scorched ? null : foundation(soil);
                for (int y = Math.min(g, top) - 3; y < top; y++) {
                    level.setBlock(p.set(x, y, z), under == null ? palette.pick("scorched", Rocks.mix(seed, dx, y, dz, 3)) : under, 2);
                }
                BlockState cover;
                if (d < FLOOR && n > 0.3 && d < 0.42) cover = Blocks.LAVA.defaultBlockState();
                else if (d < FLOOR + 0.06 && n > -0.15) cover = palette.pick("hot", Rocks.mix(seed, dx, 1, dz, 4));
                else cover = scorched ? palette.pick("scorched", Rocks.mix(seed, dx, 1, dz, 5)) : soil;
                level.setBlock(p.set(x, top, z), cover, 2);
            }
        }

        int trees = 2 + random.nextInt(4);
        for (int i = 0; i < trees; i++) {
            double angle = random.nextDouble() * Mth.TWO_PI, out = 0.55 + random.nextDouble() * 0.35;
            int dx = Mth.clamp((int) (Math.cos(angle) * rx * out), -18, 18), dz = Mth.clamp((int) (Math.sin(angle) * rz * out), -18, 18);
            if (far[dx + REACH][dz + REACH] >= 1) continue;
            burntTree(level, random, new BlockPos(o.getX() + dx, tops[dx + REACH][dz + REACH], o.getZ() + dz), i == 0 ? 13 + random.nextInt(6) : 4 + random.nextInt(8));
        }
        Rocks.tidy(level, o, REACH);
        return true;
    }

    /** Stone, not wood: logs beside lava would catch fire. */
    private static void burntTree(WorldGenLevel level, RandomSource random, BlockPos foot, int height) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        level.setBlock(foot, Blocks.BLACKSTONE.defaultBlockState(), 2);
        for (int y = 1; y <= height; y++) {
            level.setBlock(p.setWithOffset(foot, 0, y, 0), Blocks.BLACKSTONE.defaultBlockState(), 2);
            if (y < 3 || y == height) continue;
            int longest = 1 + Math.round(2F * (height - y) / height);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                if (random.nextFloat() > 0.42F) continue;
                int length = 1 + random.nextInt(longest);
                for (int k = 1; k <= length; k++) {
                    p.setWithOffset(foot, side.getStepX() * k, y, side.getStepZ() * k);
                    if (!level.getBlockState(p).isAir()) break;
                    level.setBlock(p, Blocks.BASALT.defaultBlockState().setValue(RotatedPillarBlock.AXIS, side.getAxis()), 2);
                }
            }
        }
    }

    private static BlockState foundation(BlockState soil) {
        if (soil.is(Blocks.SAND)) return Blocks.SANDSTONE.defaultBlockState();
        if (soil.is(Blocks.RED_SAND)) return Blocks.RED_SANDSTONE.defaultBlockState();
        return soil.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : soil;
    }
}
