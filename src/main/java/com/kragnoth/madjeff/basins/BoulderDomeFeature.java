package com.kragnoth.madjeff.basins;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/** A low outcrop: rock at the foot, the local ground colour on top. */
public class BoulderDomeFeature extends Feature<BoulderDomeFeature.Config> {
    public record Config(RockPalette palette) implements FeatureConfiguration {
        static final Codec<Config> CODEC = RockPalette.CODEC.fieldOf("palette").xmap(Config::new, Config::palette).codec();
    }

    public BoulderDomeFeature() {
        super(Config.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        BlockPos o = context.origin();
        int base = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, o.getX(), o.getZ()) - 1;
        BlockState soil = level.getBlockState(o.atY(base));
        if (soil.isAir() || !level.getFluidState(o.atY(base + 1)).isEmpty() || Rocks.nearStructure(level, o, 6)
            || Rocks.disturbed(level, o, 6)) return false;

        double rx = 2.5 + random.nextDouble() * 3, rz = 2.5 + random.nextDouble() * 3;
        double h = 2.5 + random.nextDouble() * 3.5;
        long seed = random.nextLong();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                double d = dx * dx / (rx * rx) + dz * dz / (rz * rz) + Rocks.unit(Rocks.mix(seed, dx >> 1, 0, dz >> 1, 1)) * 0.3;
                if (d >= 1) continue;
                int top = (int) Math.round(h * Math.sqrt(1 - d));
                int from = Math.min(base, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, o.getX() + dx, o.getZ() + dz) - 1);
                for (int y = Math.max(from, base - 8); y <= base + top; y++) {
                    boolean rock = y - base + Rocks.unit(Rocks.mix(seed, dx, 1, dz, 2)) * 1.5 < h * 0.6;
                    level.setBlock(p.set(o.getX() + dx, y, o.getZ() + dz),
                        rock ? context.config().palette().pick("stone", Rocks.mix(seed, dx, y, dz, 3)) : soil, 2);
                }
            }
        }
        return true;
    }
}
