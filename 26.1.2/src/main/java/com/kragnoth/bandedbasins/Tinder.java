package com.kragnoth.bandedbasins;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.extensions.IBlockExtension;

/** A dry plant, which burns as readily as living grass does. */
interface Tinder extends IBlockExtension {
    @Override
    default int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return 100;
    }

    @Override
    default int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        return 60;
    }

    /** A dead log, which catches fire sooner than a living one. */
    class Log extends RotatedPillarBlock implements Tinder {
        Log(Properties properties) {
            super(properties);
        }

        @Override
        public int getFlammability(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
            return 10;
        }

        @Override
        public int getFireSpreadSpeed(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
            return 10;
        }
    }
}
