package com.kragnoth.bandedbasins;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/** A leafless tree: standing with bare limbs, snapped off to a stump, or lying where it fell. */
public class DeadTreeFeature extends Feature<DeadTreeFeature.Config> {
    /** {@code reach} is how far limbs go out; {@code bend} is the chance that the trunk steps sideways once on its way up. */
    public record Config(BlockState log, BlockState wood, BlockState twigs, int minHeight, int maxHeight, int limbs, int reach, float bend, float fallen)
        implements FeatureConfiguration {
        static final Codec<Config> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockState.CODEC.fieldOf("log").forGetter(Config::log),
            BlockState.CODEC.fieldOf("wood").forGetter(Config::wood),
            BlockState.CODEC.fieldOf("twigs").forGetter(Config::twigs),
            ExtraCodecs.POSITIVE_INT.fieldOf("min_height").forGetter(Config::minHeight),
            ExtraCodecs.POSITIVE_INT.fieldOf("max_height").forGetter(Config::maxHeight),
            ExtraCodecs.NON_NEGATIVE_INT.fieldOf("limbs").forGetter(Config::limbs),
            ExtraCodecs.POSITIVE_INT.fieldOf("reach").forGetter(Config::reach),
            Codec.floatRange(0, 1).fieldOf("bend").forGetter(Config::bend),
            Codec.floatRange(0, 1).fieldOf("fallen").forGetter(Config::fallen)
        ).apply(i, Config::new));
    }

    public DeadTreeFeature() {
        super(Config.CODEC);
    }

    @Override
    public boolean place(FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        Config config = context.config();
        BlockPos base = context.origin();
        if (!level.getBlockState(base.below()).is(WastePlantBlock.GROUND) || !open(level, base) || Rocks.nearStructure(level, base, 6)) return false;

        List<BlockPos> wood = new ArrayList<>();
        if (random.nextFloat() < config.fallen) {
            fall(level, random, config, base, wood);
        } else {
            stand(level, random, config, base, wood);
        }
        // Twigs last, on whatever sides are still free.
        for (BlockPos p : wood) {
            if (p.getY() < base.getY() + 2) continue;
            for (Direction d : Direction.values()) {
                BlockPos at = p.relative(d);
                if (d == Direction.DOWN || random.nextFloat() > (d == Direction.UP ? 0.55F : 0.22F) || !level.isEmptyBlock(at)) continue;
                level.setBlock(at, config.twigs.setValue(BlockStateProperties.FACING, d), 2);
            }
        }
        return true;
    }

    private static void stand(WorldGenLevel level, RandomSource random, Config config, BlockPos base, List<BlockPos> wood) {
        int height = config.minHeight + random.nextInt(config.maxHeight - config.minHeight + 1);
        int bendAt = random.nextFloat() < config.bend ? 2 + random.nextInt(Math.max(1, height - 3)) : -1;
        List<BlockPos> trunk = new ArrayList<>();
        BlockPos p = base;
        for (int y = 0; y < height; y++) {
            // Where a trunk steps aside its top lies open, so it needs bark there too.
            if (!put(level, y == bendAt ? config.wood : config.log, Direction.Axis.Y, p, trunk)) break;
            if (y == bendAt) {
                BlockPos side = p.relative(Direction.Plane.HORIZONTAL.getRandomDirection(random));
                if (put(level, config.wood, Direction.Axis.Y, side, trunk)) p = side;
            }
            p = p.above();
        }
        wood.addAll(trunk);
        Direction last = null;
        for (int i = 0; i < config.limbs && trunk.size() > 3; i++) {
            Direction d = Direction.Plane.HORIZONTAL.getRandomDirection(random);
            if (d == last) d = d.getClockWise();
            last = d;
            BlockPos limb = trunk.get(trunk.size() / 2 + random.nextInt(trunk.size() - trunk.size() / 2));
            int out = 1 + random.nextInt(config.reach);
            for (int k = 0; k < out; k++) {
                limb = limb.relative(d);
                // Limbs turn upward toward their ends.
                boolean turn = k == out - 1 && random.nextFloat() < 0.6F;
                if (!put(level, turn ? config.wood : config.log, d.getAxis(), limb, wood)) break;
                if (turn) put(level, config.wood, Direction.Axis.Y, limb.above(), wood);
            }
        }
    }

    /** A stump, and the trunk on the ground beside it as far as the ground is level. */
    private static void fall(WorldGenLevel level, RandomSource random, Config config, BlockPos base, List<BlockPos> wood) {
        put(level, config.log, Direction.Axis.Y, base, wood);
        if (random.nextBoolean()) put(level, config.log, Direction.Axis.Y, base.above(), wood);
        Direction d = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        BlockPos p = base.relative(d, 2);
        for (int k = 0; k < config.minHeight; k++, p = p.relative(d)) {
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP) || !put(level, config.log, d.getAxis(), p, wood)) return;
        }
    }

    private static boolean put(WorldGenLevel level, BlockState state, Direction.Axis axis, BlockPos p, List<BlockPos> done) {
        if (!open(level, p)) return false;
        level.setBlock(p, state.setValue(RotatedPillarBlock.AXIS, axis), 2);
        done.add(p);
        return true;
    }

    private static boolean open(WorldGenLevel level, BlockPos p) {
        BlockState there = level.getBlockState(p);
        // Replacing one half of a tall plant would leave the other half hanging.
        return there.isAir() || there.canBeReplaced() && there.getFluidState().isEmpty() && !(there.getBlock() instanceof DoublePlantBlock);
    }
}
