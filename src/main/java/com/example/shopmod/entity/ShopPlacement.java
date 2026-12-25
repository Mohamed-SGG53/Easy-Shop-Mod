package com.example.shopmod.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.OptionalDouble;

/**
 * The shop villager has no AI, so it never falls. It has to be put on the ground
 * when it is placed, otherwise a flying player leaves it hanging in the air.
 */
public final class ShopPlacement {

    /** How far to climb when the requested position is inside blocks. */
    private static final int MAX_CLIMB = 8;

    private ShopPlacement() {}

    /**
     * Height to put the villager at: on top of a block, or floating in water, at or below {@code start}.
     * Empty when there is no safe place: nothing underneath (the void), or lava.
     */
    public static OptionalDouble groundY(ServerLevel level, BlockPos start) {
        BlockPos.MutableBlockPos pos = start.mutable();
        for (int i = 0; i < MAX_CLIMB && !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty(); i++) {
            pos.move(0, 1, 0);
        }
        for (; pos.getY() >= level.getMinY(); pos.move(0, -1, 0)) {
            BlockState state = level.getBlockState(pos);
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (!shape.isEmpty()) return OptionalDouble.of(pos.getY() + shape.bounds().maxY);
            if (!state.getFluidState().isEmpty()) {
                double surface = pos.getY() + state.getFluidState().getHeight(level, pos);
                // Shops are not allowed on lava
                if (!state.getFluidState().is(FluidTags.WATER)) return OptionalDouble.empty();
                // In water it has to start submerged, so that it begins swimming like any villager
                return OptionalDouble.of(surface - 0.5);
            }
        }
        return OptionalDouble.empty();
    }
}
