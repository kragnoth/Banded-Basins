package com.kragnoth.bandedbasins;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A dead plant. It stays standing on ground where nothing could grow. */
public class WastePlantBlock extends BushBlock implements Tinder {
    static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(BandedBasins.ID, "supports_waste_plants"));
    private static final MapCodec<WastePlantBlock> CODEC = simpleCodec(WastePlantBlock::new);
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 12, 14);

    public WastePlantBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<? extends WastePlantBlock> codec() {
        return CODEC;
    }

    @Override
    protected boolean mayPlaceOn(BlockState ground, BlockGetter level, BlockPos pos) {
        return ground.is(GROUND);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** The two-block kind. */
    public static class Tall extends DoublePlantBlock implements Tinder {
        private static final MapCodec<Tall> CODEC = simpleCodec(Tall::new);

        public Tall(Properties properties) {
            super(properties);
        }

        @Override
        public MapCodec<? extends Tall> codec() {
            return CODEC;
        }

        @Override
        protected boolean mayPlaceOn(BlockState ground, BlockGetter level, BlockPos pos) {
            return ground.is(GROUND);
        }
    }
}
