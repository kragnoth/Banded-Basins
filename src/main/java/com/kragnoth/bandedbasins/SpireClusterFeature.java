package com.kragnoth.bandedbasins;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/** One tall ore-streaked spire with smaller ones around it. Stays within 15 blocks of its origin. */
public class SpireClusterFeature extends Feature<SpireClusterFeature.Config> {
    public record Config(int minHeight, int maxHeight, RockPalette palette) implements FeatureConfiguration {
        static final Codec<Config> CODEC = RecordCodecBuilder.create(i -> i.group(
            ExtraCodecs.POSITIVE_INT.fieldOf("min_height").forGetter(Config::minHeight),
            ExtraCodecs.POSITIVE_INT.fieldOf("max_height").forGetter(Config::maxHeight),
            RockPalette.CODEC.fieldOf("palette").forGetter(Config::palette)
        ).apply(i, Config::new));
    }

    public SpireClusterFeature() {
        super(Config.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        BlockPos origin = context.origin();
        Config config = context.config();
        BlockPos ground = surface(level, origin.getX(), origin.getZ());
        BlockState soil = level.getBlockState(ground);
        if (soil.isAir() || !level.getFluidState(ground.above()).isEmpty() || Rocks.nearStructure(level, origin, 15)
            || Rocks.disturbed(level, origin, 14)) return false;

        int height = config.minHeight + random.nextInt(config.maxHeight - config.minHeight + 1);
        long seed = random.nextLong();
        spire(level, origin.getX(), origin.getZ(), 3.2 + height / 14.0, height, seed, soil, config.palette);
        int satellites = 2 + random.nextInt(5);
        double turn = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < satellites; i++) {
            double angle = turn + Math.PI * 2 * i / satellites + random.nextDouble() * 0.7;
            double distance = 5 + random.nextDouble() * 6;
            int h = Math.round(height * (0.25F + random.nextFloat() * 0.35F));
            spire(level, origin.getX() + (int) Math.round(Math.cos(angle) * distance), origin.getZ() + (int) Math.round(Math.sin(angle) * distance),
                1.6 + h / 14.0, h, seed + i + 1, soil, config.palette);
        }
        Rocks.tidy(level, origin, 14);
        return true;
    }

    private static BlockPos surface(WorldGenLevel level, int x, int z) {
        return new BlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
    }

    private static void spire(WorldGenLevel level, int cx, int cz, double radius, int height, long seed, BlockState soil, RockPalette palette) {
        int reach = (int) Math.ceil(radius);
        int base = surface(level, cx, cz).getY();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz) / radius;
                if (d > 1) continue;
                int jitter = (int) Math.floorMod(Rocks.mix(seed, dx, 0, dz, 1), 7L) - 3;
                int top = (int) Math.round(height * Math.pow(1 - d, 1.25)) + (d < 0.15 ? 0 : jitter);
                if (top <= 0) continue;
                int from = Math.min(base, surface(level, cx + dx, cz + dz).getY()) - 2;
                for (int y = Math.max(from, base - 10); y <= base + top; y++) {
                    float roll = Rocks.unit(Rocks.mix(seed, dx, Math.floorDiv(y, 2), dz, 2));
                    // Soil clings to the outside and the tips; ore sits toward the core.
                    boolean dirty = roll < (y >= base + top - 1 ? 0.6 : 0.12 * (0.5 + d));
                    boolean ore = roll > 1 - 0.16 * (1.4 - d);
                    BlockState state = dirty ? soil : palette.pick(ore ? "ore" : "stone", Rocks.mix(seed, dx, y, dz, 3));
                    level.setBlock(p.set(cx + dx, y, cz + dz), state, 2);
                }
            }
        }
    }
}
