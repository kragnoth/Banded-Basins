package com.kragnoth.bandedbasins;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/** A boulder in layers: a shell of the local ground, a brown crust, then rock holding one kind of ore. It reaches a little underground. */
public class BoulderDomeFeature extends Feature<BoulderDomeFeature.Config> {
    public record Config(RockPalette palette) implements FeatureConfiguration {
        static final Codec<Config> CODEC = RockPalette.CODEC.fieldOf("palette").xmap(Config::new, Config::palette).codec();
    }

    private static final int REACH = 9, ROOT = 6;

    public BoulderDomeFeature() {
        super(Config.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        BlockPos o = context.origin();
        int base = Rocks.ground(level, o.getX(), o.getZ());
        BlockState soil = level.getBlockState(o.atY(base));
        if (soil.isAir() || !level.getFluidState(o.atY(base + 1)).isEmpty() || Rocks.nearStructure(level, o, REACH)
            || Rocks.disturbed(level, o, REACH)) return false;

        RockPalette palette = context.config().palette();
        double rx = 4.5 + random.nextDouble() * 4, rz = 4.5 + random.nextDouble() * 4, h = 5 + random.nextDouble() * 4;
        double thick = Math.min(h, Math.min(rx, rz));
        long seed = random.nextLong();
        BlockState ore = palette.pick("ore", Rocks.mix(seed, 0, 0, 0, 4));
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -REACH; dx <= REACH; dx++) {
            for (int dz = -REACH; dz <= REACH; dz++) {
                int ground = Rocks.ground(level, o.getX() + dx, o.getZ() + dz);
                double side = dx * dx / (rx * rx) + dz * dz / (rz * rz) + Rocks.unit(Rocks.mix(seed, dx >> 1, 0, dz >> 1, 1)) * 0.25;
                if (side >= 1) continue;
                for (int y = Math.min(ground + 1, base - ROOT); y <= base + h; y++) {
                    double up = Math.max(y - base, (base - y) * 1.3) / h;
                    // Blocks in from the outside, near enough. On a slope the low side is filled down to the ground.
                    double depth = (1 - Math.sqrt(side + up * up)) * thick;
                    if (depth < 0 && (y > base || y <= ground)) continue;
                    long roll = Rocks.mix(seed, dx, y, dz, 3);
                    // Weathered spots low on the sides show what is inside.
                    boolean worn = y <= base + h * 0.6 && Rocks.unit(Rocks.mix(seed, dx >> 1, y >> 1, dz >> 1, 5)) < 0.14F;
                    BlockState state;
                    if (depth < 1.1 && !worn) {
                        if (y <= ground) continue;
                        double next = (y + 1 - base) / h;
                        boolean top = y + 1 > base + h || side + next * next > 1;
                        state = !top && soil.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : soil;
                    } else if (depth < 2.1 && !worn) {
                        state = palette.pick("crust", roll);
                    } else {
                        // Ore comes in small lumps rather than single blocks.
                        boolean lump = Rocks.unit(Rocks.mix(seed, dx >> 1, y >> 1, dz >> 1, 2)) < 0.4F && Rocks.unit(roll) < 0.75F;
                        state = lump ? ore : palette.pick("stone", roll);
                    }
                    level.setBlock(p.set(o.getX() + dx, y, o.getZ() + dz), state, 2);
                }
            }
        }
        Rocks.tidy(level, o, REACH);
        return true;
    }
}
